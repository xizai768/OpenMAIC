import { randomUUID } from 'node:crypto';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { PGlite } from '@electric-sql/pglite';
import type { ConnectableQueryable } from '@openmaic/storage/server/reference';
import {
  applySchemaMigrations,
  verifySchemaMigrations,
} from '@openmaic/storage/pg-migrations';

import { withSchemaBootstrapLock } from '@/lib/persistence/schema-bootstrap-lock';
import { APP_SCHEMA_STORES } from '@/lib/persistence/schema-stores';
import { PGlitePool } from './_pglite-pool';

describe('Android PGlite application schema compatibility', () => {
  let db: PGlite;
  let pool: PGlitePool;

  beforeAll(async () => {
    db = await PGlite.create();
    pool = new PGlitePool(db);
  });

  afterAll(async () => {
    await db.close();
  });

  it('boots every real application schema store and verifies a second boot is idempotent', async () => {
    const bootstrap = () =>
      withSchemaBootstrapLock(
        pool as unknown as ConnectableQueryable,
        async (locked) => {
          await verifySchemaMigrations(locked, APP_SCHEMA_STORES);
          const applied: number[][] = [];
          for (const set of APP_SCHEMA_STORES) {
            applied.push(await applySchemaMigrations(locked, set));
          }
          await verifySchemaMigrations(locked, APP_SCHEMA_STORES);
          return applied;
        },
      );

    const first = await bootstrap();
    expect(first).toEqual(
      APP_SCHEMA_STORES.map(({ migrations }) => migrations.map(({ version }) => version)),
    );

    const second = await bootstrap();
    expect(second).toEqual(APP_SCHEMA_STORES.map(() => []));

    const ledger = await db.query(
      'SELECT store, version FROM openmaic_schema_migrations ORDER BY store, version',
    );
    expect(ledger.rows.length).toBe(
      APP_SCHEMA_STORES.reduce((sum, set) => sum + set.migrations.length, 0),
    );
  }, 120_000);
});
