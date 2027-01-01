import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest';
import { PGlite } from '@electric-sql/pglite';
import { PGLiteSocketServer } from '@electric-sql/pglite-socket';
import { Pool } from 'pg';

import { getServerPersistenceProvider } from '@/lib/persistence/server-provider';

describe('Android PGlite Socket persistence-provider bootstrap', () => {
  const port = 55440;
  const connectionString =
    `postgres://postgres:postgres@127.0.0.1:${port}/postgres?sslmode=disable`;
  let db: PGlite;
  let server: PGLiteSocketServer;
  let pool: Pool;

  beforeAll(async () => {
    db = await PGlite.create();
    server = new PGLiteSocketServer({
      db,
      host: '127.0.0.1',
      port,
      maxConnections: 10,
    });
    await server.start();
    pool = new Pool({ connectionString, max: 5, ssl: false });
  });

  afterAll(async () => {
    await pool?.end();
    await server?.stop();
    await db?.close();
  });

  it('initializes all server persistence stores through the real pg.Pool socket adapter', async () => {
    vi.stubEnv('ASSET_S3_BUCKET', '');
    try {
      const provider = await getServerPersistenceProvider(
        connectionString,
        () => pool,
      );

      expect(provider.runtimeStore).toBeDefined();
      expect(provider.assetStore).toBeDefined();
      expect(provider.withTransaction).toBeTypeOf('function');

      const ledger = await pool.query(
        'SELECT store, version FROM openmaic_schema_migrations ORDER BY store, version',
      );
      expect(ledger.rows.length).toBeGreaterThan(0);
    } finally {
      vi.unstubAllEnvs();
    }
  }, 120_000);
});
