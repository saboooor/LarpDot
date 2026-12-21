import { component$ } from '@qwik.dev/core';
import { useSignOut } from '~/routes/plugin@auth';
import { Form, Link, routeLoader$, type DocumentHead } from '@qwik.dev/router';
import Pencil from 'lucide-icons-qwik/icons/Pencil';
import { CatalogSignIn } from '~/components/CatalogSignIn';
import { BackToCatalogLink } from '~/components/PresetShared';
import {
  catalogReturnPath,
  getCatalogUser,
  catalogAuthAvailable,
} from '~/util/catalogAuth';
import {
  parseCatalogQueryParams,
  queryCatalogPresets,
} from '~/util/presetQueries';

export const useMyPresets = routeLoader$(async (event) => {
  event.cacheControl({ noStore: true });
  const user = getCatalogUser(event);
  if (!user) {
    return {
      signedIn: false as const,
      returnTo: catalogReturnPath('/presets/mine/'),
      authAvailable: catalogAuthAvailable(event),
      authFailed: event.query.has('error'),
    };
  }

  const params = parseCatalogQueryParams(
    new URLSearchParams({
      page: event.query.get('page') ?? '1',
    }),
    { defaultPerPage: 20, minPerPage: 20, maxPerPage: 20 }
  );
  const { items, total } = await queryCatalogPresets(params, user.id);
  return {
    signedIn: true as const,
    login: user.login,
    items: items.map(({ slug, name, description }) => ({
      slug,
      name,
      description,
    })),
    page: params.page,
    hasMore: params.page * params.perPage < total,
  };
});

export default component$(() => {
  const data = useMyPresets().value;
  const signOut = useSignOut();
  if (!data.signedIn) {
    return (
      <CatalogSignIn
        returnTo={data.returnTo}
        available={data.authAvailable}
        error={data.authFailed}
      />
    );
  }

  return (
    <section class="mx-auto max-w-3xl px-4 pt-10 pb-16 sm:px-6">
      <BackToCatalogLink class="mb-4" />
      <div class="mb-6 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 class="text-2xl font-bold">My Presets</h1>
          <p class="text-lum-text-secondary text-sm">{data.login}</p>
        </div>
        <Form action={signOut}>
          <input type="hidden" name="redirectTo" value="/presets/" />
          <button class="lum-btn text-sm" type="submit">
            Sign out
          </button>
        </Form>
      </div>
      {data.items.length ? (
        <ul class="lum-card divide-lum-border divide-y p-4">
          {data.items.map((preset) => (
            <li
              key={preset.slug}
              class="flex items-center justify-between gap-3 p-3"
            >
              <div class="min-w-0">
                <Link
                  href={'/presets/' + preset.slug + '/'}
                  class="font-semibold break-words hover:underline"
                >
                  {preset.name}
                </Link>
                {preset.description && (
                  <p class="text-lum-text-secondary mt-1 text-sm">
                    {preset.description}
                  </p>
                )}
              </div>
              <Link
                href={'/presets/' + preset.slug + '/edit/'}
                class="lum-btn shrink-0 text-sm"
              >
                <Pencil size={16} /> Edit
              </Link>
            </li>
          ))}
        </ul>
      ) : (
        <p class="text-lum-text-secondary text-sm">
          No published presets on this page.
        </p>
      )}
      <div class="mt-5 flex flex-wrap items-center gap-2">
        {data.page > 1 && (
          <Link
            class="lum-btn text-sm"
            href={'/presets/mine/?page=' + (data.page - 1)}
          >
            Previous
          </Link>
        )}
        {data.hasMore && (
          <Link
            class="lum-btn text-sm"
            href={'/presets/mine/?page=' + (data.page + 1)}
          >
            Next
          </Link>
        )}
        <Link class="lum-btn lum-bg-lum-accent text-sm" href="/presets/submit/">
          Submit Preset
        </Link>
      </div>
    </section>
  );
});

export const head: DocumentHead = { title: 'My Presets — LarpDot' };
