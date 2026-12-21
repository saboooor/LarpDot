import { component$ } from '@qwik.dev/core';
import { Link, routeLoader$, type DocumentHead } from '@qwik.dev/router';
import { desc } from 'drizzle-orm';
import ArrowRight from 'lucide-icons-qwik/icons/ArrowRight';
import BellRing from 'lucide-icons-qwik/icons/BellRing';
import Flashlight from 'lucide-icons-qwik/icons/Flashlight';
import Laptop from 'lucide-icons-qwik/icons/Laptop';
import Layers from 'lucide-icons-qwik/icons/Layers';
import Music from 'lucide-icons-qwik/icons/Music';
import Scan from 'lucide-icons-qwik/icons/Scan';
import SlidersHorizontal from 'lucide-icons-qwik/icons/SlidersHorizontal';
import Upload from 'lucide-icons-qwik/icons/Upload';
import SiGithub from 'simple-icons-qwik/icons/SiGithub';
import { HeroIslandDemo } from '~/components/HeroIslandDemo';
import { GITHUB_REPO_URL } from '~/components/Nav';
import { PresetCard } from '~/components/PresetCard';
import { getDB, presets } from '~/util/db';
import {
  publicPresetColumns,
  type PublicCatalogPreset,
} from '~/util/presetQueries';

export const useFeaturedPresets = routeLoader$(async () => {
  try {
    const db = getDB();
    const featured = await db
      .select(publicPresetColumns)
      .from(presets)
      .orderBy(desc(presets.copies), desc(presets.createdAt))
      .limit(4)
      .all();
    return featured;
  } catch {
    return [] as PublicCatalogPreset[];
  }
});

const FEATURES = [
  {
    icon: Scan,
    title: 'Cutout Alignment',
    description:
      'Auto-detects your front camera cutout with fine manual controls for pill size, horizontal offset, and vertical alignment.',
  },
  {
    icon: Music,
    title: 'Music Island',
    description:
      'Live playback info, album art, customizable player controls, and a visualizer that automatically switches between phone audio, song previews, BPM, and simulated bars.',
  },
  {
    icon: BellRing,
    title: 'Live Activities',
    description:
      'Turns ongoing Android notifications — navigation, timers, calls, downloads, and progress updates — into compact island pills.',
  },
  {
    icon: Flashlight,
    title: 'Flashlight Island',
    description:
      'Slide and hold on the pill to step smoothly through brightness levels, with optional strength outlines and Camera2 boost on supported Pixel devices.',
  },
  {
    icon: Layers,
    title: 'Custom Islands & Bundles',
    description:
      'Build custom compact wings and expanded layouts triggered by apps, notifications, or swipe-down — and share single presets or full app bundles.',
  },
  {
    icon: SlidersHorizontal,
    title: 'Display Controls',
    description:
      'Fine-tune tap actions, lock-screen and notification-shade visibility via Accessibility, and per-app exclusions.',
  },
];

