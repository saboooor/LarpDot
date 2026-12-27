import { createSignal } from '@qwik.dev/core';
import { afterEach, describe, expect, it, vi } from 'vite-plus/test';
import { recordPresetCopy } from './presetActions';
import { copyPresetShareCode, tryCopyText } from './presetClientActions';
import type { ToastItem } from './toast';

vi.mock('./presetActions', () => ({ recordPresetCopy: vi.fn() }));

afterEach(() => {
  vi.unstubAllGlobals();
  vi.clearAllMocks();
});

describe('catalog clipboard actions', () => {
  it('copies the exact text without counting page links as imports', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    vi.stubGlobal('navigator', { clipboard: { writeText } });
    const link = 'https://example.com/presets/sample/';
    await expect(tryCopyText(link)).resolves.toBe(true);
    expect(writeText).toHaveBeenCalledWith(link);
    expect(recordPresetCopy).not.toHaveBeenCalled();
  });

  it('reports an unavailable clipboard without throwing', async () => {
    vi.stubGlobal('navigator', {});
    await expect(tryCopyText('share code')).resolves.toBe(false);
  });

  it('keeps the copy count and shows a fallback on permission denial', async () => {
    const writeText = vi.fn().mockRejectedValue(new Error('Denied'));
    vi.stubGlobal('navigator', { clipboard: { writeText } });
    const options = {
      toasts: createSignal<ToastItem[]>([]),
      copied: createSignal(false),
      copyCount: createSignal(3),
      successDescription: 'Copied',
      errorTitle: 'Copy failed',
      errorDescription: 'Copy manually',
    };
    await copyPresetShareCode({ id: 1, shareCode: 'code' }, options);
    expect(options.toasts.value).toMatchObject([
      { tone: 'error', description: options.errorDescription },
    ]);
    expect(options.copied.value).toBe(false);
    expect(options.copyCount.value).toBe(3);
    expect(recordPresetCopy).not.toHaveBeenCalled();
  });
});
