import type { RequestEventCommon } from '@qwik.dev/router';
import type { Session } from '@auth/qwik';

export function catalogAuthAvailable(event: RequestEventCommon) {
  return Boolean(
    event.env.get('AUTH_SECRET') &&
    event.env.get('AUTH_GOOGLE_ID') &&
    event.env.get('AUTH_GOOGLE_SECRET')
  );
}

export function catalogReturnPath(path: string | null): string {
  const target = path?.replace(/\/$/, '');
  if (target && /^\/presets\/(?:submit|mine|[a-z0-9-]+\/edit)$/.test(target)) {
    return target + '/';
  }
  return '/presets/mine/';
}

export function getCatalogUser(event: Pick<RequestEventCommon, 'sharedMap'>) {
  const session = event.sharedMap.get('session') as Session | null;
  if (!session?.user?.id || !(Date.parse(session.expires) > Date.now()))
    return null;
  return {
    id: session.user.id,
    login: session.user.name?.trim() || 'LarpDot user',
  };
}
