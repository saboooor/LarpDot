import { component$ } from '@qwik.dev/core';
import {
  routeAction$,
  routeLoader$,
  type DocumentHead,
} from '@qwik.dev/router';
import { CatalogSignIn } from '~/components/CatalogSignIn';
import { PresetEditorForm } from '~/components/PresetEditorForm';
import {
  catalogLoginUrl,
  getCatalogUser,
  githubOAuthConfig,
} from '~/util/catalogAuth';
import { ownedPreset, saveCatalogPreset } from '~/util/catalogPresetWriter';
import { getDB, presets } from '~/util/db';
import { decodeShareInput } from '~/util/presets';

export const useEditPreset = routeAction$(async (form, event) => {
  const result = await saveCatalogPreset(form, event, event.params.slug ?? '');
  if ('slug' in result)
    throw event.redirect(303, '/presets/' + result.slug + '/');
  return result;
});

export const useEditablePreset = routeLoader$(async (event) => {
  event.cacheControl({ noStore: true });
  const slug = event.params.slug ?? '';
  const user = await getCatalogUser(event);
  if (!user) {
    return {
      draft: null,
      loginUrl: catalogLoginUrl('/presets/' + slug + '/edit/'),
      authAvailable: Boolean(githubOAuthConfig(event)),
      authFailed: event.query.get('login') === 'failed',
    };
  }

  const found = await getDB()
    .select({
      name: presets.name,
      description: presets.description,
      appName: presets.appName,
      shareCode: presets.shareCode,
    })
    .from(presets)
    .where(ownedPreset(slug, user.githubId))
    .get();
  if (!found) throw event.error(404, 'Preset not found in your account.');
  const { shareCode: rawCode, name, description, appName } = found;
  return {
    slug,
    login: user.login,
    draft: {
      rawCode,
      name,
      description,
      appName,
      decoded: await decodeShareInput(rawCode),
    },
  };
});

export default component$(() => {
  const action = useEditPreset();
  const data = useEditablePreset().value;
  return data.draft ? (
    <PresetEditorForm
      key={data.slug}
      action={action}
      draft={data.draft}
      login={data.login}
      editingSlug={data.slug}
    />
  ) : (
    <CatalogSignIn
      loginUrl={data.loginUrl}
      available={data.authAvailable}
      error={data.authFailed}
    />
  );
});

export const head: DocumentHead = { title: 'Edit Preset — LarpDot' };
