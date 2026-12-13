import { component$, useSignal, useVisibleTask$, $ } from '@qwik.dev/core';
import { IslandPreview, PreviewIcon } from './IslandPreview';
import type { PortableCustomIsland } from '~/util/presets';
type HeroMode = 'music' | 'live' | 'flashlight' | 'custom';

interface DemoTrack {
  title: string;
  artist: string;
  bpm: number;
  accent: string;
  artBg: string;

  progress: number;
  duration: number;
}

const DEMO_TRACKS: DemoTrack[] = [
  {
    title: 'Midnight City',
    artist: 'M83',
    bpm: 105,
    accent: '#88c0dd',
    artBg:
      'url(https://is1-ssl.mzstatic.com/image/thumb/Music221/v4/73/c6/ed/73c6edb3-924c-27f0-28f8-1470906d6780/cover.jpg/250x250bb.jpg)',
    progress: 0.44,
    duration: 244,
  },
  {
    title: 'Starboy',
    artist: 'The Weeknd',
    bpm: 186,
    accent: '#fe5261',
    artBg:
      'url(https://is1-ssl.mzstatic.com/image/thumb/Music115/v4/b5/92/bb/b592bb72-52e3-e756-9b26-9f56d08f47ab/16UMGIM67864.rgb.jpg/250x250bb.jpg)',
    progress: 0.62,
    duration: 230,
  },
  {
    title: 'Resonance',
    artist: 'HOME',
    bpm: 100,
    accent: '#ffb057',
    artBg:
      'url(https://is1-ssl.mzstatic.com/image/thumb/Music211/v4/4f/13/65/4f1365b0-e97c-c469-c438-2f7d8f204355/872133025584_cover.jpg/250x250bb.jpg)',
    progress: 0.31,
    duration: 212,
  },
];

const PLAYBACK_SPEEDS = [0.75, 1, 1.25, 1.5, 1.75, 2];

const WAVE_BARS = [
  { height: 7, delay: '0ms' },
  { height: 14, delay: '-180ms' },
  { height: 18, delay: '-360ms' },
  { height: 11, delay: '-120ms' },
  { height: 15, delay: '-290ms' },
];

const HERO_MODES: ReadonlyArray<{ id: HeroMode; label: string }> = [
  { id: 'music', label: 'Music' },
  { id: 'live', label: 'Live Activity' },
  { id: 'flashlight', label: 'Flashlight' },
  { id: 'custom', label: 'Custom Island' },
];

const HeroWaveBars = component$<{ paused: boolean }>(({ paused }) => (
  <span
    class={{
      'hero-wave': true,
      'hero-wave-paused': paused,
    }}
    aria-hidden="true"
  >
    {WAVE_BARS.map((bar, i) => (
      <span
        key={i}
        style={{
          height: bar.height + 'px',
          animationDelay: bar.delay,
        }}
      />
    ))}
  </span>
));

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

