import { describe, expect, it } from 'vite-plus/test';
import { springSample, swipeAxis } from './previewMotion';

describe('island motion', () => {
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

  it('waits for intent before classifying a downward compact drag', () => {
    expect(swipeAxis(5, 10, true)).toBeUndefined();
    expect(swipeAxis(-9, 15, true)).toBe('x');
    expect(swipeAxis(9, 15, true)).toBe('x');
    expect(swipeAxis(5, 18, true)).toBe('y');
    expect(swipeAxis(5, -10, false)).toBe('y');
  });
});
