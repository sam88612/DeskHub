import './styles.css';
import { onAuthStateChanged } from 'firebase/auth';
import {
  addDoc,
  collection,
  deleteDoc,
  doc,
  limit,
  onSnapshot,
  orderBy,
  query,
  serverTimestamp,
  setDoc,
  Timestamp,
  updateDoc,
} from 'firebase/firestore';
import {
  auth,
  db,
  handleFirestoreError,
  OperationType,
  signInWithGoogle,
  signOutUser,
} from './firebase.js';

const appEl = document.getElementById('app');
const isAppAuthBridge = window.location.pathname.startsWith('/app-auth');

const state = {
  authResolved: false,
  user: null,
  authError: null,
  showBrowserFallback: window.self !== window.top,
  banner: null,
  bannerError: false,
  devices: [],
  selectedDeviceId: null,
  liveFrame: null,
  captures: [],
  commands: [],
  busyAction: null,
  bridgeDeepLink: null,
};

let unsubDevices = null;
let unsubLive = null;
let unsubCaptures = null;
let unsubCommands = null;
let viewerHeartbeatTimer = null;

function setBanner(message, isError = false) {
  state.banner = message;
  state.bannerError = isError;
  render();
}

function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function isDeviceOnline(dev) {
  if (!dev || !dev.online) return false;
  const ts = dev.lastSeenAt?.toMillis ? dev.lastSeenAt.toMillis() : 0;
  return Date.now() - ts < 60_000;
}

function formatTime(ts) {
  if (!ts || !ts.toDate) return '--:--:--';
  return ts.toDate().toLocaleTimeString('zh-TW', { hour12: false });
}

function formatDuration(sec) {
  const s = Math.max(0, Number(sec || 0));
  const m = Math.floor(s / 60);
  const r = s % 60;
  return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
}

function stopDeviceListeners() {
  unsubLive?.();
  unsubLive = null;
  unsubCaptures?.();
  unsubCaptures = null;
  unsubCommands?.();
  unsubCommands = null;
  if (viewerHeartbeatTimer) {
    clearInterval(viewerHeartbeatTimer);
    viewerHeartbeatTimer = null;
  }
}

function stopAllListeners() {
  unsubDevices?.();
  unsubDevices = null;
  stopDeviceListeners();
}

async function pingViewerActive(uid, deviceId) {
  const path = `users/${uid}/devices/${deviceId}`;
  try {
    await updateDoc(doc(db, 'users', uid, 'devices', deviceId), {
      viewerActiveUntil: Timestamp.fromMillis(Date.now() + 25_000),
      updatedAt: serverTimestamp(),
    });
  } catch (err) {
    // Non-fatal if device was just deleted
    console.warn('Viewer heartbeat failed:', err?.message || err);
  }
}

function selectDevice(deviceId) {
  if (state.selectedDeviceId === deviceId && unsubLive) return;
  stopDeviceListeners();
  state.selectedDeviceId = deviceId;
  state.liveFrame = null;
  state.captures = [];
  state.commands = [];
  render();

  const user = state.user;
  if (!user || !deviceId) return;

  pingViewerActive(user.uid, deviceId);
  viewerHeartbeatTimer = setInterval(() => {
    if (document.visibilityState !== 'hidden' && state.user && state.selectedDeviceId === deviceId) {
      pingViewerActive(state.user.uid, deviceId);
    }
  }, 10_000);

  const livePath = `users/${user.uid}/devices/${deviceId}/live/current`;
  unsubLive = onSnapshot(
    doc(db, 'users', user.uid, 'devices', deviceId, 'live', 'current'),
    (snap) => {
      state.liveFrame = snap.exists() ? snap.data() : null;
      render();
    },
    (err) => {
      try {
        handleFirestoreError(err, OperationType.GET, livePath);
      } catch (e) {
        setBanner(`讀取即時畫面失敗：${err.message}`, true);
      }
    }
  );

  const capturesPath = `users/${user.uid}/devices/${deviceId}/captures`;
  const capturesQuery = query(
    collection(db, 'users', user.uid, 'devices', deviceId, 'captures'),
    orderBy('createdAt', 'desc'),
    limit(18)
  );
  unsubCaptures = onSnapshot(
    capturesQuery,
    (snap) => {
      state.captures = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      render();
    },
    (err) => {
      try {
        handleFirestoreError(err, OperationType.LIST, capturesPath);
      } catch (e) {
        setBanner(`讀取相片紀錄失敗：${err.message}`, true);
      }
    }
  );

  const cmdPath = `users/${user.uid}/devices/${deviceId}/commands`;
  const cmdQuery = query(
    collection(db, 'users', user.uid, 'devices', deviceId, 'commands'),
    orderBy('createdAt', 'desc'),
    limit(5)
  );
  unsubCommands = onSnapshot(
    cmdQuery,
    (snap) => {
      state.commands = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      render();
    },
    (err) => {
      try {
        handleFirestoreError(err, OperationType.LIST, cmdPath);
      } catch (e) {
        console.warn('Command listener error:', err);
      }
    }
  );
}

