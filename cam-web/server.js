import http from 'node:http';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const distDir = path.join(__dirname, 'dist');
const port = Number(process.env.PORT || 8080);
const FIREBASE_API_KEY = (process.env.FIREBASE_API_KEY || '').trim();

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.ico': 'image/x-icon',
};

const VALID_ACTIONS = new Set([
  'TAKE_PHOTO',
  'START_RECORD',
  'STOP_RECORD',
  'SWITCH_CAMERA',
  'TOGGLE_TORCH',
  'REQUEST_FRAME',
  'PAUSE_CAMERA',
  'RESUME_CAMERA',
]);

const DEVICE_ID_RE = /^[a-zA-Z0-9_-]{1,80}$/;

// Token verification cache: sha256(token) -> { uid, expiresAt }
const tokenCache = new Map();
// Strict per-uid in-memory hub: uid -> Map<deviceId, DeviceSlot>
const userHubs = new Map();

function getUserMap(uid) {
  let map = userHubs.get(uid);
  if (!map) {
    map = new Map();
    userHubs.set(uid, map);
  }
  return map;
}

function getDeviceSlot(uid, deviceId) {
  const map = getUserMap(uid);
  let slot = map.get(deviceId);
  if (!slot) {
    slot = {
      deviceId,
      state: null,
      viewerActiveUntilMs: 0,
      commands: [],
      rtc: null,
      rtcVersion: 0,
      liveFrame: null, // { bytes: Buffer, seq: number, updatedAt: number }
      liveSeq: 0,
      hostWaiters: new Set(),
      rtcWaiters: new Set(),
      frameWaiters: new Set(),
      lastTouchedAt: Date.now(),
    };
    map.set(deviceId, slot);
  }
  slot.lastTouchedAt = Date.now();
  return slot;
}

function wakeSet(waiters) {
  if (!waiters || waiters.size === 0) return;
  const list = Array.from(waiters);
  waiters.clear();
  for (const fn of list) {
    try {
      fn();
    } catch {
      // ignore
    }
  }
}

function waitForSignal(waiters, waitMs, req) {
  return new Promise((resolve) => {
    const ms = Math.max(0, Math.min(25_000, Number(waitMs) || 0));
    if (ms === 0) {
      resolve();
      return;
    }
    let done = false;
    const finish = () => {
      if (done) return;
      done = true;
      clearTimeout(timer);
      waiters.delete(finish);
      req.off('close', finish);
      resolve();
    };
    const timer = setTimeout(finish, ms);
    waiters.add(finish);
    req.on('close', finish);
  });
}

// Periodic cleanup of stale cache & inactive devices (> 30 min)
setInterval(() => {
  const now = Date.now();
  for (const [k, v] of tokenCache.entries()) {
    if (v.expiresAt <= now) tokenCache.delete(k);
  }
  for (const [uid, map] of userHubs.entries()) {
    for (const [devId, slot] of map.entries()) {
      if (now - slot.lastTouchedAt > 30 * 60_000) {
        wakeSet(slot.hostWaiters);
        wakeSet(slot.rtcWaiters);
        wakeSet(slot.frameWaiters);
        map.delete(devId);
      }
    }
    if (map.size === 0) userHubs.delete(uid);
  }
}, 60_000).unref();

async function verifyFirebaseIdToken(req) {
  const auth = req.headers.authorization || '';
  if (!auth.startsWith('Bearer ')) return null;
  const idToken = auth.slice(7).trim();
  if (!idToken || idToken.length > 4096 || !FIREBASE_API_KEY) return null;

  const hash = crypto.createHash('sha256').update(idToken).digest('hex');
  const now = Date.now();
  const cached = tokenCache.get(hash);
  if (cached && cached.expiresAt > now) {
    return cached.uid;
  }

  try {
    const resp = await fetch(
      `https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${encodeURIComponent(FIREBASE_API_KEY)}`,
      {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ idToken }),
      }
    );
    if (!resp.ok) return null;
    const data = await resp.json();
    const uid = data?.users?.[0]?.localId;
    if (!uid || typeof uid !== 'string') return null;

    if (tokenCache.size >= 500) {
      const oldestKey = tokenCache.keys().next().value;
      if (oldestKey) tokenCache.delete(oldestKey);
    }
    tokenCache.set(hash, { uid, expiresAt: now + 4 * 60_000 });
    return uid;
  } catch {
    return null;
  }
}

