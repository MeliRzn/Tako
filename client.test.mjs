import test from 'node:test';
import assert from 'node:assert/strict';
import { takoClient } from './client.mjs';

test('requisições simultâneas compartilham uma renovação', async () => {
  let count = 0;
  globalThis.fetch = async (path, options) => {
    if (path === '/v1/refresh') {
      count++;
      return Response.json({ token: 'novo', refresh_token: 'rotacionado' });
    }
    return new Response(null, {status: options.headers.Authorization === 'Bearer novo' ? 200 : 401});
  };
  const request = takoClient({token:'inicial',refresh_token:'local'});
  const results = await Promise.all([request('/v1/me'), request('/v1/devices')]);
  assert.equal(count, 1);
  assert.ok(results.every(r => r.ok));
});
