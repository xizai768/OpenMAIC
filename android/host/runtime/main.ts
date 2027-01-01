import { randomBytes } from 'node:crypto';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { createServer } from 'node:net';

import { PGlite } from '@electric-sql/pglite';
import { PGLiteSocketServer } from '@electric-sql/pglite-socket';

import { startRuntime } from '@/runtime/start';

const dataRoot = process.env.OPENMAIC_ANDROID_DATA_DIR?.trim();
if (!dataRoot) {
  throw new Error('The Android host did not provide its private persistent data directory.');
}

await mkdir(dataRoot, { recursive: true });
const homeDirectory = path.join(dataRoot, 'home');
const cacheDirectory = path.join(dataRoot, 'cache');
const temporaryDirectory = path.join(dataRoot, 'tmp');
const classroomsDirectory = path.join(dataRoot, 'classrooms');
await Promise.all(
  [homeDirectory, cacheDirectory, temporaryDirectory, classroomsDirectory].map((directory) =>
    mkdir(directory, { recursive: true }),
  ),
);

async function persistentInstanceSecret(): Promise<string> {
  const file = path.join(dataRoot, 'openmaic-instance-secret.key');
  try {
    return (await readFile(file, 'utf8')).trim();
  } catch (error) {
    if ((error as NodeJS.ErrnoException).code !== 'ENOENT') throw error;
  }
  const secret = randomBytes(32).toString('base64');
  try {
    await writeFile(file, secret + '\n', { flag: 'wx', mode: 0o600 });
    return secret;
  } catch (error) {
    if ((error as NodeJS.ErrnoException).code !== 'EEXIST') throw error;
    return (await readFile(file, 'utf8')).trim();
  }
}

async function reserveLoopbackPort(): Promise<number> {
  const probe = createServer();
  await new Promise<void>((resolve, reject) => {
    probe.once('error', reject);
    probe.listen(0, '127.0.0.1', () => resolve());
  });
  const address = probe.address();
  if (!address || typeof address === 'string') {
    await new Promise<void>((resolve) => probe.close(() => resolve()));
    throw new Error('Could not reserve a loopback TCP port for the Android host.');
  }
  await new Promise<void>((resolve, reject) =>
    probe.close((error) => (error ? reject(error) : resolve())),
  );
  return address.port;
}

const instanceSecret = await persistentInstanceSecret();
const databasePort = await reserveLoopbackPort();
const databaseDirectory = path.join(dataRoot, 'openmaic-database');
const database = await PGlite.create(databaseDirectory);
await database.waitReady;

const databaseServer = new PGLiteSocketServer({
  db: database,
  host: '127.0.0.1',
  port: databasePort,
  maxConnections: 32,
});
await databaseServer.start();
const webPort = await reserveLoopbackPort();

const hostState: {
  database: PGlite;
  databaseServer: PGLiteSocketServer;
  runtime?: Awaited<ReturnType<typeof startRuntime>>;
  persistence?: Awaited<ReturnType<typeof getServerPersistenceProvider>>;
  dataRoot: string;
  databasePort: number;
  webPort: number;
} = { database, databaseServer, dataRoot };
(globalThis as typeof globalThis & { __OPENMAIC_ANDROID_HOST__?: typeof hostState })
  .__OPENMAIC_ANDROID_HOST__ = hostState;

const serviceKey = randomBytes(32).toString('hex');
const connectionFile = path.join(dataRoot, 'runtime', 'connection.json');
await mkdir(path.dirname(connectionFile), { recursive: true });

process.env.NODE_ENV = 'production';
process.env.NEXT_TELEMETRY_DISABLED = '1';
process.env.OPENMAIC_ANDROID_HOST = '1';
process.env.HOME = homeDirectory;
process.env.XDG_CACHE_HOME = cacheDirectory;
process.env.TMPDIR = temporaryDirectory;
process.env.DATABASE_URL =
  `postgres://postgres:postgres@127.0.0.1:${databasePort}/postgres?sslmode=disable`;
process.env.ASSET_S3_BUCKET = '';
process.env.PG_POOL_MAX = '5';
process.env.OPENMAIC_RUNTIME_PG_POOL_MAX = '5';
process.env.OPENMAIC_AGENT_RUNTIME_ENABLED = 'false';
process.env.OPENMAIC_RUNTIME_SERVICE_KEY = serviceKey;
process.env.OPENMAIC_SECRET_KEY = instanceSecret;
process.env.OPENMAIC_CLASSROOMS_DIR = classroomsDirectory;
process.env.OPENMAIC_RUNTIME_CONNECTION_FILE = connectionFile;
process.env.OPENMAIC_RUNTIME_HOST = '127.0.0.1';
process.env.OPENMAIC_RUNTIME_PORT = '0';
process.env.OWNER_SINGLE_USER = 'true';
process.env.OWNER_SINGLE_USER_ID = 'android-local';
process.env.PORT = String(webPort);
process.env.HOSTNAME = '127.0.0.1';

// Initialize the exact persistence provider used by application routes before
// Next starts. This exercises the real pg.Pool -> PGlite Socket path and makes
// first-launch schema setup part of the Android startup gate.
const { getServerPersistenceProvider } = await import('@/lib/persistence/server-provider');
const persistence = await getServerPersistenceProvider(process.env.DATABASE_URL!);
if (!persistence.runtimeStore || !persistence.assetStore) {
  throw new Error('OpenMAIC persistence provider did not initialize its runtime and asset stores.');
}

hostState.persistence = persistence;
const runtime = await startRuntime({ workers: false, localClients: 'optional', signalHandling: false });
hostState.runtime = runtime;
process.env.OPENMAIC_RUNTIME_URL = runtime.url;

console.info('[android-host] PGlite and OpenMAIC Runtime are ready', {
  database: `127.0.0.1:${databasePort}`,
  runtime: runtime.url,
});
