import type { CatalogQueryParams } from './presetQueries';

export type CatalogChanges = Partial<CatalogQueryParams>;

/** Apply an in-progress search and the clicked filter in a single navigation. */
export function catalogPath(
  current: URL,
  changes: CatalogChanges,
  draft?: string
): string {
  const url = new URL(current);
  const updates = { ...changes };
  const search = (changes.search ?? draft)?.trim();
  if (
    search !== undefined &&
    search !== (url.searchParams.get('search') ?? '').trim()
  ) {
    updates.search = search;
    updates.page = 1;
  }

  for (const [key, value] of Object.entries(updates)) {
    if (
      value === undefined ||
      value === '' ||
      (key === 'kind' && value === 'all') ||
      (key === 'page' && Number(value) <= 1)
    ) {
      url.searchParams.delete(key);
    } else {
      url.searchParams.set(key, String(value));
    }
  }
  return url.pathname + url.search;
}
