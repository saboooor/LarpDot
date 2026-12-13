import type { RequestEventCommon } from '@qwik.dev/router';
import { and, eq, gt, lte, or } from 'drizzle-orm';
import { catalogSessions, getDB } from './db';

const sessionLifetime = 60 * 60 * 24 * 30;
export const githubCallbackPath = '/auth/github/callback/';
const tokenPattern = /^[A-Za-z0-9_-]{43}$/;

export interface CatalogUser {
  githubId: string;
  login: string;
}

export function githubOAuthConfig(event: RequestEventCommon) {
  const clientId = event.env.get('GITHUB_OAUTH_CLIENT_ID');
  const clientSecret = event.env.get('GITHUB_OAUTH_CLIENT_SECRET');
  return clientId && clientSecret ? { clientId, clientSecret } : null;
}

export function catalogReturnPath(path: string | null): string {
  const target = path?.replace(/\/$/, '');
  if (target && /^\/presets\/(?:submit|mine|[a-z0-9-]+\/edit)$/.test(target)) {
    return target + '/';
  }
  return '/presets/mine/';
}

export function catalogLoginUrl(path: string): string {
  return (
    '/auth/github/?returnTo=' + encodeURIComponent(catalogReturnPath(path))
  );
}

function base64Url(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes))
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/, '');
}

export function randomOAuthToken(): string {
  return base64Url(crypto.getRandomValues(new Uint8Array(32)));
}

export async function hashToken(token: string): Promise<string> {
  const hash = await crypto.subtle.digest(
    'SHA-256',
    new TextEncoder().encode(token)
  );
  return base64Url(new Uint8Array(hash));
}

function cookieName(event: RequestEventCommon, name: string): string {
  return event.url.protocol === 'https:' ? '__Host-' + name : name;
}

function setCookie(
  event: RequestEventCommon,
  name: string,
  value: string,
  maxAge: number
) {
  event.cookie.set(cookieName(event, name), value, {
    path: '/',
    httpOnly: true,
    secure: event.url.protocol === 'https:',
    sameSite: 'lax',
    maxAge,
  });
}

export function setOAuthFlow(
  event: RequestEventCommon,
  flow: { state: string; verifier: string; returnTo: string }
) {
  setCookie(event, 'larpdot_oauth_flow', JSON.stringify(flow), 600);
}

export function consumeOAuthFlow(event: RequestEventCommon) {
  const flowCookie = event.cookie.get(cookieName(event, 'larpdot_oauth_flow'));
  if (!flowCookie) return null;
  setCookie(event, 'larpdot_oauth_flow', '', 0);
  try {
    const flow = flowCookie.json<Record<string, unknown> | null>();
    if (
      typeof flow?.state !== 'string' ||
      !tokenPattern.test(flow.state) ||
      typeof flow.verifier !== 'string' ||
      !tokenPattern.test(flow.verifier)
    )
      return null;
    return {
      state: flow.state,
      verifier: flow.verifier,
      returnTo: catalogReturnPath(
        typeof flow.returnTo === 'string' ? flow.returnTo : null
      ),
    };
  } catch {
    return null;
  }
}

function sessionToken(event: RequestEventCommon): string | null {
  const token = event.cookie.get(cookieName(event, 'larpdot_session'))?.value;
  return token && tokenPattern.test(token) ? token : null;
}

export async function getCatalogUser(
  event: RequestEventCommon
): Promise<CatalogUser | null> {
  const token = sessionToken(event);
  if (!token) return null;
  const tokenHash = await hashToken(token);
  return (
    (await getDB()
      .select({
        githubId: catalogSessions.githubId,
        login: catalogSessions.login,
      })
      .from(catalogSessions)
      .where(
        and(
          eq(catalogSessions.tokenHash, tokenHash),
          gt(catalogSessions.expiresAt, new Date())
        )
      )
      .get()) ?? null
  );
}

export async function startCatalogSession(
  event: RequestEventCommon,
  user: CatalogUser
) {
  const db = getDB();
  const token = randomOAuthToken();
  const currentToken = sessionToken(event);
  const now = new Date();
  const expired = lte(catalogSessions.expiresAt, now);
  const replaced = currentToken
    ? eq(catalogSessions.tokenHash, await hashToken(currentToken))
    : undefined;
  await db.batch([
    db.delete(catalogSessions).where(or(expired, replaced)),
    db.insert(catalogSessions).values({
      ...user,
      tokenHash: await hashToken(token),
      expiresAt: new Date(+now + sessionLifetime * 1000),
    }),
  ]);
  setCookie(event, 'larpdot_session', token, sessionLifetime);
}

export async function endCatalogSession(event: RequestEventCommon) {
  const token = sessionToken(event);
  if (token) {
    await getDB()
      .delete(catalogSessions)
      .where(eq(catalogSessions.tokenHash, await hashToken(token)));
  }
  setCookie(event, 'larpdot_session', '', 0);
}
