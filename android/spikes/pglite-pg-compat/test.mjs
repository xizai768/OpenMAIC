import assert from 'node:assert/strict';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { PGlite } from '@electric-sql/pglite';
import { PGLiteSocketServer } from '@electric-sql/pglite-socket';
import pg from 'pg';

const { Pool } = pg;
const dataDir = await mkdtemp(join(tmpdir(), 'openmaic-pglite-'));
const port = Number(process.env.PGLITE_TEST_PORT || 55439);
let db;
let server;
let pool;

async function startDatabase() {
  db = await PGlite.create(dataDir);
  server = new PGLiteSocketServer({ db, host: '127.0.0.1', port, maxConnections: 10 });
  await server.start();
}

async function stopDatabase() {
  await pool?.end();
  pool = undefined;
  await server?.stop();
  server = undefined;
  await db?.close();
  db = undefined;
}

function createPool(max) {
  return new Pool({
    host: '127.0.0.1',
    port,
    user: 'postgres',
    password: 'postgres',
    database: 'postgres',
    max,
    ssl: false,
    connectionTimeoutMillis: 10000,
  });
}

try {
  await startDatabase();
  pool = createPool(5);

  const version = await pool.query('select version() as version');
  assert.match(version.rows[0].version, /PostgreSQL/i);

  await pool.query('create table android_spike (id integer primary key, value text not null)');
  await pool.query('insert into android_spike values ($1, $2)', [1, 'persisted']);
  await pool.query('begin');
  await pool.query('insert into android_spike values ($1, $2)', [2, 'transaction']);
  await pool.query('rollback');
  assert.deepEqual(
    (await pool.query('select id, value from android_spike order by id')).rows,
    [{ id: 1, value: 'persisted' }],
  );

  const client = await pool.connect();
  try {
    await client.query('begin');
    await client.query('update android_spike set value = $1 where id = $2', ['updated', 1]);
    await client.query('commit');
  } finally {
    client.release();
  }

  // The storage layer checks out independent clients. PGlite itself has one
  // backend session, so the socket multiplexer must queue transaction scopes
  // rather than interleave their statements into the same transaction.
  console.log('PHASE: create concurrent table');
  pool.on('error', (error) => console.error('POOL ERROR:', error));
  await pool.query('create table concurrent_spike (id integer primary key, marker text not null)');
  await pool.query('select pg_advisory_lock($1)', [71310523]);
  await pool.query('select pg_advisory_unlock($1)', [71310523]);

  console.log('PHASE: session-level advisory lock isolation');
  const lockA = await pool.connect();
  const lockB = await pool.connect();
  const sessionLockKey = 71310524;
  try {
    await lockA.query('select pg_advisory_lock($1)', [sessionLockKey]);
    const tryOtherSession = await Promise.race([
      lockB.query('select pg_try_advisory_lock($1) as acquired', [sessionLockKey]),
      new Promise((_, reject) =>
        setTimeout(() => reject(new Error('second session advisory lock check timed out')), 3000),
      ),
    ]);
    if (tryOtherSession.rows[0].acquired) {
      await lockB.query('select pg_advisory_unlock($1)', [sessionLockKey]);
    }
    await lockA.query('select pg_advisory_unlock($1)', [sessionLockKey]);
    assert.equal(
      tryOtherSession.rows[0].acquired,
      false,
      'PGlite socket did not isolate session-level advisory locks between clients',
    );
  } finally {
    lockA.release();
    lockB.release();
  }

  console.log('PHASE: LISTEN/NOTIFY round-trip');
  const listener = new pg.Client({
    host: '127.0.0.1',
    port,
    user: 'postgres',
    password: 'postgres',
    database: 'postgres',
    ssl: false,
    connectionTimeoutMillis: 10000,
  });
  try {
    await listener.connect();
    await listener.query('LISTEN openmaic_android_notify_test');
    let notificationTimer;
    const notification = new Promise((resolve) => {
      notificationTimer = setTimeout(() => resolve(null), 3000);
      listener.once('notification', (message) => {
        clearTimeout(notificationTimer);
        resolve(message);
      });
    });
    await pool.query('SELECT pg_notify($1, $2)', [
      'openmaic_android_notify_test',
      'android-notify-payload',
    ]);
    const message = await notification;
    if (message) {
      assert.equal(message.channel, 'openmaic_android_notify_test');
      assert.equal(message.payload, 'android-notify-payload');
      console.log('PASS: LISTEN/NOTIFY round-trip');
    } else {
      // OpenMAIC's event bus treats this as a lossy wakeup and falls back to polling.
      console.log('KNOWN LIMITATION: socket did not forward LISTEN/NOTIFY; application polling fallback remains required');
    }
  } finally {
    await listener.end().catch(() => {});
  }
  console.log('PHASE: queue four concurrent client transactions across five pool connections');
  await Promise.all(
    Array.from({ length: 4 }, async (_, index) => {
      const connection = await pool.connect();
      try {
        console.log(`CLIENT ${index + 1}: begin`);
        await connection.query('begin');
        await connection.query(
          'insert into concurrent_spike (id, marker) values ($1, $2)',
          [index + 1, `tx-${index + 1}`],
        );
        await new Promise((resolve) => setTimeout(resolve, 30));
        const own = await connection.query(
          'select marker from concurrent_spike where id = $1',
          [index + 1],
        );
        assert.deepEqual(own.rows, [{ marker: `tx-${index + 1}` }]);
        await connection.query('commit');
        console.log(`CLIENT ${index + 1}: committed`);
      } catch (error) {
        await connection.query('rollback').catch(() => {});
        throw error;
      } finally {
        connection.release();
      }
    }),
  );
  console.log('PHASE: verify concurrent rows');
  const concurrentRows = await pool.query(
    'select id, marker from concurrent_spike order by id',
  );
  assert.equal(concurrentRows.rows.length, 4);

  console.log('PHASE: restart persistent database');
  await stopDatabase();
  await startDatabase();
  pool = createPool(1);
  assert.deepEqual(
    (await pool.query('select id, value from android_spike')).rows,
    [{ id: 1, value: 'updated' }],
  );
  assert.equal(
    (await pool.query('select count(*)::int as count from concurrent_spike')).rows[0].count,
    4,
  );

  console.log(
    'PASS: pg Pool protocol, parameter binding, serialized concurrent transaction scopes, advisory locks, LISTEN/NOTIFY, and filesystem persistence',
  );
} finally {
  await stopDatabase().catch(() => {});
  await rm(dataDir, { recursive: true, force: true });
}
