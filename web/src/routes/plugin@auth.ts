import { DrizzleAdapter } from '@auth/drizzle-adapter';
import { QwikAuth$ } from '@auth/qwik';
import Google from '@auth/qwik/providers/google';
import type { RequestHandler } from '@qwik.dev/router';
import { catalogAuthAvailable, catalogReturnPath } from '~/util/catalogAuth';
import { accounts, getDB, sessions, users } from '~/util/db';

const {
  onRequest: handleAuth,
  useSignIn,
  useSignOut,
} = QwikAuth$(() => ({
  providers: [
    Google({
      checks: ['pkce', 'state'],
      // The catalog only needs an account link, never ongoing Google API access.
      account: () => ({}),
    }),
  ],
  adapter: DrizzleAdapter(getDB(), {
    usersTable: users,
    accountsTable: accounts,
    sessionsTable: sessions,
  }),
  trustHost: true,
  pages: { signIn: '/presets/mine/', error: '/presets/mine/' },
  callbacks: {
    signIn({ account, profile }) {
      return account?.provider === 'google' && profile?.email_verified === true;
    },
    session({ session, user }) {
      return {
        expires: session.expires,
        user: { id: user.id, name: user.name },
      };
    },
    redirect({ url, baseUrl }) {
      const target = new URL(url, baseUrl);
      if (target.origin !== baseUrl || target.pathname === '/presets/') {
        return baseUrl + '/presets/';
      }
      return baseUrl + catalogReturnPath(target.pathname);
    },
  },
}));

export { useSignIn, useSignOut };

export const onRequest: RequestHandler = async (event) => {
  const authRoute = event.url.pathname.startsWith('/auth/');
  if (!catalogAuthAvailable(event)) {
    if (authRoute) throw event.error(503, 'Google sign-in is not configured.');
    return;
  }
  if (
    authRoute &&
    event.request.method === 'POST' &&
    event.request.headers.get('origin') !== event.url.origin
  ) {
    throw event.error(403, 'Invalid request origin');
  }
  if (
    authRoute ||
    event.url.pathname === '/presets' ||
    event.url.pathname.startsWith('/presets/')
  ) {
    event.cacheControl({ noStore: true });
    await handleAuth(event);
  }
};
