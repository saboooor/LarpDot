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
  const displacement = from - to;
  const envelope = Math.exp(-decay * seconds);
  // The app critically damps both dismissal springs.
  if (damping === 1) {
    const drift = (velocity + decay * displacement) * seconds;
    return {
      value: to + (displacement + drift) * envelope,
      velocity: (velocity - decay * drift) * envelope,
    };
  }
  const frequency = Math.sqrt(stiffness - decay * decay);
  const sine = (velocity + decay * displacement) / frequency;
  const angle = frequency * seconds;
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

type Anchor = { x: number; y: number; width: number; height: number };

// The camera is round. A diagonal path can pass underneath it even when the
// two anchors straddle it horizontally. Coordinates are relative to its center.
export function crossesCamera(start: Anchor, end: Anchor, radius = 12) {
  const distance = (t: number) => {
    const mix = (a: number, b: number) => a + (b - a) * t;
    const x = Math.abs(mix(start.x, end.x)) - mix(start.width, end.width) / 2;
    const y = Math.abs(mix(start.y, end.y)) - mix(start.height, end.height) / 2;
    return Math.max(0, x) ** 2 + Math.max(0, y) ** 2;
  };
  // The distance to the interpolating rectangle is convex, as in IslandElementMotion.kt.
  let lo = 0,
    hi = 1;
  for (let i = 0; i < 16; i++) {
    const a = lo + (hi - lo) / 3,
      b = hi - (hi - lo) / 3;
    const da = distance(a),
      db = distance(b);
    if (Math.min(da, db) < radius ** 2) return true;
    if (da <= db) hi = b;
    else lo = a;
  }
  return distance((lo + hi) / 2) < radius ** 2;
}

function phase(p: number, start: number, end: number) {
  const t = clamp((p - start) / (end - start));
  return t * t * (3 - 2 * t);
}

type SpringMotions = Map<string, { frame: number; velocity: number }>;
const running = new WeakMap<HTMLElement, SpringMotions>();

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
  const motions: SpringMotions = running.get(el) ?? new Map();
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

function easeDistance(distance: number, range: number) {
  const t = Math.min(1, distance / range);
  return distance * t * (2 - t);
}

function paintShell(frame: HTMLElement, raw: number) {
  const p = clamp(raw);
  const style = frame.style;
  style.setProperty('--open', String(raw));
  // Ease the last 8% of each end of the shell's travel.
  const edge = Math.min(p, 1 - p);
  const distance = easeDistance(edge, 0.08);
  const overshoot = clamp(raw - 1, 0, 0.16);
  style.setProperty(
    '--overshoot-x',
    String(easeDistance(Math.min(overshoot, 0.045), 0.012) * 0.65)
  );
  style.setProperty(
    '--overshoot-y',
    String(easeDistance(overshoot, 0.02) * 0.62)
  );
  const geometry = p <= 0.5 ? distance : 1 - distance;
  // Carry only the extra compact pixels into expansion, not a percentage of the full card.
  if (style.getPropertyValue('--hold')) {
    for (const [axis, size] of [
      ['x', 'w'],
      ['y', 'h'],
    ]) {
      const compact = parseFloat(style.getPropertyValue('--compact-' + size));
      const expanded = parseFloat(style.getPropertyValue('--expanded-' + size));
      if (compact && expanded) {
        style.setProperty(
          '--press-ratio-' + axis,
          String(compact / (compact + (expanded - compact) * geometry))
        );
      }
    }
  }
  style.setProperty('--geometry', String(geometry));
  style.setProperty('--glide', String(phase(geometry, 0, 1)));
  style.setProperty('--clearance', String(phase(geometry, 0, 0.32)));
  style.setProperty('--after-clearance', String(phase(geometry, 0.32, 1)));
  style.setProperty('--queue-alpha', String(phase(geometry, 0.5, 1)));
  style.setProperty('--background-reveal', String(phase(geometry, 0.08, 0.94)));
}

function paintContent(frame: HTMLElement, raw: number) {
  const style = frame.style;
  style.setProperty('--morph-content', String(raw));
  style.setProperty('--compact-alpha', String(1 - phase(raw, 0.04, 0.54)));
  style.setProperty('--expanded-alpha', String(phase(raw, 0.23, 0.85)));
  style.setProperty('--compact-gather', String(phase(raw, 0, 0.58)));
  style.setProperty('--content-glide', String(phase(raw, 0, 1)));
}

export function paintMorph(frame: HTMLElement, raw: number) {
  const progress = clamp(raw);
  paintContent(frame, progress);
  paintShell(frame, progress);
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
  const content = Number(
    frame.style.getPropertyValue('--morph-content') || from
  );
  settle(
    frame,
    'content',
    content,
    Number(open),
    open ? 0.98 : 1,
    open ? 310 : 480,
    velocity,
    (value) => paintContent(frame, value)
  );
  settle(
    frame,
    'open',
    from,
    Number(open),
    open ? 0.816 : 1,
    open ? 235 : 310,
    velocity,
    (value) => paintShell(frame, value),
    () => {
      frame.style.removeProperty('--hold');
      frame.style.removeProperty('--press-ratio-x');
      frame.style.removeProperty('--press-ratio-y');
    }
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
