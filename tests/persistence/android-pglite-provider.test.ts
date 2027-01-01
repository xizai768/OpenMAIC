import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest';
import { PGlite } from '@electric-sql/pglite';
import type { Pool } from 'pg';

import { getServerPersistenceProvider } from '@/lib/persistence/server-provider';
import { PGlitePool } from './_pglite-pool';

describe('Android PGlite full persistence-provider bootstrap', () => {
  let db: PGlite;
  let pool: PGlitePool;

  beforeAll(async () => {
    db = await PGlite.create();
    pool = new PGlitePool(db);
  });

  afterAll(async () => {
    await db.close();
  });

  it('initializes the same server persistence provider used by application routes', async () => {
    vi.stubEnv('ASSET_S3_BUCKET', '');
    try {
      const provider = await getServerPersistenceProvider(
        'postgres://android-pglite/openmaic-provider-bootstrap',
        () => pool as unknown as Pool,
      );

      expect(provider.runtimeStore).toBeDefined();
      expect(provider.assetStore).toBeDefined();
      expect(provider.withTransaction).toBeTypeOf('function');

      const ledger = await db.query(
        'SELECT store, version FROM openmaic_schema_migrations ORDER BY store, version',
      );
      expect(ledger.rows.length).toBeGreaterThan(0);

      const referenceTracking = await db.query(
        "SELECT to_regclass('public.openmaic_asset_reference_tracking') AS relation",
      );
      expect(referenceTracking.rows[0]).toBeDefined();
    } finally {
      vi.unstubAllEnvs();
    }
  }, 120_000);
});