async function sendCommand(action, label) {
  const user = state.user;
  const deviceId = state.selectedDeviceId;
  if (!user || !deviceId) return;

  state.busyAction = action;
  render();
  const path = `users/${user.uid}/devices/${deviceId}/commands`;
  try {
    await addDoc(collection(db, 'users', user.uid, 'devices', deviceId, 'commands'), {
      ownerId: user.uid,
      deviceId,
      action,
      status: 'pending',
      createdAt: serverTimestamp(),
    });
    await pingViewerActive(user.uid, deviceId);
    setBanner(`已送出「${label}」指令到舊手機`);
  } catch (err) {
    try {
      handleFirestoreError(err, OperationType.CREATE, path);
    } catch (e) {
      setBanner(`送出指令失敗：${err.message}`, true);
    }
  } finally {
    state.busyAction = null;
    render();
  }
}

async function deleteCapture(captureId) {
  const user = state.user;
  const deviceId = state.selectedDeviceId;
  if (!user || !deviceId) return;
  const path = `users/${user.uid}/devices/${deviceId}/captures/${captureId}`;
  try {
    await deleteDoc(doc(db, 'users', user.uid, 'devices', deviceId, 'captures', captureId));
  } catch (err) {
    try {
      handleFirestoreError(err, OperationType.DELETE, path);
    } catch (e) {
      setBanner(`刪除紀錄失敗：${err.message}`, true);
    }
  }
}

async function removeDevice(deviceId) {
  const user = state.user;
  if (!user || !deviceId) return;
  const path = `users/${user.uid}/devices/${deviceId}`;
  try {
    await deleteDoc(doc(db, 'users', user.uid, 'devices', deviceId));
    if (state.selectedDeviceId === deviceId) {
      stopDeviceListeners();
      state.selectedDeviceId = null;
    }
    setBanner('已移除該裝置紀錄');
  } catch (err) {
    try {
      handleFirestoreError(err, OperationType.DELETE, path);
    } catch (e) {
      setBanner(`移除裝置失敗：${err.message}`, true);
    }
  }
}

async function buildBridgeDeepLink(user) {
  const idToken = await user.getIdToken(true);
  const params = new URLSearchParams();
  params.set('idToken', idToken);
  params.set('refreshToken', user.refreshToken || '');
  params.set('uid', user.uid);
  params.set('email', user.email || '');
  params.set('displayName', user.displayName || '');
  return `deskhubcam://auth#${params.toString()}`;
}

async function handleSignInClick() {
  state.authError = null;
  render();
  try {
    const user = await signInWithGoogle();
    if (!user) return;
    if (isAppAuthBridge) {
      const deepLink = await buildBridgeDeepLink(user);
      state.bridgeDeepLink = deepLink;
      render();
      window.location.href = deepLink;
    }
  } catch (err) {
    const code = err?.code || '';
    state.authError = err?.message || String(err);
    if (
      code === 'auth/popup-blocked' ||
      code === 'auth/popup-closed-by-user' ||
      code === 'auth/cancelled-popup-request' ||
      code === 'auth/unauthorized-domain'
    ) {
      state.showBrowserFallback = true;
    }
    render();
  }
}

