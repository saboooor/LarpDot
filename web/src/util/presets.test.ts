import { describe, expect, it } from 'vite-plus/test';
import {
  BUNDLE_TYPE,
  decodeShareInput,
  encodeShareCode,
  formatAppDisplayName,
  formatShareJson,
  MAX_IMPORT_BYTES,
  PRESET_TYPE,
  PRESET_VERSION,
  SHARE_CODE_PREFIX,
  type LarpDotBundleEnvelope,
  type LarpDotPresetEnvelope,
  type PortableCustomIsland,
} from './presets';

const sampleIsland: PortableCustomIsland = {
  name: 'Spotify Pill',
  visibility: 'CONDITIONAL',
  condition: 'NOTIFICATION',
  tapAction: 'OPEN_APP',
  alertMode: 'EXPAND',
  updateAlertMode: 'OFF',
  updateAlertFields: ['TITLE', 'CONTENT'],
  updateAlertCaptures: ['eta', '1'],
  backgroundColor: 'custom:123abc',
  tapAppPackage: 'com.spotify.music',
  notificationRule: {
    package: 'com.spotify.music',
    additionalPackages: ['com.example.music'],
    channel: '',
    title: '',
    text: '',
    matchChannel: false,
    conditions: [
      {
        field: 'TITLE',
        operator: 'CONTAINS',
        pattern: 'Now Playing',
        join: 'AND',
      },
      { field: 'TITLE', operator: 'CONTAINS', pattern: 'Podcast', join: 'OR' },
    ],
  },
  pages: ['controls', 'empty'],
  components: [
    {
      kind: 'TEXT',
      height: 44,
      text: 'Now playing on Spotify',
      textStyle: {
        size: 14,
        rgb: 0x1db954,
        colorMode: 'CUSTOM',
        bold: true,
        italic: false,
        underline: false,
        alignment: 'START',
      },
    },
    {
      kind: 'BUTTONS',
      page: 'controls',
      height: 56,
      buttonStyle: {
        playBackground: true,
        playAccent: true,
        skipBackground: false,
        radius: 20,
        connected: true,
      },
    },
  ],
  LEFT: {
    image: 'ALBUM_ART',
    width: 40,
    height: 24,
    paddingX: 8,
    paddingY: 6,
  },
  RIGHT: {
    icon: 'WAVEFORM',
    iconColor: { mode: 'CUSTOM', rgb: 0x1db954 },
    width: 40,
    height: 24,
    paddingX: 8,
    paddingY: 6,
  },
  MAIN: {
    width: 320,
    height: 150,
    paddingX: 12,
    paddingY: 12,
  },
  EXPANDED_LEFT: {
    image: 'APP_ICON',
    width: 44,
    height: 44,
    paddingX: 8,
    paddingY: 8,
  },
  EXPANDED_RIGHT: {
    icon: 'MUSIC',
    iconColor: { mode: 'MATERIAL_YOU', rgb: 0xffffff },
    width: 44,
    height: 44,
    paddingX: 8,
    paddingY: 8,
  },
};

