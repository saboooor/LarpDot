import type { RequestHandler } from '@qwik.dev/router';
import { endCatalogSession } from '~/util/catalogAuth';

export const onPost: RequestHandler = async (event) => {
  event.cacheControl({ noStore: true });
  if (event.request.headers.get('origin') !== event.url.origin) {
    throw event.error(403, 'Invalid request origin');
  }
  await endCatalogSession(event);
  throw event.redirect(303, '/presets/');
};
