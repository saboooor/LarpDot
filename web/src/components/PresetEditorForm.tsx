import { $, component$, useSignal, useVisibleTask$ } from '@qwik.dev/core';
import {
  Form,
  Link,
  type ActionStore,
  type FailReturn,
  type JSONObject,
} from '@qwik.dev/router';
import AlertCircle from 'lucide-icons-qwik/icons/AlertCircle';
import CheckCircle2 from 'lucide-icons-qwik/icons/CheckCircle2';
import FileUp from 'lucide-icons-qwik/icons/FileUp';
import Package from 'lucide-icons-qwik/icons/Package';
import Sparkles from 'lucide-icons-qwik/icons/Sparkles';
import Upload from 'lucide-icons-qwik/icons/Upload';
import { IslandPreview } from '~/components/IslandPreview';
import { BackToCatalogLink } from '~/components/PresetShared';
import {
  decodeShareInput,
  formatVisibilityLabel,
  type DecodedLarpDotShare,
} from '~/util/presets';

export const submitDraftKey = 'larpdot-catalog-submit-draft';

interface PresetEditorProps {
  action: ActionStore<FailReturn<{ error: string }>, JSONObject>;
  login: string;
  editingSlug?: string;
  draft: {
    rawCode: string;
    decoded: DecodedLarpDotShare | null;
    error?: string | null;
    name?: string;
    description?: string;
    appName?: string | null;
  };
}