onAuthStateChanged(auth, async (user) => {
  stopAllListeners();
  state.authResolved = true;
  state.user = user;
  state.devices = [];
  state.liveFrame = null;
  state.captures = [];
  state.commands = [];
  state.bridgeDeepLink = null;

  if (!user) {
    state.selectedDeviceId = null;
    render();
    return;
  }

  // Upsert private user profile doc
  const userPath = `users/${user.uid}`;
  try {
    await setDoc(
      doc(db, 'users', user.uid),
      {
        uid: user.uid,
        displayName: (user.displayName || '').slice(0, 100),
        updatedAt: serverTimestamp(),
      },
      { merge: true }
    );
  } catch (err) {
    console.warn('Profile sync warning:', err?.message || err);
  }

  if (isAppAuthBridge) {
    try {
      state.bridgeDeepLink = await buildBridgeDeepLink(user);
    } catch (err) {
      state.authError = err?.message || String(err);
    }
    render();
    return;
  }

  const devicesPath = `users/${user.uid}/devices`;
  unsubDevices = onSnapshot(
    collection(db, 'users', user.uid, 'devices'),
    (snap) => {
      const list = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      list.sort((a, b) => {
        const oa = isDeviceOnline(a) ? 1 : 0;
        const ob = isDeviceOnline(b) ? 1 : 0;
        if (oa !== ob) return ob - oa;
        return (b.lastSeenAt?.toMillis?.() || 0) - (a.lastSeenAt?.toMillis?.() || 0);
      });
      state.devices = list;
      if (!state.selectedDeviceId && list.length > 0) {
        selectDevice(list[0].id);
      } else if (state.selectedDeviceId && !list.some((d) => d.id === state.selectedDeviceId)) {
        stopDeviceListeners();
        state.selectedDeviceId = list[0]?.id || null;
        if (state.selectedDeviceId) selectDevice(state.selectedDeviceId);
      }
      render();
    },
    (err) => {
      try {
        handleFirestoreError(err, OperationType.LIST, devicesPath);
      } catch (e) {
        setBanner(`讀取裝置列表失敗：${err.message}`, true);
      }
    }
  );
  render();
});

function renderAuthBridge() {
  const standaloneUrl = window.location.href;
  if (!state.authResolved) {
    appEl.innerHTML = `<div class="shell"><div class="card hero-card"><p>載入登入狀態中...</p></div></div>`;
    return;
  }
  if (!state.user) {
    appEl.innerHTML = `
      <div class="shell">
        <div class="card hero-card">
          <div class="hero-icon">📷</div>
          <h2>連結 DeskHub Cam 帳號</h2>
          <p>請使用你的 Google 帳號登入。登入後將自動跳回 <strong>DeskHub Cam</strong> App，並將舊手機與新手機安全配對（每位使用者的鏡頭資料完全隔離）。</p>
          ${state.authError ? `<div class="banner error">${escapeHtml(state.authError)}</div>` : ''}
          <button class="btn btn-primary" id="btn-signin" style="width:100%;">使用 Google 帳號登入</button>
          ${state.showBrowserFallback ? `<a class="fallback-link" href="${escapeHtml(standaloneUrl)}" target="_blank" rel="noopener noreferrer">Open in Browser to Sign In</a>` : ''}
        </div>
      </div>
    `;
    document.getElementById('btn-signin')?.addEventListener('click', handleSignInClick);
    return;
  }

  appEl.innerHTML = `
    <div class="shell">
      <div class="card hero-card">
        <div class="hero-icon">✅</div>
        <h2>Google 帳號已登入</h2>
        <p>目前帳號：<strong>${escapeHtml(state.user.email || state.user.displayName || state.user.uid)}</strong><br/>點擊下方按鈕返回 <strong>DeskHub Cam</strong> App 完成綁定。</p>
        ${state.authError ? `<div class="banner error">${escapeHtml(state.authError)}</div>` : ''}
        <div style="display:flex;flex-direction:column;gap:10px;">
          ${state.bridgeDeepLink ? `<a class="btn btn-primary" href="${escapeHtml(state.bridgeDeepLink)}">返回 DeskHub Cam 完成綁定</a>` : ''}
          <button class="btn" id="btn-switch">切換其他 Google 帳號</button>
        </div>
      </div>
    </div>
  `;
  document.getElementById('btn-switch')?.addEventListener('click', async () => {
    await signOutUser();
    handleSignInClick();
  });
}

