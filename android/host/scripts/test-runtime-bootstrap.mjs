import assert from 'node:assert/strict';
import { cp, mkdir, mkdtemp, readFile, readdir, rm } from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const root = path.resolve(new URL('../../../', import.meta.url).pathname);
const hostScope = path.join(root, 'android', 'host', 'node_modules', '@electric-sql');
const rootScope = path.join(root, 'node_modules', '@electric-sql');
await mkdir(rootScope, { recursive: true });
for (const name of await readdir(hostScope)) {
  const destination = path.join(rootScope, name);
  await rm(destination, { recursive: true, force: true });
  await cp(path.join(hostScope, name), destination, { recursive: true, dereference: true });
}

const dataRoot = await mkdtemp(path.join(os.tmpdir(), 'openmaic-android-runtime-'));
process.env.OPENMAIC_ANDROID_DATA_DIR = dataRoot;

let pool;
try {
  const current = JSON.parse(
    await readFile(path.join(root, 'dist', 'runtime', 'current.json'), 'utf8'),
  );
  const entry = path.join(root, 'dist', 'runtime', current.id, 'main.mjs');
  await import(pathToFileURL(entry).href);

  const host = globalThis.__OPENMAIC_ANDROID_HOST__;
  assert.ok(host, 'Android host runtime state was not published');
  assert.ok(host.persistence?.runtimeStore, 'OpenMAIC runtime persistence store was not initialized');
  assert.ok(host.persistence?.assetStore, 'OpenMAIC asset persistence store was not initialized');
  assert.ok(process.env.OPENMAIC_RUNTIME_URL, 'Runtime URL was not configured');
  assert.ok(process.env.OPENMAIC_RUNTIME_SERVICE_KEY, 'Runtime service key was not configured');
  assert.ok(process.env.OPENMAIC_SECRET_KEY, 'Persistent instance secret was not configured');

  const pg = await import('pg');
  const Pool = pg.default?.Pool ?? pg.Pool;
  pool = new Pool({ connectionString: process.env.DATABASE_URL, max: 1 });
  const query = await pool.query('SELECT 1 AS ok');
  assert.equal(query.rows[0].ok, 1, 'pg.Pool could not query the embedded PGlite server');

  // The capabilities endpoint is an owner-local API. Use the local token
  // written to the private runtime connection file, not the service key
  // (which authenticates service-to-service calls).
  const connection = JSON.parse(
    await readFile(process.env.OPENMAIC_RUNTIME_CONNECTION_FILE, 'utf8'),
  );
  assert.ok(connection.token, 'Runtime did not publish its local owner token');
  const response = await fetch(process.env.OPENMAIC_RUNTIME_URL + '/v1/capabilities', {
    headers: { authorization: 'Bearer ' + connection.token },
  });
  const body = await response.text();
  assert.equal(response.status, 200, 'Runtime capabilities endpoint failed: ' + body);

  const secretFile = path.join(dataRoot, 'openmaic-instance-secret.key');
  const persistedSecret = (await readFile(secretFile, 'utf8')).trim();
  assert.equal(persistedSecret, process.env.OPENMAIC_SECRET_KEY);

  console.log('PASS: persistent PGlite startup, pg.Pool connection, authenticated Runtime API, and stable instance secret');
} finally {
  await pool?.end();
  const host = globalThis.__OPENMAIC_ANDROID_HOST__;
  await host?.persistence?.pool.end();
  await host?.runtime?.close();
  await host?.databaseServer?.stop();
  await host?.database?.close();
  await rm(dataRoot, { recursive: true, force: true });
}
