import type { RequestHandler } from '@qwik.dev/router';
import {
  consumeOAuthFlow,
  githubCallbackPath,
  githubOAuthConfig,
  startCatalogSession,
} from '~/util/catalogAuth';

export const onGet: RequestHandler = async (event) => {
  event.cacheControl({ noStore: true });
  const flow = consumeOAuthFlow(event);
  const config = githubOAuthConfig(event);
  const code = event.query.get('code');
  const failure = (flow?.returnTo ?? '/presets/mine/') + '?login=failed';
  if (!config || !flow || !code || event.query.get('state') !== flow.state) {
    throw event.redirect(303, failure);
  }

  try {
    const tokenResponse = await fetch(
      'https://github.com/login/oauth/access_token',
      {
        method: 'POST',
        headers: { Accept: 'application/json' },
        body: new URLSearchParams({
          client_id: config.clientId,
          client_secret: config.clientSecret,
          code,
          code_verifier: flow.verifier,
          redirect_uri: new URL(githubCallbackPath, event.url).href,
        }),
        signal: AbortSignal.timeout(10_000),
      }
    );
    const { access_token: accessToken } = await tokenResponse.json<{
      access_token?: unknown;
    }>();
    if (!tokenResponse.ok || typeof accessToken !== 'string' || !accessToken) {
      throw new Error('GitHub exchange failed');
    }

    const userResponse = await fetch('https://api.github.com/user', {
      headers: {
        Accept: 'application/vnd.github+json',
        Authorization: 'Bearer ' + accessToken,
        'User-Agent': 'LarpDot-Catalog',
      },
      signal: AbortSignal.timeout(10_000),
    });
    const user = await userResponse.json<{
      id?: unknown;
      login?: unknown;
    }>();
    if (
      !userResponse.ok ||
      typeof user.id !== 'number' ||
      !Number.isSafeInteger(user.id) ||
      user.id <= 0 ||
      typeof user.login !== 'string' ||
      !/^[A-Za-z0-9-]{1,39}$/.test(user.login)
    ) {
      throw new Error('Invalid GitHub account');
    }
    await startCatalogSession(event, {
      githubId: String(user.id),
      login: user.login,
    });
  } catch {
    throw event.redirect(303, failure);
  }

  throw event.redirect(303, flow.returnTo);
};
