import { component$, useContext, useSignal } from '@qwik.dev/core';
import { Link, routeLoader$, type DocumentHead } from '@qwik.dev/router';
import { eq } from 'drizzle-orm';
import Check from 'lucide-icons-qwik/icons/Check';
import Copy from 'lucide-icons-qwik/icons/Copy';
import Download from 'lucide-icons-qwik/icons/Download';
import Layers from 'lucide-icons-qwik/icons/Layers';
import Pencil from 'lucide-icons-qwik/icons/Pencil';
import Link2 from 'lucide-icons-qwik/icons/Link2';
import { IslandPreview } from '~/components/IslandPreview';
import { BackToCatalogLink, PresetTypeBadge } from '~/components/PresetShared';
import { getCatalogUser } from '~/util/catalogAuth';
import { getDB, presets } from '~/util/db';
import {
  copyPresetShareCode,
  downloadPresetJson,
  tryCopyText,
} from '~/util/presetClientActions';
import {
  formatAppDisplayName,
  formatComponentKindLabel,
  formatIconLabel,
  formatImageLabel,
  formatTapActionLabel,
  notificationRulePackages,
  formatVisibilityLabel,
  getEnvelopeIslands,
  slotHasContent,
  type CustomIslandSlot,
} from '~/util/presets';
import { pushToast, ToastContext } from '~/util/toast';

export const usePresetDetail = routeLoader$(async (event) => {
  const { params, status } = event;
  event.cacheControl({ noStore: true });
  const slug = params.slug?.trim();
  if (!slug) {
    status(404);
    return null;
  }

  try {
    const db = getDB();
    const found = await db
      .select()
      .from(presets)
      .where(eq(presets.slug, slug))
      .get();
    if (!found) {
      status(404);
      return null;
    }
    const { ownerId, ...publicPreset } = found;
    const user = ownerId ? getCatalogUser(event) : null;
    return { ...publicPreset, canEdit: user !== null && ownerId === user.id };
  } catch {
    status(500);
    return null;
  }
});

function describeSlot(slot: CustomIslandSlot): string {
  if (slot.text?.trim()) return `Text: "${slot.text.trim()}"`;
  if (slot.image) return formatImageLabel(slot.image);
  if (slot.widgetProvider) return 'App Widget';
  if (slot.icon) return `Icon: ${formatIconLabel(slot.icon)}`;
  return 'Empty';
}

