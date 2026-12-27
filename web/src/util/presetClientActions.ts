import type { Signal } from '@qwik.dev/core';
import type { CatalogPreset } from './db';
import { recordPresetCopy } from './presetActions';
import { formatShareJson } from './presets';
import { pushToast, type ToastItem } from './toast';

export async function tryCopyText(text: string): Promise<boolean> {
  try {
    await navigator.clipboard.writeText(text);
    return true;
  } catch {
    return false;
  }
}

async function updateCopyCount(presetId: number, copyCount: Signal<number>) {
  const updated = await recordPresetCopy(presetId).catch(() => null);
  if (typeof updated === 'number') {
    copyCount.value = Math.max(copyCount.value, updated);
  }
}

export async function copyPresetShareCode(
  preset: Pick<CatalogPreset, 'id' | 'shareCode'>,
  options: {
    toasts: Signal<ToastItem[]>;
    copied: Signal<boolean>;
    copyCount: Signal<number>;
    successDescription: string;
    errorTitle: string;
    errorDescription: string;
    resetDelayMs?: number;
  }
): Promise<void> {
  if (!(await tryCopyText(preset.shareCode))) {
    pushToast(options.toasts, {
      title: options.errorTitle,
      description: options.errorDescription,
      tone: 'error',
    });
    return;
  }
  options.copied.value = true;
  pushToast(options.toasts, {
    title: 'Share code copied',
    description: options.successDescription,
    tone: 'success',
  });
  window.setTimeout(() => {
    options.copied.value = false;
  }, options.resetDelayMs ?? 2000);
  await updateCopyCount(preset.id, options.copyCount);
}

export async function downloadPresetJson(
  preset: Pick<CatalogPreset, 'id' | 'slug' | 'payload'>,
  copyCount: Signal<number>
): Promise<void> {
  const json = formatShareJson(preset.payload);
  const blob = new Blob([json], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `${preset.slug}.larpdot.json`;
  link.click();
  URL.revokeObjectURL(url);
  await updateCopyCount(preset.id, copyCount);
}
