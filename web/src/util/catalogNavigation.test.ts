import { describe, expect, it } from 'vite-plus/test';
import { catalogPath } from './catalogNavigation';

const catalog = (query: string) =>
  new URL('/presets/' + query, 'https://example.org');

describe('catalog navigation', () => {
  it('combines a queued search with a category change and resets the page', () => {
    const current = catalog('?page=4&app=old&sortBy=copies');
    expect(
      catalogPath(current, { app: 'new', page: 1 }, '  C++ & maps  ')
    ).toBe('/presets/?app=new&sortBy=copies&search=C%2B%2B+%26+maps');
    expect(current.search).toBe('?page=4&app=old&sortBy=copies');
  });

  it('lets clear filters discard pending input and keep the selected ordering', () => {
    const current = catalog(
      '?search=old&app=maps&kind=bundle&page=2&sortOrder=asc'
    );
    expect(
      catalogPath(current, { search: '', app: '', kind: 'all', page: 1 }, 'new')
    ).toBe('/presets/?sortOrder=asc');
  });

  it('only resets pagination when the trimmed search changes', () => {
    const current = catalog('?search=maps&page=2');
    expect(catalogPath(current, { page: 3 }, ' maps ')).toBe(
      '/presets/?search=maps&page=3'
    );
    expect(catalogPath(current, { page: 3 }, 'music')).toBe(
      '/presets/?search=music'
    );
    expect(catalogPath(current, {}, '   ')).toBe('/presets/');
    expect(catalogPath(current, {}, 'maps')).toBe(
      '/presets/?search=maps&page=2'
    );
  });

  it('keeps unrelated parameters and removes defaults without a trailing question mark', () => {
    expect(
      catalogPath(catalog('?kind=single&page=2'), { kind: 'all', page: 1 })
    ).toBe('/presets/');
    expect(
      catalogPath(catalog('?perPage=24&lang=fr'), { kind: 'bundle' })
    ).toBe('/presets/?perPage=24&lang=fr&kind=bundle');
  });
});