const TrackArt = component$<{
  progress: number;
  compact?: boolean;
  nextArt: string;
}>(({ progress, compact, nextArt }) => (
  <span
    class={compact ? 'track-art compact-art' : 'track-art'}
    aria-hidden="true"
  >
    <span class="track-lane art-lane">
      <span class="previous-art">
        <PreviewIcon icon="PREVIOUS" size={compact ? 14 : 32} />
      </span>
      <span class="art-pane" />
      <span class="art-pane" style={{ '--hero-art-bg': nextArt }} />
    </span>
    <svg class="art-ring" viewBox="0 0 100 100" preserveAspectRatio="none">
      <rect
        x="2"
        y="2"
        width="96"
        height="96"
        rx="20"
        fill="none"
        stroke="white"
        opacity=".26"
        stroke-width="2.5"
      />
      <rect
        x="2"
        y="2"
        width="96"
        height="96"
        rx="20"
        fill="none"
        stroke="var(--hero-accent)"
        stroke-width="2.5"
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
  const gestureStart = useSignal<{ x: number; y: number; time: number }>();
  const horizontal = useSignal(false);
  const gestureEpoch = useSignal(0);
  const track = DEMO_TRACKS[trackIndex.value];
  const next = DEMO_TRACKS[(trackIndex.value + 1) % DEMO_TRACKS.length];
  const skip = $((direction: number) => {
    trackIndex.value =
      (trackIndex.value + direction + DEMO_TRACKS.length) % DEMO_TRACKS.length;
    progress.value = DEMO_TRACKS[trackIndex.value].progress;
  });
  // Start the demo clock only after the phone is visible, and stop it when it leaves view.
  // eslint-disable-next-line qwik/no-use-visible-task
  useVisibleTask$(({ track: watch, cleanup }) => {
    const mode = watch(() => activeMode.value);
    const playing = watch(() => isPlaying.value);
    const el = stage.value;
    if (mode !== 'music' || !playing || !el) return;
    let timer: number | undefined;
    const stop = () => {
      window.clearInterval(timer);
      timer = undefined;
    };
    const observer = new IntersectionObserver(([entry]) => {
      stop();
      if (!entry.isIntersecting) return;
      timer = window.setInterval(() => {
        if (document.hidden) return;
        const current = DEMO_TRACKS[trackIndex.value];
        progress.value = Math.min(
          1,
          progress.value + speed.value / current.duration
        );
        if (progress.value === 1) {
          trackIndex.value = (trackIndex.value + 1) % DEMO_TRACKS.length;
          progress.value = 0;
        }
      }, 1000);
    });
    observer.observe(el);
    cleanup(() => {
      stop();
      observer.disconnect();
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
    <div class="flex min-w-0 flex-col items-center gap-4">
      <div class="hero-phone-frame w-full max-w-sm">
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
            data-expanded={String(expanded.value)}
            data-actions={String(showActions.value)}
            style={{
              '--hero-accent':
                mode === 'live'
                  ? '#0f9d58'
                  : mode === 'music'
                    ? track.accent
                    : '#fff',
              '--hero-art-bg': track.artBg,
              '--torch-glow': torchOn.value ? 0.08 + fraction * 0.18 : 0,
            }}
            onPointerDown$={(e, el) => {
              if (!e.isPrimary || e.button !== 0) return;
              gestureEpoch.value++;
              for (const lane of el.querySelectorAll('.track-lane')) {
                for (const animation of lane.getAnimations())
                  animation.cancel();
              }
              el.style.removeProperty('--pull');
              gestureStart.value = undefined;
              if (
                (e.target as Element).closest('button:not(.shell-toggle),input')
              )
                return;
              horizontal.value = false;
              gestureStart.value = {
                x: e.clientX,
                y: e.clientY,
                time: e.timeStamp,
              };
              const target = e.target as Element;
              if (
                target instanceof HTMLElement &&
                e.pointerType === 'mouse' &&
                e.buttons
              )
                target.setPointerCapture(e.pointerId);
            }}
            onPointerMove$={(e, el) => {
              const start = gestureStart.value;
              if (!start || !e.isPrimary) return;
              const dx = e.clientX - start.x;
              if (mode !== 'music') return;
              if (
                !horizontal.value &&
                Math.abs(dx) > 6 &&
                Math.abs(dx) > Math.abs(e.clientY - start.y)
              )
                horizontal.value = true;
              if (horizontal.value)
                el.style.setProperty(
                  '--pull',
                  Math.max(-100, Math.min(100, dx)) + '%'
                );
            }}
            onPointerCancel$={(_, el) => {
              el.style.removeProperty('--pull');
              gestureStart.value = undefined;
            }}
            onPointerUp$={async (e, el) => {
              const start = gestureStart.value;
              gestureStart.value = undefined;
              if (!start || !e.isPrimary) return;
              const dx = e.clientX - start.x,
                dy = e.clientY - start.y;
              const isHorizontal =
                horizontal.value || Math.abs(dx) > Math.abs(dy);
              if (mode === 'music' && isHorizontal && Math.abs(dx) > 6) {
                const commit = Math.abs(dx) >= 32;
                const from = Math.min(1, Math.max(-1, dx / 100));
                const to = commit ? Math.sign(dx) : 0;
                const speed =
                  Math.abs(dx) / Math.max(1, e.timeStamp - start.time);
                const ms = Math.min(
                  220,
                  Math.max(
                    65,
                    (Math.abs(to - from) * 100) / Math.max(0.3, speed)
                  )
                );
                const animate = !window.matchMedia(
                  '(prefers-reduced-motion: reduce)'
                ).matches;
                const epoch = gestureEpoch.value;
                if (animate) {
                  const frames = [from, to].map((offset) => ({
                    transform: 'translateX(' + (offset - 1) * 100 + '%)',
                  }));
                  await Promise.all(
                    Array.from(el.querySelectorAll('.track-lane'), (lane) =>
                      lane
                        .animate(frames, {
                          duration: ms,
                          easing: 'ease-out',
                          fill: 'forwards',
                        })
                        .finished.catch(() => {})
                    )
                  );
                }
                if (epoch !== gestureEpoch.value || el.dataset.mode !== 'music')
                  return;
                if (commit) await skip(dx < 0 ? 1 : -1);
                el.style.removeProperty('--pull');
                for (const lane of el.querySelectorAll('.track-lane'))
                  for (const animation of lane.getAnimations())
                    animation.cancel();
                return;
              }
              el.style.removeProperty('--pull');
              if (Math.max(Math.abs(dx), Math.abs(dy)) < 24) {
                await toggle();
                return;
              }
              if (Math.abs(dy) > Math.abs(dx)) {
                if (
                  dy > 0 &&
                  expanded.value &&
                  mode === 'live' &&
                  !navEnded.value
                )
                  showActions.value = true;
                else {
                  expanded.value = dy > 0;
                  showActions.value = false;
                }
              }
            }}
          >
            <button
              type="button"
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
            {mode !== 'custom' && (
              <>
                {expanded.value && (
                  <div class="preview-cover" aria-hidden="true" />
                )}
                <span class="preview-camera" aria-hidden="true" />
              </>
            )}
            {mode === 'custom' && (
              <div class="hero-custom">
                <IslandPreview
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
                  mode={expanded.value ? 'expanded' : 'compact'}
                  onAction$={(label) => {
                    customStatus.value =
                      label === 'Mark read' ? 'Marked as read' : 'Reply opened';
                  }}
                />
              </div>
            )}

            {mode === 'music' &&
              (expanded.value ? (
                <>
                  <div class="hero-music-bg" />
                  <div class="hero-player">
                    <span class="bpm-chip">
                      <PreviewIcon icon="SPEED" size={13} />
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
                            <div aria-hidden="true">
                              <div class="track-title">Previous track</div>
                            </div>
                            <div>
                              <div class="track-title">{track.title}</div>
                              <div class="track-artist">{track.artist}</div>
                            </div>
                            <div aria-hidden="true">
                              <div class="track-title">{next.title}</div>
                              <div class="track-artist">{next.artist}</div>
                            </div>
                          </div>
                        </div>
                        <div class="output-chip">
                          <PreviewIcon icon="BLUETOOTH" size={12} />
                          Pixel Buds Pro
                        </div>
                      </div>
                      <HeroWaveBars paused={!isPlaying.value} />
                    </div>
                    <div class="player-progress-row">
                      <div class="player-progress">
                        <div
                          class="progress-track"
                          style={{ left: progress.value * 100 + '%' }}
                        />
                        <div
                          class="progress-fill"
                          style={{ width: progress.value * 100 + '%' }}
                        >
                          {isPlaying.value ? (
                            <svg
                              width="360"
                              height="12"
                              class="hero-wavy-playing"
                              aria-hidden="true"
                            >
                              <path
                                d={'M-20 6 ' + 'q5 -6 10 0t10 0 '.repeat(20)}
                                fill="none"
                                stroke="currentColor"
                                stroke-width="3"
                              />
                            </svg>
                          ) : (
                            <span class="block h-[3px] w-full bg-current" />
                          )}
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
                        class="speed-chip"
                        type="button"
                        aria-label={'Playback speed, ' + speed.value + ' times'}
                        onClick$={() => {
                          speed.value =
                            PLAYBACK_SPEEDS[
                              (PLAYBACK_SPEEDS.indexOf(speed.value) + 1) %
                                PLAYBACK_SPEEDS.length
                            ];
                        }}
                      >
                        {speed.value}×
                      </button>
                    </div>
                    <div class="player-controls">
                      <button
                        type="button"
                        aria-label="Previous track"
                        onClick$={() => skip(-1)}
                      >
                        <PreviewIcon icon="PREVIOUS" size={24} />
                      </button>
                      <button
                        class="play-button"
                        type="button"
                        aria-label={isPlaying.value ? 'Pause' : 'Play'}
                        onClick$={() => {
                          isPlaying.value = !isPlaying.value;
                        }}
                      >
                        <PreviewIcon
                          icon={isPlaying.value ? 'PAUSE' : 'PLAY'}
                          size={28}
                        />
                      </button>
                      <button
                        type="button"
                        aria-label="Next track"
                        onClick$={() => skip(1)}
                      >
                        <PreviewIcon icon="NEXT" size={24} />
                      </button>
                    </div>
                  </div>
                </>
              ) : (
                <div class="hero-wings">
                  <TrackArt
                    nextArt={next.artBg}
                    progress={progress.value}
                    compact
                  />
                  <HeroWaveBars paused={!isPlaying.value} />
                </div>
              ))}

            {mode === 'live' &&
              (expanded.value ? (
                <div class="hero-trip">
                  <div class="trip-header">
                    <span class="trip-icon">
                      <PreviewIcon icon="NAVIGATION" size={34} />
                    </span>
                    <div>
                      <strong>
                        {navEnded.value
                          ? 'Trip ended'
                          : 'Turn right on Main St'}
                      </strong>
                      <small>Maps</small>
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
                  {showActions.value && !navEnded.value && (
                    <button
                      type="button"
                      class="trip-action"
                      onClick$={() => {
                        navEnded.value = true;
                        showActions.value = false;
                      }}
                    >
                      End trip
                    </button>
                  )}
                </div>
              ) : (
                <div class="hero-wings">
                  <PreviewIcon icon="NAVIGATION" size={18} />
                  <strong>{navEnded.value ? 'Ended' : '15 min'}</strong>
                </div>
              ))}

            {mode === 'flashlight' &&
              (expanded.value ? (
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
                              ? '#0005'
                              : '#fff4',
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
                    onClick$={() => {
                      torchOn.value = !torchOn.value;
                    }}
                  >
                    <TorchProgressRing
                      size={42}
                      radius={18}
                      strokeWidth={3}
                      trackColor="#ffffff38"
                      fraction={torchPercent / 100}
                      class="absolute"
                    />
                    <PreviewIcon
                      icon={torchOn.value ? 'FLASHLIGHT' : 'FLASHLIGHT_OFF'}
                      size={22}
                    />
                  </button>
                </div>
              ) : (
                <div class="hero-wings">
                  <PreviewIcon icon="FLASHLIGHT" size={18} />
                  <span class="compact-ring">
                    <TorchProgressRing
                      size={22}
                      radius={9.5}
                      strokeWidth={2}
                      trackColor="#fff4"
                      fraction={torchPercent / 100}
                    />
                    <b>{torchPercent}</b>
                  </span>
                </div>
              ))}
          </div>

          {mode === 'music' && expanded.value && (
            <button
              type="button"
              class="hero-up-next"
              aria-label={'Play next track, ' + next.title}
              onClick$={() => skip(1)}
              style={{
                '--hero-art-bg': next.artBg,
                '--hero-accent': next.accent,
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
      </div>
      <div class="flex flex-wrap justify-center gap-1.5">
        {HERO_MODES.map((m) => (
          <button
            key={m.id}
            type="button"
            aria-pressed={mode === m.id}
            class={['lum-btn text-xs', mode === m.id && 'lum-bg-lum-accent']}
            onClick$={() => {
              activeMode.value = m.id;
              showActions.value = false;
            }}
          >
            {m.label}
          </button>
        ))}
        <button
          type="button"
          class="lum-btn text-xs"
          aria-expanded={expanded.value}
          onClick$={toggle}
        >
          {expanded.value ? 'Minimize' : 'Expand'}
        </button>
        {mode === 'live' && expanded.value && (
          <button
            type="button"
            class="lum-btn text-xs"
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
      </div>
    </div>
  );
});
