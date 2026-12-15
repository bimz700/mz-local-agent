// Mz Local Agent Desktop — main process (Electron).
// Dibuat oleh Bima Aldyansyah bersama Muse (Meta AI). Lisensi MIT.
const { app, BrowserWindow, ipcMain, dialog, shell, safeStorage, Notification, Menu, clipboard } = require('electron');
const fs = require('fs');
const path = require('path');
const os = require('os');
const crypto = require('crypto');
const https = require('https');
const http = require('http');
const { spawn, execFile } = require('child_process');
const CATALOG = require('./catalog');

const PRESETS = [
  { name: 'OpenRouter', base: 'https://openrouter.ai/api/v1', model: 'openai/gpt-4o-mini', key: true },
  { name: 'OpenAI', base: 'https://api.openai.com/v1', model: 'gpt-4o-mini', key: true },
  { name: 'Groq', base: 'https://api.groq.com/openai/v1', model: 'llama-3.3-70b-versatile', key: true },
  { name: 'DeepSeek', base: 'https://api.deepseek.com/v1', model: 'deepseek-chat', key: true },
  { name: 'Together AI', base: 'https://api.together.xyz/v1', model: 'meta-llama/Llama-3.3-70B-Instruct-Turbo', key: true },
  { name: 'Ollama (LAN PC)', base: 'http://192.168.1.10:11434/v1', model: 'llama3.2', key: false },
  { name: 'LM Studio (LAN PC)', base: 'http://192.168.1.10:1234/v1', model: '', key: false },
  { name: 'Custom', base: '', model: '', key: false },
];
// Provider generate/edit gambar. Model dapat diedit user; key per provider di safeStorage.
const IMAGE_PROVIDERS = [
  { id: 'openrouter', name: 'OpenRouter', model: 'google/gemini-2.5-flash-image', base: 'https://openrouter.ai/api/v1', secret: 'apikey_0', edit: true, note: 'Chat-completions image modality.' },
  { id: 'openai', name: 'OpenAI', model: 'gpt-image-1', base: 'https://api.openai.com/v1', secret: 'apikey_1', edit: true, note: '/images/generations dan /images/edits.' },
  { id: 'fal', name: 'fal.ai', model: 'fal-ai/flux/dev', base: 'https://queue.fal.run', secret: 'fal_apikey', edit: true, note: 'Model = endpoint fal; untuk edit pakai endpoint image-to-image.' },
  { id: 'stability', name: 'Stability AI', model: 'core', base: 'https://api.stability.ai/v2beta/stable-image/generate', secret: 'imgkey_stability', edit: false, note: 'Model: core, ultra, atau sd3. Edit butuh mask, belum didukung di sini.' },
  { id: 'replicate', name: 'Replicate', model: 'black-forest-labs/flux-schnell', base: 'https://api.replicate.com/v1', secret: 'imgkey_replicate', edit: true, note: 'Model format owner/nama; edit tergantung model.' },
  { id: 'together', name: 'Together AI', model: 'black-forest-labs/FLUX.1-schnell-Free', base: 'https://api.together.xyz/v1', secret: 'apikey_4', edit: false, note: '/images/generations. Edit gambar tidak didukung.' },
  { id: 'custom', name: 'Custom (OpenAI-compatible)', model: '', base: '', secret: 'imgkey_custom', edit: true, note: 'Base URL sendiri, endpoint /images/generations.' },
];
// Whitelist pengaturan yang ikut backup — persis Android v1.6.
const SET_STR = ['system','temperature','local_model','agent_mode','agent_tasks','media_image_model','media_fal_endpoint','conv_active_id','ui_language',
  ...Array.from({length:8},(_,i)=>'base_'+i), ...Array.from({length:8},(_,i)=>'model_'+i)];
const SET_INT = ['mode','preset','local_answer_length'];
const LOCAL_STR = ['max_tokens','media_ratio','media_video_duration','media_video_ratio','media_fal_extra','media_image_provider','media_img_base_custom',
  ...IMAGE_PROVIDERS.map(p=>'media_img_model_'+p.id)]; // khusus desktop, tidak ikut backup Android
const SET_BOOL = ['dl_wifi_only','agent_battery_override','media_cost_confirm'];

let win = null;
const dataDir = () => app.getPath('userData');
const modelsDir = () => path.join(dataDir(), 'models');
const mediaDir = () => path.join(dataDir(), 'media');
const convFile = () => path.join(dataDir(), 'conversations.json');
const setFile = () => path.join(dataDir(), 'settings.json');
const secretFile = () => path.join(dataDir(), 'secrets.json');

function logLine(msg) {
  try { fs.mkdirSync(dataDir(), { recursive: true });
    fs.appendFileSync(path.join(dataDir(), 'startup.log'), new Date().toISOString() + ' ' + msg + '\n'); } catch {}
}
process.on('uncaughtException', e => logLine('uncaughtException: ' + (e && e.stack || e)));
process.on('unhandledRejection', e => logLine('unhandledRejection: ' + (e && e.stack || e)));
function readJson(f, dflt) {
  let raw; try { raw = fs.readFileSync(f, 'utf8'); } catch { return dflt; }
  try { return JSON.parse(raw); } catch (e) {
    // State rusak jangan membuat aplikasi gagal dibuka: simpan salinan, pakai default aman.
    try { fs.renameSync(f, f + '.corrupt-' + Date.now()); } catch {}
    logLine('JSON rusak dibackup dan direset: ' + f + ' (' + e.message + ')');
    return dflt;
  }
}
function writeJson(f, v) { fs.mkdirSync(path.dirname(f), { recursive: true }); const t = f + '.tmp'; fs.writeFileSync(t, JSON.stringify(v)); fs.renameSync(t, f); }

