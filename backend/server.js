import http from 'node:http';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { WebSocketServer } from 'ws';

const port = Number(process.env.PORT || 8787);
const dataFile = process.env.DATA_FILE || path.join(path.dirname(fileURLToPath(import.meta.url)), 'devices.json');
const hash = value => crypto.createHash('sha256').update(value).digest('hex');
const token = () => crypto.randomBytes(32).toString('base64url');
const devices = new Map();
try { for (const device of JSON.parse(fs.readFileSync(dataFile, 'utf8'))) devices.set(device.id, device); } catch (e) { if (e.code !== 'ENOENT') throw e; }
const requests = new Map();
const sockets = new Map();
const buckets = new Map();
function persist() { const temp = `${dataFile}.${process.pid}.tmp`; fs.writeFileSync(temp, JSON.stringify([...devices.values()].map(({ id, tokenHash, installationHash }) => ({ id, tokenHash, installationHash })))); fs.renameSync(temp, dataFile); }
function failure(code, error) { const e = new Error(error); e.status = code; throw e; }
function auth(req) { const raw = req.headers.authorization?.match(/^Bearer (\S+)$/)?.[1]; if (!raw) failure(401, 'Authentication required'); const device = [...devices.values()].find(d => d.tokenHash === hash(raw)); if (!device) failure(401, 'Invalid credential'); return device; }
function rate(key, limit = 60) { const now = Date.now(); const bucket = buckets.get(key) || []; const recent = bucket.filter(t => t > now - 60_000); if (recent.length >= limit) failure(429, 'Rate limit exceeded'); recent.push(now); buckets.set(key, recent); }
function publicRequest(r) { return { id: r.id, source: r.source, target: r.target, status: r.status, expiresAt: r.expiresAt }; }
function emit(id, value) { for (const ws of sockets.get(id) || []) if (ws.readyState === 1) ws.send(JSON.stringify(value)); }
function response(res, code, body) { res.writeHead(code, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store', 'x-content-type-options': 'nosniff' }); res.end(JSON.stringify(body)); }
async function readBody(req) { let raw = ''; for await (const part of req) { raw += part; if (raw.length > 8192) failure(413, 'Payload too large'); } try { return JSON.parse(raw || '{}'); } catch { failure(400, 'Invalid JSON'); } }
function expire() { for (const r of requests.values()) { if (['pending', 'approved'].includes(r.status) && Date.now() > r.expiresAt) { r.status = 'expired'; emit(r.source, { type: 'request', request: publicRequest(r) }); emit(r.target, { type: 'request', request: publicRequest(r) }); } } }
export const server = http.createServer(async (req, res) => {
  try {
    rate(`ip:${req.socket.remoteAddress}`, 120);
    const url = new URL(req.url, 'http://localhost');
    const route = url.pathname;
    if (req.method === 'GET' && route === '/health') return response(res, 200, { ok: true });
    if (req.method === 'POST' && route === '/v1/devices') {
      rate(`register:${req.socket.remoteAddress}`, 10);
      const body = await readBody(req);
      if (typeof body.installationId !== 'string' || !/^[0-9a-f-]{36}$/i.test(body.installationId)) failure(400, 'Invalid installation ID');
      let id; do { id = String(crypto.randomInt(100000000, 1000000000)); } while (devices.has(id));
      const secret = token(); devices.set(id, { id, installationHash: hash(body.installationId), tokenHash: hash(secret), lastSeen: 0 }); persist();
      return response(res, 201, { id, token: secret });
    }
    const actor = auth(req); rate(`device:${actor.id}`, 120); expire();
    const status = route.match(/^\/v1\/devices\/(\d{9})\/status$/);
    if (req.method === 'GET' && status) {
      if (status[1] !== actor.id) failure(403, 'Not your device');
      actor.lastSeen = Date.now();
      return response(res, 200, { id: actor.id, online: true, requests: [...requests.values()].filter(r => r.source === actor.id || r.target === actor.id).slice(-100).map(publicRequest) });
    }
    if (req.method === 'POST' && route === '/v1/requests') {
      rate(`request:${actor.id}`, 15);
      const body = await readBody(req); const destination = devices.get(body.target);
      if (!destination || destination.id === actor.id) failure(400, 'Invalid destination ID');
      if (Date.now() - (destination.lastSeen || 0) > 15_000 && !(sockets.get(destination.id)?.size)) failure(409, 'Destination is offline');
      if ([...requests.values()].some(r => r.source === actor.id && r.target === destination.id && r.status === 'pending')) failure(409, 'A request is already pending');
      const r = { id: crypto.randomUUID(), source: actor.id, target: destination.id, status: 'pending', expiresAt: Date.now() + 120_000 };
      requests.set(r.id, r); emit(destination.id, { type: 'request', request: publicRequest(r) }); return response(res, 201, publicRequest(r));
    }
    const decision = route.match(/^\/v1\/requests\/([0-9a-f-]{36})\/decision$/);
    if (req.method === 'POST' && decision) {
      const r = requests.get(decision[1]); if (!r) failure(404, 'Request not found');
      if (r.target !== actor.id) failure(403, 'Only recipient may decide');
      if (r.status !== 'pending') failure(409, 'Request is no longer pending');
      const body = await readBody(req); if (typeof body.approve !== 'boolean') failure(400, 'approve must be boolean');
      r.status = body.approve ? 'approved' : 'rejected'; if (body.approve) r.expiresAt = Date.now() + 10 * 60_000; emit(r.source, { type: 'request', request: publicRequest(r) }); emit(r.target, { type: 'request', request: publicRequest(r) }); return response(res, 200, publicRequest(r));
    }
    const disconnect = route.match(/^\/v1\/requests\/([0-9a-f-]{36})\/disconnect$/);
    if (req.method === 'POST' && disconnect) {
      const r = requests.get(disconnect[1]); if (!r) failure(404, 'Request not found');
      if (r.source !== actor.id && r.target !== actor.id) failure(403, 'Not a participant');
      r.status = 'disconnected'; emit(r.source, { type: 'request', request: publicRequest(r) }); emit(r.target, { type: 'request', request: publicRequest(r) }); return response(res, 200, publicRequest(r));
    }
    failure(404, 'Not found');
  } catch (e) { response(res, e.status || 500, { error: e.status ? e.message : 'Internal server error' }); if (!e.status) console.error(e); }
});
const wss = new WebSocketServer({ noServer: true, maxPayload: 64 * 1024 });
server.on('upgrade', (req, socket, head) => {
  if (new URL(req.url, 'http://localhost').pathname !== '/v1/ws') return socket.destroy();
  wss.handleUpgrade(req, socket, head, ws => wss.emit('connection', ws, req));
});
wss.on('connection', ws => {
  let actor = null;
  const timer = setTimeout(() => { if (!actor) ws.close(1008, 'Authentication timeout'); }, 5000);
  ws.on('message', data => {
    try {
      const msg = JSON.parse(data.toString());
      if (!actor) { if (msg.type !== 'auth' || typeof msg.token !== 'string') return ws.close(1008, 'Authentication required'); actor = [...devices.values()].find(d => d.tokenHash === hash(msg.token)); if (!actor) return ws.close(1008, 'Invalid credential'); clearTimeout(timer); if (!sockets.has(actor.id)) sockets.set(actor.id, new Set()); sockets.get(actor.id).add(ws); actor.lastSeen = Date.now(); ws.send(JSON.stringify({ type: 'ready', id: actor.id })); return; }
      rate(`ws:${actor.id}`, 120); actor.lastSeen = Date.now(); expire();
      if (msg.type === 'signal') {
        const r = requests.get(msg.requestId);
        if (!r || r.status !== 'approved' || ![r.source, r.target].includes(actor.id)) return ws.send(JSON.stringify({ type: 'error', error: 'No approved request' }));
        if (!['offer', 'answer', 'candidate'].includes(msg.signalType) || JSON.stringify(msg.payload).length > 32768) return ws.send(JSON.stringify({ type: 'error', error: 'Invalid signal' }));
        emit(actor.id === r.source ? r.target : r.source, { type: 'signal', requestId: r.id, from: actor.id, signalType: msg.signalType, payload: msg.payload });
      }
    } catch { ws.close(1008, 'Malformed or rate-limited message'); }
  });
  ws.on('close', () => { clearTimeout(timer); if (actor) { sockets.get(actor.id)?.delete(ws); if (!sockets.get(actor.id)?.size) sockets.delete(actor.id); } });
});
if (process.env.NODE_ENV !== 'test') server.listen(port, '0.0.0.0', () => console.log(`RedDesk signaling listening on ${port}`));