export default component$(() => {
  const preset = usePresetDetail().value;
  const toasts = useContext(ToastContext);
  const copiedCode = useSignal(false);
  const copyCount = useSignal(preset?.copies ?? 0);

  if (!preset) {
    return (
      <section class="mx-auto flex max-w-2xl flex-col items-center justify-center gap-4 px-4 py-24 text-center">
        <h1 class="text-2xl font-bold">Preset not found</h1>
        <p class="text-lum-text-secondary text-sm">
          This preset may have been removed or the link may be incorrect.
        </p>
        <Link href="/presets" class="lum-btn lum-bg-lum-accent text-sm">
          Back to Preset Catalog
        </Link>
      </section>
    );
  }

  const islands = getEnvelopeIslands(preset.payload);
  const appLabel =
    formatAppDisplayName(preset.appPackage, preset.appName) ?? 'General';
  const createdLabel = new Date(preset.createdAt).toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
  });

  return (
    <section class="mx-auto max-w-5xl px-4 pt-10 pb-16 sm:px-6">
      <BackToCatalogLink class="mb-4" />

      {/* Header Card */}
      <div class="lum-card mb-6 p-6">
        <div class="flex flex-col justify-between gap-4 md:flex-row md:items-start">
          <div class="min-w-0 flex-1">
            <div class="mb-2 flex flex-wrap items-center gap-2">
              <PresetTypeBadge
                isBundle={preset.isBundle}
                islandCount={preset.islandCount}
                variant="detail"
              />

              <span class="bg-lum-input-bg text-lum-text-secondary inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 text-xs">
                <Layers size={12} class="text-lum-accent" />
                {appLabel}
              </span>

              {preset.appPackage && (
                <code class="text-lum-text-secondary text-xs">
                  {preset.appPackage}
                </code>
              )}
            </div>

            <h1 class="text-2xl font-extrabold tracking-tight sm:text-3xl">
              {preset.name}
            </h1>

            <p class="text-lum-text-secondary mt-1 text-xs">
              Shared by{' '}
              <strong class="text-lum-text-secondary">{preset.author}</strong> •{' '}
              {createdLabel} •{' '}
              <span class="font-mono">
                {copyCount.value} {copyCount.value === 1 ? 'copy' : 'copies'}
              </span>
            </p>

            {preset.description && (
              <p class="text-lum-text-secondary mt-3 max-w-2xl text-sm leading-relaxed">
                {preset.description}
              </p>
            )}
          </div>

          <div class="flex flex-wrap items-center gap-2">
            {preset.canEdit && (
              <Link
                href={'/presets/' + preset.slug + '/edit/'}
                class="lum-btn px-4 py-2.5 text-sm"
              >
                <Pencil size={16} /> Edit
              </Link>
            )}
            <button
              type="button"
              class="lum-btn lum-bg-lum-accent px-4 py-2.5 text-sm"
              onClick$={async () => {
                await copyPresetShareCode(preset, {
                  toasts,
                  copied: copiedCode,
                  copyCount,
                  successDescription:
                    'Open LarpDot → Custom Islands → Presets → Import.',
                  errorTitle: 'Copy failed',
                  errorDescription: 'Select the share code box below to copy.',
                  resetDelayMs: 2200,
                });
              }}
            >
              {copiedCode.value ? <Check size={16} /> : <Copy size={16} />}
              {copiedCode.value ? 'Copied Code' : 'Copy Share Code'}
            </button>

            <button
              type="button"
              class="lum-btn px-4 py-2.5 text-sm"
              onClick$={async () => {
                await downloadPresetJson(preset, copyCount);
              }}
            >
              <Download size={16} />
              JSON
            </button>

            <button
              type="button"
              class="lum-btn px-3 py-2.5 text-sm"
              title="Copy preset page URL"
              onClick$={() => {
                void tryCopyText(window.location.href).then((copied) => {
                  pushToast(toasts, {
                    title: copied ? 'Link copied' : 'Copy failed',
                    description: copied
                      ? undefined
                      : 'Copy the link from your address bar.',
                    tone: copied ? 'accent' : 'error',
                  });
                });
              }}
            >
              <Link2 size={16} />
            </button>
          </div>
        </div>
      </div>

      {/* Islands in preset / bundle */}
      <div class="mb-6 flex flex-col gap-4">
        <h2 class="text-lum-text-secondary text-sm font-semibold tracking-wide uppercase">
          {islands.length === 1
            ? 'Island Configuration'
            : `Included Islands (${islands.length})`}
        </h2>

        {islands.map((item, idx) => {
          const isl = item.island;
          return (
            <div key={idx} class="lum-card grid gap-6 p-5 md:grid-cols-12">
              <div class="bg-lum-card-bg flex flex-col items-center justify-center rounded-2xl p-5 md:col-span-5">
                <IslandPreview island={isl} mode="interactive" />
              </div>

              <div class="flex flex-col gap-3 md:col-span-7">
                <div>
                  <h3 class="text-lg font-bold">{item.name}</h3>
                  {item.description && (
                    <p class="text-lum-text-secondary mt-0.5 text-sm">
                      {item.description}
                    </p>
                  )}
                </div>

                <dl class="grid grid-cols-2 gap-3 text-xs sm:grid-cols-3">
                  <div class="bg-lum-input-bg rounded-xl p-2.5">
                    <dt class="text-lum-text-secondary">Trigger</dt>
                    <dd class="mt-0.5 font-semibold">
                      {formatVisibilityLabel(isl.visibility, isl.condition)}
                    </dd>
                  </div>
                  <div class="bg-lum-input-bg rounded-xl p-2.5">
                    <dt class="text-lum-text-secondary">Tap action</dt>
                    <dd class="mt-0.5 font-semibold">
                      {formatTapActionLabel(isl.tapAction)}
                    </dd>
                  </div>
                  <div class="bg-lum-input-bg rounded-xl p-2.5">
                    <dt class="text-lum-text-secondary">Expanded size</dt>
                    <dd class="mt-0.5 font-mono font-semibold">
                      {isl.MAIN.width}×{isl.MAIN.height} dp
                    </dd>
                  </div>
                </dl>

                <div class="grid gap-2 text-xs sm:grid-cols-2">
                  <div class="bg-lum-input-bg rounded-xl p-3">
                    <div class="text-lum-text-secondary mb-1.5 font-semibold">
                      Compact Wings
                    </div>
                    <ul class="text-lum-text-secondary space-y-1">
                      <li>
                        <span class="text-lum-text-secondary">Left: </span>
                        {describeSlot(isl.LEFT)}
                      </li>
                      <li>
                        <span class="text-lum-text-secondary">Right: </span>
                        {describeSlot(isl.RIGHT)}
                      </li>
                    </ul>
                  </div>

                  <div class="bg-lum-input-bg rounded-xl p-3">
                    <div class="text-lum-text-secondary mb-1.5 font-semibold">
                      Expanded Layout
                    </div>
                    <ul class="text-lum-text-secondary space-y-1">
                      {slotHasContent(isl.EXPANDED_LEFT) && (
                        <li>
                          <span class="text-lum-text-secondary">
                            Left wing:{' '}
                          </span>
                          {describeSlot(isl.EXPANDED_LEFT)}
                        </li>
                      )}
                      {slotHasContent(isl.EXPANDED_RIGHT) && (
                        <li>
                          <span class="text-lum-text-secondary">
                            Right wing:{' '}
                          </span>
                          {describeSlot(isl.EXPANDED_RIGHT)}
                        </li>
                      )}
                      <li>
                        <span class="text-lum-text-secondary">
                          Components:{' '}
                        </span>
                        {isl.components.length > 0
                          ? isl.components
                              .map((c) => formatComponentKindLabel(c.kind))
                              .join(', ')
                          : 'None'}
                      </li>
                    </ul>
                  </div>
                </div>

                {(isl.notificationRule.package ||
                  isl.notificationRule.additionalPackages?.length ||
                  isl.notificationRule.title ||
                  isl.notificationRule.text ||
                  isl.notificationRule.channel ||
                  (isl.notificationRule.conditions &&
                    isl.notificationRule.conditions.length > 0)) && (
                  <div class="bg-lum-input-bg rounded-xl p-3 text-xs">
                    <div class="text-lum-text-secondary mb-1 font-semibold">
                      Notification Rule
                    </div>
                    <div class="text-lum-text-secondary flex flex-wrap gap-x-4 gap-y-1 font-mono text-xs">
                      {notificationRulePackages(isl.notificationRule).map(
                        (pkg) => (
                          <span key={pkg}>pkg: {pkg}</span>
                        )
                      )}
                      {isl.notificationRule.channel && (
                        <span>channel: {isl.notificationRule.channel}</span>
                      )}
                      {isl.notificationRule.conditions &&
                      isl.notificationRule.conditions.length > 0 ? (
                        <span class="w-full">
                          {isl.notificationRule.conditions
                            .filter((c) => c.pattern.length > 0)
                            .map((c, cIdx) => {
                              const prefix = cIdx > 0 ? ` ${c.join} ` : '';
                              const field =
                                c.field === 'TITLE'
                                  ? 'title'
                                  : c.field === 'TEXT'
                                    ? 'text'
                                    : 'channel';
                              const op =
                                c.operator === 'NOT_CONTAINS' ? '!~' : '~';
                              return `${prefix}${field} ${op} "${c.pattern}"`;
                            })
                            .join('')}
                        </span>
                      ) : (
                        <>
                          {isl.notificationRule.title && (
                            <span>title: "{isl.notificationRule.title}"</span>
                          )}
                          {isl.notificationRule.text && (
                            <span>text: "{isl.notificationRule.text}"</span>
                          )}
                        </>
                      )}
                    </div>
                  </div>
                )}
              </div>
            </div>
          );
        })}
      </div>

      {/* Share Code & Import Instructions */}
      <div class="lum-card grid gap-5 p-5 md:grid-cols-12">
        <div class="md:col-span-7">
          <div class="text-lum-text-secondary mb-2 text-xs font-semibold tracking-wide uppercase">
            LarpDot Share Code
          </div>
          <textarea
            readOnly
            rows={4}
            value={preset.shareCode}
            onClick$={(_, el) => {
              el.select();
            }}
            class="lum-input text-lum-accent w-full font-mono text-xs"
          />
        </div>
        <div class="md:col-span-5">
          <div class="text-lum-text-secondary mb-2 text-xs font-semibold tracking-wide uppercase">
            How to import in LarpDot
          </div>
          <ol class="text-lum-text-secondary list-decimal space-y-1.5 pl-4 text-xs leading-relaxed">
            <li>
              Tap <strong>Copy Share Code</strong> (or download the JSON file).
            </li>
            <li>
              Open <strong>LarpDot</strong> on Android and go to{' '}
              <strong>Custom Islands</strong>.
            </li>
            <li>
              Open <strong>Presets → Import</strong>, paste the{' '}
              <code class="text-lum-accent">LARPDOT1:</code> code, and apply it.
            </li>
          </ol>
        </div>
      </div>
    </section>
  );
});

export const head: DocumentHead = ({ resolveValue }) => {
  const preset = resolveValue(usePresetDetail);
  if (!preset) {
    return { title: 'Preset Not Found — LarpDot' };
  }
  return {
    title: `${preset.name} — LarpDot Preset Catalog`,
    meta: [
      {
        name: 'description',
        content:
          preset.description ||
          `${preset.name} custom island ${preset.isBundle ? 'bundle' : 'preset'} for LarpDot by ${preset.author}.`,
      },
    ],
  };
};