function loadSettings() {
  const s = readJson(setFile(), null);
  const d = { strings: { temperature: '0.7', max_tokens: '0', ui_language: 'auto', media_image_model: 'google/gemini-2.5-flash-image', media_fal_endpoint: 'fal-ai/kling-video/v2.5-turbo/pro/text-to-video', media_ratio: '1:1', media_image_provider: 'openrouter', media_img_base_custom: '', media_video_duration: '5', media_video_ratio: '16:9', media_fal_extra: '' },
              ints: { mode: 0, preset: 0, local_answer_length: 1 }, bools: { media_cost_confirm: true } };
  if (!s || typeof s !== 'object') return d;
  for (const k of [...SET_STR, ...LOCAL_STR]) if (typeof s.strings?.[k] === 'string') d.strings[k] = s.strings[k];
  for (const k of SET_INT) if (Number.isFinite(s.ints?.[k])) d.ints[k] = s.ints[k];
  for (const k of SET_BOOL) if (typeof s.bools?.[k] === 'boolean') d.bools[k] = s.bools[k];
  return d;
}
let settings = null;
// API key: safeStorage (keychain OS) bila tersedia; fallback file permission 0600.
function loadSecrets() { return readJson(secretFile(), {}); }
function getSecret(k) {
  const s = loadSecrets()[k]; if (!s) return '';
  try { if (s.enc && safeStorage.isEncryptionAvailable()) return safeStorage.decryptString(Buffer.from(s.v, 'base64')); } catch {}
  return s.enc ? '' : (s.v || '');
}
function setSecret(k, v) {
  const all = loadSecrets();
  if (!v) delete all[k];
  else if (safeStorage.isEncryptionAvailable()) all[k] = { enc: true, v: safeStorage.encryptString(v).toString('base64') };
  else all[k] = { enc: false, v };
  writeJson(secretFile(), all);
  try { fs.chmodSync(secretFile(), 0o600); } catch {}
}
function loadConvs() {
  const c = readJson(convFile(), null);
  if (!c || !Array.isArray(c.conversations)) return { version: 1, active_id: '', conversations: [] };
  c.conversations = c.conversations.filter(cv => cv && typeof cv === 'object').map(cv => ({
    id: String(cv.id || crypto.randomUUID()), title: String(cv.title || 'Percakapan'),
    created: Number(cv.created) || Date.now(), updated: Number(cv.updated) || Date.now(),
    messages: (Array.isArray(cv.messages) ? cv.messages : [])
      .filter(m => m && typeof m === 'object')
      .map(m => ({ role: m.role === 'user' ? 'user' : 'assistant', content: String(m.content ?? ''), ts: Number(m.ts) || Date.now() })),
  }));
  c.active_id = c.conversations.some(cv => cv.id === c.active_id) ? c.active_id : (c.conversations[0]?.id || '');
  return { version: 1, active_id: c.active_id, conversations: c.conversations };
}
function saveConvs(c) {
  c.conversations = c.conversations.slice(-200);
  for (const cv of c.conversations) cv.messages = (cv.messages || []).slice(-1000);
  writeJson(convFile(), c);
}
function isGguf(f) { try { const b = Buffer.alloc(4); const fd = fs.openSync(f, 'r'); fs.readSync(fd, b, 0, 4, 0); fs.closeSync(fd); return b.toString() === 'GGUF'; } catch { return false; } }
function downloadedModels() {
  fs.mkdirSync(modelsDir(), { recursive: true });
  const files = fs.readdirSync(modelsDir()).filter(f => f.toLowerCase().endsWith('.gguf') && isGguf(path.join(modelsDir(), f)));
  const out = [];
  for (const m of CATALOG) if (files.includes(m.file)) out.push({ file: m.file, name: m.name, size: fs.statSync(path.join(modelsDir(), m.file)).size, catalogId: m.id });
  for (const f of files) if (!CATALOG.some(m => m.file === f)) out.push({ file: f, name: f, size: fs.statSync(path.join(modelsDir(), f)).size, catalogId: null });
  return out;
}
function partialDownloads() {
  const out = {};
  try {
    for (const f of fs.readdirSync(modelsDir())) {
      if (!f.endsWith('.gguf.part.meta.json')) continue;
      const file = f.replace(/\.part\.meta\.json$/, '');
      const m = CATALOG.find(x => x.file === file); if (!m) continue;
      const meta = readJson(path.join(modelsDir(), f), null);
      if (!meta || !Array.isArray(meta.segs)) continue;
      const done = meta.segs.reduce((a, sg) => a + (sg.done || 0), 0);
      if (done > 0 && done < m.size) out[m.id] = { done, size: m.size, paused: !downloads.has(m.id) };
    }
  } catch {}
  for (const [id, st] of downloads) {
    const done = st.meta.segs.reduce((a, sg) => a + sg.done, 0);
    out[id] = { done, size: st.model.size, paused: st.paused };
  }
  return out;
}
function modelsStorage() {
  let total = 0, count = 0;
  try { for (const f of fs.readdirSync(modelsDir())) { const fp = path.join(modelsDir(), f);
    if (fs.statSync(fp).isFile()) { total += fs.statSync(fp).size; if (f.endsWith('.gguf')) count++; } } } catch {}
  let free = 0; try { const st = fs.statfsSync(modelsDir()); free = st.bavail * st.bsize; } catch {}
  return { dir: modelsDir(), totalSize: total, count, freeSize: free };
}
function normalizeBase(u) {
  u = (u || '').trim().replace(/\/+$/, '');
  u = u.replace(/\/(chat\/completions|models)$/, '').replace(/\/+$/, '');
  if (u && !/^https?:\/\//i.test(u)) u = (/^(localhost|\d+\.\d+\.\d+\.\d+)/.test(u) ? 'http://' : 'https://') + u;
  return u;
}
function send(channel, payload) { if (win && !win.isDestroyed()) win.webContents.send(channel, payload); }
function notifyDone(title, body, convId) {
  if (win && win.isFocused()) return;
  if (!Notification.isSupported()) return;
  const n = new Notification({ title, body });
  n.on('click', () => { if (win) { win.show(); win.focus(); send('open-conv', convId); } });
  n.show();
}

// ---------- chat streaming (cloud/LAN/local-server semua OpenAI-compatible) ----------
let chatAbort = null;
async function streamChat({ base, key, model, messages, temperature, maxTokens }, onToken) {
  const headers = { 'Content-Type': 'application/json', 'Accept': 'application/json, text/event-stream' };
  if (key) headers.Authorization = 'Bearer ' + key;
  if (base.includes('openrouter.ai')) { headers['HTTP-Referer'] = 'https://aichat.local'; headers['X-Title'] = 'Mz Local Agent'; }
  const body = { model, messages, temperature, stream: true };
  if (maxTokens) body.max_tokens = maxTokens;
  chatAbort = new AbortController();
  const res = await fetch(base + '/chat/completions', { method: 'POST', headers, body: JSON.stringify(body), signal: chatAbort.signal });
  if (!res.ok) throw new Error('HTTP ' + res.status + ': ' + (await res.text()).slice(0, 300));
  const ct = res.headers.get('content-type') || '';
  if (!ct.includes('text/event-stream')) {
    const j = await res.json();
    const t = j.choices?.[0]?.message?.content || j.choices?.[0]?.text || '';
    if (t) onToken(t);
    return;
  }
  const reader = res.body.getReader(); const dec = new TextDecoder(); let buf = '';
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    buf += dec.decode(value, { stream: true });
    let i;
    while ((i = buf.indexOf('\n')) >= 0) {
      const line = buf.slice(0, i).trim(); buf = buf.slice(i + 1);
      if (!line.startsWith('data:')) continue;
      const data = line.slice(5).trim();
      if (data === '[DONE]') return;
      try {
        const j = JSON.parse(data);
        if (j.error) { onToken('\n[Error dari provider: ' + (j.error.message || j.error) + ']'); return; }
        const t = j.choices?.[0]?.delta?.content || j.choices?.[0]?.message?.content || '';
        if (t) onToken(t);
      } catch {}
    }
  }
}

