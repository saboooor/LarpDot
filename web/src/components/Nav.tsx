import { component$, useSignal } from '@qwik.dev/core';
import { Link, useLocation } from '@qwik.dev/router';
import Menu from 'lucide-icons-qwik/icons/Menu';
import X from 'lucide-icons-qwik/icons/X';
import Layers from 'lucide-icons-qwik/icons/Layers';
import Upload from 'lucide-icons-qwik/icons/Upload';
import SiGithub from 'simple-icons-qwik/icons/SiGithub';
import { LarpDotLogo } from './LarpDotLogo';

export const GITHUB_REPO_URL = 'https://github.com/saboooor/LarpDot';
export const GITHUB_RELEASES_URL =
  'https://github.com/saboooor/LarpDot/releases';

type NavItemId = 'home' | 'presets' | 'submit';

const NAV_ITEMS: ReadonlyArray<{
  id: NavItemId;
  href: string;
  label: string;
}> = [
  { id: 'home', href: '/', label: 'Overview' },
  { id: 'presets', href: '/presets', label: 'Preset Catalog' },
  { id: 'submit', href: '/presets/submit', label: 'Submit Preset' },
];

const NavItemIcon = component$<{ id: NavItemId }>(({ id }) => {
  if (id === 'presets') return <Layers size={16} />;
  if (id === 'submit') return <Upload size={16} />;
  return null;
});

export const Nav = component$(() => {
  const loc = useLocation();
  const mobileOpen = useSignal(false);

  const activeId: NavItemId | null =
    loc.url.pathname === '/'
      ? 'home'
      : loc.url.pathname.startsWith('/presets/submit')
        ? 'submit'
        : loc.url.pathname === '/presets' ||
            loc.url.pathname.startsWith('/presets/')
          ? 'presets'
          : null;

  return (
    <header class="sticky top-0 z-50 bg-lum-card-bg">
      <div class="mx-auto flex h-16 max-w-6xl items-center justify-between px-4 sm:px-6">
        <Link
          href="/"
          class="flex items-center gap-2.5 font-bold tracking-tight transition-opacity hover:opacity-90"
        >
          <span class="flex h-8 w-8 items-center justify-center rounded-xl bg-lum-input-bg">
            <LarpDotLogo size={20} />
          </span>
          <span class="text-lg">LarpDot</span>
        </Link>

        <nav class="hidden items-center gap-1.5 sm:flex">
          {NAV_ITEMS.map((item) => {
            const active = activeId === item.id;
            return (
              <Link
                key={item.id}
                href={item.href}
                class={{
                  'lum-btn text-sm': true,
                  'lum-bg-lum-accent text-white': active,
                  'lum-bg-transparent text-lum-text-secondary hover:text-lum-text':
                    !active,
                }}
              >
                <NavItemIcon id={item.id} />
                {item.label}
              </Link>
            );
          })}
          <a
            href={GITHUB_REPO_URL}
            target="_blank"
            rel="noopener noreferrer"
            class="lum-btn lum-bg-transparent text-lum-text-secondary hover:text-lum-text text-sm"
          >
            <span class="fill-current">
              <SiGithub size={16} />
            </span>
            GitHub
          </a>
        </nav>

        <button
          type="button"
          class="lum-btn lum-bg-transparent p-2 sm:hidden"
          aria-label="Toggle navigation menu"
          onClick$={() => {
            mobileOpen.value = !mobileOpen.value;
          }}
        >
          {mobileOpen.value ? <X size={20} /> : <Menu size={20} />}
        </button>
      </div>

      {mobileOpen.value && (
        <nav class="bg-lum-card-bg px-4 py-3 sm:hidden">
          <div class="flex flex-col gap-1.5">
            {NAV_ITEMS.map((item) => (
              <Link
                key={item.id}
                href={item.href}
                class="lum-btn lum-bg-transparent justify-start text-sm"
                onClick$={() => {
                  mobileOpen.value = false;
                }}
              >
                <NavItemIcon id={item.id} />
                {item.label}
              </Link>
            ))}
            <a
              href={GITHUB_REPO_URL}
              target="_blank"
              rel="noopener noreferrer"
              class="lum-btn lum-bg-transparent justify-start text-sm"
            >
              <span class="fill-current">
                <SiGithub size={16} />
              </span>
              GitHub
            </a>
          </div>
        </nav>
      )}
    </header>
  );
});
