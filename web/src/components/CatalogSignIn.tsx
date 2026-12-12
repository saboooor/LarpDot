import { component$ } from '@qwik.dev/core';
import LogIn from 'lucide-icons-qwik/icons/LogIn';
import { BackToCatalogLink } from './PresetShared';
import { submitDraftKey } from './PresetEditorForm';

export const CatalogSignIn = component$<{
  loginUrl: string;
  available: boolean;
  error?: boolean;
  rawCode?: string;
}>(({ loginUrl, available, error, rawCode }) => (
  <section class="mx-auto max-w-xl px-4 pt-10 pb-16 sm:px-6">
    <BackToCatalogLink class="mb-4" />
    <div class="lum-card items-start gap-4 p-6">
      <h1 class="text-2xl font-bold">Sign in to LarpDot</h1>
      <p class="text-lum-text-secondary text-sm">
        Use your GitHub account to publish and edit your presets.
      </p>
      {error && available && (
        <p role="alert" class="text-sm text-rose-300">
          GitHub sign-in could not be completed. Try again.
        </p>
      )}
      {available ? (
        <a
          class="lum-btn lum-bg-lum-accent w-fit text-sm"
          href={loginUrl}
          preventdefault:click={Boolean(rawCode)}
          onClick$={
            rawCode
              ? () => {
                  try {
                    sessionStorage.setItem(submitDraftKey, rawCode);
                  } catch {
                    // Browser storage may be disabled.
                  }
                  window.location.assign(loginUrl);
                }
              : undefined
          }
        >
          <LogIn size={16} /> Sign in with GitHub
        </a>
      ) : (
        <p role="status" class="text-lum-text-secondary text-sm">
          GitHub sign-in is currently unavailable.
        </p>
      )}
    </div>
  </section>
));
