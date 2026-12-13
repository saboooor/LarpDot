import { component$, Slot, useSignal, useVisibleTask$ } from '@qwik.dev/core';
import {
  paintMorph,
  releaseMorph,
  settle,
  stopSpring,
} from '~/util/previewMotion';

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
        frame.style.setProperty('--compact-w', first.offsetWidth + 'px');
        frame.style.setProperty('--expanded-w', last.offsetWidth + 'px');
        frame.style.setProperty('--compact-h', first.offsetHeight + 'px');
        frame.style.setProperty('--expanded-h', last.offsetHeight + 'px');
        // Use the resting bounds even when a resize interrupts an active transition.
        frame.setAttribute('data-measuring', '');
        for (const node of frame.querySelectorAll('[data-linked]'))
          node.removeAttribute('data-linked');
        const a = first.getBoundingClientRect(),
          b = last.getBoundingClientRect();
        for (const small of first.querySelectorAll<HTMLElement>(
          '[data-anchor]'
        )) {
          const large = last.querySelector<HTMLElement>(
            '[data-anchor="' + small.dataset.anchor + '"]'
          );
          if (!large) continue;
          const s = small.getBoundingClientRect(),
            l = large.getBoundingClientRect();
          if (!(s.width && l.width && s.height && l.height)) continue;
          const sx = s.left + s.width / 2 - (a.left + a.width / 2);
          const lx = l.left + l.width / 2 - (b.left + b.width / 2);
          const sy = s.top + s.height / 2 - a.top + 6;
          const ly = l.top + l.height / 2 - b.top;
          const crosses =
            Math.min(sx - s.width / 2, lx - l.width / 2) < 12 &&
            Math.max(sx + s.width / 2, lx + l.width / 2) > -12;
          const clearY = crosses ? Math.max(sy, 32 + s.height / 2) : sy;
          for (const node of [small, large]) {
            node.setAttribute('data-linked', '');
            node.style.setProperty('--dx', lx - sx + 'px');
            node.style.setProperty('--clear-y', clearY - sy + 'px');
            node.style.setProperty('--dy', ly - clearY + 'px');
            node.style.setProperty(
              '--travel',
              crosses ? 'var(--after-clearance)' : 'var(--glide)'
            );
            node.style.setProperty('--size-x', String(l.width / s.width));
            node.style.setProperty('--size-y', String(l.height / s.height));
          }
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
          resize(1);
          settle(frame, 'resize', 1, 0, 0.86, 240, 0, resize);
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
                  (n.matches('[data-anchor]') ||
                    n.querySelector('[data-anchor]'))
              )
          )
        )
          measure();
      });
      anchors.observe(shell, {
        subtree: true,
        childList: true,
        attributes: true,
        attributeFilter: ['data-anchor'],
      });
      cleanup(() => {
        sizes.disconnect();
        changes.disconnect();
        anchors.disconnect();
        stopSpring(frame, 'open');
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
