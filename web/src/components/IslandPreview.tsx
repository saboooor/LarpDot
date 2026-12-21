import { PreviewMorph } from './PreviewMorph';
import { bindPreviewGestures } from '~/util/previewGestures';
import {
  component$,
  useSignal,
  useVisibleTask$,
  type QRL,
} from '@qwik.dev/core';
import sprite from '~/assets/island-icons.svg?url';
import {
  islandHasExpandedContent,
  resolvePreviewColor,
  slotHasContent,
  type CustomButtonStyle,
  type CustomIslandComponent,
  type CustomIslandIcon,
  type CustomIslandImage,
  type CustomIslandSlot,
  type CustomTextStyle,
  type PortableCustomIsland,
} from '~/util/presets';

type PreviewGlyph = CustomIslandIcon | 'PREVIOUS' | 'NEXT' | 'FLASHLIGHT_OFF';
export const PreviewIcon = component$<{
  icon: PreviewGlyph;
  size: number;
  label?: string;
}>(({ icon, size, label }) => (
  <svg
    width={size}
    height={size}
    fill="currentColor"
    role={label ? 'img' : undefined}
    aria-label={label}
    aria-hidden={label ? undefined : true}
    class="max-w-full shrink-0"
  >
    <use href={sprite + '#' + icon} />
  </svg>
));

// With no Android bitmap available, CustomIslandImageContent uses these symbols.
const imageGlyph: Record<CustomIslandImage, CustomIslandIcon> = {
  APP_ICON: 'APPS',
  NOTIFICATION_ICON: 'NOTIFICATIONS',
  ALBUM_ART: 'PHOTO',
  NOTIFICATION_IMAGE: 'NOTIFICATIONS',
};

function textStyle(
  format: CustomTextStyle | undefined,
  kind: 'compact' | 'wing' | 'body'
) {
  const size = format?.size ?? (kind === 'body' ? 14 : 12);
  return {
    fontSize:
      'calc(' +
      (kind === 'compact' ? Math.max(size + 2, 14) : size) +
      'px * var(--preview-text-scale, 1))',
    lineHeight: kind === 'body' ? '1.4' : '1.2',
    fontWeight:
      kind === 'compact'
        ? format?.bold
          ? 800
          : 700
        : format?.bold
          ? 700
          : kind === 'wing'
            ? 500
            : 400,
    fontStyle: format?.italic ? 'italic' : 'normal',
    textDecoration: format?.underline ? 'underline' : 'none',
    textAlign:
      format?.alignment === 'CENTER'
        ? 'center'
        : format?.alignment === 'END'
          ? 'end'
          : 'start',
    color: resolvePreviewColor(format?.colorMode ?? 'CUSTOM', format?.rgb),
  } as const;
}

const Wing = component$<{ slot: CustomIslandSlot; compact?: boolean }>(
  ({ slot, compact }) => {
    if (slot.widgetProvider) {
      return (
        <span
          class="grid max-w-full place-items-center"
          style={{ width: slot.width + 'px' }}
        >
          <PreviewIcon icon="APPS" size={16} label="Widget unavailable" />
        </span>
      );
    }
    if (slot.text?.trim()) {
      return (
        <span
          class={compact ? 'block truncate' : 'line-clamp-2 wrap-anywhere'}
          style={textStyle(slot.textStyle, compact ? 'compact' : 'wing')}
        >
          {slot.text}
        </span>
      );
    }
    const icon = slot.image ? imageGlyph[slot.image] : slot.icon;
    if (!icon) return null;
    const color =
      slot.image && slot.image !== 'NOTIFICATION_ICON'
        ? '#8d9199'
        : resolvePreviewColor(slot.iconColor?.mode, slot.iconColor?.rgb);
    return (
      <span style={{ color }}>
        <PreviewIcon
          icon={icon}
          size={compact ? 18 : slot.image ? 24 : 44}
          label={slot.image ?? icon}
        />
      </span>
    );
  }
);

