import { randomBytes } from 'node:crypto';
import { mkdir } from 'node:fs/promises';
import path from 'node:path';

import { PGlite } from '@electric-sql/pglite';
import { PGLiteSocketServer } from '@electric-sql/pglite-socket';

import { startRuntime } from '@/runtime/start';

const dataRoot = process.env.OPENMAIC_ANDROID_DATA_DIR?.trim();
if (!dataRoot) {
  throw new Error('The Android host did not provide its private persistent data directory.');
}

await mkdir(dataRoot, { recursive: true });
const databaseDirectory = path.join(dataRoot, 'openmaic-database');
const database = await PGlite.create(databaseDirectory);
await database.waitReady;

const databaseServer = new PGLiteSocketServer({
  db: database,
  host: '127.0.0.1',
  port: 55439,
  maxConnections: 10,
});
await databaseServer.start();

const serviceKey = randomBytes(32).toString('hex');
const connectionFile = path.join(dataRoot, 'runtime', 'connection.json');
await mkdir(path.dirname(connectionFile), { recursive: true });

process.env.NODE_ENV = 'production';
process.env.NEXT_TELEMETRY_DISABLED = '1';
process.env.OPENMAIC_ANDROID_HOST = '1';
process.env.DATABASE_URL =
  'postgres://postgres:postgres@127.0.0.1:55439/postgres?sslmode=disable';
process.env.OPENMAIC_RUNTIME_SERVICE_KEY = serviceKey;
process.env.OPENMAIC_RUNTIME_CONNECTION_FILE = connectionFile;
process.env.OPENMAIC_RUNTIME_HOST = '127.0.0.1';
process.env.OPENMAIC_RUNTIME_PORT = '0';
process.env.OWNER_SINGLE_USER = 'true';
process.env.OWNER_SINGLE_USER_ID = 'android-local';
process.env.PORT = '3000';
process.env.HOSTNAME = '127.0.0.1';

const runtime = await startRuntime({ workers: false, localClients: 'optional' });
process.env.OPENMAIC_RUNTIME_URL = runtime.url;

const hostState = {
  database,
  databaseServer,
  runtime,
  dataRoot,
};
(globalThis as typeof globalThis & { __OPENMAIC_ANDROID_HOST__?: typeof hostState })
  .__OPENMAIC_ANDROID_HOST__ = hostState;

console.info('[android-host] PGlite and OpenMAIC Runtime are ready', {
  database: '127.0.0.1:55439',
  runtime: runtime.url,
});