// ---------- local offline: llama-server sidecar ----------
let llamaProc = null, llamaModel = null, llamaPort = 0;
const llamaPidFile = () => path.join(dataDir(), 'llama-server.pid.json');
function killTree(pid) {
  if (!pid) return;
  if (process.platform === 'win32') { try { execFile('taskkill', ['/pid', String(pid), '/T', '/F'], () => {}); } catch {} }
  else { try { process.kill(-pid, 'SIGTERM'); } catch { try { process.kill(pid, 'SIGTERM'); } catch {} } }
}
async function cleanOrphanLlama() {
  const info = readJson(llamaPidFile(), null);
  try { fs.unlinkSync(llamaPidFile()); } catch {}
  if (!info || !info.pid || !info.port) return;
  // Hanya bunuh bila port lama benar-benar menjawab health llama-server (hindari PID reuse).
  try {
    const ctrl = new AbortController(); const to = setTimeout(() => ctrl.abort(), 1200);
    const r = await fetch(`http://127.0.0.1:${info.port}/health`, { signal: ctrl.signal }); clearTimeout(to);
    if (r.ok) { logLine('Membersihkan llama-server yatim pid=' + info.pid + ' port=' + info.port); killTree(info.pid); }
  } catch {}
}
function llamaBin() {
  const plat = process.platform === 'win32' ? 'win-x64' : process.platform === 'darwin' ? 'macos-arm64' : 'linux-x64';
  const exe = process.platform === 'win32' ? 'llama-server.exe' : 'llama-server';
  const bases = [path.join(process.resourcesPath || '', 'llama', plat), path.join(__dirname, '..', 'resources', 'llama', plat)];
  for (const b of bases) { const p = path.join(b, exe); if (fs.existsSync(p)) return { bin: p, dir: b }; }
  return null;
}
async function ensureLlama(modelFile) {
  if (llamaProc && llamaModel === modelFile) return llamaPort;
  stopLlama();
  const found = llamaBin();
  if (!found) throw new Error('Binary llama-server tidak ditemukan di paket aplikasi.');
  llamaPort = 18787 + Math.floor(Math.random() * 500);
  const threads = Math.max(2, os.cpus().length - 1);
  const env = { ...process.env };
  if (process.platform === 'linux') env.LD_LIBRARY_PATH = found.dir + (env.LD_LIBRARY_PATH ? ':' + env.LD_LIBRARY_PATH : '');
  if (process.platform === 'darwin') env.DYLD_LIBRARY_PATH = found.dir + (env.DYLD_LIBRARY_PATH ? ':' + env.DYLD_LIBRARY_PATH : '');
  llamaProc = spawn(found.bin, ['-m', path.join(modelsDir(), modelFile), '--host', '127.0.0.1', '--port', String(llamaPort),
    '-c', '4096', '-t', String(threads), '--jinja'],
    { cwd: found.dir, env, stdio: ['ignore', 'pipe', 'pipe'], detached: process.platform !== 'win32', windowsHide: true });
  try { writeJson(llamaPidFile(), { pid: llamaProc.pid, port: llamaPort, model: modelFile, started: Date.now() }); } catch {}
  llamaModel = modelFile;
  let log = '';
  llamaProc.stderr.on('data', d => { log = (log + d).slice(-4000); });
  llamaProc.on('exit', () => { llamaProc = null; llamaModel = null; try { fs.unlinkSync(llamaPidFile()); } catch {} });
  const deadline = Date.now() + 180000;
  for (;;) {
    if (!llamaProc) throw new Error('llama-server berhenti saat memuat model. ' + log.slice(-500));
    try { const r = await fetch(`http://127.0.0.1:${llamaPort}/health`); if (r.ok) return llamaPort; } catch {}
    if (Date.now() > deadline) { stopLlama(); throw new Error('Memuat model local terlalu lama.'); }
    await new Promise(r => setTimeout(r, 500));
  }
}
function stopLlama() {
  if (llamaProc) { const pid = llamaProc.pid; llamaProc = null; llamaModel = null; killTree(pid); }
  try { fs.unlinkSync(llamaPidFile()); } catch {}
}

