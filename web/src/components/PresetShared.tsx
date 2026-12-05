import { component$ } from '@qwik.dev/core';
import { Link } from '@qwik.dev/router';
import ChevronLeft from 'lucide-icons-qwik/icons/ChevronLeft';
import Package from 'lucide-icons-qwik/icons/Package';
import Sparkles from 'lucide-icons-qwik/icons/Sparkles';

export const PresetTypeBadge = component$<{
  isBundle: boolean;
  islandCount: number;
  variant?: 'compact' | 'detail';
}>(({ isBundle, islandCount, variant = 'compact' }) => {
  const iconSize = variant === 'detail' ? 13 : 12;
  return (
    <span
      class={{
        'inline-flex shrink-0 items-center gap-1 rounded-full px-2.5 py-0.5 text-xs font-semibold': true,
        'bg-lum-accent/15 text-lum-accent': isBundle,
        'bg-lum-input-bg text-lum-text-secondary': !isBundle,
      }}
    >
      {isBundle ? (
        <>
          <Package size={iconSize} />
          {variant === 'detail'
            ? `App Bundle • ${islandCount} islands`
            : `${islandCount} islands`}
        </>
      ) : (
        <>
          <Sparkles size={iconSize} />
          {variant === 'detail' ? 'Custom Island Preset' : 'Single'}
        </>
      )}
    </span>
  );
});

export const BackToCatalogLink = component$<{ class?: string }>(
  ({ class: className }) => (
    <Link
      href="/presets"
      class={[
        'lum-btn lum-bg-transparent text-lum-text-secondary -ml-2 text-xs hover:text-lum-text',
        className,
      ]}
    >
      <ChevronLeft size={16} />
      Back to Preset Catalog
    </Link>
  )
);
