import midnightCityArt from '~/assets/music/midnight-city.jpg';
import starboyArt from '~/assets/music/starboy.jpg';
import resonanceArt from '~/assets/music/resonance.jpg';
import { PreviewMorph } from './PreviewMorph';
import { bindPreviewGestures } from '~/util/previewGestures';
import { clamp, settle } from '~/util/previewMotion';
import { beatPulse, waveBands, waveStiffness } from '~/util/previewVisualizer';
import Flashlight from 'lucide-icons-qwik/icons/Flashlight';
import Layers from 'lucide-icons-qwik/icons/Layers';
import Maximize2 from 'lucide-icons-qwik/icons/Maximize2';
import Minimize2 from 'lucide-icons-qwik/icons/Minimize2';
import Music from 'lucide-icons-qwik/icons/Music';
import Navigation from 'lucide-icons-qwik/icons/Navigation';
import {
  component$,
  Slot,
  useId,
  useSignal,
  useVisibleTask$,
  $,
} from '@qwik.dev/core';
import { CompactPreset, ExpandedPreset, PreviewIcon } from './IslandPreview';
import type { PortableCustomIsland } from '~/util/presets';

interface DemoTrack {
  title: string;
  artist: string;
  bpm: number;
  accent: string;
  secondary: string;
  artBg: string;

  progress: number;
  duration: number;
}

// Colors sampled by Android's DominantColorExtractor from these same covers.
const DEMO_TRACKS: DemoTrack[] = [
  {
    title: 'Midnight City',
    artist: 'M83',
    bpm: 105,
    accent: '#8c4665',
    secondary: '#8c273b',
    artBg: `url("${midnightCityArt}")`,
    progress: 0.44,
    duration: 244,
  },
  {
    title: 'Starboy',
    artist: 'The Weeknd',
    bpm: 186,
    accent: '#e5c240',
    secondary: '#c33665',
    artBg: `url("${starboyArt}")`,
    progress: 0.62,
    duration: 230,
  },
  {
    title: 'Resonance',
    artist: 'HOME',
    bpm: 100,
    accent: '#d5d5d5',
    secondary: '#b2b2b2',
    artBg: `url("${resonanceArt}")`,
    progress: 0.31,
    duration: 212,
  },
];

const PLAYBACK_SPEEDS = [0.75, 1, 1.25, 1.5, 1.75, 2];

const HERO_MODES = [
  { id: 'music', label: 'Music', icon: Music },
  { id: 'live', label: 'Live Activity', icon: Navigation },
  { id: 'flashlight', label: 'Flashlight', icon: Flashlight },
  { id: 'custom', label: 'Custom Island', icon: Layers },
] as const;
type HeroMode = (typeof HERO_MODES)[number]['id'];

// The compact wing is a measurement target. The same SVG travels all the
// way to the expanded header, so no second waveform can show through.
const HeroWaveBars = component$<{ paused: boolean }>((props) => {
  const gradient = useId();
  const wave = useSignal<HTMLElement>();
  // Preserve each spring's velocity when play/pause reverses mid-transition.
  // oxlint-disable-next-line qwik/no-use-visible-task
  useVisibleTask$(({ track }) => {
    const playing = track(() => !props.paused);
    const element = wave.value!;
    element.querySelectorAll('rect').forEach((bar, i) => {
      const power = bar.style.getPropertyValue('--power');
      settle(
        element,
        'band-' + i,
        power ? Number(power) : Number(playing),
        Number(playing),
        playing ? waveBands[i].damping : 1,
        waveStiffness,
        undefined,
        (v) => bar.style.setProperty('--power', String(Math.max(0, v)))
      );
    });
  });
  return (
    <span class="hero-wave" data-anchor="wave" ref={wave} aria-hidden="true">
      <svg width="19" height="20" viewBox="0 0 19 20">
        <defs>
          <linearGradient
            id={gradient}
            gradientUnits="userSpaceOnUse"
            x1="-0.25"
            y1="19.75"
            x2="19.25"
            y2="0.25"
          >
            <stop offset="0" />
            <stop offset="1" />
          </linearGradient>
        </defs>
        <g fill={'url(#' + gradient + ')'}>
          {waveBands.map((band, i) => (
            <rect
              key={i}
              x={i * 4.2}
              width="2.2"
              rx="1.1"
              style={{
                '--low': band.low,
                '--high': band.high,
                '--period': band.period + 'ms',
              }}
            />
          ))}
        </g>
      </svg>
    </span>
  );
});

