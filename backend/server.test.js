import { test } from 'node:test';
import assert from 'node:assert/strict';
import { server } from './server.js';
import { randomUUID } from 'node:crypto';
import { WebSocket } from 'ws';

await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
const base = `http://127.0.0.1:${server.address().port}`;
async function call(route, method = 'GET', token, body) {
  const r = await fetch(base + route, { method, headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}), 'content-type': 'application/json' }, body: body ? JSON.stringify(body) : undefined });
  return { code: r.status, data: await r.json() };
}
async function device() { return (await call('/v1/devices', 'POST', null, { installationId: randomUUID() })).data; }
const wsConnect = token => new Promise((resolve, reject) => { const ws = new WebSocket(base.replace('http', 'ws') + '/v1/ws'); ws.on('open', () => ws.send(JSON.stringify({ type: 'auth', token }))); ws.on('message', raw => { if (JSON.parse(raw).type === 'ready') resolve(ws); }); ws.on('error', reject); });
test('registration, authorization, approval, signaling isolation and disconnect', async () => {
  try {
    const a = await device(), b = await device(), outsider = await device();
    assert.match(a.id, /^\d{9}$/);
    assert.notEqual(a.id, b.id);
    assert.equal((await call(`/v1/devices/${b.id}/status`, 'GET', a.token)).code, 403);
    await call(`/v1/devices/${a.id}/status`, 'GET', a.token);
    await call(`/v1/devices/${b.id}/status`, 'GET', b.token);
    const created = await call('/v1/requests', 'POST', a.token, { target: b.id });
    assert.equal(created.code, 201);
    const id = created.data.id;
    assert.equal((await call(`/v1/requests/${id}/decision`, 'POST', outsider.token, { approve: true })).code, 403);
    const wsA = await wsConnect(a.token), wsB = await wsConnect(b.token);
    wsA.send(JSON.stringify({ type: 'signal', requestId: id, signalType: 'offer', payload: { sdp: 'test' } }));
    const blocked = await new Promise(resolve => wsA.once('message', raw => resolve(JSON.parse(raw))));
    assert.equal(blocked.type, 'error');
    assert.equal((await call(`/v1/requests/${id}/decision`, 'POST', b.token, { approve: true })).code, 200);
    const delivered = new Promise(resolve => { const listener = raw => { const data = JSON.parse(raw); if (data.type === 'signal') { wsB.off('message', listener); resolve(data); } }; wsB.on('message', listener); });
    wsA.send(JSON.stringify({ type: 'signal', requestId: id, signalType: 'offer', payload: { sdp: 'test' } }));
    assert.equal((await delivered).payload.sdp, 'test');
    assert.equal((await call(`/v1/requests/${id}/disconnect`, 'POST', a.token, {})).data.status, 'disconnected');
    wsA.close(); wsB.close();
  } finally { server.close(); }
});
