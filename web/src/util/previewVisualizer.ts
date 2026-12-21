// MusicWaveform.kt uses LarpMotion's clock for simulated bars, independent of
// the playback clock that drives the button and background pulse.
const motionScale = 0.72;
export const waveBands = Array.from({ length: 5 }, (_, index) => ({
  period: Math.round((540 + ((index * 137) % 460)) * motionScale),
  low: 0.18 + ((index * 0.037) % 0.18),
  high: 0.56 + ((index * 0.173) % 0.44),
  damping: 0.58 + (index / 5) * 0.12,
}));
export const waveStiffness = 400 / motionScale ** 2;

export function beatPulse(seconds: number, bpm: number) {
  const beat = (seconds * bpm) / 60;
  const index = Math.floor(beat);
  const accent = index % 4 === 0 ? 1 : index % 2 === 0 ? 0.92 : 0.84;
  return accent * Math.exp(-5 * (beat - index));
}
