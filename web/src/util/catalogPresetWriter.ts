import type { RequestEventAction } from '@qwik.dev/router';
import { and, eq } from 'drizzle-orm';
import { getCatalogUser } from './catalogAuth';
import { getDB, presets } from './db';
import {
  applyMetadataToEnvelope,
  createPresetSlug,
  decodeShareInput,
  encodeShareCode,
  formatAppDisplayName,
  ShareSizeError,
  summarizeEnvelopeTrigger,
} from './presets';

function formText(value: unknown): string {
  return typeof value === 'string' ? value.trim() : '';
}

export function ownedPreset(slug: string, userId: string) {
  return and(eq(presets.slug, slug), eq(presets.ownerId, userId));
}

export async function saveCatalogPreset(
  form: Record<string, unknown>,
  event: RequestEventAction,
  editingSlug?: string
) {
  const user = getCatalogUser(event);
  if (!user) {
    return event.fail(401, { error: 'Sign in with Google to save a preset.' });
  }

  const decoded = await decodeShareInput(formText(form.shareInput));
  if (!decoded) {
    return event.fail(400, {
      error: 'Paste a valid LarpDot share code or exported JSON file.',
    });
  }

  const name = (formText(form.name) || decoded.name).slice(0, 48);
  const description = formText(form.description).slice(0, 160);
  const appName = formatAppDisplayName(
    decoded.appPackage,
    formText(form.appName) || decoded.appName
  );
  const payload = applyMetadataToEnvelope(decoded, {
    name,
    description,
    appName,
  });
  const trigger = summarizeEnvelopeTrigger(payload);
  const fields = {
    name,
    author: user.login,
    description,
    isBundle: decoded.isBundle,
    appPackage: decoded.appPackage,
    appName,
    islandCount: decoded.islands.length,
    visibility: trigger.visibility,
    condition: trigger.condition,
    payload,
  };

  const slug = editingSlug ?? createPresetSlug(name);
  try {
    const values = { ...fields, shareCode: await encodeShareCode(payload) };
    const db = getDB();
    if (editingSlug !== undefined) {
      const updated = await db
        .update(presets)
        .set(values)
        .where(ownedPreset(slug, user.id))
        .returning({ id: presets.id })
        .get();
      if (!updated)
        return event.fail(404, { error: 'Preset not found in your account.' });
    } else {
      await db.insert(presets).values({ ...values, slug, ownerId: user.id });
    }
  } catch (error) {
    if (error instanceof ShareSizeError) {
      return event.fail(400, { error: error.message });
    }
    return event.fail(500, { error: 'Could not save the preset. Try again.' });
  }

  return { slug };
}