const TorchProgressRing = component$<{
  size: number;
  radius: number;
  strokeWidth: number;
  trackColor: string;
  fraction: number;
  class?: string;
}>(({ size, radius, strokeWidth, trackColor, fraction, class: className }) => {
  const center = size / 2;
  const circumference = 2 * Math.PI * radius;
  const dashOffset = circumference * (1 - fraction);
  return (
    <svg
      width={size}
      height={size}
      viewBox={`0 0 ${size} ${size}`}
      class={['-rotate-90', className]}
      aria-hidden="true"
    >
      <circle
        cx={center}
        cy={center}
        r={radius}
        fill="none"
        stroke={trackColor}
        stroke-width={strokeWidth}
      />
      <circle
        cx={center}
        cy={center}
        r={radius}
        fill="none"
        stroke="#ffffff"
        stroke-width={strokeWidth}
        stroke-linecap="round"
        stroke-dasharray={`${circumference}`}
        stroke-dashoffset={`${dashOffset}`}
      />
    </svg>
  );
});

const emptyWing = { width: 44, height: 44, paddingX: 8, paddingY: 8 };
const demoNotification: PortableCustomIsland = {
  name: 'Discord',
  visibility: 'CONDITIONAL',
  condition: 'NOTIFICATION',
  tapAction: 'EXPAND',
  notificationRule: {
    package: 'com.discord',
    channel: '',
    title: '',
    text: '',
    matchChannel: false,
  },
  LEFT: { ...emptyWing, image: 'NOTIFICATION_ICON' },
  RIGHT: { ...emptyWing, text: '#general' },
  EXPANDED_LEFT: { ...emptyWing, image: 'NOTIFICATION_ICON' },
  EXPANDED_RIGHT: emptyWing,
  MAIN: {
    ...emptyWing,
    width: 300,
    autoWidth: false,
    paddingX: 16,
    paddingY: 12,
  },
  backgroundStyle: 'BLENDED',
  components: [
    {
      kind: 'TEXT',
      text: 'Discord · #general',
      height: 24,
      textStyle: {
        size: 16,
        colorMode: 'CUSTOM',
        rgb: 0xffffff,
        bold: true,
        italic: false,
        underline: false,
        alignment: 'START',
      },
    },
    { kind: 'TEXT', text: 'New custom island preset shared', height: 24 },
    {
      kind: 'BUTTONS',
      height: 44,
      buttonStyle: {
        playBackground: true,
        playAccent: false,
        skipBackground: true,
        radius: 20,
        connected: false,
      },
    },
  ],
};

// The Android ring starts at the top center and runs clockwise around Material's rounded square.
const ringPath =
  'M50 1.1 H70.5 A28.4 28.4 0 0 1 98.9 29.5 V70.5 A28.4 28.4 0 0 1 70.5 98.9 H29.5 A28.4 28.4 0 0 1 1.1 70.5 V29.5 A28.4 28.4 0 0 1 29.5 1.1 Z';