// ---------- download model: 4 koneksi Range, pause/lanjut/batal ----------
const downloads = new Map(); // id -> state
function httpGet(url, headers, redirects = 5) {
  return new Promise((resolve, reject) => {
    const mod = url.startsWith('https:') ? https : http;
    const req = mod.get(url, { headers: { 'User-Agent': 'MzLocalAgent/1.6', ...headers } }, res => {
      if ([301,302,303,307,308].includes(res.statusCode) && res.headers.location && redirects > 0) {
        res.resume(); resolve(httpGet(new URL(res.headers.location, url).href, headers, redirects - 1));
      } else resolve(res);
    });
    req.on('error', reject);
  });
}
async function startDownload(model) {
  if (downloads.has(model.id)) return;
  fs.mkdirSync(modelsDir(), { recursive: true });
  const part = path.join(modelsDir(), model.file + '.part');
  const metaF = part + '.meta.json';
  let meta = readJson(metaF, null);
  const SEG = 4;
  if (!meta || meta.size !== model.size || !fs.existsSync(part)) {
    meta = { size: model.size, segs: [] };
    const chunk = Math.ceil(model.size / SEG);
    for (let i = 0; i < SEG; i++) meta.segs.push({ start: i * chunk, end: Math.min(model.size, (i + 1) * chunk) - 1, done: 0 });
    const fd = fs.openSync(part, 'w'); fs.ftruncateSync(fd, model.size); fs.closeSync(fd);
  }
  const st = { model, meta, part, metaF, paused: false, cancelled: false, reqs: [], started: Date.now(), bytesAtStart: meta.segs.reduce((a, s) => a + s.done, 0) };
  downloads.set(model.id, st);
  const emit = () => {
    const done = meta.segs.reduce((a, s) => a + s.done, 0);
    const dt = (Date.now() - st.started) / 1000;
    const speed = dt > 0.5 ? (done - st.bytesAtStart) / dt : 0;
    send('download-progress', { id: model.id, done, size: model.size, speed, eta: speed > 0 ? Math.round((model.size - done) / speed) : null, paused: st.paused });
  };
  const saveMeta = () => writeJson(metaF, meta);
  const timer = setInterval(() => { saveMeta(); emit(); }, 750);
  try {
    await Promise.all(meta.segs.map(async seg => {
      while (seg.start + seg.done <= seg.end && !st.paused && !st.cancelled) {
        const from = seg.start + seg.done;
        const res = await httpGet(model.url, { Range: `bytes=${from}-${seg.end}` });
        if (res.statusCode !== 206 && res.statusCode !== 200) throw new Error('HTTP ' + res.statusCode);
        if (res.statusCode === 200 && from > 0) { res.resume(); throw new Error('Server tidak mendukung Range'); }
        st.reqs.push(res);
        const fd = fs.openSync(part, 'r+');
        try {
          for await (const buf of res) {
            if (st.paused || st.cancelled) break;
            fs.writeSync(fd, buf, 0, buf.length, seg.start + seg.done);
            seg.done += buf.length;
          }
        } finally { fs.closeSync(fd); }
      }
    }));
  } catch (e) {
    clearInterval(timer); saveMeta(); downloads.delete(model.id);
    if (!st.paused && !st.cancelled) send('download-error', { id: model.id, error: String(e.message || e) });
    emit(); return;
  }
  clearInterval(timer); saveMeta(); emit();
  const done = meta.segs.reduce((a, s) => a + s.done, 0);
  downloads.delete(model.id);
  if (st.cancelled) return;
  if (done >= model.size && !st.paused) {
    if (!isGguf(part)) { send('download-error', { id: model.id, error: 'File hasil download bukan GGUF valid.' }); return; }
    fs.renameSync(part, path.join(modelsDir(), model.file));
    try { fs.unlinkSync(metaF); } catch {}
    send('download-done', { id: model.id });
    notifyDone('Mz Local Agent', 'Model ' + model.name + ' selesai didownload.', '');
  }
}

// ---------- backup kompatibel Android ----------
function backupSummary() {
  const convs = loadConvs();
  const models = fs.existsSync(modelsDir()) ? fs.readdirSync(modelsDir()).filter(f => f.endsWith('.gguf')) : [];
  const media = fs.existsSync(mediaDir()) ? fs.readdirSync(mediaDir()) : [];
  const sizeOf = (dir, arr) => arr.reduce((a, f) => a + fs.statSync(path.join(dir, f)).size, 0);
  return { conversations: convs.conversations.length, models: models.length, modelsSize: sizeOf(modelsDir(), models),
           media: media.length, mediaSize: sizeOf(mediaDir(), media) };
}
async function exportBackup() {
  const { filePath, canceled } = await dialog.showSaveDialog(win, { defaultPath: 'mz-local-agent-backup.zip', filters: [{ name: 'Backup', extensions: ['zip'] }] });
  if (canceled || !filePath) return { ok: false };
  const AdmZip = require('adm-zip');
  const zip = new AdmZip();
  const convs = loadConvs();
  const models = fs.existsSync(modelsDir()) ? fs.readdirSync(modelsDir()).filter(f => f.endsWith('.gguf')) : [];
  const media = fs.existsSync(mediaDir()) ? fs.readdirSync(mediaDir()) : [];
  const manifest = { format: 'mz-local-agent-backup', version: 1, created_at: Date.now(),
    conversations: convs.conversations.length, models: models.length, media: media.length, contains_api_keys: false };
  zip.addFile('manifest.json', Buffer.from(JSON.stringify(manifest)));
  zip.addFile('conversations.json', Buffer.from(JSON.stringify(convs)));
  const s = { strings: {}, ints: {}, bools: {} };
  for (const k of SET_STR) if (settings.strings[k] !== undefined) s.strings[k] = settings.strings[k];
  for (const k of SET_INT) if (settings.ints[k] !== undefined) s.ints[k] = settings.ints[k];
  for (const k of SET_BOOL) if (settings.bools[k] !== undefined) s.bools[k] = settings.bools[k];
  zip.addFile('settings.json', Buffer.from(JSON.stringify(s)));
  for (const f of models) { zip.addLocalFile(path.join(modelsDir(), f), 'models'); }
  for (const f of media) { zip.addLocalFile(path.join(mediaDir(), f), 'media'); }
  for (const e of zip.getEntries()) if (e.entryName.startsWith('models/') || e.entryName.startsWith('media/')) e.header.method = 0; // STORED seperti Android
  zip.writeZip(filePath);
  return { ok: true, path: filePath };
}
async function importBackup() {
  const { filePaths, canceled } = await dialog.showOpenDialog(win, { properties: ['openFile'], filters: [{ name: 'Backup', extensions: ['zip'] }] });
  if (canceled || !filePaths[0]) return { ok: false };
  const AdmZip = require('adm-zip');
  const zip = new AdmZip(filePaths[0]);
  const entries = zip.getEntries();
  if (!entries.length || entries[0].entryName !== 'manifest.json') throw new Error('Bukan file backup Mz Local Agent (manifest tidak ada).');
  const manifest = JSON.parse(entries[0].getData().toString('utf8'));
  if (manifest.format !== 'mz-local-agent-backup' || manifest.version !== 1) throw new Error('Format/versi backup tidak didukung.');
  const staging = path.join(dataDir(), 'import-staging');
  fs.rmSync(staging, { recursive: true, force: true }); fs.mkdirSync(staging, { recursive: true });
  try {
    for (const e of entries.slice(1)) {
      const name = e.entryName;
      if (name.endsWith('/')) continue;
      const ok = name === 'conversations.json' || name === 'settings.json' || name.startsWith('models/') || name.startsWith('media/');
      if (!ok) throw new Error('Entri backup tidak dikenal: ' + name);
      const leaf = name.split('/').pop();
      if (!leaf || leaf.includes('..') || name.includes('\\')) throw new Error('Nama file backup tidak aman: ' + name);
      const target = path.resolve(staging, name);
      if (!target.startsWith(path.resolve(staging) + path.sep)) throw new Error('Path backup keluar folder: ' + name);
      fs.mkdirSync(path.dirname(target), { recursive: true });
      fs.writeFileSync(target, e.getData());
    }
    const convP = path.join(staging, 'conversations.json');
    let convs = null;
    if (fs.existsSync(convP)) { convs = JSON.parse(fs.readFileSync(convP, 'utf8')); if (!Array.isArray(convs.conversations)) throw new Error('conversations.json rusak.'); }
    const setP = path.join(staging, 'settings.json');
    if (fs.existsSync(setP)) {
      const s = JSON.parse(fs.readFileSync(setP, 'utf8'));
      for (const k of SET_STR) if (typeof s.strings?.[k] === 'string') settings.strings[k] = s.strings[k];
      for (const k of SET_INT) if (Number.isFinite(s.ints?.[k])) settings.ints[k] = s.ints[k];
      for (const k of SET_BOOL) if (typeof s.bools?.[k] === 'boolean') settings.bools[k] = s.bools[k];
      writeJson(setFile(), settings);
    }
    if (convs) saveConvs(convs);
    for (const sub of ['models', 'media']) {
      const src = path.join(staging, sub);
      if (fs.existsSync(src)) for (const f of fs.readdirSync(src)) {
        const dest = path.join(sub === 'models' ? modelsDir() : mediaDir(), path.basename(f));
        fs.mkdirSync(path.dirname(dest), { recursive: true }); fs.copyFileSync(path.join(src, f), dest);
      }
    }
    return { ok: true, summary: backupSummary() };
  } finally { fs.rmSync(staging, { recursive: true, force: true }); }
}

