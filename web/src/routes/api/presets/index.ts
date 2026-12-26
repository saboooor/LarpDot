import type { RequestHandler } from '@qwik.dev/router';
import {
  parseCatalogQueryParams,
  queryCatalogPresets,
  queryCompactCatalogPresets,
} from '~/util/presetQueries';

export const onGet: RequestHandler = async ({ query, json }) => {
  const params = parseCatalogQueryParams(query, {
    defaultPerPage: 20,
    minPerPage: 1,
    maxPerPage: 50,
  });

  try {
    const { items, total } = await (query.get('compact') === '1'
      ? queryCompactCatalogPresets(params)
      : queryCatalogPresets(params));

    json(200, {
      page: params.page,
      perPage: params.perPage,
      total,
      items,
    });
  } catch (err) {
    json(503, {
      error: err instanceof Error ? err.message : 'Database unavailable',
    });
  }
};
