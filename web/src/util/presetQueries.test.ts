import { readdirSync, readFileSync } from 'node:fs';
import { DatabaseSync, type SQLInputValue } from 'node:sqlite';
import { drizzle } from 'drizzle-orm/sqlite-proxy';
import { afterAll, beforeAll, describe, expect, it, vi } from 'vite-plus/test';
import { onGet } from '../routes/api/presets';
import * as database from './db';
import {
  parseCatalogQueryParams,
  queryCatalogPresets,
  queryCompactCatalogPresets,
  queryOwnedPresetSummaries,
} from './presetQueries';

const db = new DatabaseSync(':memory:');
const sql: string[] = [];
const params = parseCatalogQueryParams(new URLSearchParams('sortBy=copies'), {
  defaultPerPage: 20,
  minPerPage: 1,
  maxPerPage: 50,
});

beforeAll(() => {
  const migrations = new URL('../../drizzle/migrations/', import.meta.url);
  for (const file of readdirSync(migrations)
    .filter((name) => name.endsWith('.sql'))
    .sort()) {
    db.exec(readFileSync(new URL(file, migrations), 'utf8'));
  }
  db.exec(`
    INSERT INTO user (id) VALUES ('owner'), ('other');
    INSERT INTO presets (slug, name, author, owner_id, payload, share_code, copies, created_at)
    VALUES ('maps', 'Maps', 'Community', 'owner', '{"name":"Maps"}', 'LARPDOT1:maps', 2, 100),
           ('music', 'Music', 'Community', 'other', '{"name":"Music"}', 'LARPDOT1:music', 5, 200);
    UPDATE presets SET app_package = 'org.city_train', app_name = '80% charged!' WHERE slug = 'maps';
    UPDATE presets SET app_package = 'org.cityxtrain', app_name = '80 minutes' WHERE slug = 'music';
  `);
  const proxy = drizzle((query, values: SQLInputValue[], method) => {
    sql.push(query);
    const rows = db
      .prepare(query)
      .all(...values)
      .map((row) => Object.values(row));
    return Promise.resolve({ rows: method === 'get' ? rows[0] : rows });
  });
  vi.spyOn(database, 'getDB').mockReturnValue(
    proxy as unknown as database.AppDatabase
  );
});

afterAll(() => {
  vi.restoreAllMocks();
  db.close();
});

describe('catalog pagination', () => {
  it.each([
    ['2', '1', 2],
    ['9999999999999999999999', '20', 1],
    ['9'.repeat(400), '20', 1],
    [String(Number.MAX_SAFE_INTEGER), '50', 1],
  ] as const)(
    'uses a safe offset for page %s',
    async (page, perPage, expected) => {
      const query = new URLSearchParams({ page, perPage });
      const json = vi.fn();
      await onGet({ query, json } as unknown as Parameters<typeof onGet>[0]);
      expect(json).toHaveBeenCalledWith(
        200,
        expect.objectContaining({
          page: expected,
          perPage: Number(perPage),
          total: 2,
        })
      );
    }
  );
});

describe('catalog projections', () => {
  it('only omits the layout on an explicit compact API request', async () => {
    for (const option of ['', '&compact=0', '&compact=1']) {
      const query = new URLSearchParams('search=maps' + option);
      const json = vi.fn();
      await onGet({ query, json } as unknown as Parameters<typeof onGet>[0]);
      const entry =
        option === '&compact=1'
          ? await queryCompactCatalogPresets({ ...params, search: 'maps' })
          : await queryCatalogPresets({ ...params, search: 'maps' });
      expect(json).toHaveBeenCalledWith(200, {
        page: 1,
        perPage: 20,
        total: 1,
        items: entry.items,
      });
    }
  });

  it('keeps the default layout, share code and sort order without exposing owners', async () => {
    const { items, total } = await queryCatalogPresets(params);
    expect(total).toBe(2);
    expect(items.map((row) => row.slug)).toEqual(['music', 'maps']);
    expect(items[0].payload).toEqual({ name: 'Music' });
    expect(items[0].shareCode).toBe('LARPDOT1:music');
    expect(items[0]).not.toHaveProperty('ownerId');
  });

  it('skips reading layout JSON while keeping the Android fields and pagination', async () => {
    const page = { ...params, perPage: 1, page: 2 };
    const full = await queryCatalogPresets(page);
    sql.length = 0;
    const compact = await queryCompactCatalogPresets(page);
    expect(compact.total).toBe(2);
    expect(compact.items).toEqual(
      full.items.map(({ payload: _payload, ...entry }) => entry)
    );
    expect(compact.items[0].shareCode).toBe('LARPDOT1:maps');
    expect(sql.join(' ')).not.toContain('payload');
  });

  it('filters personal listings by account and reads only the visible summary', async () => {
    sql.length = 0;
    const page = await queryOwnedPresetSummaries(params, 'owner');
    expect(page).toEqual({
      items: [{ slug: 'maps', name: 'Maps', description: '' }],
      total: 1,
    });
    expect(sql.join(' ')).not.toMatch(/payload|share_code/);
  });
});

describe('catalog text search', () => {
  it.each(['%', '_', 'CITY_TRAIN', '80%', '!', '80% charged!'])(
    'finds the literal substring %s in app names or packages',
    async (search) => {
      const page = await queryCompactCatalogPresets({ ...params, search });
      expect(page.items.map((row) => row.slug)).toEqual(['maps']);
      expect(page.total).toBe(1);
    }
  );
});