// ---------- media ----------
function ratioSize(ratio) {
  const map = { '1:1':[1024,1024], '16:9':[1536,864], '9:16':[864,1536], '4:3':[1280,960], '3:4':[960,1280], '3:2':[1536,1024], '2:3':[1024,1536], '21:9':[1792,768] };
  return map[ratio] || map['1:1'];
}
function dataUrlParts(u) {
  const m = /^data:([^;]+);base64,(.*)$/s.exec(u || '');
  if (!m) throw new Error('Gambar sumber tidak valid.');
  return { mime: m[1], buf: Buffer.from(m[2], 'base64') };
}
async function saveImageResult(buf, extHint) {
  fs.mkdirSync(mediaDir(), { recursive: true });
  const ext = ['png','jpg','jpeg','webp'].includes(extHint) ? extHint : 'png';
  const name = 'img-' + Date.now() + '.' + ext;
  fs.writeFileSync(path.join(mediaDir(), name), buf);
  const mime = ext === 'jpg' || ext === 'jpeg' ? 'image/jpeg' : 'image/' + ext;
  return { file: name, path: path.join(mediaDir(), name), dataUrl: `data:${mime};base64,` + buf.toString('base64'), media: listMedia() };
}
async function saveImageUrl(url) {
  if (String(url).startsWith('data:')) { const { mime, buf } = dataUrlParts(url); return saveImageResult(buf, mime.split('/')[1]); }
  const res = await fetch(url);
  if (!res.ok) throw new Error('Gagal mengunduh hasil gambar: HTTP ' + res.status);
  const ct = res.headers.get('content-type') || '';
  return saveImageResult(Buffer.from(await res.arrayBuffer()), ct.split('/')[1]?.split(';')[0]);
}
async function falQueue(endpoint, payload, key) {
  const sub = await fetch('https://queue.fal.run/' + endpoint.replace(/^\/+|\/+$/g, ''), { method: 'POST',
    headers: { 'Content-Type': 'application/json', Authorization: 'Key ' + key }, body: JSON.stringify(payload) });
  if (!sub.ok) throw new Error('HTTP ' + sub.status + ': ' + (await sub.text()).slice(0, 300));
  const sj = await sub.json();
  if (!sj.status_url || !sj.response_url) return sj; // sebagian endpoint menjawab langsung
  const deadline = Date.now() + 45 * 60 * 1000;
  for (;;) {
    if (Date.now() > deadline) throw new Error('Generate melewati batas 45 menit.');
    await new Promise(r => setTimeout(r, 5000));
    try {
      const st = await (await fetch(sj.status_url, { headers: { Authorization: 'Key ' + key } })).json();
      send('media-progress', { status: st.status });
      if (st.status === 'COMPLETED') break;
      if (st.status === 'FAILED') throw new Error('fal.ai gagal: ' + JSON.stringify(st).slice(0, 250));
    } catch (e) { if (/fal\.ai gagal/.test(e.message)) throw e; }
  }
  return (await fetch(sj.response_url, { headers: { Authorization: 'Key ' + key } })).json();
}
async function openAiImages({ base, key, model, prompt, imageDataUrl, ratio, providerName }) {
  const [w, h] = ratioSize(ratio);
  const size = `${w}x${h}`;
  let res;
  if (imageDataUrl) {
    const { mime, buf } = dataUrlParts(imageDataUrl);
    const form = new FormData();
    form.append('model', model); form.append('prompt', prompt); form.append('size', size);
    form.append('image', new Blob([buf], { type: mime }), 'source.' + (mime.split('/')[1] || 'png'));
    res = await fetch(base + '/images/edits', { method: 'POST', headers: { Authorization: 'Bearer ' + key }, body: form });
  } else {
    res = await fetch(base + '/images/generations', { method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key },
      body: JSON.stringify({ model, prompt, n: 1, size }) });
  }
  if (!res.ok) throw new Error('HTTP ' + res.status + ': ' + (await res.text()).slice(0, 300));
  const j = await res.json();
  const d = j.data?.[0] || {};
  if (d.b64_json) return saveImageResult(Buffer.from(d.b64_json, 'base64'), 'png');
  if (d.url) return saveImageUrl(d.url);
  throw new Error(providerName + ' tidak mengembalikan gambar.');
}
async function mediaImage({ prompt, imageDataUrl, model, ratio, provider, base: baseOverride, apiKey }) {
  const prov = IMAGE_PROVIDERS.find(p => p.id === (provider || settings.strings.media_image_provider)) || IMAGE_PROVIDERS[0];
  model = (model || settings.strings['media_img_model_' + prov.id] || (prov.id === 'openrouter' ? settings.strings.media_image_model : '') || prov.model || '').trim();
  if (!model) throw new Error('Model gambar ' + prov.name + ' belum diisi.');
  const key = apiKey || getSecret(prov.secret);
  if (!key) throw new Error('API key ' + prov.name + ' belum diisi. Isi di panel Media / Pengaturan Provider.');
  if (imageDataUrl && !prov.edit) throw new Error(prov.name + ' di aplikasi ini hanya untuk generate gambar baru. ' + prov.note);
  const [w, h] = ratioSize(ratio);
  if (prov.id === 'openrouter') {
    const base = normalizeBase(settings.strings.base_0 || PRESETS[0].base);
    const content = [{ type: 'text', text: prompt }];
    if (imageDataUrl) content.push({ type: 'image_url', image_url: { url: imageDataUrl } });
    const res = await fetch(base + '/chat/completions', { method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key, 'HTTP-Referer': 'https://aichat.local', 'X-Title': 'Mz Local Agent' },
      body: JSON.stringify({ model, messages: [{ role: 'user', content }], modalities: ['image', 'text'], ...(ratio ? { image_config: { aspect_ratio: ratio } } : {}) }) });
    if (!res.ok) throw new Error('HTTP ' + res.status + ': ' + (await res.text()).slice(0, 300));
    const j = await res.json();
    const msg = j.choices?.[0]?.message || {};
    const url = msg.images?.[0]?.image_url?.url || msg.images?.[0]?.url;
    if (!url) throw new Error('OpenRouter tidak mengembalikan gambar.');
    const out = await saveImageUrl(url); out.text = msg.content || ''; return out;
  }
  if (prov.id === 'openai' || prov.id === 'custom' || prov.id === 'together') {
    const base = normalizeBase(baseOverride || (prov.id === 'custom' ? settings.strings.media_img_base_custom : prov.base));
    if (!base) throw new Error('Base URL provider gambar Custom belum diisi.');
    if (prov.id === 'together') {
      const res = await fetch(base + '/images/generations', { method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key },
        body: JSON.stringify({ model, prompt, width: w, height: h, n: 1, response_format: 'base64' }) });
      if (!res.ok) throw new Error('HTTP ' + res.status + ': ' + (await res.text()).slice(0, 300));
      const j = await res.json(); const d = j.data?.[0] || {};
      if (d.b64_json) return saveImageResult(Buffer.from(d.b64_json, 'base64'), 'png');
      if (d.url) return saveImageUrl(d.url);
      throw new Error('Together AI tidak mengembalikan gambar.');
    }
    return openAiImages({ base, key, model, prompt, imageDataUrl, ratio, providerName: prov.name });
  }
  if (prov.id === 'fal') {
    const payload = { prompt, image_size: { width: w, height: h }, num_images: 1 };
    if (imageDataUrl) payload.image_url = imageDataUrl;
    const rj = await falQueue(model, payload, key);
    const url = rj.images?.[0]?.url || rj.image?.url;
    if (!url) throw new Error('fal.ai tidak mengembalikan gambar. ' + JSON.stringify(rj).slice(0, 200));
    return saveImageUrl(url);
  }
  if (prov.id === 'stability') {
    const form = new FormData();
    form.append('prompt', prompt); form.append('aspect_ratio', ratio || '1:1'); form.append('output_format', 'png');
    if (model === 'sd3') form.append('model', 'sd3.5-large');
    const res = await fetch(prov.base + '/' + model, { method: 'POST',
      headers: { Authorization: 'Bearer ' + key, Accept: 'image/*' }, body: form });
    if (!res.ok) throw new Error('HTTP ' + res.status + ': ' + (await res.text()).slice(0, 300));
    return saveImageResult(Buffer.from(await res.arrayBuffer()), 'png');
  }
  if (prov.id === 'replicate') {
    if (!/^[\w.-]+\/[\w.-]+$/.test(model)) throw new Error('Model Replicate harus format owner/nama, mis. black-forest-labs/flux-schnell.');
    const input = { prompt, aspect_ratio: ratio || '1:1', output_format: 'png' };
    if (imageDataUrl) input.image = imageDataUrl;
    const sub = await fetch(`${prov.base}/models/${model}/predictions`, { method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key }, body: JSON.stringify({ input }) });
    if (!sub.ok) throw new Error('HTTP ' + sub.status + ': ' + (await sub.text()).slice(0, 300));
    let pred = await sub.json();
    const deadline = Date.now() + 10 * 60 * 1000;
    while (!['succeeded','failed','canceled'].includes(pred.status)) {
      if (Date.now() > deadline) throw new Error('Replicate melewati batas 10 menit.');
      await new Promise(r => setTimeout(r, 3000));
      pred = await (await fetch(pred.urls.get, { headers: { Authorization: 'Bearer ' + key } })).json();
      send('media-progress', { status: pred.status });
    }
    if (pred.status !== 'succeeded') throw new Error('Replicate gagal: ' + (pred.error || pred.status));
    const url = Array.isArray(pred.output) ? pred.output[0] : pred.output;
    if (!url) throw new Error('Replicate tidak mengembalikan gambar.');
    return saveImageUrl(url);
  }
  throw new Error('Provider gambar tidak dikenal: ' + prov.id);
}
async function mediaVideo({ prompt, imageDataUrl, endpoint: epOverride, duration, ratio, extra, falKey }) {
  const key = falKey || getSecret('fal_apikey');
  if (!key) throw new Error('API key fal.ai belum diisi di Pengaturan.');
  const endpoint = (epOverride || settings.strings.media_fal_endpoint || '').replace(/^\/+|\/+$/g, '');
  const payload = { prompt }; if (imageDataUrl) payload.image_url = imageDataUrl;
  if (duration) payload.duration = /^\d+$/.test(String(duration).trim()) ? parseInt(duration, 10) : String(duration).trim();
  if (ratio) payload.aspect_ratio = ratio;
  if (extra) { try { Object.assign(payload, JSON.parse(extra)); } catch { throw new Error('JSON tambahan fal tidak valid.'); } }
  const rj = await falQueue(endpoint, payload, key);
  const url = rj.video?.url || rj.video_url || rj.videos?.[0]?.url;
  if (!url) throw new Error('fal.ai tidak mengembalikan URL video. ' + JSON.stringify(rj).slice(0, 200));
  fs.mkdirSync(mediaDir(), { recursive: true });
  const name = 'video-' + Date.now() + '.mp4';
  const buf = Buffer.from(await (await fetch(url)).arrayBuffer());
  fs.writeFileSync(path.join(mediaDir(), name), buf);
  notifyDone('Mz Local Agent', 'Video selesai dibuat.', '');
  return { file: name, path: path.join(mediaDir(), name), media: listMedia() };
}

