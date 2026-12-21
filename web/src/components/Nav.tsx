import { component$ } from '@qwik.dev/core';
import { Link, useLocation } from '@qwik.dev/router';
import { Nav as LumNav } from '@luminescent/ui-qwik';
import Home from 'lucide-icons-qwik/icons/Home';
import Layers from 'lucide-icons-qwik/icons/Layers';
import Loader2 from 'lucide-icons-qwik/icons/Loader2';
import Upload from 'lucide-icons-qwik/icons/Upload';
import SiGithub from 'simple-icons-qwik/icons/SiGithub';
import { LarpDotLogo } from './LarpDotLogo';

export const GITHUB_REPO_URL = 'https://github.com/saboooor/LarpDot';

const links = [
  { href: '/', label: 'Overview', icon: Home },
  { href: '/presets/', label: 'Preset Catalog', icon: Layers },
  { href: '/presets/submit/', label: 'Submit Preset', icon: Upload },
];

export const Nav = component$(() => {
  const location = useLocation();
  const path = location.url.pathname;
  const current = path.startsWith('/presets/submit')
    ? '/presets/submit/'
    : path === '/presets' || path.startsWith('/presets/')
      ? '/presets/'
      : path;

  return (
    <LumNav
      fixed
      floating
      nohamburger
      class="site-nav"
      colorClass="lum-grad-bg-lum-accent/20"
      aria-label="Main navigation"
      mobileNavProps={{ class: 'site-mobile-nav' }}
    >
      <Link
        q:slot="start"
        href="/"
        aria-label="LarpDot home"
        class="lum-btn lum-bg-transparent rounded-lum-1 -m-1 text-lg font-bold"
      >
        <LarpDotLogo size={30} />
        LarpDot
        <span
          aria-hidden="true"
          class={{
            'motion-safe:transition-all': true,
            '-ml-6 opacity-0': !location.isNavigating,
          }}
        >
          <Loader2 size={16} class="motion-safe:animate-spin" />
        </span>
      </Link>
      <div q:slot="end" class="flex items-center gap-2">
        {links.map(({ href, label, icon: Icon }) => (
          <Link
            key={href}
            href={href}
            aria-current={current === href ? 'page' : undefined}
            class="lum-btn lum-bg-transparent hover:lum-bg-nav-bg rounded-lum-2 hidden! p-2.5 whitespace-nowrap sm:flex!"
          >
            <Icon size={18} strokeWidth={1.5} aria-hidden="true" />
            {label}
          </Link>
        ))}
        <a
          href={GITHUB_REPO_URL}
          target="_blank"
          rel="noopener noreferrer"
          class="lum-btn lum-bg-sky-200/100 hover:lum-bg-sky-200/100 active:lum-bg-sky-200/100 text-slate-950!"
        >
          <span class="fill-current" aria-hidden="true">
            <SiGithub size={17} />
          </span>
          GitHub
        </a>
      </div>
      <div q:slot="mobile" class="flex w-full gap-1">
        {links.map(({ href, label, icon: Icon }) => (
          <Link
            key={href}
            href={href}
            aria-current={current === href ? 'page' : undefined}
            class="lum-btn lum-bg-transparent hover:lum-bg-nav-bg rounded-lum-1 flex-1 flex-col gap-1 p-2 text-xs"
          >
            <Icon size={20} strokeWidth={1.5} aria-hidden="true" />
            {label}
          </Link>
        ))}
      </div>
    </LumNav>
  );
});