describe('LarpDot preset codec', () => {
  it('round-trips a single preset via LARPDOT1 share code', async () => {
    const envelope: LarpDotPresetEnvelope = {
      type: PRESET_TYPE,
      version: 1,
      name: 'Spotify Pill',
      description: 'Compact album art with green waveform.',
      island: sampleIsland,
    };

    const code = await encodeShareCode(envelope);
    expect(code.startsWith(SHARE_CODE_PREFIX)).toBe(true);

    const decoded = await decodeShareInput(`Check out my island: ${code}\n`);
    expect(decoded).not.toBeNull();
    expect(decoded?.isBundle).toBe(false);
    expect(decoded?.name).toBe('Spotify Pill');
    expect(decoded?.appPackage).toBe('com.spotify.music');
    expect(decoded?.appName).toBe('Spotify');
    expect(decoded?.islands).toHaveLength(1);
    expect(decoded?.islands[0].island.pages).toEqual(['controls', 'empty']);
    expect(decoded?.islands[0].island.components[1].page).toBe('controls');
    expect(decoded?.islands[0].island.alertMode).toBe('EXPAND');
    expect(decoded?.islands[0].island.updateAlertMode).toBe('OFF');
    expect(decoded?.islands[0].island.updateAlertFields).toEqual([
      'TITLE',
      'CONTENT',
    ]);
    expect(decoded?.islands[0].island.updateAlertCaptures).toEqual([
      'eta',
      '1',
    ]);
    expect(decoded?.islands[0].island.backgroundColor).toBe('custom:123abc');
    expect(decoded?.islands[0].island.RIGHT.icon).toBe('WAVEFORM');
    expect(decoded?.islands[0].island.RIGHT.iconColor?.rgb).toBe(0x1db954);
    expect(
      decoded?.islands[0].island.notificationRule.additionalPackages
    ).toEqual(['com.example.music']);
    expect(decoded?.islands[0].island.notificationRule.conditions).toHaveLength(
      2
    );
    expect(
      decoded?.islands[0].island.notificationRule.conditions?.[1].join
    ).toBe('OR');
  });

  it('ignores example codes in a JSON description or a shared caption', async () => {
    const envelope: LarpDotPresetEnvelope = {
      type: PRESET_TYPE,
      version: PRESET_VERSION,
      name: 'Transit',
      description: 'Paste a LARPDOT1:example code',
      island: sampleIsland,
    };
    const code = await encodeShareCode(envelope);
    const message = `LarpDot Custom Island Preset: Transit\n${envelope.description}\n\n${code}`;
    for (const input of [
      JSON.stringify(envelope),
      message,
      `Try ${code} here`,
    ]) {
      expect((await decodeShareInput(input))?.description).toBe(
        envelope.description
      );
    }
  });

  it('keeps Android component text and action colors when previewing an export', async () => {
    const text = 'A'.repeat(1500);
    const decoded = await decodeShareInput(
      JSON.stringify({
        type: PRESET_TYPE,
        version: PRESET_VERSION,
        name: 'Notification preview',
        island: {
          ...sampleIsland,
          components: [
            { kind: 'TEXT', text: text + '!' },
            { kind: 'BUTTONS', buttonStyle: { colorMode: 'APP_COLOR' } },
          ],
        },
      })
    );
    const components = decoded?.islands[0].island.components;
    expect(components?.[0].text).toBe(text);
    expect(components?.[1].buttonStyle?.colorMode).toBe('APP_COLOR');
  });

  it('round-trips a multi-island app bundle via LARPDOT1 share code', async () => {
    const bundle: LarpDotBundleEnvelope = {
      type: BUNDLE_TYPE,
      version: 1,
      name: 'Spotify Pack',
      description: 'Compact pill and swipe-down music sheet.',
      appPackage: 'com.spotify.music',
      appName: 'Spotify',
      presets: [
        { name: 'Spotify Pill', island: sampleIsland },
        {
          name: 'Spotify Controls',
          island: {
            ...sampleIsland,
            name: 'Spotify Controls',
            visibility: 'SWIPE_DOWN',
          },
        },
      ],
    };

    const code = await encodeShareCode(bundle);
    const decoded = await decodeShareInput(code);

    expect(decoded).not.toBeNull();
    expect(decoded?.isBundle).toBe(true);
    expect(decoded?.name).toBe('Spotify Pack');
    expect(decoded?.appPackage).toBe('com.spotify.music');
    expect(decoded?.islands).toHaveLength(2);
    expect(decoded?.islands[1].island.visibility).toBe('SWIPE_DOWN');
  });

  it('retains widget providers and styling when re-encoding catalog presets', async () => {
    const compactProvider = 'com.example.weather/.Compact';
    const expandedProvider = 'com.example.weather/com.example.weather.Expanded';
    const colorKey = { rgb: 0x112233, tolerance: 15 };
    const raw = {
      type: PRESET_TYPE,
      version: PRESET_VERSION,
      name: 'Weather',
      island: {
        ...sampleIsland,
        notificationRule: { package: '' },
        tapAppPackage: '',
        MAIN: { ...sampleIsland.MAIN, autoWidth: false },
        LEFT: {
          ...sampleIsland.LEFT,
          widgetProvider: compactProvider,
          colorKey,
          widget: 42,
        },
        components: [
          {
            kind: 'WIDGET',
            widgetProvider: expandedProvider,
            colorKey,
            height: 120,
            widget: 99,
          },
        ],
      },
    };

    const decoded = await decodeShareInput(JSON.stringify(raw));
    expect(decoded?.appPackage).toBe('com.example.weather');
    const code = await encodeShareCode(decoded!.envelope);
    const republished = await decodeShareInput(code);
    expect(republished?.envelope.version).toBe(2);
    expect(republished?.islands[0].island.MAIN.autoWidth).toBe(false);
    expect(republished?.islands[0].island.LEFT).toMatchObject({
      widgetProvider: compactProvider,
      colorKey,
    });
    expect(republished?.islands[0].island.LEFT).not.toHaveProperty('widget');
    expect(republished?.islands[0].island.LEFT).not.toHaveProperty('image');
    expect(republished?.islands[0].island.components).toEqual([
      {
        kind: 'WIDGET',
        widgetProvider: expandedProvider,
        colorKey,
        height: 120,
      },
    ]);
  });

  it('keeps large downloads importable when only the indentation exceeds the limit', async () => {
    const envelope: LarpDotBundleEnvelope = {
      type: BUNDLE_TYPE,
      version: PRESET_VERSION,
      name: 'Music',
      presets: Array.from({ length: 120 }, () => ({
        name: 'Track',
        island: sampleIsland,
      })),
    };
    expect(JSON.stringify(envelope, null, 2).length).toBeGreaterThan(
      MAX_IMPORT_BYTES
    );
    const json = formatShareJson(envelope);
    expect(JSON.parse(json)).toEqual(envelope);
    expect((await decodeShareInput(json))?.islands).toHaveLength(120);
  });

  it('checks the normalized UTF-8 size before compressing a share code', async () => {
    const raw = JSON.stringify({
      type: BUNDLE_TYPE,
      version: PRESET_VERSION,
      presets: Array.from({ length: 400 }, () => ({
        name: '路'.repeat(48),
        island: {},
      })),
    });
    const decoded = await decodeShareInput(raw);
    const payload = decoded!.envelope;
    expect(JSON.stringify(payload).length).toBeLessThan(MAX_IMPORT_BYTES);
    await expect(encodeShareCode(payload)).rejects.toThrow(/import limit/);
  });

  it('rejects malformed input and strips WIDGET components', async () => {
    expect(await decodeShareInput('')).toBeNull();
    expect(await decodeShareInput('LARPDOT1:not-valid-gzip')).toBeNull();

    const jsonWithWidget = JSON.stringify({
      type: PRESET_TYPE,
      version: 1,
      name: 'Widget Test',
      island: {
        ...sampleIsland,
        components: [
          { kind: 'WIDGET', height: 120 },
          { kind: 'NOTIFICATION_CONTENT', height: 96 },
        ],
      },
    });
    const decoded = await decodeShareInput(jsonWithWidget);
    expect(decoded?.islands[0].island.components).toHaveLength(1);
    expect(decoded?.islands[0].island.components[0].kind).toBe(
      'NOTIFICATION_CONTENT'
    );
  });

  it('formats known and unknown Android package names cleanly', () => {
    expect(formatAppDisplayName('com.google.android.apps.maps')).toBe(
      'Google Maps'
    );
    expect(formatAppDisplayName('org.example.cool_player')).toBe('Cool Player');
    expect(formatAppDisplayName(null)).toBeNull();
  });
});
