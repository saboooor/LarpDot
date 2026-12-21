import { component$ } from '@qwik.dev/core';
import SiGoogle from 'simple-icons-qwik/icons/SiGoogle';
import { useSignIn } from '~/routes/plugin@auth';
import { BackToCatalogLink } from './PresetShared';
import { submitDraftKey } from './PresetEditorForm';

export const CatalogSignIn = component$<{
  returnTo: string;
  available: boolean;
  error?: boolean;
  rawCode?: string;
}>(({ returnTo, available, error, rawCode }) => {
  const signIn = useSignIn();
  return (
    <section class="mx-auto max-w-xl px-4 pt-10 pb-16 sm:px-6">
      <BackToCatalogLink class="mb-4" />
      <div class="lum-card items-start gap-4 p-6">
        <h1 class="text-2xl font-bold">Sign in to LarpDot</h1>
        <p class="text-lum-text-secondary text-sm">
          Sign in to publish and edit presets. Your Google display name will
          appear on presets you publish. Your email stays private.
        </p>
        {error && available && (
          <p role="alert" class="text-sm text-rose-300">
            Google sign-in could not be completed. Try again.
          </p>
        )}
        {available ? (
          <button
            class="lum-btn lum-bg-lum-accent w-fit text-sm"
            type="button"
            disabled={signIn.isRunning}
            onClick$={async () => {
              try {
                if (rawCode) sessionStorage.setItem(submitDraftKey, rawCode);
                else sessionStorage.removeItem(submitDraftKey);
              } catch {
                // The user can still paste the code after signing in.
              }
              await signIn.submit({
                providerId: 'google',
                redirectTo: returnTo,
              });
            }}
          >
            <SiGoogle size={16} class="fill-current" /> Sign in with Google
          </button>
        ) : (
          <p role="status" class="text-lum-text-secondary text-sm">
            Google sign-in is currently unavailable.
          </p>
        )}
      </div>
    </section>
  );
});