const PreviewButtons = component$<{
  music: boolean;
  format?: CustomButtonStyle;
  onAction$?: QRL<(label: string) => void>;
}>(({ music, format, onAction$ }) => {
  const outer = format?.radius ?? 20;
  const inner = Math.min(8, Math.max(3, outer * 0.35));
  const labels = music ? ['Previous', 'Play', 'Next'] : ['Reply', 'Mark read'];
  const tint =
    !music && format?.colorMode && format.colorMode !== 'DEFAULT'
      ? 'var(--preview-primary)'
      : undefined;
  return (
    <div
      class="preview-controls"
      style={{ gap: format?.connected ? '3px' : '6px' }}
    >
      {labels.map((label, i) => {
        const play = music && i === 1;
        const filled = play
          ? (format?.playBackground ?? true)
          : format?.skipBackground;
        const fill =
          tint ??
          (play
            ? format?.playAccent
              ? 'var(--preview-primary)'
              : '#f2f1f5'
            : '#ffffff24');
        const style = {
          width: music ? (play ? '60px' : '48px') : undefined,
          backgroundColor: filled ? fill : 'transparent',
          color:
            filled && (play || tint)
              ? '#19191c'
              : (tint ??
                (play && format?.playAccent
                  ? 'var(--preview-primary)'
                  : 'white')),
          borderRadius: !format?.connected
            ? outer + 'px'
            : [
                i === 0 ? outer : inner,
                i === labels.length - 1 ? outer : inner,
                i === labels.length - 1 ? outer : inner,
                i === 0 ? outer : inner,
              ]
                .map((v) => v + 'px')
                .join(' '),
        };
        const content = music ? (
          <PreviewIcon
            icon={i === 0 ? 'PREVIOUS' : play ? 'PLAY' : 'NEXT'}
            size={play ? 24 : 20}
          />
        ) : (
          label
        );
        return onAction$ ? (
          <button
            type="button"
            key={label}
            style={style}
            onClick$={() => onAction$(label)}
          >
            {content}
          </button>
        ) : (
          <span key={label} style={style}>
            {content}
          </span>
        );
      })}
    </div>
  );
});

const BodyItem = component$<{
  item: CustomIslandComponent;
  music: boolean;
  onAction$?: QRL<(label: string) => void>;
}>(({ item, music, onAction$ }) => {
  switch (item.kind) {
    case 'TEXT':
      return (
        <div
          class="wrap-anywhere whitespace-pre-wrap"
          style={textStyle(item.textStyle, 'body')}
        >
          {item.text?.trim() ? item.text : 'Text'}
        </div>
      );
    case 'BUTTONS':
      return (
        <PreviewButtons
          music={music}
          format={item.buttonStyle}
          onAction$={onAction$}
        />
      );
    case 'NOTIFICATION_CONTENT':
      return (
        <div class="px-2 py-3 text-center text-[14px] text-white/70">
          Notification content
        </div>
      );
    case 'WIDGET':
      return (
        <div class="text-[14px]" style={{ height: item.height + 'px' }}>
          Widget unavailable
        </div>
      );
    default:
      return (
        <div
          class="mx-auto grid max-w-full place-items-center"
          style={{
            height: item.height + 'px',
            width:
              item.kind === 'NOTIFICATION_IMAGE' ? '100%' : item.height + 'px',
            color:
              item.kind === 'NOTIFICATION_ICON'
                ? 'var(--preview-primary)'
                : '#8d9199',
          }}
        >
          <PreviewIcon
            icon={imageGlyph[item.kind]}
            size={24}
            label={item.kind}
          />
        </div>
      );
  }
});

