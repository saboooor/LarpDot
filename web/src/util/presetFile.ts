import type { Signal } from '@qwik.dev/core';
import { MAX_IMPORT_BYTES, type DecodedLarpDotShare } from './presets';

// Allow a base64 share code and its caption as well as a raw JSON export.
const MAX_FILE_BYTES = 2 * MAX_IMPORT_BYTES;

export async function loadPresetFile(
  input: { files: ArrayLike<File> | null; value: string },
  state: {
    requestId: Signal<number>;
    raw: Signal<string>;
    decoded: Signal<DecodedLarpDotShare | null>;
    parseError: Signal<string | null>;
    canonicalCode?: Signal<string>;
    decode: (text: string) => Promise<void>;
  }
): Promise<void> {
  const file = input.files?.[0];
  if (!file) return;
  input.value = '';

  // Invalidate the previous preview and submit actions before the first await.
  const id = ++state.requestId.value;
  state.raw.value = '';
  state.decoded.value = null;
  state.parseError.value = null;
  if (state.canonicalCode) state.canonicalCode.value = '';

  if (file.size > MAX_FILE_BYTES) {
    state.parseError.value = `File too large. Choose a file up to ${MAX_FILE_BYTES / 1024} KiB.`;
    return;
  }
  let text: string;
  try {
    text = await file.text();
  } catch {
    if (state.requestId.value === id) {
      state.parseError.value = 'Could not read the selected file.';
    }
    return;
  }
  if (state.requestId.value === id) await state.decode(text);
}
