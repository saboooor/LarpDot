import type { RequestHandler } from '@qwik.dev/router';
import {
  catalogReturnPath,
  githubCallbackPath,
  githubOAuthConfig,
  hashToken,
  randomOAuthToken,
  setOAuthFlow,
} from '~/util/catalogAuth';

export const onGet: RequestHandler = async (event) => {
  event.cacheControl({ noStore: true });
  const config = githubOAuthConfig(event);
  const returnTo = catalogReturnPath(event.query.get('returnTo'));
  if (!config) throw event.redirect(303, returnTo + '?login=unavailable');

  const state = randomOAuthToken();
  const verifier = randomOAuthToken();
  const github = new URL('https://github.com/login/oauth/authorize');
  github.search = new URLSearchParams({
    client_id: config.clientId,
    redirect_uri: new URL(githubCallbackPath, event.url).href,
    state,
    code_challenge: await hashToken(verifier),
    code_challenge_method: 'S256',
  }).toString();
  setOAuthFlow(event, { state, verifier, returnTo });
  throw event.redirect(303, github.href);
};
