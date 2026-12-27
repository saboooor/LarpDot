import {
  and,
  asc,
  count,
  desc,
  eq,
  getTableColumns,
  isNull,
  or,
  sql,
  type SQL,
} from 'drizzle-orm';
import { getDB, presets, type CatalogPreset } from './db';

export type PublicCatalogPreset = Omit<CatalogPreset, 'ownerId'>;
const { ownerId, ...publicPresetColumns } = getTableColumns(presets);
// The Android importer reads the share code and never uses the decoded layout.
const { payload: _payload, ...compactPresetColumns } = publicPresetColumns;
export { publicPresetColumns };

export interface CatalogQueryParams {
  search: string;
  app: string;
  kind: string;
  sortBy: string;
  sortOrder: string;
  page: number;
  perPage: number;
}

export function parseCatalogQueryParams(
  query: URLSearchParams,
  options: { defaultPerPage: number; minPerPage: number; maxPerPage: number }
): CatalogQueryParams {
  const search = (query.get('search') ?? '').trim();
  const app = (query.get('app') ?? '').trim();
  const kind = (query.get('kind') ?? 'all').trim();
  const sortBy = (query.get('sortBy') ?? 'createdAt').trim();
  const sortOrder = (query.get('sortOrder') ?? 'desc').trim();
  const parsedPerPage =
    Number.parseInt(
      query.get('perPage') ?? String(options.defaultPerPage),
      10
    ) || options.defaultPerPage;
  const perPage = Math.min(
    options.maxPerPage,
    Math.max(options.minPerPage, parsedPerPage)
  );
  const requestedPage = Number.parseInt(query.get('page') ?? '1', 10);
  // Both the SQL offset and the end of the page must be exact integers.
  const page =
    requestedPage > 0 && Number.isSafeInteger(requestedPage * perPage)
      ? requestedPage
      : 1;
  return { search, app, kind, sortBy, sortOrder, page, perPage };
}

export function queryCatalogPresets(
  params: CatalogQueryParams,
  owner?: string
): Promise<{ items: PublicCatalogPreset[]; total: number }> {
  return queryPresetPage(params, publicPresetColumns, owner);
}

export function queryCompactCatalogPresets(params: CatalogQueryParams) {
  return queryPresetPage(params, compactPresetColumns);
}

export function queryOwnedPresetSummaries(
  params: CatalogQueryParams,
  owner: string
) {
  const { slug, name, description } = publicPresetColumns;
  return queryPresetPage(params, { slug, name, description }, owner);
}

async function queryPresetPage<T extends keyof typeof publicPresetColumns>(
  params: CatalogQueryParams,
  columns: Pick<typeof publicPresetColumns, T>,
  owner?: string
) {
  const db = getDB();
  const conditions: SQL[] = [];
  if (owner !== undefined) conditions.push(eq(ownerId, owner));

  if (params.search) {
    // Only the surrounding wildcards are intentional. Escape the escape character too.
    const pattern = `%${params.search.replace(/[!%_]/g, '!$&')}%`;
    const fields = [
      presets.name,
      presets.description,
      presets.author,
      presets.appName,
      presets.appPackage,
    ];
    const cond = or(
      ...fields.map((field) => sql`${field} like ${pattern} escape '!'`)
    );
    if (cond) conditions.push(cond);
  }

  if (params.app === '__general__') {
    conditions.push(isNull(presets.appPackage));
  } else if (params.app) {
    conditions.push(eq(presets.appPackage, params.app));
  }

  if (params.kind === 'single') {
    conditions.push(eq(presets.isBundle, false));
  } else if (params.kind === 'bundle') {
    conditions.push(eq(presets.isBundle, true));
  }

  const whereClause = conditions.length > 0 ? and(...conditions) : undefined;
  const orderCol =
    params.sortBy === 'copies'
      ? presets.copies
      : params.sortBy === 'name'
        ? presets.name
        : presets.createdAt;
  const orderExpr = params.sortOrder === 'asc' ? asc(orderCol) : desc(orderCol);

  const [items, totalRow] = await Promise.all([
    db
      .select(columns)
      .from(presets)
      .where(whereClause)
      .orderBy(orderExpr, desc(presets.id))
      .limit(params.perPage)
      .offset((params.page - 1) * params.perPage)
      .all(),
    db.select({ total: count() }).from(presets).where(whereClause).get(),
  ]);

  return {
    items,
    total: Number(totalRow?.total ?? 0),
  };
}