function listMedia() {
  try { return fs.readdirSync(mediaDir()).filter(f => /\.(png|jpe?g|webp|gif|mp4|webm|mov)$/i.test(f))
    .map(f => { const fp = path.join(mediaDir(), f); const st = fs.statSync(fp);
      return { file: f, path: fp, size: st.size, mtime: st.mtimeMs, kind: /\.(mp4|webm|mov)$/i.test(f) ? 'video' : 'image' }; })
    .sort((a, b) => b.mtime - a.mtime); } catch { return []; }
}
// ---------- IPC ----------
function statePayload() {
  return { settings, presets: PRESETS, imageProviders: IMAGE_PROVIDERS, catalog: CATALOG, downloaded: downloadedModels(),
    convs: loadConvs(), locale: app.getLocale(), version: app.getVersion(),
    hasKeys: Object.fromEntries([...Array(8).keys()].map(i => ['apikey_' + i, !!getSecret('apikey_' + i)]).concat([['fal_apikey', !!getSecret('fal_apikey')]], IMAGE_PROVIDERS.map(p=>[p.secret, !!getSecret(p.secret)]))),
    backup: backupSummary(), partials: partialDownloads(), storage: modelsStorage(), media: listMedia(), totalRamGb: Math.round(os.totalmem() / 1073741824) };
}
ipcMain.handle('get-state', () => statePayload());
ipcMain.handle('save-settings', (_e, s) => { settings = s; writeJson(setFile(), settings); return true; });
ipcMain.handle('set-secret', (_e, k, v) => { setSecret(k, v); return true; });
ipcMain.handle('save-convs', (_e, c) => { saveConvs(c); return true; });
ipcMain.handle('open-external', (_e, url) => shell.openExternal(url));
async function fetchProviderModels(presetIdx, baseOverride, keyOverride) {
  const base = normalizeBase(baseOverride || settings.strings['base_' + presetIdx] || PRESETS[presetIdx].base);
  if (!base) throw new Error('Base URL masih kosong.');
  const key = keyOverride || getSecret('apikey_' + presetIdx);
  const ctrl = new AbortController(); const to = setTimeout(() => ctrl.abort(), 20000);
  try {
    const res = await fetch(base + '/models', { headers: key ? { Authorization: 'Bearer ' + key } : {}, signal: ctrl.signal });
    if (!res.ok) throw new Error('HTTP ' + res.status + ': ' + (await res.text()).slice(0, 200));
    const j = await res.json();
    return { base, models: (j.data || []).map(m => m.id).filter(Boolean) };
  } catch (e) {
    if (e.name === 'AbortError') throw new Error('Koneksi timeout (20 dtk). Periksa Base URL / jaringan / IP PC untuk LAN.');
    throw new Error(String(e.message || e));
  } finally { clearTimeout(to); }
}
ipcMain.handle('list-provider-models', async (_e, req) => {
  const r = typeof req === 'number' ? { presetIdx: req } : (req || {});
  return (await fetchProviderModels(r.presetIdx, r.base, r.apiKey)).models;
});
ipcMain.handle('test-provider', async (_e, req) => {
  const t0 = Date.now();
  const r = await fetchProviderModels(req.presetIdx, req.base, req.apiKey);
  return { ok: true, base: r.base, count: r.models.length, sample: r.models.slice(0, 5), ms: Date.now() - t0 };
});
ipcMain.handle('open-models-folder', async () => { fs.mkdirSync(modelsDir(), { recursive: true }); await shell.openPath(modelsDir()); return modelsDir(); });
ipcMain.handle('import-gguf', async () => {
  const { filePaths, canceled } = await dialog.showOpenDialog(win, { properties: ['openFile', 'multiSelections'],
    filters: [{ name: 'Model GGUF', extensions: ['gguf'] }] });
  if (canceled || !filePaths.length) return { ok: false, downloaded: downloadedModels() };
  fs.mkdirSync(modelsDir(), { recursive: true });
  const imported = [];
  for (const src of filePaths) {
    if (!isGguf(src)) throw new Error(path.basename(src) + ' bukan file GGUF valid.');
    let dest = path.join(modelsDir(), path.basename(src));
    if (path.resolve(src) !== path.resolve(dest)) {
      if (fs.existsSync(dest)) { const ext = path.extname(dest); dest = dest.slice(0, -ext.length) + '-' + Date.now() + ext; }
      fs.copyFileSync(src, dest);
    }
    imported.push(path.basename(dest));
  }
  return { ok: true, imported, downloaded: downloadedModels(), storage: modelsStorage() };
});
ipcMain.handle('chat-send', async (_e, req) => {
  const { convId, mode, presetIdx, messages, imageDataUrl } = req;
  const temp = Math.min(2, Math.max(0, parseFloat(settings.strings.temperature) || 0.7));
  const msgs = [];
  if (settings.strings.system) msgs.push({ role: 'system', content: settings.strings.system });
  for (const m of messages.slice(-30)) msgs.push({ role: m.role, content: m.content });
  if (imageDataUrl && msgs.length) {
    const last = msgs[msgs.length - 1];
    last.content = [{ type: 'text', text: last.content }, { type: 'image_url', image_url: { url: imageDataUrl } }];
  }
  let full = '';
  const onToken = t => { full += t; send('chat-token', { convId, token: t }); };
  try {
    if (mode === 'local') {
      const file = settings.strings.local_model;
      if (!file) throw new Error('Belum ada model local dipilih. Download dulu di Model Local.');
      const port = await ensureLlama(file);
      const maxTokens = [256, 512, 1024][settings.ints.local_answer_length] || 512;
      await streamChat({ base: `http://127.0.0.1:${port}/v1`, key: '', model: file, messages: msgs, temperature: temp, maxTokens }, onToken);
    } else {
      const base = normalizeBase(settings.strings['base_' + presetIdx] || PRESETS[presetIdx].base);
      const model = settings.strings['model_' + presetIdx] || PRESETS[presetIdx].model;
      if (!base || !model) throw new Error('Base URL / model provider belum diisi di Pengaturan.');
      const mt = parseInt(settings.strings.max_tokens, 10) || 0;
      await streamChat({ base, key: getSecret('apikey_' + presetIdx), model, messages: msgs, temperature: temp, maxTokens: mt > 0 ? mt : undefined }, onToken);
    }
    send('chat-done', { convId, text: full });
    notifyDone('Mz Local Agent', full.slice(0, 120) || 'Balasan selesai.', convId);
    return { ok: true, text: full };
  } catch (e) {
    const stopped = e.name === 'AbortError';
    send('chat-done', { convId, text: full, error: stopped ? null : String(e.message || e), stopped });
    return { ok: false, text: full, error: stopped ? null : String(e.message || e), stopped };
  }
});
ipcMain.handle('chat-stop', () => { if (chatAbort) chatAbort.abort(); return true; });
ipcMain.handle('download-start', (_e, id) => { const m = CATALOG.find(x => x.id === id); if (m) startDownload(m); return true; });
ipcMain.handle('download-pause', (_e, id) => { const st = downloads.get(id);
  if (st) { st.paused = true; st.reqs.forEach(r => r.destroy());
    const done = st.meta.segs.reduce((a, sg) => a + sg.done, 0);
    send('download-progress', { id, done, size: st.model.size, speed: 0, eta: null, paused: true }); }
  return true; });