function renderViewer() {
  const standaloneUrl = window.location.href;
  if (!state.authResolved) {
    appEl.innerHTML = `<div class="shell"><div class="card hero-card"><p>正在檢查登入狀態...</p></div></div>`;
    return;
  }

  if (!state.user) {
    appEl.innerHTML = `
      <div class="shell">
        <div class="card hero-card">
          <div class="hero-icon">🎥</div>
          <h2>DeskHub Cam 遠端監視台</h2>
          <p>使用與舊手機相同的 Google 帳號登入，即可跨網路查看即時畫面，並遠端控制拍照、開始／停止錄影、切換前後鏡頭與手電筒。</p>
          ${state.authError ? `<div class="banner error">${escapeHtml(state.authError)}</div>` : ''}
          <button class="btn btn-primary" id="btn-signin" style="width:100%;">使用 Google 帳號登入</button>
          ${state.showBrowserFallback ? `<a class="fallback-link" href="${escapeHtml(standaloneUrl)}" target="_blank" rel="noopener noreferrer">Open in Browser to Sign In</a>` : ''}
        </div>
      </div>
    `;
    document.getElementById('btn-signin')?.addEventListener('click', handleSignInClick);
    return;
  }

  const selected = state.devices.find((d) => d.id === state.selectedDeviceId) || null;
  const selectedOnline = isDeviceOnline(selected);
  const frameSrc = state.liveFrame?.frameBase64
    ? `data:image/jpeg;base64,${state.liveFrame.frameBase64}`
    : null;
  const latestCmd = state.commands[0] || null;

  appEl.innerHTML = `
    <div class="shell">
      <div class="topbar">
        <div class="brand">
          <div class="brand-dot"></div>
          <div>
            <h1>DeskHub Cam</h1>
            <span>跨網路安全監視台（獨立帳號隔離）</span>
          </div>
        </div>
        <div class="user-pill">
          <span class="email">${escapeHtml(state.user.email || state.user.displayName || '已登入')}</span>
          <button class="btn btn-sm" id="btn-signout">登出</button>
        </div>
      </div>

      ${state.banner ? `<div class="banner ${state.bannerError ? 'error' : ''}">${escapeHtml(state.banner)}</div>` : ''}

      <div class="card">
        <div class="section-title">
          <span>我的監視器鏡頭（${state.devices.length}）</span>
        </div>
        ${
          state.devices.length === 0
            ? `<p style="color:var(--muted);font-size:0.9rem;line-height:1.6;">
                尚未偵測到舊手機鏡頭。請在舊手機安裝 <strong>DeskHub Cam</strong>，進入「監視器」頁面並登入同一個 Google 帳號後開啟鏡頭待命，這裡就會自動出現。
              </p>`
            : `<div class="device-grid">
                ${state.devices
                  .map((dev) => {
                    const online = isDeviceOnline(dev);
                    const isSel = dev.id === state.selectedDeviceId;
                    return `
                      <button class="device-item ${isSel ? 'selected' : ''}" data-device-id="${escapeHtml(dev.id)}">
                        <div class="device-head">
                          <span class="device-name">${escapeHtml(dev.name)}</span>
                          <span class="badge ${online ? 'online' : 'offline'}">${online ? '● 線上' : '離線'}</span>
                        </div>
                        <div class="device-meta">
                          <span>${dev.lensFacing === 'front' ? '前鏡頭' : '後鏡頭'}</span>
                          <span>電量 ${dev.batteryPercent >= 0 ? dev.batteryPercent + '%' : '--'}</span>
                          <span>${Number(dev.batteryTempC || 0).toFixed(1)}°C</span>
                          ${dev.isRecording ? `<span class="badge rec">REC ${formatDuration(dev.recordingDurationSec)}</span>` : ''}
                        </div>
                      </button>
                    `;
                  })
                  .join('')}
              </div>`
        }
      </div>

      ${
        selected
          ? `
        <div class="card">
          <div class="section-title">
            <span>即時畫面 — ${escapeHtml(selected.name)}</span>
            <button class="btn btn-sm btn-danger" id="btn-remove-device">移除裝置</button>
          </div>

          <div class="viewer-stage">
            ${
              frameSrc
                ? `<img src="${frameSrc}" alt="Live camera feed" />`
                : `<div class="stage-placeholder">
                    ${selectedOnline ? '正在喚醒舊手機鏡頭串流，請稍候 1–3 秒...' : '此舊手機目前離線，上線後將自動恢復即時畫面'}
                  </div>`
            }
            <div class="stage-hud">
              <div class="hud-chip">
                <span class="pulse-dot ${selected.isRecording ? 'rec' : ''}"></span>
                ${selected.isRecording ? `錄影中 ${formatDuration(selected.recordingDurationSec)}` : selectedOnline ? 'LIVE 即時' : '離線'}
              </div>
              <div class="hud-chip">
                ${selected.lensFacing === 'front' ? '前鏡頭' : '後鏡頭'}
                ${selected.torchOn ? ' · 🔦 開' : ''}
                ${state.liveFrame?.capturedAt ? ' · ' + formatTime(state.liveFrame.capturedAt) : ''}
              </div>
            </div>
          </div>

          <div class="controls-row">
            <button class="btn btn-primary" id="cmd-photo" ${!selectedOnline || state.busyAction ? 'disabled' : ''}>📸 遠端拍照</button>
            <button class="btn ${selected.isRecording ? 'btn-rec-active' : 'btn-danger'}" id="cmd-record" ${!selectedOnline || state.busyAction ? 'disabled' : ''}>
              ${selected.isRecording ? '⏹ 停止錄影' : '⏺ 開始錄影'}
            </button>
            <button class="btn" id="cmd-switch" ${!selectedOnline || state.busyAction ? 'disabled' : ''}>🔄 切換鏡頭</button>
            <button class="btn" id="cmd-torch" ${!selectedOnline || state.busyAction ? 'disabled' : ''}>
              ${selected.torchOn ? '🔦 關閉手電筒' : '🔦 開啟手電筒'}
            </button>
          </div>

          ${
            latestCmd
              ? `<div class="cmd-log">最近指令：<strong>${escapeHtml(latestCmd.action)}</strong> · 狀態：${escapeHtml(latestCmd.status)}${latestCmd.resultMessage ? '（' + escapeHtml(latestCmd.resultMessage) + '）' : ''}</div>`
              : ''
          }
          ${selected.lastError ? `<div class="cmd-log" style="color:#fda4af;">裝置回報：${escapeHtml(selected.lastError)}</div>` : ''}
        </div>

        <div class="card">
          <div class="section-title">
            <span>遠端拍照與錄影紀錄（${state.captures.length}）</span>
          </div>
          ${
            state.captures.length === 0
              ? `<p style="color:var(--muted);font-size:0.86rem;">尚無紀錄。按下「遠端拍照」後，高畫質照片會存於舊手機並即時回傳預覽到這裡供你下載。</p>`
              : `<div class="captures-grid">
                  ${state.captures
                    .map((cap) => {
                      const imgUrl = cap.thumbnailBase64 ? `data:image/jpeg;base64,${cap.thumbnailBase64}` : null;
                      return `
                        <div class="capture-card">
                          ${
                            cap.type === 'photo' && imgUrl
                              ? `<img class="capture-thumb" src="${imgUrl}" alt="Captured photo" />`
                              : `<div class="capture-video-box">
                                  <span style="font-size:1.6rem;">🎬</span>
                                  <span>錄影檔 ${formatDuration(cap.durationSec)}</span>
                                </div>`
                          }
                          <div class="capture-foot">
                            <span>${cap.type === 'photo' ? '相片' : '錄影'} · ${formatTime(cap.createdAt)}</span>
                            ${cap.localPath ? `<span style="font-size:0.68rem;word-break:break-all;">${escapeHtml(cap.localPath)}</span>` : ''}
                            <div class="capture-actions">
                              ${
                                imgUrl
                                  ? `<a class="btn btn-primary" href="${imgUrl}" download="DeskHubCam_${escapeHtml(cap.id)}.jpg">下載</a>`
                                  : ''
                              }
                              <button class="btn btn-danger" data-delete-cap="${escapeHtml(cap.id)}">刪除</button>
                            </div>
                          </div>
                        </div>
                      `;
                    })
                    .join('')}
                </div>`
          }
        </div>
      `
          : ''
      }
    </div>
  `;

  document.getElementById('btn-signout')?.addEventListener('click', () => signOutUser());
  document.querySelectorAll('[data-device-id]').forEach((el) => {
    el.addEventListener('click', () => selectDevice(el.getAttribute('data-device-id')));
  });
  document.getElementById('cmd-photo')?.addEventListener('click', () => sendCommand('TAKE_PHOTO', '遠端拍照'));
  document.getElementById('cmd-record')?.addEventListener('click', () => {
    if (selected?.isRecording) {
      sendCommand('STOP_RECORD', '停止錄影');
    } else {
      sendCommand('START_RECORD', '開始錄影');
    }
  });
  document.getElementById('cmd-switch')?.addEventListener('click', () => sendCommand('SWITCH_CAMERA', '切換鏡頭'));
  document.getElementById('cmd-torch')?.addEventListener('click', () => sendCommand('TOGGLE_TORCH', '開關手電筒'));
  document.getElementById('btn-remove-device')?.addEventListener('click', () => {
    if (selected && confirm(`確定移除裝置「${selected.name}」的雲端紀錄嗎？`)) {
      removeDevice(selected.id);
    }
  });
  document.querySelectorAll('[data-delete-cap]').forEach((el) => {
    el.addEventListener('click', () => deleteCapture(el.getAttribute('data-delete-cap')));
  });
}

function render() {
  if (isAppAuthBridge) {
    renderAuthBridge();
  } else {
    renderViewer();
  }
}

render();
