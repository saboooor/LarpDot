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
import { saveCatalogPreset } from '~/util/catalogPresetWriter';
import { decodeShareInput } from '~/util/presets';

export const useSubmitPreset = routeAction$(async (form, event) => {
  const result = await saveCatalogPreset(form, event);
  if ('slug' in result)
    throw event.redirect(303, '/presets/' + result.slug + '/');
  return result;
});

export const usePresetSubmission = routeLoader$(async (event) => {
  event.cacheControl({ noStore: true });
  const user = await getCatalogUser(event);
  const rawCode = (event.query.get('code') ?? '').trim();
  const decoded = user && rawCode ? await decodeShareInput(rawCode) : null;
  return {
    login: user?.login ?? null,
    loginUrl: catalogLoginUrl('/presets/submit/'),
    authAvailable: Boolean(githubOAuthConfig(event)),
    authFailed: event.query.get('login') === 'failed',
    draft: {
      rawCode,
      decoded,
      error:
        user && rawCode && !decoded
          ? 'Invalid LarpDot share code or JSON.'
          : null,
    },
  };
});

export default component$(() => {
  const action = useSubmitPreset();
  const data = usePresetSubmission().value;
  return data.login ? (
    <PresetEditorForm action={action} draft={data.draft} login={data.login} />
  ) : (
    <CatalogSignIn
      loginUrl={data.loginUrl}
      available={data.authAvailable}
      error={data.authFailed}
      rawCode={data.draft.rawCode}
    />
  );
});

export const head: DocumentHead = { title: 'Submit Preset — LarpDot' };
