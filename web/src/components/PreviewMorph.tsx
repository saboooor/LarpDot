import { component$, Slot, useSignal, useVisibleTask$ } from '@qwik.dev/core';
import {
  crossesCamera,
  paintMorph,
  releaseMorph,
  settle,
  stopSpring,
} from '~/util/previewMotion';

// Shared elements travel between endpoints. Other controls gather at the moving shell center.
const movingItems = [
  '[data-anchor]',
  '.compact-wing',
  '.hero-wings > *',
  '.bpm-chip',
  '.player-header > .min-w-0 > *',
  '.player-progress',
  '.speed-chip',
  '.player-controls > button',
  '.player-progress-row > [data-skip]',
  '.beam-field',
  '.trip-header > div',
  '.trip-metrics',
  '.trip-action',
  '.trip-handle',
  '.preset-body > *',
  '.preset-pages',
].join(',');

// Measure both resting layouts. Their contents keep those constraints while the shell clips them.
export const PreviewMorph = component$<{ open: boolean; identity?: string }>(
  ({ open, identity }) => {
    const ref = useSignal<HTMLElement>();
    // The two intrinsic sizes and shared-element anchors depend on the rendered preset and font.
    // eslint-disable-next-line qwik/no-use-visible-task
    useVisibleTask$(({ cleanup }) => {
      const frame = ref.value!;
      const shell = frame.querySelector<HTMLElement>('.morph-shell')!;
      const compact = frame.querySelector<HTMLElement>('.morph-compact')!;
      const expanded = frame.querySelector<HTMLElement>('.morph-expanded')!;
      let endpoints: Element[] = [];
      function measure() {
        const first = compact.firstElementChild as HTMLElement | null;
        const last = expanded.firstElementChild as HTMLElement | null;
        if (!first || !last) return;
        // Use the resting bounds even when a resize interrupts an active transition.
        frame.setAttribute('data-measuring', '');
        const a = first.getBoundingClientRect(),
          b = last.getBoundingClientRect();
        const bounds = new Map<HTMLElement, DOMRect>();
        for (const node of shell.querySelectorAll<HTMLElement>(movingItems))
          bounds.set(node, node.getBoundingClientRect());

        frame.style.setProperty('--compact-w', a.width + 'px');
        frame.style.setProperty('--expanded-w', b.width + 'px');
        frame.style.setProperty('--compact-h', a.height + 'px');
        frame.style.setProperty('--expanded-h', b.height + 'px');
        for (const node of shell.querySelectorAll(
          '[data-linked], [data-gather]'
        )) {
          node.removeAttribute('data-linked');
          node.removeAttribute('data-gather');
        }
        for (const small of first.querySelectorAll<HTMLElement>(
          '[data-anchor]'
        )) {
          const large = last.querySelector<HTMLElement>(
            '[data-anchor="' + small.dataset.anchor + '"]'
          );
          if (!large) continue;
          // The preset wing includes padding and spare space. Morph around
          // the glyph or label itself, otherwise its two copies drift apart.
          const content = (node: HTMLElement) =>
            node.matches('.compact-wing, .expanded-wing') &&
            node.firstElementChild
              ? node.firstElementChild.getBoundingClientRect()
              : bounds.get(node)!;
          const s = content(small),
            l = content(large);
          if (!(s.width && l.width && s.height && l.height)) continue;
          const sx = s.left + s.width / 2 - (a.left + a.width / 2);
          const lx = l.left + l.width / 2 - (b.left + b.width / 2);
          const sy = s.top + s.height / 2 - a.top + 6;
          const ly = l.top + l.height / 2 - b.top;
          const crosses = crossesCamera(
            { x: sx, y: sy - 18, width: s.width, height: s.height },
            { x: lx, y: ly - 18, width: l.width, height: l.height }
          );
          const clearY = crosses ? Math.max(sy, 32 + s.height / 2) : sy;
          for (const node of [small, large]) {
            const box = bounds.get(node)!;
            const target = node === small ? s : l;
            if (target !== box) {
              node.style.transformOrigin =
                target.left +
                target.width / 2 -
                box.left +
                'px ' +
                (target.top + target.height / 2 - box.top) +
                'px';
            }
            node.setAttribute('data-linked', '');
            node.style.setProperty('--dx', lx - sx + 'px');
            node.style.setProperty('--clear-y', clearY - sy + 'px');
            node.style.setProperty('--dy', ly - clearY + 'px');
            node.style.setProperty(
              '--travel',
              crosses ? 'var(--after-clearance)' : 'var(--geometry)'
            );
            node.style.setProperty(
              '--blend',
              crosses ? 'var(--after-clearance)' : 'var(--glide)'
            );
            node.style.setProperty('--size-x', String(l.width / s.width));
            node.style.setProperty('--size-y', String(l.height / s.height));
          }
        }
        for (const [node, rect] of bounds) {
          if (node.hasAttribute('data-linked')) continue;
          const parent = first.contains(node) ? a : b;
          node.setAttribute('data-gather', '');
          node.style.setProperty(
            '--gather-x',
            parent.left - rect.left + (parent.width - rect.width) / 2 + 'px'
          );
          node.style.setProperty(
            '--gather-y',
            parent.top - rect.top + (parent.height - rect.height) / 2 + 'px'
          );
        }
        frame.removeAttribute('data-measuring');
        frame.setAttribute('data-ready', '');
      }
      const sizes = new ResizeObserver(measure);
      function observeSizes() {
        endpoints.forEach((el) => sizes.unobserve(el));
        endpoints = [
          compact.firstElementChild,
          expanded.firstElementChild,
        ].filter((el): el is Element => el !== null);
        endpoints.forEach((el) => sizes.observe(el));
        measure();
      }
      paintMorph(frame, Number(frame.dataset.open === 'true'));
      observeSizes();
      const changes = new MutationObserver((records) => {
        if (records.some((r) => r.attributeName === 'data-identity')) {
          stopSpring(frame, 'resize');
          const beforeWidth = shell.offsetWidth,
            beforeHeight = shell.offsetHeight;
          frame.style.removeProperty('--resize-w');
          frame.style.removeProperty('--resize-h');
          observeSizes();
          const dw = beforeWidth - shell.offsetWidth,
            dh = beforeHeight - shell.offsetHeight;
          const resize = (remaining: number) => {
            frame.style.setProperty('--resize-w', dw * remaining + 'px');
            frame.style.setProperty('--resize-h', dh * remaining + 'px');
          };
          if (dw || dh) {
            resize(1);
            settle(frame, 'resize', 1, 0, 0.92, 360, 0, resize);
          }
        }
        if (records.some((r) => r.attributeName === 'data-open')) {
          const velocity = frame.dataset.releaseVelocity;
          delete frame.dataset.releaseVelocity;
          releaseMorph(
            frame,
            frame.dataset.open === 'true',
            velocity === undefined ? undefined : Number(velocity)
          );
        }
      });
      changes.observe(frame, {
        attributes: true,
        attributeFilter: ['data-open', 'data-identity'],
      });
      // An editor can replace a wing without changing either endpoint's size.
      const anchors = new MutationObserver((records) => {
        if (
          records.some(
            (r) =>
              r.type === 'attributes' ||
              [...r.addedNodes, ...r.removedNodes].some(
                (n) =>
                  n instanceof Element &&
                  (n.matches(movingItems) ||
                    n.querySelector(movingItems) ||
                    (r.target instanceof Element &&
                      r.target.matches('.preset-body')))
              )
          )
        )
          measure();
      });
      anchors.observe(shell, {
        subtree: true,
        childList: true,
        attributes: true,
        attributeFilter: ['data-anchor', 'data-stacked'],
      });
      document.fonts.addEventListener('loadingdone', measure);
      cleanup(() => {
        document.fonts.removeEventListener('loadingdone', measure);
        sizes.disconnect();
        changes.disconnect();
        anchors.disconnect();
        stopSpring(frame, 'open');
        stopSpring(frame, 'content');
        stopSpring(frame, 'resize');
      });
    });
    return (
      <div
        ref={ref}
        class="preview-morph"
        data-open={String(open)}
        data-identity={identity}
      >
        <div class="morph-shell">
          <div class="morph-pane morph-compact" inert={open} aria-hidden={open}>
            <Slot name="compact" />
          </div>
          <div
            class="morph-pane morph-expanded"
            inert={!open}
            aria-hidden={!open}
          >
            <Slot name="expanded" />
          </div>
          <span class="preview-camera morph-camera" aria-hidden="true" />
          <Slot name="hit" />
        </div>
        <Slot name="queue" />
      </div>
    );
  }
);
