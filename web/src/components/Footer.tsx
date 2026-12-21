import { component$ } from '@qwik.dev/core';
import { Link } from '@qwik.dev/router';
import { GITHUB_REPO_URL } from './Nav';
import { LarpDotLogo } from './LarpDotLogo';

const columns = [
  {
    title: 'Product',
    links: [
      { href: '/', label: 'Overview' },
      { href: '/#features', label: 'Features' },
      {
        href: 'https://github.com/saboooor/LarpNotch',
        label: 'LarpNotch for macOS',
      },
    ],
  },
  {
    title: 'Presets',
    links: [
      { href: '/presets/', label: 'Preset Catalog' },
      { href: '/presets/submit/', label: 'Submit Preset' },
      { href: '/presets/mine/', label: 'My Presets' },
    ],
  },
  {
    title: 'Resources',
    links: [
      { href: '/presets/inspect/', label: 'Inspect a Preset' },
      { href: GITHUB_REPO_URL, label: 'GitHub' },
      { href: 'https://saboor.ca', label: 'saboor.ca' },
    ],
  },
];

export const Footer = component$(() => (
  <footer class="site-footer text-lum-text-secondary mt-20 border-t border-white/10 bg-gray-950/90 px-6 py-14 backdrop-blur-md md:px-12 md:py-16">
    <div class="mx-auto max-w-7xl">
      <div class="grid grid-cols-1 gap-9 sm:grid-cols-2 lg:grid-cols-[1.8fr_1fr_1.1fr_1.1fr]">
        <div class="flex flex-col items-start">
          <Link
            href="/"
            class="lum-btn lum-btn-p-1 lum-bg-transparent hover:lum-bg-lum-card-bg rounded-lum-1 -ml-3 flex items-center gap-2.5 text-2xl font-bold text-white!"
          >
            <LarpDotLogo size={36} />
            LarpDot
          </Link>
          <p class="mt-3 max-w-xs text-base leading-relaxed text-gray-300">
            A customizable Dynamic Island overlay for Android.
          </p>
        </div>
        {columns.map(({ title, links }) => (
          <div key={title}>
            <h2 class="mb-3 font-semibold text-white">{title}</h2>
            <ul class="-ml-3 flex flex-col items-start gap-1">
              {links.map(({ href, label }) => (
                <li key={href}>
                  <Link
                    href={href}
                    target={href.startsWith('https:') ? '_blank' : undefined}
                    rel={
                      href.startsWith('https:')
                        ? 'noopener noreferrer'
                        : undefined
                    }
                    class="lum-btn lum-btn-p-1 lum-bg-transparent hover:lum-bg-lum-card-bg text-lum-text-secondary! rounded-lum-1"
                  >
                    {label}
                  </Link>
                </li>
              ))}
            </ul>
          </div>
        ))}
      </div>
      <div class="mt-12 flex flex-wrap items-center justify-between gap-3 border-t border-white/10 pt-6 text-sm text-gray-400">
        <span>© {new Date().getFullYear()} LarpDot. All rights reserved.</span>
        <Link
          href="/privacy/"
          class="underline underline-offset-4 hover:text-white"
        >
          Privacy Policy
        </Link>
      </div>
    </div>
  </footer>
));