ipcMain.handle('download-cancel', (_e, id) => {
  const st = downloads.get(id); const m = CATALOG.find(x => x.id === id);
  if (st) { st.cancelled = true; st.reqs.forEach(r => r.destroy()); }
  if (m) { for (const suf of ['.part', '.part.meta.json']) try { fs.unlinkSync(path.join(modelsDir(), m.file + suf)); } catch {} }
  return true;
});
ipcMain.handle('model-delete', (_e, file) => {
  if (llamaModel === file) stopLlama();
  try { fs.unlinkSync(path.join(modelsDir(), path.basename(file))); } catch {}
  return downloadedModels();
});
ipcMain.handle('backup-export', () => exportBackup());
ipcMain.handle('backup-import', async () => { const r = await importBackup(); return { ...r, state: statePayload() }; });
ipcMain.handle('media-image', (_e, req) => mediaImage(req));
ipcMain.handle('media-video', (_e, req) => mediaVideo(req));
ipcMain.handle('pick-image', async () => {
  const { filePaths, canceled } = await dialog.showOpenDialog(win, { properties: ['openFile'], filters: [{ name: 'Gambar', extensions: ['png','jpg','jpeg','webp','gif'] }] });
  if (canceled || !filePaths[0]) return null;
  const ext = path.extname(filePaths[0]).slice(1).toLowerCase().replace('jpg', 'jpeg');
  return { name: path.basename(filePaths[0]), dataUrl: `data:image/${ext};base64,` + fs.readFileSync(filePaths[0]).toString('base64') };
});
ipcMain.handle('pick-file', async () => {
  const { filePaths, canceled } = await dialog.showOpenDialog(win, { properties: ['openFile'] });
  if (canceled || !filePaths[0]) return null;
  const buf = fs.readFileSync(filePaths[0]);
  if (buf.length > 512 * 1024) throw new Error('File terlalu besar (maks 512 KB).');
  return { name: path.basename(filePaths[0]), path: filePaths[0], content: buf.toString('utf8') };
});
ipcMain.handle('save-edited-file', async (_e, { filePath, content }) => {
  if (filePath && fs.existsSync(filePath)) fs.copyFileSync(filePath, filePath + '.bak');
  const target = filePath || (await dialog.showSaveDialog(win, {})).filePath;
  if (!target) return { ok: false };
  fs.writeFileSync(target, content);
  return { ok: true, path: target };
});
ipcMain.handle('list-media', () => listMedia());
ipcMain.handle('save-media-as', async (_e, file) => {
  const src = path.join(mediaDir(), path.basename(file || ''));
  if (!fs.existsSync(src)) throw new Error('File media tidak ditemukan.');
  const { filePath, canceled } = await dialog.showSaveDialog(win, { defaultPath: path.basename(src) });
  if (canceled || !filePath) return { ok: false };
  fs.copyFileSync(src, filePath); return { ok: true, path: filePath };
});
ipcMain.handle('share-media', (_e, file) => {
  const src = path.join(mediaDir(), path.basename(file || ''));
  clipboard.writeText(src); shell.showItemInFolder(src); return { ok: true, path: src };
});
ipcMain.handle('play-media', async (_e, file) => {
  const src = path.join(mediaDir(), path.basename(file || ''));
  const err = await shell.openPath(src); if (err) throw new Error(err); return { ok: true };
});
ipcMain.handle('delete-media', (_e, file) => {
  try { fs.unlinkSync(path.join(mediaDir(), path.basename(file || ''))); } catch {}
  return listMedia();
});
ipcMain.handle('reveal-media', (_e, file) => { shell.showItemInFolder(path.join(mediaDir(), path.basename(file))); return true; });

