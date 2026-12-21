import { describe, expect, it } from 'vite-plus/test';
import { catalogReturnPath, getCatalogUser } from './catalogAuth';

describe('catalog sign-in', () => {
  it('returns to the original catalog task without forwarding arbitrary destinations', () => {
    for (const page of ['mine', 'submit', 'demo-123/edit']) {
      expect(catalogReturnPath('/presets/' + page)).toBe(
        '/presets/' + page + '/'
      );
    }
    for (const path of [
      null,
      '//example.com',
      '/presets/../edit/',
      '/presets/submit/?code=private',
    ]) {
      expect(catalogReturnPath(path)).toBe('/presets/mine/');
    }
  });

  it('requires a live session with an owner ID independent of the display name', () => {
    const user = { id: 'account-id', name: 'Display name' };
    const event = { sharedMap: new Map() };
    expect(getCatalogUser(event)).toBeNull();
    for (const expires of ['invalid', new Date(0).toISOString()]) {
      event.sharedMap.set('session', { user, expires });
      expect(getCatalogUser(event)).toBeNull();
    }
    const expires = new Date(Date.now() + 60_000).toISOString();
    event.sharedMap.set('session', { user: { name: user.name }, expires });
    expect(getCatalogUser(event)).toBeNull();
    event.sharedMap.set('session', { user, expires });
    expect(getCatalogUser(event)).toEqual({ id: user.id, login: user.name });
  });
});
