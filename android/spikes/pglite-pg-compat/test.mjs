import assert from 'node:assert/strict';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { PGlite } from '@electric-sql/pglite';
import { PGLiteSocketServer } from '@electric-sql/pglite-socket';
import pg from 'pg';

const { Pool } = pg;
const dataDir = await mkdtemp(join(tmpdir(), 'openmaic-pglite-'));
let db;
let server;
let pool;

async function startDatabase() {
  db = await PGlite.create(dataDir);
  server = new PGLiteSocketServer({ db, host: '127.0.0.1', port: 0 });
  await server.start();
  // PGLiteSocketServer currently documents its default port, but not a public
  // address getter. Use a reserved ephemeral loopback port for this isolated CI test.
}

async function stopDatabase() {
  await pool?.end();
  pool = undefined;
  await server?.stop();
  server = undefined;
  await db?.close();
  db = undefined;
}

try {
  // Reserve a deterministic loopback port, then hand it to the socket server.
  // CI runs this test in an isolated job; the port can be overridden if needed.
  const port = Number(process.env.PGLITE_TEST_PORT || 55439);
  db = await PGlite.create(dataDir);
  server = new PGLiteSocketServer({ db, host: '127.0.0.1', port });
  await server.start();
  pool = new Pool({
    host: '127.0.0.1',
    port,
    user: 'postgres',
    password: 'postgres',
    database: 'postgres',
    max: 1,
    ssl: false,
    connectionTimeoutMillis: 10000,
  });

  const version = await pool.query('select version() as version');
  assert.match(version.rows[0].version, /PostgreSQL/i);

  await pool.query('create table android_spike (id integer primary key, value text not null)');
  await pool.query('insert into android_spike values ($1, $2)', [1, 'persisted']);
  await pool.query('begin');
  await pool.query('insert into android_spike values ($1, $2)', [2, 'transaction']);
  await pool.query('rollback');
  const rows = await pool.query('select id, value from android_spike order by id');
  assert.deepEqual(rows.rows, [{ id: 1, value: 'persisted' }]);

  // Exercise the same parameterized statements and transaction boundaries used
  // by the persistence layer, without assuming that socket multiplexing works.
  const client = await pool.connect();
  try {
    await client.query('begin');
    await client.query('update android_spike set value = $1 where id = $2', ['updated', 1]);
    await client.query('commit');
  } finally {
    client.release();
  }

  await stopDatabase();
  await startDatabase();
  pool = new Pool({
    host: '127.0.0.1', port, user: 'postgres', password: 'postgres',
    database: 'postgres', max: 1, ssl: false, connectionTimeoutMillis: 10000,
  });
  const restored = await pool.query('select id, value from android_spike');
  assert.deepEqual(restored.rows, [{ id: 1, value: 'updated' }]);

  console.log('PASS: pg Pool protocol, parameter binding, transactions, rollback, and PGlite filesystem persistence');
} finally {
  await stopDatabase().catch(() => {});
  await rm(dataDir, { recursive: true, force: true });
}
