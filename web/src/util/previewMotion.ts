// Unit-mass damped spring, using the default speed and ratios from LarpMotion.
export function springSample(
  from: number,
  to: number,
  velocity: number,
  damping: number,
  stiffness: number,
  seconds: number
) {
  const decay = damping * Math.sqrt(stiffness);
  const frequency = Math.sqrt(stiffness - decay * decay);
  const displacement = from - to;
  const sine = (velocity + decay * displacement) / frequency;
  const angle = frequency * seconds;
  const envelope = Math.exp(-decay * seconds);
  const offset = displacement * Math.cos(angle) + sine * Math.sin(angle);
  return {
    value: to + envelope * offset,
    velocity:
      envelope *
      (frequency * (sine * Math.cos(angle) - displacement * Math.sin(angle)) -
        decay * offset),
  };
}

export const clamp = (value: number, low = 0, high = 1) =>
  Math.min(high, Math.max(low, value));

function phase(p: number, start: number, end: number) {
  const t = clamp((p - start) / (end - start));
  return t * t * (3 - 2 * t);
}

const running = new WeakMap<
  HTMLElement,
  Map<string, { frame: number; velocity: number }>
>();

export function stopSpring(el: HTMLElement, property: string) {
  const motions = running.get(el);
  const motion = motions?.get(property);
  if (!motion) return 0;
  cancelAnimationFrame(motion.frame);
  motions!.delete(property);
  return motion.velocity;
}

export function settle(
  el: HTMLElement,
  property: string,
  from: number,
  to: number,
  damping: number,
  stiffness: number,
  velocity: number | undefined,
  paint: (value: number) => void,
  done?: () => void
) {
  const previousVelocity = stopSpring(el, property);
  const initialVelocity = velocity ?? previousVelocity;
  if (
    window.matchMedia('(prefers-reduced-motion: reduce)').matches ||
    (from === to && !initialVelocity)
  ) {
    paint(to);
    done?.();
    return;
  }
  const motions = running.get(el) ?? new Map();
  running.set(el, motions);
  const motion = { frame: 0, velocity: initialVelocity };
  motions.set(property, motion);
  const start = performance.now();
  const tick = (now: number) => {
    if (!el.isConnected) {
      motions.delete(property);
      return;
    }
    const sample = springSample(
      from,
      to,
      initialVelocity,
      damping,
      stiffness,
      Math.max(0, now - start) / 1000
    );
    if (
      (Math.abs(sample.value - to) < 0.0005 &&
        Math.abs(sample.velocity) < 0.01) ||
      now - start > 1200
    ) {
      motions.delete(property);
      paint(to);
      done?.();
      return;
    }
    motion.velocity = sample.velocity;
    paint(sample.value);
    motion.frame = requestAnimationFrame(tick);
  };
  motion.frame = requestAnimationFrame(tick);
}

function paintShell(frame: HTMLElement, raw: number) {
  const p = clamp(raw);
  const style = frame.style;
  style.setProperty('--open', String(p));
  // Ease the last 8% of each end of the shell's travel.
  const edge = Math.min(p, 1 - p);
  const t = Math.min(1, edge / 0.08);
  const distance = edge * t * (2 - t);
  const geometry = p <= 0.5 ? distance : 1 - distance;
  style.setProperty('--geometry', String(geometry));
  style.setProperty('--glide', String(phase(geometry, 0, 1)));
  style.setProperty('--clearance', String(phase(geometry, 0, 0.32)));
  style.setProperty('--after-clearance', String(phase(geometry, 0.32, 1)));
  style.setProperty('--queue-alpha', String(phase(geometry, 0.35, 0.96)));
}

export function paintMorph(frame: HTMLElement, raw: number) {
  frame.style.setProperty('--content-duration', '0ms');
  frame.style.setProperty('--morph-content', String(clamp(raw)));
  paintShell(frame, raw);
}

export function releaseMorph(
  frame: HTMLElement,
  open: boolean,
  velocity?: number
) {
  const from = Number(
    frame.style.getPropertyValue('--open') ||
      Number(frame.dataset.open === 'true')
  );
  const remaining = Math.abs(Number(open) - from);
  frame.style.setProperty(
    '--content-duration',
    Math.max(180, 430 * remaining) + 'ms'
  );
  frame.style.setProperty('--morph-content', String(Number(open)));
  settle(
    frame,
    'open',
    from,
    Number(open),
    open ? 0.78 : 0.88,
    open ? 210 : 240,
    velocity,
    (value) => paintShell(frame, value)
  );
}

export function swipeAxis(dx: number, dy: number, compact: boolean) {
  if (compact && dy > 0) {
    if (Math.abs(dx) >= 8 && dy <= Math.abs(dx) * 1.75) return 'x';
    if (dy >= 16 && dy > Math.abs(dx) * 1.75) return 'y';
  } else if (Math.max(Math.abs(dx), Math.abs(dy)) >= 8) {
    return Math.abs(dy) <= Math.abs(dx) * 1.35 ? 'x' : 'y';
  }
  return undefined;
}
