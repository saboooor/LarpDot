import { createSignal } from '@qwik.dev/core';
import { describe, expect, it, vi } from 'vite-plus/test';
import { loadPresetFile } from './presetFile';
import { MAX_IMPORT_BYTES, parseShareJson, PRESET_TYPE } from './presets';

function selection(size = 8) {
  const raw = JSON.stringify({ type: PRESET_TYPE, version: 1, island: {} });
  const file = new File([new Uint8Array(size)], 'layout.json');
  return {
    input: { files: [file], value: file.name },
    read: vi.spyOn(file, 'text'),
    state: {
      requestId: createSignal(1),
      raw: createSignal(raw),
      decoded: createSignal(parseShareJson(raw)),
      parseError: createSignal<string | null>(null),
      canonicalCode: createSignal('previous code'),
      decode: vi.fn<(_text: string) => Promise<void>>().mockResolvedValue(),
    },
  };
}

describe('opening a catalog file', () => {
  it('leaves the current input intact if the picker is canceled', async () => {
    const { state } = selection();
    await loadPresetFile({ files: null, value: '' }, state);
    expect(state.requestId.value).toBe(1);
    expect(state.decoded.value).not.toBeNull();
    expect(state.canonicalCode.value).toBe('previous code');
  });

  it('clears the old result immediately and allows retrying the same file', async () => {
    const { input, read, state } = selection();
    expect(state.decoded.value).not.toBeNull();
    read.mockRejectedValueOnce(new Error('read failed'));
    const pending = loadPresetFile(input, state);
    expect(input.value).toBe('');
    expect(state.decoded.value).toBeNull();
    expect(state.raw.value).toBe('');
    expect(state.canonicalCode.value).toBe('');
    await pending;
    expect(state.decode).not.toHaveBeenCalled();
    expect(state.parseError.value).toContain('Could not read');
    read.mockResolvedValueOnce('new layout');
    await loadPresetFile(input, state);
    expect(state.decode).toHaveBeenCalledWith('new layout');
    expect(state.parseError.value).toBeNull();
  });

  it('ignores late successes and errors after another edit', async () => {
    const { input, read, state } = selection();
    read.mockResolvedValueOnce('old layout').mockRejectedValueOnce(new Error());
    const first = loadPresetFile(input, state);
    const second = loadPresetFile(input, state);
    state.requestId.value++;
    state.raw.value = 'newer input';
    await Promise.all([first, second]);
    expect(state.decode).not.toHaveBeenCalled();
    expect(state.parseError.value).toBeNull();
    expect(state.raw.value).toBe('newer input');
  });

  it('rejects an oversized file before reading any bytes', async () => {
    const { input, read, state } = selection(MAX_IMPORT_BYTES * 2 + 1);
    await loadPresetFile(input, state);
    expect(read).not.toHaveBeenCalled();
    expect(state.parseError.value).toContain('too large');
  });
});