export const PresetEditorForm = component$<PresetEditorProps>(
  ({ action, draft, login, editingSlug }) => {
    const submitted = (field: string) => {
      const value = action.value?.failed
        ? action.formData?.get(field)
        : undefined;
      return typeof value === 'string' ? value : undefined;
    };
    const rawCode = submitted('shareInput') ?? draft.rawCode;
    const shareInput = useSignal(rawCode);
    const decoded = useSignal<DecodedLarpDotShare | null>(
      rawCode === draft.rawCode ? draft.decoded : null
    );
    const parseError = useSignal<string | null>(draft.error ?? null);

    const name = useSignal(
      submitted('name') ?? draft.name ?? draft.decoded?.name ?? ''
    );
    const description = useSignal(
      submitted('description') ??
        draft.description ??
        draft.decoded?.description ??
        ''
    );
    const appName = useSignal(
      submitted('appName') ?? draft.appName ?? draft.decoded?.appName ?? ''
    );
    const requestId = useSignal(0);

    const handleDecode = $(async (raw: string) => {
      shareInput.value = raw;
      const currentId = ++requestId.value;
      decoded.value = null;
      parseError.value = null;
      if (!raw.trim()) return;

      const result = await decodeShareInput(raw);
      if (requestId.value !== currentId) return;
      if (!result) {
        parseError.value =
          'Not a recognized LARPDOT1: share code or LarpDot preset JSON.';
        return;
      }

      decoded.value = result;
      if (!editingSlug) {
        name.value = result.name;
        description.value = result.description;
      }
      if (!editingSlug || result.appPackage !== draft.decoded?.appPackage) {
        appName.value = result.appName ?? '';
      }
    });

    // Restore the Android share code after returning from Google in this browser tab.
    // oxlint-disable-next-line qwik/no-use-visible-task
    useVisibleTask$(async () => {
      if (rawCode !== draft.rawCode) {
        const currentId = ++requestId.value;
        const parsed = await decodeShareInput(rawCode);
        if (requestId.value === currentId) decoded.value = parsed;
        return;
      }
      if (editingSlug || draft.rawCode) return;
      let raw: string | null;
      try {
        raw = sessionStorage.getItem(submitDraftKey);
        if (raw) sessionStorage.removeItem(submitDraftKey);
      } catch {
        return;
      }
      if (raw) await handleDecode(raw);
    });

    return (
      <section class="mx-auto max-w-4xl px-4 pt-10 pb-16 sm:px-6">
        <div class="mb-6">
          <BackToCatalogLink class="mb-3" />

          <h1 class="flex items-center gap-2.5 text-2xl font-extrabold tracking-tight sm:text-3xl">
            <Upload size={26} class="text-lum-accent" />
            {editingSlug ? 'Edit Preset' : 'Submit a Custom Island Preset'}
          </h1>
          <p class="text-lum-text-secondary mt-1.5 text-sm">
            {editingSlug
              ? 'Update the catalog details or paste a new share code to replace the configuration.'
              : 'Paste a share code or upload JSON exported from LarpDot.'}
          </p>
        </div>

        {action.value?.failed && (
          <div class="lum-card mb-6 items-start gap-2.5 bg-rose-950/45 p-4 text-sm text-rose-100">
            <AlertCircle size={18} class="mt-0.5 shrink-0 text-rose-300" />
            <span role="alert">{action.value.error}</span>
          </div>
        )}

        <Form action={action} reloadDocument class="flex flex-col gap-6">
          {/* Step 1: Share code or JSON */}
          <div class="lum-card p-5">
            <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
              <label for="shareInput" class="text-sm font-semibold">
                1. Paste share code or JSON
              </label>
              <label class="lum-btn text-lum-text-secondary cursor-pointer px-3 py-1.5 text-xs font-medium">
                <FileUp size={14} />
                Load .json file
                <input
                  type="file"
                  accept=".json,application/json,text/plain"
                  class="hidden"
                  onChange$={async (_, el) => {
                    const file = el.files?.[0];
                    if (!file) return;
                    const currentId = ++requestId.value;
                    const text = await file.text().catch(() => null);
                    if (requestId.value !== currentId) return;
                    if (text === null) {
                      parseError.value = 'Could not read the selected file.';
                      return;
                    }
                    await handleDecode(text);
                  }}
                />
              </label>
            </div>

            <textarea
              id="shareInput"
              name="shareInput"
              rows={5}
              required
              placeholder="LARPDOT1:H4sIAAAAAAAA..."
              class="lum-input w-full font-mono text-xs leading-relaxed"
              value={shareInput.value}
              onInput$={(_, el) => void handleDecode(el.value)}
            />

            {parseError.value && (
              <p class="mt-2.5 flex items-center gap-1.5 text-xs text-rose-300">
                <AlertCircle size={14} />
                {parseError.value}
              </p>
            )}

            {decoded.value && (
              <div class="mt-4 rounded-2xl bg-emerald-950/20 p-4">
                <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
                  <span class="flex items-center gap-1.5 text-xs font-semibold text-emerald-300">
                    <CheckCircle2 size={15} />
                    Valid {decoded.value.isBundle ? 'App Bundle' : 'Preset'} (
                    {decoded.value.islands.length}{' '}
                    {decoded.value.islands.length === 1 ? 'island' : 'islands'})
                  </span>
                  <span class="bg-lum-input-bg text-lum-text-secondary inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-xs">
                    {decoded.value.isBundle ? (
                      <Package size={12} />
                    ) : (
                      <Sparkles size={12} />
                    )}
                    {decoded.value.appName ||
                      decoded.value.appPackage ||
                      'General'}
                  </span>
                </div>

                <div class="grid gap-3 sm:grid-cols-2">
                  {decoded.value.islands.map((item, idx) => (
                    <div
                      key={idx}
                      class="bg-lum-card-bg flex flex-col items-center gap-2 rounded-xl p-3"
                    >
                      <div class="flex w-full items-center justify-between text-xs">
                        <span class="truncate font-semibold">{item.name}</span>
                        <span class="text-lum-text-secondary text-xs">
                          {formatVisibilityLabel(
                            item.island.visibility,
                            item.island.condition
                          )}
                        </span>
                      </div>
                      <IslandPreview island={item.island} mode="interactive" />
                    </div>
                  ))}
                </div>
              </div>
            )}
          </div>

          {/* Step 2: Metadata */}
          <div class="lum-card grid gap-4 p-5 sm:grid-cols-2">
            <div class="sm:col-span-2">
              <h2 class="text-sm font-semibold">2. Catalog details</h2>
            </div>

            <div class="flex flex-col gap-1.5">
              <label
                for="preset-name"
                class="text-lum-text-secondary text-xs font-medium"
              >
                Title
              </label>
              <input
                id="preset-name"
                name="name"
                type="text"
                maxLength={48}
                required
                placeholder="e.g. Spotify Compact Waveform"
                class="lum-input text-sm"
                value={name.value}
                onInput$={(_, el) => {
                  name.value = el.value;
                }}
              />
            </div>

            <div class="flex flex-col gap-1.5">
              <span class="text-lum-text-secondary text-xs font-medium">
                Author
              </span>
              <p class="py-2 text-sm">{login}</p>
            </div>

            <div class="flex flex-col gap-1.5 sm:col-span-2">
              <label
                for="preset-description"
                class="text-lum-text-secondary text-xs font-medium"
              >
                Description{' '}
                <span class="text-lum-text-secondary font-normal">
                  (optional)
                </span>
              </label>
              <input
                id="preset-description"
                name="description"
                type="text"
                maxLength={160}
                placeholder="Short note on when this island triggers and what it shows"
                class="lum-input text-sm"
                value={description.value}
                onInput$={(_, el) => {
                  description.value = el.value;
                }}
              />
            </div>

            {decoded.value?.appPackage && (
              <div class="flex flex-col gap-1.5 sm:col-span-2">
                <label
                  for="preset-app-name"
                  class="text-lum-text-secondary text-xs font-medium"
                >
                  App display name{' '}
                  <span class="text-lum-text-secondary font-mono font-normal">
                    ({decoded.value.appPackage})
                  </span>
                </label>
                <input
                  id="preset-app-name"
                  name="appName"
                  type="text"
                  maxLength={64}
                  placeholder="e.g. Spotify"
                  class="lum-input text-sm"
                  value={appName.value}
                  onInput$={(_, el) => {
                    appName.value = el.value;
                  }}
                />
              </div>
            )}

            <div class="flex items-center justify-end gap-3 pt-2 sm:col-span-2">
              <Link
                href={
                  editingSlug ? '/presets/' + editingSlug + '/' : '/presets/'
                }
                class="lum-btn lum-bg-transparent text-sm"
              >
                Cancel
              </Link>
              <button
                type="submit"
                disabled={!decoded.value || action.isRunning}
                class="lum-btn lum-bg-lum-accent px-5 py-2.5 text-sm disabled:opacity-45"
              >
                <Upload size={16} />
                {action.isRunning
                  ? 'Saving…'
                  : editingSlug
                    ? 'Save Changes'
                    : 'Publish to Catalog'}
              </button>
            </div>
          </div>
        </Form>
      </section>
    );
  }
);