const TrackArt = component$<{
  progress: number;
  compact?: boolean;
  nextArt: string;
}>(({ progress, compact, nextArt }) => (
  <span
    class={compact ? 'track-art compact-art' : 'track-art'}
    aria-hidden="true"
    data-anchor="art"
  >
    <span class="art-crop">
      <span class="track-lane art-lane">
        <span class="previous-art">
          <PreviewIcon icon="PREVIOUS" size={compact ? 14 : 32} />
        </span>
        <span class="art-pane" />
        <span class="art-pane" style={{ '--hero-art-bg': nextArt }} />
      </span>
    </span>
    <svg class="art-ring" viewBox="0 0 100 100" preserveAspectRatio="none">
      <path d={ringPath} fill="none" stroke="white" opacity=".28" />
      <path
        d={ringPath}
        fill="none"
        stroke="var(--hero-accent)"
        pathLength="100"
        stroke-dasharray={progress * 100 + ' 100'}
        stroke-linecap="round"
      />
    </svg>
  </span>
));

export const HeroIslandDemo = component$(() => {
  const activeMode = useSignal<HeroMode>('music');
  const expanded = useSignal(true);
  const trackIndex = useSignal(0);
  const isPlaying = useSignal(true);
  const progress = useSignal(DEMO_TRACKS[0].progress);
  const speed = useSignal(1);
  const stage = useSignal<HTMLElement>();
  const torchOn = useSignal(true);
  const torchLevel = useSignal(4);
  const showActions = useSignal(false);
  const navEnded = useSignal(false);
  const customStatus = useSignal('');
  const track = DEMO_TRACKS[trackIndex.value];
  const next = DEMO_TRACKS[(trackIndex.value + 1) % DEMO_TRACKS.length];
  const skip = $((direction: number) => {
    trackIndex.value =
      (trackIndex.value + direction + DEMO_TRACKS.length) % DEMO_TRACKS.length;
    progress.value = DEMO_TRACKS[trackIndex.value].progress;
  });
  // Pointer capture and per-frame updates stay synchronous throughout a drag.
  // eslint-disable-next-line qwik/no-use-visible-task
  useVisibleTask$(({ cleanup }) => {
    const surface = stage.value!.querySelector<HTMLElement>('.hero-surface')!;
    cleanup(
      bindPreviewGestures(surface, {
        setOpen(open) {
          expanded.value = open;
          showActions.value = false;
        },
        setActions(open) {
          showActions.value = open;
        },
        skip(direction) {
          void skip(direction);
        },
        changeBrightness(steps) {
          torchOn.value = true;
          torchLevel.value = clamp(torchLevel.value + steps, 1, 5);
        },
      })
    );
  });
  // Use the app's marquee speed, gap and delays, measuring only the final text lane.
  // oxlint-disable-next-line qwik/no-use-visible-task
  useVisibleTask$(({ track: watch, cleanup }) => {
    const mode = watch(() => activeMode.value);
    const open = watch(() => expanded.value);
    watch(() => trackIndex.value);
    if (!open || mode !== 'music') return;
    const label = stage.value?.querySelector<HTMLElement>('.marquee-text');
    if (!label || window.matchMedia('(prefers-reduced-motion: reduce)').matches)
      return;
    const lane = label.parentElement!;
    let animation: Animation | undefined;
    const observer = new ResizeObserver(() => {
      animation?.cancel();
      const overflow = label.offsetWidth > lane.clientWidth;
      lane.toggleAttribute('data-scroll', overflow);
      if (!overflow) return;
      const distance = label.offsetWidth + 24;
      const duration = (distance / 30) * 1000;
      animation = label.animate(
        [
          { transform: 'translateX(0)' },
          {
            transform: 'translateX(-' + distance + 'px)',
            offset: duration / (duration + 1200),
          },
          { transform: 'translateX(-' + distance + 'px)' },
        ],
        { duration: duration + 1200, delay: 1000, iterations: Infinity }
      );
    });
    observer.observe(lane);
    observer.observe(label);
    cleanup(() => {
      observer.disconnect();
      animation?.cancel();
      lane.removeAttribute('data-scroll');
    });
  });
  // Start the demo clock only after the phone is visible, and stop it when it leaves view.
  // eslint-disable-next-line qwik/no-use-visible-task
  useVisibleTask$(({ track: watch, cleanup }) => {
    const mode = watch(() => activeMode.value);
    const playing = watch(() => isPlaying.value);
    const el = stage.value;
    if (mode !== 'music' || !playing || !el) return;
    const motion = window.matchMedia('(prefers-reduced-motion: reduce)');
    let frame = 0;
    let timer = 0;
    let visible = false;
    let last = 0;
    let seconds = 0;
    let published = -1;
    let index = -1;
    const tick = () => {
      const now = performance.now();
      const current = DEMO_TRACKS[trackIndex.value];
      if (index !== trackIndex.value || published !== progress.value) {
        // A seek or track change resets the beat at its new playhead.
        index = trackIndex.value;
        published = progress.value;
        seconds = published * current.duration;
      } else {
        seconds += ((now - last) / 1000) * speed.value;
      }
      last = now;
      if (seconds >= current.duration) {
        trackIndex.value = (index + 1) % DEMO_TRACKS.length;
        progress.value = 0;
      } else if (seconds - published * current.duration >= 0.25) {
        published = seconds / current.duration;
        progress.value = published;
      }
      if (!motion.matches) {
        el.style.setProperty(
          '--pulse',
          String(beatPulse(seconds, current.bpm))
        );
        frame = requestAnimationFrame(tick);
      }
    };
    const stop = () => {
      cancelAnimationFrame(frame);
      window.clearInterval(timer);
      el.style.removeProperty('--pulse');
      el.toggleAttribute('data-idle', true);
    };
    const sync = () => {
      stop();
      if (!visible || document.hidden) return;
      last = performance.now();
      el.removeAttribute('data-idle');
      tick();
      if (motion.matches) timer = window.setInterval(tick, 1000);
    };
    const observer = new IntersectionObserver(([entry]) => {
      visible = entry.isIntersecting;
      sync();
    });
    observer.observe(el);
    motion.addEventListener('change', sync);
    document.addEventListener('visibilitychange', sync);
    cleanup(() => {
      stop();
      observer.disconnect();
      motion.removeEventListener('change', sync);
      document.removeEventListener('visibilitychange', sync);
    });
  });
  const toggle = $(() => {
    expanded.value = !expanded.value;
    showActions.value = false;
  });
  const fraction = torchLevel.value / 5;
  const torchPercent = torchOn.value ? Math.round(fraction * 100) : 0;
  const mode = activeMode.value;

  return (
    <div class="hero-device">
      <div class="hero-phone-frame">
        <div ref={stage} class="hero-island-stage">
          <div class="hero-status-bar" aria-hidden="true">
            <span>9:41</span>
            <svg width="44" height="14" viewBox="0 0 44 14" fill="currentColor">
              <path d="M0 4Q6 -1 12 4L6 12ZM14 12 25 1v11ZM31 3h3V1h4v2h3v10H31Z" />
            </svg>
          </div>
          <div
            class="hero-surface"
            data-mode={mode}
            data-track={trackIndex.value}
            data-ended={String(navEnded.value)}
            data-paused={String(!isPlaying.value)}
            data-expanded={String(expanded.value)}
            data-actions={String(showActions.value)}
            style={{
              '--hero-accent':
                mode === 'live'
                  ? '#b2c5ff'
                  : mode === 'music'
                    ? track.accent
                    : '#fff',
              '--hero-secondary': track.secondary,
              '--hero-art-bg': track.artBg,
              '--torch-glow': torchOn.value ? 0.08 + fraction * 0.18 : 0,
            }}
          >
            <PreviewMorph open={expanded.value} identity={mode}>
              <button
                type="button"
                q:slot="hit"
                class="shell-toggle"
                aria-label={
                  (expanded.value ? 'Minimize ' : 'Expand ') +
                  mode +
                  ' island preview'
                }
                aria-expanded={expanded.value}
                onClick$={(e) => {
                  // Pointer taps and swipes are resolved together on release.
                  if (e.detail === 0) return toggle();
                }}
              />
              <div q:slot="compact" class="hero-compact-end">
                {mode === 'music' && (
                  <div class="hero-wings">
                    <TrackArt
                      nextArt={next.artBg}
                      progress={progress.value}
                      compact
                    />
                    <span
                      class="hero-wave"
                      data-anchor="wave"
                      aria-hidden="true"
                    />
                  </div>
                )}
                {mode === 'live' && (
                  <div class="hero-wings">
                    <span data-anchor="nav">
                      <PreviewIcon icon="NAVIGATION" size={18} />
                    </span>
                    <strong>{navEnded.value ? 'Ended' : '15m'}</strong>
                  </div>
                )}
                {mode === 'flashlight' && (
                  <div class="hero-wings">
                    <span data-anchor="torch">
                      <PreviewIcon icon="FLASHLIGHT" size={18} />
                    </span>
                    <span class="compact-ring" data-anchor="strength">
                      <TorchProgressRing
                        size={18}
                        radius={8}
                        strokeWidth={2}
                        trackColor="#fff4"
                        fraction={torchPercent / 100}
                      />
                      <b>{torchPercent}</b>
                    </span>
                  </div>
                )}
                {mode === 'custom' && (
                  <CompactPreset island={demoNotification} />
                )}
              </div>
              <div q:slot="expanded" class="hero-expanded-end">
                <div class="preview-cover" aria-hidden="true" />
                {mode === 'music' && (
                  <>
                    <div class="hero-music-bg" aria-hidden="true">
                      {DEMO_TRACKS.map((item, i) => (
                        <span
                          key={item.title}
                          data-current={String(i === trackIndex.value)}
                          style={{ '--hero-art-bg': item.artBg }}
                        />
                      ))}
                    </div>
                    <div class="hero-player">
                      <span class="bpm-chip">
                        <PreviewIcon icon="SPEED" size={12} />
                        {track.bpm} BPM
                      </span>
                      <div class="player-header">
                        <TrackArt
                          nextArt={next.artBg}
                          progress={progress.value}
                        />
                        <div class="min-w-0 flex-1">
                          <div class="overflow-hidden">
                            <div class="track-lane">
                              <div aria-hidden="true" class="previous-info">
                                <PreviewIcon icon="PREVIOUS" size={26} />
                              </div>
                              <div>
                                <div class="track-title">
                                  <span
                                    class="marquee-text"
                                    data-text={track.title}
                                  >
                                    {track.title}
                                  </span>
                                </div>
                                <div class="track-artist">{track.artist}</div>
                              </div>
                              <div aria-hidden="true">
                                <div class="track-title">
                                  <span>{next.title}</span>
                                </div>
                                <div class="track-artist">{next.artist}</div>
                              </div>
                            </div>
                          </div>
                          <div class="output-chip">
                            <PreviewIcon icon="PHONE" size={14} />
                            <span>This phone</span>
                          </div>
                        </div>
                        <div class="player-controls">
                          <HeroWaveBars paused={!isPlaying.value} />
                          <button
                            class="play-button"
                            type="button"
                            aria-label={isPlaying.value ? 'Pause' : 'Play'}
                            onClick$={() => {
                              isPlaying.value = !isPlaying.value;
                            }}
                          >
                            <span>
                              <PreviewIcon
                                icon={isPlaying.value ? 'PAUSE' : 'PLAY'}
                                size={26}
                              />
                            </span>
                          </button>
                        </div>
                      </div>
                      <div class="player-progress-row">
                        <button
                          type="button"
                          aria-label="Previous track"
                          data-skip="-1"
                        >
                          <PreviewIcon icon="PREVIOUS" size={24} />
                        </button>
                        <div class="player-progress">
                          <div
                            class="progress-track"
                            style={{ left: progress.value * 100 + '%' }}
                          />
                          <div
                            class="progress-fill"
                            style={{ width: progress.value * 100 + '%' }}
                          >
                            <svg width="360" height="12" aria-hidden="true">
                              <path
                                d={'M2 6 ' + 'q6 4 12 0t12 0 '.repeat(18)}
                                pathLength="432"
                                fill="none"
                                stroke="currentColor"
                                stroke-width="4"
                                stroke-linecap="round"
                                vector-effect="non-scaling-stroke"
                              />
                            </svg>
                          </div>
                          <input
                            aria-label="Track position"
                            type="range"
                            min={0}
                            max={100}
                            step={1}
                            value={Math.round(progress.value * 100)}
                            onInput$={(_, el) => {
                              progress.value = el.valueAsNumber / 100;
                            }}
                          />
                        </div>
                        <button
                          type="button"
                          aria-label="Next track"
                          data-skip="1"
                        >
                          <PreviewIcon icon="NEXT" size={24} />
                        </button>
                        <button
                          class="speed-chip"
                          data-active={String(speed.value !== 1)}
                          type="button"
                          aria-label={
                            'Playback speed, ' + speed.value + ' times'
                          }
                          onClick$={() => {
                            speed.value =
                              PLAYBACK_SPEEDS[
                                (PLAYBACK_SPEEDS.indexOf(speed.value) + 1) %
                                  PLAYBACK_SPEEDS.length
                              ];
                          }}
                        >
                          {speed.value}x
                        </button>
                      </div>
                    </div>
                  </>
                )}
                {mode === 'live' && (
                  <div class="hero-trip">
                    <div class="trip-header">
                      <span class="trip-icon" data-anchor="nav">
                        <PreviewIcon icon="NAVIGATION" size={44} />
                      </span>
                      <div>
                        <strong>
                          {navEnded.value
                            ? 'Trip ended'
                            : 'Turn right on Main St'}
                        </strong>
                        <small>
                          {navEnded.value
                            ? 'Maps'
                            : '15 min • 4.2 mi • 10:45 AM'}
                        </small>
                      </div>
                    </div>
                    {!navEnded.value && (
                      <div class="trip-metrics">
                        {[
                          ['ETA', '15 min'],
                          ['DISTANCE', '4.2 mi'],
                          ['ARRIVAL', '10:45 AM'],
                        ].map(([label, value]) => (
                          <div key={label}>
                            <small>{label}</small>
                            <b>{value}</b>
                          </div>
                        ))}
                      </div>
                    )}
                    <span class="trip-handle" aria-hidden="true" />
                    {!navEnded.value && (
                      <button
                        type="button"
                        class="trip-action"
                        inert={!showActions.value}
                        aria-hidden={!showActions.value}
                        onClick$={() => {
                          navEnded.value = true;
                          showActions.value = false;
                        }}
                      >
                        End trip
                      </button>
                    )}
                  </div>
                )}
                {mode === 'flashlight' && (
                  <div
                    class="hero-torch"
                    style={{
                      '--beam-top':
                        'calc(' +
                        (1 - fraction) * 100 +
                        '% + ' +
                        (10 * fraction - 20 * (1 - fraction)) +
                        'px)',
                      '--beam-width': 42 + 68 * fraction + 'px',
                      '--beam-opacity': torchOn.value ? 1 : 0.06,
                    }}
                  >
                    <div class="beam-field">
                      <div class="beam-cone" />
                      {[1, 2, 3].map((tick) => (
                        <i
                          key={tick}
                          class="beam-tick"
                          style={{
                            bottom:
                              'calc(' +
                              tick * 25 +
                              '% + ' +
                              (20 - (30 * tick) / 4) +
                              'px)',
                            background:
                              torchOn.value && tick / 4 <= fraction
                                ? '#00000047'
                                : '#ffffff38',
                          }}
                        />
                      ))}
                      <div class="beam-handle" />
                      <input
                        class="hero-beam-slider"
                        type="range"
                        min={1}
                        max={5}
                        value={torchLevel.value}
                        aria-label="Flashlight brightness"
                        aria-valuetext={torchPercent + '%'}
                        onInput$={(_, el) => {
                          torchLevel.value = el.valueAsNumber;
                          torchOn.value = true;
                        }}
                      />
                    </div>
                    <button
                      type="button"
                      class="torch-button"
                      aria-label={
                        torchOn.value
                          ? 'Turn off flashlight'
                          : 'Turn on flashlight'
                      }
                      onClick$={(_, button) => {
                        torchOn.value = !torchOn.value;
                        if (
                          !window.matchMedia('(prefers-reduced-motion: reduce)')
                            .matches
                        ) {
                          for (const animation of button.getAnimations())
                            animation.cancel();
                          button.animate(
                            [
                              { transform: 'scale(1)' },
                              { transform: 'scale(1.18)', offset: 0.24 },
                              { transform: 'scale(.97)', offset: 0.55 },
                              { transform: 'scale(1.008)', offset: 0.76 },
                              { transform: 'scale(1)' },
                            ],
                            { duration: 330, easing: 'ease-in-out' }
                          );
                        }
                      }}
                    >
                      <span class="torch-ring" data-anchor="strength">
                        <TorchProgressRing
                          size={42}
                          radius={19.5}
                          strokeWidth={3}
                          trackColor="#ffffff38"
                          fraction={torchPercent / 100}
                        />
                      </span>
                      <span data-anchor="torch">
                        <PreviewIcon
                          icon={torchOn.value ? 'FLASHLIGHT' : 'FLASHLIGHT_OFF'}
                          size={22}
                        />
                      </span>
                    </button>
                  </div>
                )}
                {mode === 'custom' && (
                  <ExpandedPreset
                    island={
                      customStatus.value
                        ? {
                            ...demoNotification,
                            components: demoNotification.components.map(
                              (item, i) =>
                                i === 1
                                  ? { ...item, text: customStatus.value }
                                  : item
                            ),
                          }
                        : demoNotification
                    }
                    onAction$={(label) => {
                      customStatus.value =
                        label === 'Mark read'
                          ? 'Marked as read'
                          : 'Reply opened';
                    }}
                  />
                )}
              </div>
              <div q:slot="queue" class="queue-reveal">
                {mode === 'music' && (
                  <button
                    type="button"
                    class="hero-up-next"
                    inert={!expanded.value}
                    aria-hidden={!expanded.value}
                    aria-label={'Play next track, ' + next.title}
                    data-skip="1"
                    style={{
                      '--hero-art-bg': next.artBg,
                    }}
                  >
                    <span class="queue-art" />
                    <span class="min-w-0 flex-1">
                      <small>UP NEXT</small>
                      <strong>{next.title}</strong>
                      <span>{next.artist}</span>
                    </span>
                    <PreviewIcon icon="NEXT" size={18} />
                  </button>
                )}
              </div>
            </PreviewMorph>
          </div>
        </div>
        <div
          class="hero-mode-controls"
          role="group"
          aria-label="Island preview"
        >
          {HERO_MODES.map(({ id, label, icon: Icon }) => (
            <button
              key={id}
              type="button"
              aria-pressed={mode === id}
              aria-label={label}
              onClick$={() => {
                activeMode.value = id;
                showActions.value = false;
              }}
            >
              <Icon size={17} aria-hidden="true" />
              {label.split(' ')[0]}
            </button>
          ))}
          <button
            type="button"
            aria-label={expanded.value ? 'Minimize' : 'Expand'}
            title={expanded.value ? 'Minimize' : 'Expand'}
            aria-expanded={expanded.value}
            onClick$={toggle}
          >
            {expanded.value ? <Minimize2 size={18} /> : <Maximize2 size={18} />}
          </button>
        </div>
        {mode === 'live' && expanded.value && (
          <button
            type="button"
            class="lum-btn lum-bg-white/10 mx-auto mt-2 text-xs text-white!"
            onClick$={() => {
              if (navEnded.value) navEnded.value = false;
              else showActions.value = !showActions.value;
            }}
          >
            {navEnded.value
              ? 'Restart trip'
              : showActions.value
                ? 'Hide actions'
                : 'Show actions'}
          </button>
        )}
        <div class="hero-copy">
          <Slot />
        </div>
      </div>
    </div>
  );
});
