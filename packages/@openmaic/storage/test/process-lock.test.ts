import { describe, expect, it } from 'vitest';

import {
  acquireProcessLock,
  isProcessFlagSet,
  isProcessLockHeld,
  ProcessLockTimeoutError,
  setProcessFlag,
  tryAcquireProcessLock,
  withProcessLock,
} from '../src/server/process-lock';

const delay = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));

describe('shared process locks', () => {
  it('serializes work with the same key while allowing different keys to overlap', async () => {
    const order: string[] = [];
    await Promise.all([
      withProcessLock('test:serial', async () => {
        order.push('first:start');
        await delay(20);
        order.push('first:end');
      }),
      withProcessLock('test:serial', async () => {
        order.push('second:start');
        order.push('second:end');
      }),
    ]);
    expect(order).toEqual(['first:start', 'first:end', 'second:start', 'second:end']);

    let releaseA!: () => void;
    let releaseB!: () => void;
    const gateA = new Promise<void>((resolve) => (releaseA = resolve));
    const gateB = new Promise<void>((resolve) => (releaseB = resolve));
    const parallel = [
      withProcessLock('test:parallel:a', async () => gateA),
      withProcessLock('test:parallel:b', async () => gateB),
    ];
    await delay(0);
    releaseA();
    releaseB();
    await expect(Promise.all(parallel)).resolves.toHaveLength(2);
  });

  it('supports re-entrant acquisition in the same async context', async () => {
    await expect(
      withProcessLock('test:reentrant', async () =>
        withProcessLock('test:reentrant', async () => 'completed', { timeoutMs: 20 }),
      ),
    ).resolves.toBe('completed');
  });

  it('supports try-acquire and observable process flags', async () => {
    const release = tryAcquireProcessLock('test:try');
    expect(release).toBeTypeOf('function');
    expect(isProcessLockHeld('test:try')).toBe(true);
    expect(tryAcquireProcessLock('test:try')).toBeNull();
    release?.();
    expect(isProcessLockHeld('test:try')).toBe(false);

    setProcessFlag('test:flag', true);
    expect(isProcessFlagSet('test:flag')).toBe(true);
    setProcessFlag('test:flag', false);
    expect(isProcessFlagSet('test:flag')).toBe(false);
  });

  it('times out a waiter without blocking the next waiter', async () => {
    const release = await acquireProcessLock('test:timeout');
    await expect(acquireProcessLock('test:timeout', { timeoutMs: 5 })).rejects.toBeInstanceOf(
      ProcessLockTimeoutError,
    );
    release();

    await expect(
      withProcessLock('test:timeout', async () => 'released', { timeoutMs: 20 }),
    ).resolves.toBe('released');
  });
});
