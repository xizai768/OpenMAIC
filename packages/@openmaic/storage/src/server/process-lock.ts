import { AsyncLocalStorage } from 'node:async_hooks';

interface ProcessLockEntry {
  tail: Promise<void>;
  active: boolean;
  waiting: number;
}

interface ProcessLockRegistry {
  locks: Map<string, ProcessLockEntry>;
  flags: Map<string, number>;
  context: AsyncLocalStorage<ReadonlySet<string>>;
}

const REGISTRY_KEY = Symbol.for('openmaic.storage.process-lock-registry.v1');

function registry(): ProcessLockRegistry {
  const global = globalThis as typeof globalThis & Record<symbol, unknown>;
  const existing = global[REGISTRY_KEY] as ProcessLockRegistry | undefined;
  if (existing) return existing;
  const created: ProcessLockRegistry = {
    locks: new Map(),
    flags: new Map(),
    context: new AsyncLocalStorage<ReadonlySet<string>>(),
  };
  global[REGISTRY_KEY] = created;
  return created;
}

function normalizeKey(key: string): string {
  const normalized = key.trim();
  if (!normalized) throw new Error('A process-lock key must not be empty.');
  return normalized;
}

export class ProcessLockTimeoutError extends Error {
  constructor(
    readonly key: string,
    readonly timeoutMs: number,
  ) {
    super(`Timed out after ${timeoutMs}ms waiting for process lock "${key}".`);
    this.name = 'ProcessLockTimeoutError';
  }
}

function cleanup(
  state: ProcessLockRegistry,
  key: string,
  entry: ProcessLockEntry,
  tail: Promise<void>,
): void {
  if (
    state.locks.get(key) === entry &&
    entry.tail === tail &&
    !entry.active &&
    entry.waiting === 0
  ) {
    state.locks.delete(key);
  }
}

/**
 * Acquire a process-local keyed lock. The registry and AsyncLocalStorage live
 * on globalThis so separately bundled Runtime and Next modules share the same
 * lock state in the embedded Android process.
 */
export async function acquireProcessLock(
  rawKey: string,
  options: { timeoutMs?: number } = {},
): Promise<() => void> {
  const key = normalizeKey(rawKey);
  const state = registry();
  if (state.context.getStore()?.has(key)) return () => {};

  const entry = state.locks.get(key) ?? {
    tail: Promise.resolve(),
    active: false,
    waiting: 0,
  };
  const previous = entry.tail;
  let releaseGate!: () => void;
  const gate = new Promise<void>((resolve) => {
    releaseGate = resolve;
  });
  const tail = previous.then(() => gate);
  entry.tail = tail;
  entry.waiting += 1;
  state.locks.set(key, entry);

  const timeoutMs = options.timeoutMs ?? 300_000;
  let timeout: ReturnType<typeof setTimeout> | undefined;
  try {
    if (timeoutMs > 0) {
      await Promise.race([
        previous,
        new Promise<never>((_, reject) => {
          timeout = setTimeout(() => reject(new ProcessLockTimeoutError(key, timeoutMs)), timeoutMs);
        }),
      ]);
    } else {
      await previous;
    }
  } catch (error) {
    entry.waiting -= 1;
    releaseGate();
    void tail.then(() => cleanup(state, key, entry, tail));
    throw error;
  } finally {
    if (timeout) clearTimeout(timeout);
  }

  entry.waiting -= 1;
  entry.active = true;
  let released = false;
  return () => {
    if (released) return;
    released = true;
    entry.active = false;
    releaseGate();
    void tail.then(() => cleanup(state, key, entry, tail));
  };
}

/** Run an async body exclusively for a key; nested use of the same key is re-entrant. */
export async function withProcessLock<T>(
  rawKey: string,
  body: () => Promise<T>,
  options: { timeoutMs?: number } = {},
): Promise<T> {
  const key = normalizeKey(rawKey);
  const state = registry();
  const current = state.context.getStore();
  if (current?.has(key)) return body();

  const release = await acquireProcessLock(key, options);
  const next = new Set(current ?? []);
  next.add(key);
  try {
    return await state.context.run(next, body);
  } finally {
    release();
  }
}

/** Non-blocking acquisition for one-shot jobs that should skip when already running. */
export function tryAcquireProcessLock(rawKey: string): (() => void) | null {
  const key = normalizeKey(rawKey);
  const state = registry();
  if (state.context.getStore()?.has(key)) return () => {};
  const existing = state.locks.get(key);
  if (existing && (existing.active || existing.waiting > 0)) return null;

  const entry: ProcessLockEntry = {
    tail: Promise.resolve(),
    active: true,
    waiting: 0,
  };
  state.locks.set(key, entry);
  let released = false;
  return () => {
    if (released) return;
    released = true;
    entry.active = false;
    if (state.locks.get(key) === entry) state.locks.delete(key);
  };
}

export function isProcessLockHeld(rawKey: string): boolean {
  return registry().locks.get(normalizeKey(rawKey))?.active === true;
}

/** Small process-local state flag used to expose a lock's lifecycle to readers. */
export function setProcessFlag(rawKey: string, active: boolean): void {
  const key = normalizeKey(rawKey);
  const state = registry();
  const count = state.flags.get(key) ?? 0;
  if (active) {
    state.flags.set(key, count + 1);
    return;
  }
  if (count <= 1) state.flags.delete(key);
  else state.flags.set(key, count - 1);
}

export function isProcessFlagSet(rawKey: string): boolean {
  return (registry().flags.get(normalizeKey(rawKey)) ?? 0) > 0;
}