function readBody(req, maxBytes) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let total = 0;
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > maxBytes) {
        reject(new Error('PAYLOAD_TOO_LARGE'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => resolve(Buffer.concat(chunks)));
    req.on('error', reject);
  });
}

function sendJson(res, status, obj) {
  if (res.writableEnded) return;
  const body = JSON.stringify(obj);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
  });
  res.end(body);
}

async function handleApi(req, res, urlObj) {
  const uid = await verifyFirebaseIdToken(req);
  if (!uid) {
    sendJson(res, 401, { error: 'Unauthorized' });
    return;
  }

  const pathname = urlObj.pathname;

  // GET /api/devices
  if (req.method === 'GET' && pathname === '/api/devices') {
    const map = userHubs.get(uid);
    const devices = [];
    if (map) {
      for (const slot of map.values()) {
        if (slot.state) {
          devices.push({
            ...slot.state,
            viewerActiveUntilMs: slot.viewerActiveUntilMs,
          });
        }
      }
    }
    sendJson(res, 200, { devices });
    return;
  }

  const m = pathname.match(/^\/api\/devices\/([a-zA-Z0-9_-]{1,80})(?:\/([a-z-]+))?$/);
  if (!m) {
    sendJson(res, 404, { error: 'Not found' });
    return;
  }

  const deviceId = m[1];
  const sub = m[2] || '';
  if (!DEVICE_ID_RE.test(deviceId)) {
    sendJson(res, 400, { error: 'Invalid deviceId' });
    return;
  }

  // DELETE /api/devices/:deviceId
  if (req.method === 'DELETE' && sub === '') {
    const map = userHubs.get(uid);
    if (map) {
      const slot = map.get(deviceId);
      if (slot) {
        wakeSet(slot.hostWaiters);
        wakeSet(slot.rtcWaiters);
        wakeSet(slot.frameWaiters);
        map.delete(deviceId);
      }
    }
    sendJson(res, 200, { ok: true });
    return;
  }

  const slot = getDeviceSlot(uid, deviceId);

  // POST /api/devices/:deviceId/state
  if (req.method === 'POST' && sub === 'state') {
    const raw = await readBody(req, 32 * 1024);
    const body = JSON.parse(raw.toString('utf8') || '{}');
    const now = Date.now();
    slot.state = {
      deviceId,
      name: String(body.name || '舊手機監視器').slice(0, 80),
      model: String(body.model || 'Android').slice(0, 80),
      online: Boolean(body.online),
      isStreaming: Boolean(body.isStreaming),
      isRecording: Boolean(body.isRecording),
      lensFacing: body.lensFacing === 'front' ? 'front' : 'back',
      torchOn: Boolean(body.torchOn),
      batteryPercent: Number.isFinite(Number(body.batteryPercent)) ? Math.max(-1, Math.min(100, Math.trunc(Number(body.batteryPercent)))) : -1,
      batteryTempC: Number.isFinite(Number(body.batteryTempC)) ? Math.max(-20, Math.min(100, Number(body.batteryTempC))) : 0,
      recordingDurationSec: Number.isFinite(Number(body.recordingDurationSec)) ? Math.max(0, Math.min(86400, Math.trunc(Number(body.recordingDurationSec)))) : 0,
      lastError: String(body.lastError || '').slice(0, 300),
      lanStreamUrl: String(body.lanStreamUrl || '').slice(0, 160),
      cameraPaused: Boolean(body.cameraPaused),
      lastSeenAtMs: now,
    };
    if (slot.state.cameraPaused || !slot.state.online) {
      slot.liveFrame = null;
    }
    sendJson(res, 200, {
      ...slot.state,
      viewerActiveUntilMs: slot.viewerActiveUntilMs,
    });
    return;
  }

  // POST /api/devices/:deviceId/ping
  if (req.method === 'POST' && sub === 'ping') {
    slot.viewerActiveUntilMs = Date.now() + 25_000;
    wakeSet(slot.hostWaiters);
    sendJson(res, 200, { viewerActiveUntilMs: slot.viewerActiveUntilMs });
    return;
  }

  // POST /api/devices/:deviceId/cmd
  if (req.method === 'POST' && sub === 'cmd') {
    const raw = await readBody(req, 8 * 1024);
    const body = JSON.parse(raw.toString('utf8') || '{}');
    const action = String(body.action || '');
    if (!VALID_ACTIONS.has(action)) {
      sendJson(res, 400, { error: 'Invalid action' });
      return;
    }
    const cmd = {
      commandId: `cmd_${crypto.randomBytes(8).toString('hex')}`,
      action,
      status: 'pending',
      createdAtMs: Date.now(),
    };
    if (slot.commands.length >= 20) slot.commands.shift();
    slot.commands.push(cmd);
    slot.viewerActiveUntilMs = Date.now() + 25_000;
    wakeSet(slot.hostWaiters);
    sendJson(res, 200, { ok: true, command: cmd });
    return;
  }

  // GET /api/devices/:deviceId/host-poll?waitMs=18000&afterRtcVersion=0
  if (req.method === 'GET' && sub === 'host-poll') {
    const waitMs = Number(urlObj.searchParams.get('waitMs') || '15000');
    const afterRtcVersion = Number(urlObj.searchParams.get('afterRtcVersion') || '0');
    const hasImmediate = slot.commands.length > 0 || slot.rtcVersion > afterRtcVersion;
    if (!hasImmediate && waitMs > 0) {
      await waitForSignal(slot.hostWaiters, waitMs, req);
    }
    const pending = slot.commands.splice(0, slot.commands.length);
    sendJson(res, 200, {
      commands: pending,
      rtc: slot.rtc,
      rtcVersion: slot.rtcVersion,
      viewerActiveUntilMs: slot.viewerActiveUntilMs,
    });
    return;
  }

  // GET /api/devices/:deviceId/rtc?waitMs=0&afterRtcVersion=0
  if (req.method === 'GET' && sub === 'rtc') {
    const waitMs = Number(urlObj.searchParams.get('waitMs') || '0');
    const afterRtcVersion = Number(urlObj.searchParams.get('afterRtcVersion') || '0');
    if (slot.rtcVersion <= afterRtcVersion && waitMs > 0) {
      await waitForSignal(slot.rtcWaiters, waitMs, req);
    }
    sendJson(res, 200, {
      rtc: slot.rtc,
      rtcVersion: slot.rtcVersion,
    });
    return;
  }

  // POST /api/devices/:deviceId/rtc
  if (req.method === 'POST' && sub === 'rtc') {
    const raw = await readBody(req, 128 * 1024);
    const body = JSON.parse(raw.toString('utf8') || '{}');
    const mode = String(body.mode || 'replace');
    const now = Date.now();
    if (mode === 'offer') {
      slot.rtc = {
        sessionId: String(body.sessionId || '').slice(0, 64),
        state: 'offering',
        offerSdp: String(body.offerSdp || '').slice(0, 32_000),
        answerSdp: '',
        viewerCandidatesJson: String(body.viewerCandidatesJson || '[]').slice(0, 32_000),
        hostCandidatesJson: '[]',
        updatedAtMs: now,
      };
      slot.viewerActiveUntilMs = now + 25_000;
    } else if (mode === 'viewer_candidates' && slot.rtc) {
      slot.rtc = {
        ...slot.rtc,
        viewerCandidatesJson: String(body.viewerCandidatesJson || '[]').slice(0, 32_000),
        updatedAtMs: now,
      };
    } else if (mode === 'answer' && slot.rtc) {
      slot.rtc = {
        ...slot.rtc,
        state: 'answered',
        answerSdp: String(body.answerSdp || '').slice(0, 32_000),
        hostCandidatesJson: String(body.hostCandidatesJson || '[]').slice(0, 32_000),
        updatedAtMs: now,
      };
    } else if (mode === 'host_candidates' && slot.rtc) {
      slot.rtc = {
        ...slot.rtc,
        hostCandidatesJson: String(body.hostCandidatesJson || '[]').slice(0, 32_000),
        updatedAtMs: now,
      };
    }
    slot.rtcVersion += 1;
    wakeSet(slot.hostWaiters);
    wakeSet(slot.rtcWaiters);
    sendJson(res, 200, { ok: true, rtcVersion: slot.rtcVersion });
    return;
  }

  // DELETE /api/devices/:deviceId/rtc
  if (req.method === 'DELETE' && sub === 'rtc') {
    if (slot.rtc) {
      slot.rtc = { ...slot.rtc, state: 'closed', updatedAtMs: Date.now() };
      slot.rtcVersion += 1;
      wakeSet(slot.hostWaiters);
      wakeSet(slot.rtcWaiters);
    }
    sendJson(res, 200, { ok: true });
    return;
  }

  // PUT /api/devices/:deviceId/live (raw image/jpeg bytes)
  if (req.method === 'PUT' && sub === 'live') {
    const bytes = await readBody(req, 320 * 1024);
    if (bytes.length === 0) {
      sendJson(res, 400, { error: 'Empty frame' });
      return;
    }
    slot.liveSeq += 1;
    slot.liveFrame = { bytes, seq: slot.liveSeq, updatedAt: Date.now() };
    wakeSet(slot.frameWaiters);
    sendJson(res, 200, { seq: slot.liveSeq });
    return;
  }

  // GET /api/devices/:deviceId/live?afterSeq=0&waitMs=4000
  if (req.method === 'GET' && sub === 'live') {
    const afterSeq = Number(urlObj.searchParams.get('afterSeq') || '0');
    const waitMs = Number(urlObj.searchParams.get('waitMs') || '3500');
    if ((!slot.liveFrame || slot.liveFrame.seq <= afterSeq) && waitMs > 0) {
      await waitForSignal(slot.frameWaiters, waitMs, req);
    }
    const frame = slot.liveFrame;
    if (!frame || frame.seq <= afterSeq || (slot.state && slot.state.cameraPaused)) {
      res.writeHead(204, { 'Cache-Control': 'no-store' });
      res.end();
      return;
    }
    res.writeHead(200, {
      'Content-Type': 'image/jpeg',
      'Content-Length': String(frame.bytes.length),
      'X-Frame-Seq': String(frame.seq),
      'Cache-Control': 'no-store',
    });
    res.end(frame.bytes);
    return;
  }

  // DELETE /api/devices/:deviceId/live
  if (req.method === 'DELETE' && sub === 'live') {
    slot.liveFrame = null;
    sendJson(res, 200, { ok: true });
    return;
  }

  sendJson(res, 405, { error: 'Method not allowed' });
}