const ExpandedBody = component$<{
  island: PortableCustomIsland;
  onAction$?: QRL<(label: string) => void>;
}>(({ island, onAction$ }) => {
  const music =
    island.visibility === 'CONDITIONAL' && island.condition === 'MUSIC';
  const left = slotHasContent(island.EXPANDED_LEFT);
  const right = slotHasContent(island.EXPANDED_RIGHT);
  const layout = useSignal<HTMLElement>();
  // Measure native text widths once the expanded layout is visible.
  // eslint-disable-next-line qwik/no-use-visible-task
  useVisibleTask$(({ track, cleanup }) => {
    const preset = track(() => island);
    const el = layout.value;
    if (!el) return;
    el.removeAttribute('data-stacked');
    if (
      (!slotHasContent(preset.EXPANDED_LEFT) &&
        !slotHasContent(preset.EXPANDED_RIGHT)) ||
      !preset.components.some((c) => c.kind === 'BUTTONS')
    )
      return;
    let lastWidth = -1;
    const measure = () => {
      if (lastWidth === el.clientWidth) return;
      lastWidth = el.clientWidth;
      el.removeAttribute('data-stacked');
      const wings = Array.from(
        el.querySelectorAll<HTMLElement>('.expanded-wing')
      );
      const wingWidth = wings.reduce((w, wing) => w + wing.offsetWidth + 12, 0);
      const available = el.clientWidth - 2 * preset.MAIN.paddingX - wingWidth;
      const rows = Array.from(
        el.querySelectorAll<HTMLElement>('.preview-controls')
      );
      const below = rows.some((row) => {
        const buttons = Array.from(row.children);
        const gap = parseFloat(getComputedStyle(row).columnGap) || 0;
        const width = buttons.reduce(
          (w, button) => w + button.getBoundingClientRect().width,
          0
        );
        return width + gap * (buttons.length - 1) > available + 1;
      });
      el.toggleAttribute('data-stacked', below);
    };
    const observer = new ResizeObserver(measure);
    observer.observe(el);
    measure();
    cleanup(() => observer.disconnect());
  });
  return (
    <div class="preset-layout" ref={layout}>
      {left && (
        <div class="expanded-wing leading" data-anchor="LEFT">
          <Wing slot={island.EXPANDED_LEFT} />
        </div>
      )}
      <div class="preset-body">
        {island.components.map((item, i) => (
          <BodyItem key={i} item={item} music={music} onAction$={onAction$} />
        ))}
      </div>
      {right && (
        <div class="expanded-wing trailing" data-anchor="RIGHT">
          <Wing slot={island.EXPANDED_RIGHT} />
        </div>
      )}
    </div>
  );
});

function wingAnchor(island: PortableCustomIsland, side: 'LEFT' | 'RIGHT') {
  const matches = (source: CustomIslandSlot, target: CustomIslandSlot) =>
    (source.icon && source.icon === target.icon) ||
    (source.image && source.image === target.image) ||
    (source.text?.trim() && source.text === target.text);
  const other = side === 'LEFT' ? 'RIGHT' : 'LEFT';
  const sameTarget =
    island[side === 'LEFT' ? 'EXPANDED_LEFT' : 'EXPANDED_RIGHT'];
  const otherTarget =
    island[side === 'LEFT' ? 'EXPANDED_RIGHT' : 'EXPANDED_LEFT'];
  if (matches(island[side], sameTarget)) return side;
  if (
    !matches(island[other], otherTarget) &&
    matches(island[side], otherTarget)
  )
    return other;
}

export const CompactPreset = component$<{ island: PortableCustomIsland }>(
  ({ island }) => (
    <div class="island-shell preset-compact">
      {[island.LEFT, island.RIGHT].map((slot, i) => (
        <div
          key={i}
          class={'compact-wing ' + (i === 0 ? 'leading' : 'trailing')}
          data-anchor={wingAnchor(island, i === 0 ? 'LEFT' : 'RIGHT')}
          data-text={String(!!slot.text)}
          data-widget={String(!!slot.widgetProvider)}
        >
          <Wing slot={slot} compact />
        </div>
      ))}
      <span class="preview-camera" aria-hidden="true" />
    </div>
  )
);

