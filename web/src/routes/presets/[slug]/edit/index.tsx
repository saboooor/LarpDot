import { component$ } from '@qwik.dev/core';
import {
  routeAction$,
  routeLoader$,
  type DocumentHead,
} from '@qwik.dev/router';
import { CatalogSignIn } from '~/components/CatalogSignIn';
import { PresetEditorForm } from '~/components/PresetEditorForm';
import {
  catalogReturnPath,
  getCatalogUser,
  catalogAuthAvailable,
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
  const user = getCatalogUser(event);
  if (!user) {
    return {
      draft: null,
      returnTo: catalogReturnPath('/presets/' + slug + '/edit/'),
      authAvailable: catalogAuthAvailable(event),
      authFailed: event.query.has('error'),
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
    .where(ownedPreset(slug, user.id))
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
      returnTo={data.returnTo}
      available={data.authAvailable}
      error={data.authFailed}
    />
  );
});

export const head: DocumentHead = { title: 'Edit Preset — LarpDot' };
