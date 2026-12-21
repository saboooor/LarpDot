import {
  clamp,
  paintMorph,
  releaseMorph,
  settle,
  stopSpring,
  swipeAxis,
} from './previewMotion';

interface PreviewControls {
  setOpen(open: boolean): void;
  setActions?(open: boolean): void;
  skip?(direction: number): void;
  changeBrightness?(steps: number): void;
}

export function bindPreviewGestures(
  surface: HTMLElement,
  controls: PreviewControls
) {
  const frame = surface.querySelector<HTMLElement>('.preview-morph')!;
  const cssNumber = (node: HTMLElement, property: string) =>
    parseFloat(node.style.getPropertyValue(property)) || 0;
  const setPull = (n: number) =>
    surface.style.setProperty('--pull', n * 100 + '%');
  const setActions = (n: number) =>
    surface.style.setProperty('--actions', String(clamp(n)));
  const setStretch = (n: number) =>
    frame.style.setProperty('--stretch', Math.max(0, n) + 'px');
  type Sample = { x: number; y: number; time: number };
  let drag:
    | {
        id: number;
        start: Sample;
        samples: Sample[];
        axis?: 'x' | 'y';
        compact: boolean;
        open: number;
        range: number;
        limit: number;
        art: number;
        actions: number;
        panel: boolean;
        brightnessSteps: number;
      }
    | undefined;
  let unitsPerPixel = 1;
  const sample = (e: PointerEvent): Sample => ({
    x: e.clientX * unitsPerPixel,
    y: e.clientY * unitsPerPixel,
    time: e.timeStamp,
  });
  let holdFrame = 0;
  const setHold = (value: number) =>
    frame.style.setProperty('--hold', String(value));
  function releaseHold() {
    cancelAnimationFrame(holdFrame);
    settle(frame, 'hold', cssNumber(frame, '--hold'), 0, 0.8, 420, 0, setHold);
  }
  function startHold() {
    stopSpring(frame, 'hold');
    const start = performance.now();
    const initial = cssNumber(frame, '--hold');
    const reduced = window.matchMedia(
      '(prefers-reduced-motion: reduce)'
    ).matches;
    const grow = (now: number) => {
      if (!drag || drag.axis) return;
      const progress = clamp((now - start) / 300);
      if (!reduced) setHold(initial + (1 - initial) * progress);
      if (progress < 1) {
        holdFrame = requestAnimationFrame(grow);
      } else {
        // The expansion inherits the current scale. Lifting the finger must not toggle it again.
        const { id } = drag;
        drag = undefined;
        controls.setOpen(true);
        if (surface.hasPointerCapture(id)) surface.releasePointerCapture(id);
      }
    };
    holdFrame = requestAnimationFrame(grow);
  }
  const down = (e: PointerEvent) => {
    if (
      !e.isPrimary ||
      e.button !== 0 ||
      !(e.target instanceof Element) ||
      !e.target.closest('.shell-toggle') ||
      drag
    )
      return;
    // The homepage scales a full Android viewport to fit narrow screens.
    unitsPerPixel =
      surface.offsetWidth / (surface.getBoundingClientRect().width || 1);
    const start = sample(e);
    const compact = frame.dataset.open !== 'true';
    const compactHeight = cssNumber(frame, '--compact-h') || 24;
    drag = {
      id: e.pointerId,
      start,
      samples: [start],
      compact,
      open: cssNumber(frame, '--open'),
      range: Math.max(80, cssNumber(frame, '--expanded-h') - compactHeight),
      limit: compact ? 24 : 64,
      art: compact
        ? 24
        : frame.querySelector<HTMLElement>('.morph-expanded .track-art')
            ?.offsetWidth || 64,
      actions: cssNumber(surface, '--actions'),
      panel: false,
      brightnessSteps: 0,
    };
    surface.setPointerCapture(e.pointerId);
    if (compact) startHold();
  };
  function update(e: PointerEvent) {
    if (!drag || e.pointerId !== drag.id) return;
    const point = sample(e);
    const dx = point.x - drag.start.x,
      dy = point.y - drag.start.y;
    const samples = drag.samples;
    samples.push(point);
    while (samples.length > 1 && samples[0].time < e.timeStamp - 100)
      samples.shift();
    if (!drag.axis) {
      drag.axis = swipeAxis(dx, dy, drag.compact);
      if (!drag.axis) return;
      if (drag.compact) releaseHold();
      if (drag.axis === 'y') {
        drag.panel =
          !drag.compact &&
          surface.dataset.mode === 'live' &&
          surface.dataset.ended !== 'true' &&
          (dy > 0 || drag.actions > 0);
        if (drag.panel) stopSpring(surface, 'actions');
        else {
          stopSpring(frame, 'open');
          stopSpring(frame, 'content');
          drag.open = cssNumber(frame, '--open');
        }
      } else {
        stopSpring(surface, 'track');
        stopSpring(frame, 'stretch');
      }
    }
    if (drag.axis === 'y') {
      if (drag.panel) setActions(drag.actions + dy / 48);
      else paintMorph(frame, drag.open + dy / drag.range);
      return;
    }
    const resisted = (dx * drag.limit) / (drag.limit + Math.abs(dx));
    if (surface.dataset.mode === 'music')
      setPull(clamp(resisted / drag.art, -1, 1));
    if (drag.compact) {
      frame.style.setProperty('--direction', String(Math.sign(dx)));
      setStretch(
        Math.min(
          cssNumber(frame, '--compact-w') * 0.18,
          Math.abs(resisted) * 0.65
        )
      );
      if (surface.dataset.mode === 'flashlight') {
        const steps = Math.trunc(dx / 28);
        if (steps !== drag.brightnessSteps)
          controls.changeBrightness?.(steps - drag.brightnessSteps);
        drag.brightnessSteps = steps;
      }
    }
  }
  function finish(e: PointerEvent, cancel: boolean) {
    if (!drag || e.pointerId !== drag.id) return;
    if (!cancel) update(e);
    const g = drag;
    drag = undefined;
    if (g.compact && !g.axis) releaseHold();
    if (surface.hasPointerCapture(e.pointerId))
      surface.releasePointerCapture(e.pointerId);
    const point = sample(e);
    const dx = point.x - g.start.x,
      dy = point.y - g.start.y;
    const first = g.samples[0],
      dt = Math.max(1, e.timeStamp - first.time) / 1000;
    if (g.axis === 'y') {
      const velocity = cancel
        ? 0
        : clamp((point.y - first.y) / dt / (g.panel ? 48 : g.range), -8, 8);
      const commit = !cancel && Math.abs(dy) >= 24;
      if (g.panel) {
        const open = commit ? dy > 0 : surface.dataset.actions === 'true';
        controls.setActions?.(open);
        animateActions(open, velocity);
      } else {
        const open = commit ? dy > 0 : !g.compact;
        if (open === (frame.dataset.open === 'true'))
          releaseMorph(frame, open, velocity);
        else {
          frame.dataset.releaseVelocity = String(velocity);
          controls.setOpen(open);
        }
      }
    } else if (g.axis === 'x') {
      settle(
        frame,
        'stretch',
        cssNumber(frame, '--stretch'),
        0,
        0.62,
        280,
        cancel
          ? 0
          : clamp(
              ((point.x - first.x) / dt) *
                Math.sign(dx) *
                0.65 *
                (g.limit / (g.limit + Math.abs(dx))) ** 2,
              -120,
              120
            ),
        setStretch
      );
      if (surface.dataset.mode !== 'music') return;
      const commit = !cancel && Math.abs(dx) >= (g.compact ? 28 : 32);
      const resistance = (g.limit / (g.limit + Math.abs(dx))) ** 2;
      const velocity = cancel
        ? 0
        : clamp((((point.x - first.x) / dt) * resistance) / g.art, -8, 8);
      slideTrack(commit ? -Math.sign(dx) : 0, velocity);
    } else if (!cancel) controls.setOpen(g.compact);
  }
  function slideTrack(direction: number, velocity: number) {
    settle(
      surface,
      'track',
      cssNumber(surface, '--pull') / 100,
      -direction,
      direction ? 0.9 : 0.8,
      direction ? 300 : 810,
      velocity,
      setPull,
      () => {
        if (direction) controls.skip?.(direction);
      }
    );
  }
  const skipClick = (event: MouseEvent) => {
    if (!(event.target instanceof Element)) return;
    const button = event.target.closest<HTMLElement>('[data-skip]');
    if (button && !drag) slideTrack(Number(button.dataset.skip), 0);
  };
  function animateActions(open: boolean, velocity?: number) {
    settle(
      surface,
      'actions',
      cssNumber(surface, '--actions'),
      Number(open),
      0.88,
      240,
      velocity,
      setActions
    );
  }
  const up = (e: PointerEvent) => finish(e, false);
  const cancel = (e: PointerEvent) => finish(e, true);
  const changes = new MutationObserver((records) => {
    if (records.some((r) => r.attributeName === 'data-mode')) {
      drag = undefined;
      cancelAnimationFrame(holdFrame);
      stopSpring(frame, 'hold');
      setHold(0);
      stopSpring(frame, 'stretch');
      setStretch(0);
      releaseMorph(frame, frame.dataset.open === 'true');
      stopSpring(surface, 'actions');
      setActions(0);
    }
    if (records.some((r) => r.attributeName === 'data-actions'))
      animateActions(surface.dataset.actions === 'true');
    // Reset the lanes in the same paint as the new artwork and title.
    if (
      records.some(
        (r) =>
          r.attributeName === 'data-track' || r.attributeName === 'data-mode'
      )
    ) {
      stopSpring(surface, 'track');
      setPull(0);
    }
  });
  changes.observe(surface, {
    attributes: true,
    attributeFilter: ['data-mode', 'data-track', 'data-actions'],
  });
  surface.addEventListener('click', skipClick);
  surface.addEventListener('pointerdown', down);
  surface.addEventListener('pointermove', update);
  surface.addEventListener('pointerup', up);
  surface.addEventListener('pointercancel', cancel);
  surface.addEventListener('lostpointercapture', cancel);
  return () => {
    changes.disconnect();
    cancelAnimationFrame(holdFrame);
    stopSpring(frame, 'hold');
    surface.removeEventListener('click', skipClick);
    surface.removeEventListener('pointerdown', down);
    surface.removeEventListener('pointermove', update);
    surface.removeEventListener('pointerup', up);
    surface.removeEventListener('pointercancel', cancel);
    surface.removeEventListener('lostpointercapture', cancel);
    stopSpring(surface, 'track');
    stopSpring(surface, 'actions');
    stopSpring(frame, 'stretch');
  };
}