let cleanedUp = false;
function cleanup() {
  if (cleanedUp) return; cleanedUp = true;
  logLine('cleanup: stop chat/download/llama');
  try { if (chatAbort) chatAbort.abort(); } catch {}
  for (const st of downloads.values()) { st.cancelled = true; st.reqs.forEach(r => { try { r.destroy(); } catch {} }); }
  downloads.clear();
  stopLlama();
}
function createWindow() {
  if (win && !win.isDestroyed()) { if (win.isMinimized()) win.restore(); win.show(); win.focus(); return win; }
  win = new BrowserWindow({ width: 1180, height: 780, minWidth: 860, minHeight: 560, backgroundColor: '#000000',
    title: 'Mz Local Agent', autoHideMenuBar: true, show: false,
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false } });
  Menu.setApplicationMenu(null);
  win.once('ready-to-show', () => { win.show(); win.focus(); });
  win.on('closed', () => { win = null; });
  let reloads = 0;
  win.webContents.on('render-process-gone', (_e, d) => {
    logLine('renderer gone: ' + JSON.stringify(d));
    if (reloads++ < 2 && win && !win.isDestroyed()) win.reload();
  });
  win.webContents.on('unresponsive', () => logLine('renderer unresponsive'));
  win.loadFile(path.join(__dirname, '..', 'renderer', 'index.html'))
    .catch(e => logLine('loadFile gagal: ' + e.message));
  return win;
}
// Satu instance saja: klik ikon lagi saat aplikasi masih jalan (atau proses lama
// menggantung) memfokuskan jendela lama, bukan diam tanpa jendela.
const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  logLine('instance kedua ditutup, fokus ke instance pertama');
  app.quit();
} else {
  app.on('second-instance', () => { logLine('second-instance: fokus jendela'); createWindow(); });
  app.whenReady().then(async () => {
    logLine('start v' + app.getVersion() + ' platform=' + process.platform);
    try {
      settings = loadSettings();
      fs.mkdirSync(modelsDir(), { recursive: true }); fs.mkdirSync(mediaDir(), { recursive: true });
      loadConvs(); // validasi + backup state rusak sejak awal
      await cleanOrphanLlama();
    } catch (e) { logLine('startup recovery error: ' + (e.stack || e)); if (!settings) settings = loadSettings(); }
    createWindow();
    app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); else createWindow(); });
  });
}
app.on('window-all-closed', () => { cleanup(); if (process.platform !== 'darwin') app.quit(); });
app.on('before-quit', cleanup);
app.on('will-quit', cleanup);
