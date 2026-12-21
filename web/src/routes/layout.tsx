import {
  component$,
  Slot,
  useContextProvider,
  useSignal,
} from '@qwik.dev/core';
import { Footer } from '~/components/Footer';
import { Nav } from '~/components/Nav';
import { ToastContext, type ToastItem } from '~/util/toast';

export default component$(() => {
  const toasts = useSignal<ToastItem[]>([]);
  useContextProvider(ToastContext, toasts);

  return (
    <div class="flex min-h-svh flex-col">
      <a
        href="#main"
        onClick$={() => document.getElementById('main')?.focus()}
        class="fixed top-3 left-3 z-60 -translate-y-16 rounded-lg bg-sky-200 px-3 py-2 text-slate-950 focus:translate-y-0"
      >
        Skip to content
      </a>
      <Nav />
      <main id="main" tabIndex={-1} class="flex-1 pt-20">
        <Slot />
      </main>
      <Footer />

      {toasts.value.length > 0 && (
        <div
          class="pointer-events-none fixed right-4 bottom-[calc(5rem+env(safe-area-inset-bottom))] z-50 flex max-w-sm flex-col gap-2 sm:bottom-4"
          role="status"
          aria-live="polite"
        >
          {toasts.value.map((toast) => (
            <div
              key={toast.id}
              class={{
                'lum-card pointer-events-auto px-4 py-3': true,
                'bg-emerald-950/85 text-emerald-100': toast.tone === 'success',
                'bg-rose-950/85 text-rose-100': toast.tone === 'error',
                'bg-lum-card-bg text-white':
                  !toast.tone || toast.tone === 'accent',
              }}
            >
              <div class="text-sm font-semibold">{toast.title}</div>
              {toast.description && (
                <p class="mt-0.5 text-xs opacity-80">{toast.description}</p>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
});