export const ExpandedPreset = component$<{
  island: PortableCustomIsland;
  onAction$?: QRL<(label: string) => void>;
}>(({ island, onAction$ }) => {
  const page = useSignal(0);
  const extraPages = island.pages ?? [];
  const index = Math.min(page.value, extraPages.length);
  const pageId = index === 0 ? undefined : extraPages[index - 1];
  const visibleIsland = extraPages.length
    ? {
        ...island,
        components: island.components.filter((item) => item.page === pageId),
      }
    : island;
  const main = island.MAIN;
  const auto = main.autoWidth ?? main.width === 300;
  return (
    <div
      class="island-shell preset-expanded"
      data-background={island.backgroundStyle}
      style={{
        width: auto ? 'max-content' : main.width + main.paddingX * 2 + 'px',
        '--pad-x': main.paddingX + 'px',
        '--pad-y': main.paddingY + 'px',
        '--body-top':
          (main.spanFullIsland ? main.paddingY : Math.max(main.paddingY, 30)) +
          'px',
        '--preferred-body': island.components.some((c) =>
          ['WIDGET', 'NOTIFICATION_CONTENT', 'NOTIFICATION_IMAGE'].includes(
            c.kind
          )
        )
          ? main.width + 'px'
          : 'auto',
      }}
    >
      <div class="preview-cover" aria-hidden="true" />
      <ExpandedBody island={visibleIsland} onAction$={onAction$} />
      {extraPages.length > 0 && (
        <div class="preset-pages" role="group" aria-label="Island pages">
          {Array.from({ length: extraPages.length + 1 }, (_, i) => (
            <button
              key={i}
              type="button"
              aria-label={'Page ' + (i + 1) + ' of ' + (extraPages.length + 1)}
              aria-current={i === index ? 'page' : undefined}
              onClick$={() => {
                page.value = i;
              }}
            />
          ))}
        </div>
      )}
      <span class="preview-camera" aria-hidden="true" />
    </div>
  );
});

export const IslandPreview = component$<{
  island: PortableCustomIsland;
  mode?: 'compact' | 'expanded' | 'interactive';
  onAction$?: QRL<(label: string) => void>;
}>(({ island, mode = 'interactive', onAction$ }) => {
  const expanded = useSignal(false);
  const swipeOnly = island.visibility === 'SWIPE_DOWN';
  const hasExpanded = islandHasExpandedContent(island);
  const showExpanded =
    swipeOnly ||
    mode === 'expanded' ||
    (mode === 'interactive' && expanded.value && hasExpanded);
  const interactive = mode === 'interactive' && hasExpanded && !swipeOnly;
  const surface = useSignal<HTMLElement>();
  // oxlint-disable-next-line qwik/no-use-visible-task
  useVisibleTask$(({ track, cleanup }) => {
    if (!track(() => interactive)) return;
    cleanup(
      bindPreviewGestures(surface.value!, {
        setOpen(open) {
          expanded.value = open;
        },
      })
    );
  });
  return (
    <div class="preview-group" ref={surface} data-mode="preset">
      {interactive ? (
        <PreviewMorph open={showExpanded}>
          <button
            type="button"
            q:slot="hit"
            class="shell-toggle"
            aria-label={showExpanded ? 'Minimize island' : 'Expand island'}
            aria-expanded={showExpanded}
            onClick$={(event) => {
              if (event.detail === 0) expanded.value = !expanded.value;
            }}
          />
          <CompactPreset q:slot="compact" island={island} />
          <ExpandedPreset
            q:slot="expanded"
            island={island}
            onAction$={onAction$}
          />
        </PreviewMorph>
      ) : showExpanded ? (
        <ExpandedPreset island={island} onAction$={onAction$} />
      ) : (
        <CompactPreset island={island} />
      )}
      {mode === 'interactive' && hasExpanded && !swipeOnly && (
        <button
          type="button"
          class="lum-btn text-xs"
          aria-expanded={showExpanded}
          onClick$={() => {
            expanded.value = !expanded.value;
          }}
        >
          {showExpanded ? 'Show compact pill' : 'Preview expanded'}
        </button>
      )}
    </div>
  );
});