const server = http.createServer(async (req, res) => {
  try {
    const urlObj = new URL(req.url || '/', `http://localhost:${port}`);
    const urlPath = urlObj.pathname;

    if (urlPath === '/healthz') {
      sendJson(res, 200, { ok: true, relay: Boolean(FIREBASE_API_KEY) });
      return;
    }

    if (urlPath.startsWith('/api/')) {
      await handleApi(req, res, urlObj);
      return;
    }

    const normalized = path.normalize(urlPath).replace(/^(\.\.[/\\])+/, '');
    let filePath = path.join(distDir, normalized === '/' ? 'index.html' : normalized);
    if (!filePath.startsWith(distDir) || !fs.existsSync(filePath) || fs.statSync(filePath).isDirectory()) {
      filePath = path.join(distDir, 'index.html');
    }

    const ext = path.extname(filePath).toLowerCase();
    const contentType = MIME[ext] || 'application/octet-stream';
    const cacheControl = ext === '.html' ? 'no-cache' : 'public, max-age=600';

    fs.readFile(filePath, (err, data) => {
      if (err) {
        res.writeHead(500, { 'Content-Type': 'text/plain; charset=utf-8' });
        res.end('Internal Server Error');
        return;
      }
      res.writeHead(200, {
        'Content-Type': contentType,
        'Cache-Control': cacheControl,
        'X-Content-Type-Options': 'nosniff',
      });
      res.end(data);
    });
  } catch (err) {
    if (err && err.message === 'PAYLOAD_TOO_LARGE') {
      sendJson(res, 413, { error: 'Payload too large' });
      return;
    }
    sendJson(res, 500, { error: 'Internal server error' });
  }
});

server.listen(port, '0.0.0.0', () => {
  console.log(`DeskHub Cam Web & Realtime Relay listening on port ${port}`);
});