export default component$(() => {
  const featuredPresets = useFeaturedPresets();

  return (
    <div class="mx-auto max-w-6xl px-4 sm:px-6">
      {/* Hero */}
      <section class="-mx-2 pt-2 sm:mx-0 sm:pt-5">
        <HeroIslandDemo>
          <h1 class="font-extrabold tracking-tight text-balance">
            A customizable Dynamic Island overlay for Android.
          </h1>

          <p class="text-pretty text-slate-200">
            LarpDot wraps your front camera cutout with music playback, ongoing
            live activities, flashlight controls, and shareable Custom Islands
            built with Material 3 Expressive.
          </p>

          <div class="flex flex-wrap items-center justify-center gap-2 pt-1">
            <Link
              href="/presets/"
              class="lum-btn lum-bg-sky-200/100 hover:lum-bg-sky-200/100 active:lum-bg-sky-200/100 px-4 py-3 text-sm text-slate-950!"
            >
              <Layers size={18} />
              <span>
                <span class="hidden sm:inline">Browse </span>Preset Catalog
              </span>
              <ArrowRight size={16} class="hidden sm:block" />
            </Link>
            <a
              href={GITHUB_REPO_URL}
              target="_blank"
              rel="noopener noreferrer"
              class="lum-btn lum-bg-white/10 hover:lum-bg-white/20 px-4 py-3 text-sm text-white!"
            >
              <span class="fill-current">
                <SiGithub size={16} />
              </span>
              GitHub
            </a>
          </div>
          <div class="hidden text-sm text-slate-300 sm:block">
            Android 8.0+ (API 26) • Kotlin & Jetpack Compose
          </div>
        </HeroIslandDemo>
      </section>

      {/* Features */}
      <section id="features" class="pt-8 pb-16">
        <div class="mb-10 max-w-2xl">
          <h2 class="text-2xl font-bold tracking-tight sm:text-3xl">
            Built around your cutout
          </h2>
          <p class="text-lum-text-secondary mt-2 text-sm sm:text-base">
            Everything stays lightweight, local to your device, and tailored to
            how you use your phone.
          </p>
        </div>

        <div class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {FEATURES.map((feature) => {
            const Icon = feature.icon;
            return (
              <div key={feature.title} class="lum-card p-5">
                <div class="text-lum-accent">
                  <Icon size={20} />
                </div>
                <h3 class="text-base font-bold">{feature.title}</h3>
                <p class="text-lum-text-secondary mt-1.5 text-sm leading-relaxed">
                  {feature.description}
                </p>
              </div>
            );
          })}
        </div>
      </section>

      {/* Community Presets Preview */}
      <section class="py-16">
        <div class="mb-8 flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
          <div>
            <h2 class="text-2xl font-bold tracking-tight sm:text-3xl">
              Custom Island Preset Catalog
            </h2>
            <p class="text-lum-text-secondary mt-2 text-sm sm:text-base">
              Copy a <code class="text-lum-accent">LARPDOT1:</code> share code
              or download a JSON bundle and import it directly in LarpDot.
            </p>
          </div>
          <div class="flex flex-wrap gap-2">
            <Link href="/presets/submit" class="lum-btn text-sm">
              <Upload size={16} />
              Submit Preset
            </Link>
            <Link href="/presets" class="lum-btn lum-bg-lum-accent text-sm">
              View All
              <ArrowRight size={16} />
            </Link>
          </div>
        </div>

        {featuredPresets.value.length > 0 ? (
          <div class="grid gap-4 sm:grid-cols-2">
            {featuredPresets.value.map((preset) => (
              <PresetCard key={preset.id} preset={preset} />
            ))}
          </div>
        ) : (
          <div class="lum-card items-center justify-center gap-3 px-6 py-12 text-center">
            <p class="text-base font-semibold">
              No community presets published yet
            </p>
            <p class="text-lum-text-secondary max-w-md text-sm">
              Export any Custom Island or App Bundle from LarpDot as a{' '}
              <code class="text-lum-accent">LARPDOT1:</code> share code or JSON
              file and be the first to share it here.
            </p>
            <Link
              href="/presets/submit"
              class="lum-btn lum-bg-lum-accent mt-2 text-sm"
            >
              <Upload size={16} />
              Publish the first preset
            </Link>
          </div>
        )}
      </section>

      {/* Also check out LarpNotch */}
      <section class="pt-4 pb-8">
        <a
          href="https://github.com/saboooor/LarpNotch"
          target="_blank"
          rel="noopener noreferrer"
          class="lum-card group flex flex-col items-start justify-between gap-4 p-6 transition-colors sm:flex-row sm:items-center"
        >
          <div class="flex items-start gap-4">
            <div class="text-lum-accent mt-0.5 shrink-0">
              <Laptop size={22} />
            </div>
            <div>
              <div class="flex items-center gap-2">
                <h2 class="text-lg font-bold tracking-tight">
                  Also check out LarpNotch
                </h2>
                <span class="text-lum-text-secondary text-xs">macOS</span>
              </div>
              <p class="text-lum-text-secondary mt-1 text-sm leading-relaxed">
                LarpNotch directly backports the dynamic island from the MacBook
                Pro OLED to other macbooks with a notch.
              </p>
            </div>
          </div>
          <span class="lum-btn shrink-0 text-sm">
            <span class="fill-current">
              <SiGithub size={15} />
            </span>
            View on GitHub
            <ArrowRight size={15} />
          </span>
        </a>
      </section>
    </div>
  );
});

export const head: DocumentHead = {
  title: 'LarpDot — Dynamic Island Overlay & Preset Catalog for Android',
  meta: [
    {
      name: 'description',
      content:
        'LarpDot adds a customizable Dynamic Island overlay around your Android front camera cutout. Browse and share Custom Island presets and app bundles.',
    },
    {
      property: 'og:description',
      content:
        'Customizable Dynamic Island overlay for Android with music playback, live activities, flashlight controls, and shareable Custom Island presets.',
    },
  ],
};
