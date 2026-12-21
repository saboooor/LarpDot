import { describe, expect, it } from 'vite-plus/test';
import { crossesCamera, springSample, swipeAxis } from './previewMotion';
import { beatPulse, waveBands } from './previewVisualizer';

describe('island motion', () => {
  it('only detours elements whose moving bounds reach the camera', () => {
    const ring = { x: 24, y: 0, width: 18, height: 18 };
    expect(crossesCamera(ring, { x: 0, y: 236, width: 42, height: 42 })).toBe(
      false
    );
    expect(crossesCamera(ring, { ...ring, x: -24 })).toBe(true);
    expect(
      crossesCamera(
        { x: 20, y: 0, width: 16, height: 13.5 },
        { x: 132, y: 30.75, width: 19, height: 20 }
      )
    ).toBe(false);
  });

  it('uses independent Android waveform periods and a separate four-beat pulse', () => {
    expect(waveBands.map((band) => band.period)).toEqual([
      389, 487, 586, 685, 452,
    ]);
    expect(
      [0, 0.5, 1, 1.5, 2].map((seconds) => beatPulse(seconds, 120))
    ).toEqual([1, 0.84, 0.92, 0.84, 1]);
    expect(beatPulse(0.25, 120)).toBeCloseTo(Math.exp(-2.5));
  });

  it('can reverse a spring at its current position and velocity', () => {
    const midway = springSample(0, 1, 2, 0.78, 210, 0.1);
    const reversed = springSample(
      midway.value,
      0,
      midway.velocity,
      0.88,
      240,
      0
    );
    expect(reversed.value).toBeCloseTo(midway.value);
    expect(reversed.velocity).toBeCloseTo(midway.velocity);
    expect(
      springSample(midway.value, 0, midway.velocity, 0.88, 240, 1).value
    ).toBeCloseTo(0, 4);
  });

  it('critically damps dismissal without snapping or overshooting', () => {
    for (const stiffness of [310, 480]) {
      expect(springSample(1, 0, -2, 1, stiffness, 0)).toEqual({
        value: 1,
        velocity: -2,
      });
      const halfway = springSample(1, 0, -2, 1, stiffness, 0.12);
      expect(halfway.value).toBeGreaterThan(0);
      expect(halfway.value).toBeLessThan(1);
      expect(halfway.velocity).toBeLessThan(0);
      expect(springSample(1, 0, -2, 1, stiffness, 1).value).toBeCloseTo(0, 5);
    }
  });

  it('waits for intent before classifying a downward compact drag', () => {
    expect(swipeAxis(5, 10, true)).toBeUndefined();
    expect(swipeAxis(-9, 15, true)).toBe('x');
    expect(swipeAxis(9, 15, true)).toBe('x');
    expect(swipeAxis(5, 18, true)).toBe('y');
    expect(swipeAxis(5, -10, false)).toBe('y');
  });
});
