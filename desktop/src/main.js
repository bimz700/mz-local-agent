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
const EXTRA_CATALOG = require('./catalog-categories'); // paket model offline per kategori v1.8.0
const ALL_CATALOG = [...CATALOG, ...EXTRA_CATALOG];
const MP = require('./model-packages'); // paket berpasangan: satu entri, banyak file, satu Download
const { LEGACY_PRESETS, PROVIDER_PRESETS, sanitizeProviders, activeProvider, syncLegacy, migrateProviders, inferKind, providerCaps } = require('./providers');

const PRESETS = LEGACY_PRESETS;
// Provider generate/edit gambar. Model dapat diedit user; key per provider di
// safeStorage (tidak ikut backup). Nama bebas: bila user menambah preset
// provider yang sama di menu Provider dan mengganti namanya, nama itu yang
// tampil di pemilih Cloud (lihat renderer).
const IMAGE_PROVIDERS = [
  { id: 'openrouter', kind: 'openrouter', name: 'OpenRouter', model: 'google/gemini-2.5-flash-image', base: 'https://openrouter.ai/api/v1', secret: 'apikey_0', edit: true, note: 'Chat-completions image modality. Saldo OpenRouter milikmu; model :free terbatas rate-limit.' },
  { id: 'openai', kind: 'openai', name: 'OpenAI', model: 'gpt-image-1', base: 'https://api.openai.com/v1', secret: 'apikey_1', edit: true, note: '/images/generations dan /images/edits. Berbayar per gambar, tanpa free tier gambar.' },
  { id: 'fal', kind: 'fal', name: 'fal.ai', model: 'fal-ai/flux/dev', base: 'https://queue.fal.run', secret: 'fal_apikey', edit: true, note: 'Model = endpoint fal; untuk edit pakai endpoint image-to-image. Berbayar per generate.' },
  { id: 'stability', kind: 'stability', name: 'Stability AI', model: 'core', base: 'https://api.stability.ai/v2beta/stable-image/generate', secret: 'imgkey_stability', edit: false, note: 'Model: core, ultra, atau sd3. Edit butuh mask, belum didukung di sini. Berbayar per gambar.' },
  { id: 'replicate', kind: 'replicate', name: 'Replicate', model: 'black-forest-labs/flux-schnell', base: 'https://api.replicate.com/v1', secret: 'imgkey_replicate', edit: true, note: 'Model format owner/nama; edit tergantung model. Berbayar per output/GPU.' },
  { id: 'together', kind: 'together', name: 'Together AI', model: 'black-forest-labs/FLUX.1-schnell-Free', base: 'https://api.together.xyz/v1', secret: 'apikey_4', edit: false, note: '/images/generations. Edit gambar tidak didukung. Model -Free terbatas rate-limit/bisa hilang.' },
  { id: 'huggingface', kind: 'huggingface', name: 'Hugging Face', model: 'black-forest-labs/FLUX.1-schnell', base: 'https://router.huggingface.co', secret: 'hf_apikey', edit: true, note: 'Model = id model Hub; rute provider (fal-ai/replicate/hf-inference) dicari otomatis dari mapping Hub. Akun Free tanpa kredit inference bulanan — wajib kredit/PRO.' },
  { id: 'custom', kind: 'custom', name: 'Custom (OpenAI-compatible)', model: '', base: '', secret: 'imgkey_custom', edit: true, note: 'Base URL sendiri, endpoint /images/generations. Kuota mengikuti layanan itu.' },
];
// Provider Text to Video Cloud. Selain fal.ai: Gemini (Omni; Veo dicoba bila
// API-nya tersedia untuk key user), Hugging Face, Replicate, Pollinations
// (paid-only), Custom endpoint sendiri. Kuota jujur di note tiap provider.
const VIDEO_PROVIDERS = [
  { id: 'fal', kind: 'fal', name: 'fal.ai', model: 'fal-ai/kling-video/v2.5-turbo/pro/text-to-video', base: 'https://queue.fal.run', secret: 'fal_apikey',
    note: 'Model = endpoint fal text-to-video. Berbayar per generate/detik dari saldo fal.ai milikmu, tanpa kuota gratis tetap.' },
  { id: 'gemini', kind: 'gemini', name: 'Google Gemini / AI Studio', model: 'gemini-omni-1.2-flash', base: 'https://generativelanguage.googleapis.com/v1beta', secret: 'gemini_apikey',
    note: 'Video TIDAK ada free tier: wajib project AI Studio berbayar/billing, kuota per tier project. Model veo-* dicoba lewat predictLongRunning bila tersedia untuk key-mu (Veo di Gemini API sudah shutdown Okt 2026; Veo GA sekarang di Vertex AI dengan OAuth/project, bukan key AI Studio). Default Gemini Omni Flash.' },
  { id: 'huggingface', kind: 'huggingface', name: 'Hugging Face', model: 'Wan-AI/Wan2.2-TI2V-5B', base: 'https://router.huggingface.co', secret: 'hf_apikey',
    note: 'Model = id model Hub text-to-video; rute fal-ai/replicate/hf-inference dicari dari mapping Hub. Akun Free tanpa kredit inference bulanan (wajib beli kredit; PRO ±$2/bulan).' },
  { id: 'replicate', kind: 'replicate', name: 'Replicate', model: 'wan-video/wan-2.2-5b-fast', base: 'https://api.replicate.com/v1', secret: 'imgkey_replicate',
    note: 'Model format owner/nama. Berbayar per detik output/GPU dari kredit Replicate milikmu; coba-gratis sebagian model sangat terbatas.' },
  { id: 'pollinations', kind: 'pollinations', name: 'Pollinations', model: 'wan-fast', base: 'https://gen.pollinations.ai', secret: 'pollinations_apikey',
    note: 'Video paid-only: wajib saldo Pollen berbayar; Quest Pollen gratis tidak bisa membayar model video.' },
  { id: 'custom', kind: 'custom', name: 'Custom (endpoint video sendiri)', model: '', base: '', secret: 'vidkey_custom',
    note: 'Endpoint POST JSON milikmu: kirim {model,prompt,duration,aspect_ratio,image_url}; balas video binary, JSON {video:{url}}, atau {status_url,response_url} untuk polling. Kuota mengikuti layanan itu.' },
];
// Default model/suara TTS Cloud per kind provider (diedit di Kelola Model).
const TTS_DEFAULTS = {
  elevenlabs: { model: 'eleven_multilingual_v2', voice: 'JBFqnCBsd6RMkjVDRZzb',
    note: 'Free ±10.000 kredit/karakter per bulan tanpa lisensi komersial; suara = voice ID ElevenLabs.' },
  openai: { model: 'gpt-4o-mini-tts', voice: 'alloy',
    note: 'Berbayar, tanpa free tier TTS. Model tts-1/gpt-4o-mini-tts dijadwalkan shutdown 6 Jan 2027 — ganti model bila sudah tidak tersedia.' },
  gemini: { model: 'gemini-3.8-flash-lite-tts', voice: 'Kore',
    note: 'Free tier terbatas per project; paid per token audio. Suara prebuilt mis. Kore/Puck/Charon.' },
  huggingface: { model: 'facebook/mms-tts-eng', voice: '',
    note: 'Model Hub text-to-speech. Akun Free tanpa kredit inference bulanan — wajib kredit/PRO.' },
  custom: { model: 'tts-1', voice: 'alloy', note: 'Endpoint OpenAI-compatible /audio/speech milikmu.' },
};
// Whitelist pengaturan yang ikut backup — persis Android v1.6.
const SET_STR = ['system','temperature','local_model','agent_mode','agent_tasks','media_image_model','media_fal_endpoint','conv_active_id','ui_language',
  ...Array.from({length:8},(_,i)=>'base_'+i), ...Array.from({length:8},(_,i)=>'model_'+i)];
const SET_INT = ['mode','preset','local_answer_length'];
const CAT_KEYS = ['chat','tts','t2v','t2i','i2i','i2t','v2t'];
const LOCAL_STR = ['active_provider','max_tokens','media_ratio','media_video_duration','media_video_ratio','media_fal_extra','media_image_provider','media_img_base_custom','media_video_provider','media_vid_base_custom','tts_voice','tts_rate','tts_cloud_model','tts_cloud_voice',
  ...VIDEO_PROVIDERS.map(p=>'media_vid_model_'+p.id),
  ...Object.keys(TTS_DEFAULTS).flatMap(k=>['tts_model_'+k,'tts_voice_'+k]),
  // Pilihan Cloud/Local per kategori (cat_source_*, cat_cloud_*, cat_local_*).
  ...CAT_KEYS.flatMap(c => ['cat_source_'+c, 'cat_cloud_'+c, 'cat_local_'+c]),
  ...IMAGE_PROVIDERS.map(p=>'media_img_model_'+p.id)]; // khusus desktop, tidak ikut backup Android
const SET_BOOL = ['dl_wifi_only','agent_battery_override','media_cost_confirm'];
const LOCAL_BOOL = ['sidebar_collapsed']; // khusus desktop, tidak ikut backup Android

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
  const d = { strings: { temperature: '0.7', max_tokens: '0', ui_language: 'auto', media_image_model: 'google/gemini-2.5-flash-image', media_fal_endpoint: 'fal-ai/kling-video/v2.5-turbo/pro/text-to-video', media_ratio: '1:1', media_image_provider: 'openrouter', media_img_base_custom: '', media_video_duration: '5', media_video_ratio: '16:9', media_fal_extra: '', media_video_provider: 'fal', media_vid_base_custom: '', tts_voice: '', tts_rate: '1', tts_cloud_model: 'gpt-4o-mini-tts', tts_cloud_voice: 'alloy' },
              ints: { mode: 0, preset: 0, local_answer_length: 1 }, bools: { media_cost_confirm: true, sidebar_collapsed: false }, providers: [] };
  if (!s || typeof s !== 'object') return d;
  for (const k of [...SET_STR, ...LOCAL_STR]) if (typeof s.strings?.[k] === 'string') d.strings[k] = s.strings[k];
  for (const k of SET_INT) if (Number.isFinite(s.ints?.[k])) d.ints[k] = s.ints[k];
  for (const k of [...SET_BOOL, ...LOCAL_BOOL]) if (typeof s.bools?.[k] === 'boolean') d.bools[k] = s.bools[k];
  d.providers = sanitizeProviders(s.providers);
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
// Migrasi provider lama (preset + base_N/model_N + apikey_N) jadi daftar
// entri provider; key lama tetap di secret yang sama, tidak hilang.
function ensureProviders() {
  migrateProviders(settings, k => !!getSecret(k));
  writeJson(setFile(), settings);
}
function loadConvs() {
  const c = readJson(convFile(), null);
  if (!c || !Array.isArray(c.conversations)) return { version: 1, active_id: '', conversations: [] };
  c.conversations = c.conversations.filter(cv => cv && typeof cv === 'object').map(cv => ({
    id: String(cv.id || crypto.randomUUID()), title: String(cv.title || 'Percakapan'),
    created: Number(cv.created) || Date.now(), updated: Number(cv.updated) || Date.now(),
    messages: (Array.isArray(cv.messages) ? cv.messages : [])
      .filter(m => m && typeof m === 'object')
      .map(m => ({ role: m.role === 'user' ? 'user' : 'assistant', content: String(m.content ?? ''), ts: Number(m.ts) || Date.now(),
        // File hasil kategori (gambar/video/audio) tetap nempel di percakapan setelah restart.
        ...(typeof m.mediaFile === 'string' && m.mediaFile && !/[\\/]/.test(m.mediaFile)
          ? { mediaFile: m.mediaFile, mediaKind: ['image','video','audio'].includes(m.mediaKind) ? m.mediaKind : 'image' } : {}) })),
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
function presentModelSizes() {
  const out = {};
  try { for (const f of fs.readdirSync(modelsDir())) {
    const fp = path.join(modelsDir(), f);
    if (fs.statSync(fp).isFile()) out[f] = fs.statSync(fp).size;
  } } catch {}
  return out;
}
function downloadedModels() {
  fs.mkdirSync(modelsDir(), { recursive: true });
  const present = presentModelSizes();
  const out = [];
  for (const m of ALL_CATALOG) {
    const st = MP.packageStatus(m, present);
    for (const f of st.files) {
      if (!f.presentSize) continue;
      const fp = path.join(modelsDir(), f.file);
      if (f.file.endsWith('.gguf') && !isGguf(fp)) continue;
      out.push({ file: f.file, name: m.name, size: f.presentSize, catalogId: m.id,
        category: m.category || 'chat', role: f.role, companion: f.role !== 'model',
        mmprojOnly: f.role === 'mmproj', mmproj: m.mmproj || '',
        packageComplete: st.complete, packageOk: st.okCount, packageFiles: st.fileCount,
        engineReady: MP.engineReady(m) });
    }
  }
  for (const f of Object.keys(present)) {
    if (!f.toLowerCase().endsWith('.gguf')) continue;
    if (ALL_CATALOG.some(m => MP.packageFiles(m).some(x => x.file === f))) continue;
    if (!isGguf(path.join(modelsDir(), f))) continue;
    out.push({ file: f, name: f, size: present[f], catalogId: null, category: 'chat',
      role: 'model', companion: false, packageComplete: true, engineReady: true });
  }
  return out;
}
function partialDoneByFile() {
  const out = {};
  try {
    for (const f of fs.readdirSync(modelsDir())) {
      if (!f.endsWith('.part.meta.json')) continue;
      const file = f.replace(/\.part\.meta\.json$/, '');
      const meta = readJson(path.join(modelsDir(), f), null);
      if (!meta || !Array.isArray(meta.segs)) continue;
      const done = meta.segs.reduce((a, sg) => a + (sg.done || 0), 0);
      if (done > 0) out[file] = done;
    }
  } catch {}
  return out;
}
function partialDownloads() {
  // Progress gabungan per paket: file lengkap + partial file berjalan.
  const present = presentModelSizes();
  const partials = partialDoneByFile();
  const out = {};
  for (const m of ALL_CATALOG) {
    const active = downloads.get(m.id);
    const hasPartial = MP.packageFiles(m).some(f => partials[f.file] > 0);
    if (!active && !hasPartial) continue;
    const prog = MP.combinedProgress(m, present, partials);
    if (prog.done > 0 && prog.done < prog.size)
      out[m.id] = { done: prog.done, size: prog.size, paused: active ? active.paused : true,
        okCount: prog.okCount, fileCount: prog.fileCount };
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


// Claude (Anthropic Messages API, bukan OpenAI-compatible): system terpisah,
// gambar sebagai block base64, streaming SSE content_block_delta.
async function streamClaude({ base, key, model, messages, maxTokens }, onToken) {
  if (!key) throw new Error('API key Claude belum diisi di menu Provider.');
  const system = messages.filter(m => m.role === 'system').map(m => String(m.content)).join('\n');
  const msgs = messages.filter(m => m.role !== 'system').map(m => {
    if (!Array.isArray(m.content)) return { role: m.role === 'assistant' ? 'assistant' : 'user', content: String(m.content) };
    const content = [];
    for (const part of m.content) {
      if (part.type === 'text') content.push({ type: 'text', text: part.text });
      else if (part.type === 'image_url' && String(part.image_url?.url || '').startsWith('data:')) {
        const { mime, buf } = dataUrlParts(part.image_url.url);
        content.push({ type: 'image', source: { type: 'base64', media_type: mime, data: buf.toString('base64') } });
      }
    }
    return { role: m.role === 'assistant' ? 'assistant' : 'user', content };
  });
  // Messages API wajib bergantian dan mulai dari user.
  const merged = [];
  for (const m of msgs) {
    const last = merged[merged.length - 1];
    if (last && last.role === m.role) {
      const a = Array.isArray(last.content) ? last.content : [{ type: 'text', text: last.content }];
      const b = Array.isArray(m.content) ? m.content : [{ type: 'text', text: m.content }];
      last.content = [...a, ...b];
    } else merged.push({ ...m });
  }
  if (!merged.length || merged[0].role !== 'user') merged.unshift({ role: 'user', content: 'Halo' });
  const root = normalizeBase(base).replace(/\/v1$/, '');
  chatAbort = new AbortController();
  const res = await fetch(root + '/v1/messages', { method: 'POST', signal: chatAbort.signal,
    headers: { 'Content-Type': 'application/json', 'x-api-key': key, 'anthropic-version': '2023-06-01' },
    body: JSON.stringify({ model, max_tokens: maxTokens || 4096, stream: true,
      ...(system ? { system } : {}), messages: merged }) });
  if (!res.ok) throw new Error('Claude HTTP ' + res.status + ': ' + (await res.text()).slice(0, 300));
  const reader = res.body.getReader(); const dec = new TextDecoder(); let buf = '';
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    buf += dec.decode(value, { stream: true });
    let i;
    while ((i = buf.indexOf('\n')) >= 0) {
      const line = buf.slice(0, i).trim(); buf = buf.slice(i + 1);
      if (!line.startsWith('data:')) continue;
      try {
        const j = JSON.parse(line.slice(5).trim());
        if (j.type === 'content_block_delta' && j.delta?.type === 'text_delta' && j.delta.text) onToken(j.delta.text);
        else if (j.type === 'error') onToken('\n[Error dari Claude: ' + (j.error?.message || 'tidak diketahui') + ']');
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
  const plat = 'win-x64';
  const exe = 'llama-server.exe';
  const bases = [path.join(process.resourcesPath || '', 'llama', plat), path.join(__dirname, '..', 'resources', 'llama', plat)];
  for (const b of bases) { const p = path.join(b, exe); if (fs.existsSync(p)) return { bin: p, dir: b }; }
  return null;
}
async function ensureLlama(modelFile, category) {
  // Model yang mesinnya belum jalan / paket belum lengkap tidak boleh dipakai.
  const entry = MP.findPackage(ALL_CATALOG, modelFile);
  if (entry && MP.primaryFile(entry) === modelFile) {
    if (!MP.engineReady(entry))
      throw new Error('Mesin Local untuk ' + entry.name + ' belum terpasang di Windows v1.8.4, jadi model ini belum bisa dipakai. '
        + (entry.category === 'tts' ? 'Pakai Suara Windows (Local) atau Text to Speech Cloud.'
          : entry.category === 'v2t' ? 'Pakai Video to Text dari frame via vision Local/Cloud.'
          : 'Pilih Cloud di pemilih model.'));
    const st = MP.packageStatus(entry, presentModelSizes());
    if (!st.complete)
      throw new Error('Paket ' + entry.name + ' belum lengkap (' + st.okCount + '/' + st.fileCount
        + ' file). Download sisanya dulu di Kelola Model — satu tombol Download melengkapi yang kurang saja.');
  }
  // Vision offline: model GGUF + mmproj pasangan -> llama-server --mmproj.
  const vision = EXTRA_CATALOG.find(m => m.file === modelFile && m.mmproj);
  const mmprojPath = vision ? path.join(modelsDir(), vision.mmproj) : '';
  const mmproj = mmprojPath && fs.existsSync(mmprojPath) ? mmprojPath : '';
  const key = modelFile + (mmproj ? '|' + vision.mmproj : '');
  if (llamaProc && llamaModel === key) return llamaPort;
  stopLlama();
  const found = llamaBin();
  if (!found) throw new Error('Binary llama-server tidak ditemukan di paket aplikasi.');
  llamaPort = 18787 + Math.floor(Math.random() * 500);
  const threads = Math.max(2, os.cpus().length - 1);
  const env = { ...process.env };
  const args = ['-m', path.join(modelsDir(), modelFile), '--host', '127.0.0.1', '--port', String(llamaPort),
    '-c', '4096', '-t', String(threads), '--jinja'];
  if (mmproj) args.push('--mmproj', mmproj);
  llamaProc = spawn(found.bin, args,
    { cwd: found.dir, env, stdio: ['ignore', 'pipe', 'pipe'], detached: process.platform !== 'win32', windowsHide: true });
  try { writeJson(llamaPidFile(), { pid: llamaProc.pid, port: llamaPort, model: modelFile, started: Date.now() }); } catch {}
  llamaModel = key;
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
// Satu file dalam paket: Range 4 koneksi, resume dari .part lama.
// Mengembalikan 'done' | 'paused' | 'cancelled'; melempar bila gagal jaringan.
async function downloadOneFile(entry, file, st, emit) {
  const part = path.join(modelsDir(), file.file + '.part');
  const metaF = part + '.meta.json';
  let meta = readJson(metaF, null);
  const SEG = 4;
  if (!meta || meta.size !== file.size || !fs.existsSync(part)) {
    meta = { size: file.size, segs: [] };
    const chunk = Math.ceil(file.size / SEG);
    for (let i = 0; i < SEG; i++) meta.segs.push({ start: i * chunk, end: Math.min(file.size, (i + 1) * chunk) - 1, done: 0 });
    const fd = fs.openSync(part, 'w'); fs.ftruncateSync(fd, file.size); fs.closeSync(fd);
  }
  st.currentFile = file.file; st.currentMeta = meta;
  const saveMeta = () => writeJson(metaF, meta);
  const timer = setInterval(() => { saveMeta(); emit(); }, 750);
  try {
    await Promise.all(meta.segs.map(async seg => {
      while (seg.start + seg.done <= seg.end && !st.paused && !st.cancelled) {
        const from = seg.start + seg.done;
        const res = await httpGet(file.url, { Range: `bytes=${from}-${seg.end}` });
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
    clearInterval(timer); saveMeta();
    if (st.paused) return 'paused';
    if (st.cancelled) return 'cancelled';
    throw e;
  }
  clearInterval(timer); saveMeta();
  if (st.cancelled) return 'cancelled';
  const done = meta.segs.reduce((a, sg) => a + sg.done, 0);
  if (st.paused || done < file.size) return 'paused';
  if (file.file.endsWith('.gguf') && !isGguf(part)) throw new Error('File hasil download bukan GGUF valid: ' + file.file);
  if (file.file.endsWith('.json')) { try { JSON.parse(fs.readFileSync(part, 'utf8')); }
    catch { throw new Error('File JSON hasil download rusak: ' + file.file); } }
  if (fs.statSync(part).size !== file.size) throw new Error('Ukuran file hasil download tidak sama dengan katalog: ' + file.file);
  fs.renameSync(part, path.join(modelsDir(), file.file));
  try { fs.unlinkSync(metaF); } catch {}
  return 'done';
}
// Satu tombol Download untuk satu paket: file yang sudah lengkap dikenali
// dan dilewati, yang kurang diunduh berurutan, progress gabungan satu bar.
async function startDownload(entry) {
  if (downloads.has(entry.id)) return;
  fs.mkdirSync(modelsDir(), { recursive: true });
  const status = MP.packageStatus(entry, presentModelSizes());
  if (status.complete) { send('download-done', { id: entry.id }); return; }
  // Gerbang storage: ruang bebas cukup untuk file yang kurang saja (+5%).
  const missingBytes = status.missing.reduce((a, f) => a + f.size, 0);
  try { const fst = fs.statfsSync(modelsDir()); const free = fst.bavail * fst.bsize;
    if (free > 0 && free < missingBytes * 1.05) {
      send('download-error', { id: entry.id, error: 'Ruang disk tidak cukup: butuh ' + Math.ceil(missingBytes / 1048576) + ' MB, bebas ' + Math.floor(free / 1048576) + ' MB.' });
      return;
    } } catch {}
  const st = { model: entry, paused: false, cancelled: false, reqs: [],
    started: Date.now(), currentFile: '', currentMeta: null, bytesAtStart: 0 };
  downloads.set(entry.id, st);
  const combined = () => {
    const partials = partialDoneByFile();
    if (st.currentFile && st.currentMeta)
      partials[st.currentFile] = st.currentMeta.segs.reduce((a, sg) => a + sg.done, 0);
    return MP.combinedProgress(entry, presentModelSizes(), partials);
  };
  st.bytesAtStart = combined().done;
  const emit = () => {
    const prog = combined();
    const dt = (Date.now() - st.started) / 1000;
    const speed = dt > 0.5 ? Math.max(0, (prog.done - st.bytesAtStart) / dt) : 0;
    send('download-progress', { id: entry.id, done: prog.done, size: prog.size, speed,
      eta: speed > 0 ? Math.round((prog.size - prog.done) / speed) : null, paused: st.paused,
      okCount: prog.okCount, fileCount: prog.fileCount, currentFile: st.currentFile });
  };
  st.emit = emit;
  emit();
  try {
    for (const file of status.missing) {
      if (st.paused || st.cancelled) break;
      const r = await downloadOneFile(entry, file, st, emit);
      emit();
      if (r !== 'done') break;
    }
  } catch (e) {
    downloads.delete(entry.id); emit();
    if (!st.paused && !st.cancelled) send('download-error', { id: entry.id, error: String(e.message || e) });
    return;
  }
  downloads.delete(entry.id);
  emit();
  if (st.cancelled || st.paused) return;
  const after = MP.packageStatus(entry, presentModelSizes());
  if (after.complete) {
    send('download-done', { id: entry.id });
    notifyDone('Mz Local Agent', 'Model ' + entry.name + ' selesai didownload (paket lengkap).', '');
  } else {
    send('download-error', { id: entry.id, error: 'Paket ' + entry.name + ' belum lengkap (' + after.okCount + '/' + after.fileCount + ' file). Tekan Download lagi untuk melengkapi yang kurang.' });
  }
}

// ---------- backup kompatibel Android ----------
// Backup kompatibel Android: hanya GGUF chat/vision, tanpa mmproj & file kategori lain.
function backupModelFiles() {
  if (!fs.existsSync(modelsDir())) return [];
  const companionFiles = new Set(EXTRA_CATALOG.flatMap(m =>
    MP.packageFiles(m).filter(f => f.role !== 'model').map(f => f.file)));
  return fs.readdirSync(modelsDir()).filter(f => f.endsWith('.gguf') && !companionFiles.has(f));
}
function backupSummary() {
  const convs = loadConvs();
  const models = backupModelFiles();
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
  const models = backupModelFiles();
  const media = fs.existsSync(mediaDir()) ? fs.readdirSync(mediaDir()) : [];
  const manifest = { format: 'mz-local-agent-backup', version: 1, created_at: Date.now(),
    conversations: convs.conversations.length, models: models.length, media: media.length, contains_api_keys: false };
  zip.addFile('manifest.json', Buffer.from(JSON.stringify(manifest)));
  zip.addFile('conversations.json', Buffer.from(JSON.stringify(convs)));
  const s = { strings: {}, ints: {}, bools: {} };
  for (const k of SET_STR) if (settings.strings[k] !== undefined) s.strings[k] = settings.strings[k];
  for (const k of SET_INT) if (settings.ints[k] !== undefined) s.ints[k] = settings.ints[k];
  for (const k of SET_BOOL) if (settings.bools[k] !== undefined) s.bools[k] = settings.bools[k];
  // Daftar provider (nama/base/model) ikut backup; API key TIDAK (safeStorage saja).
  s.providers = sanitizeProviders(settings.providers);
  s.active_provider = settings.strings.active_provider || '';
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
      if (Array.isArray(s.providers) && s.providers.length) {
        settings.providers = sanitizeProviders(s.providers);
        if (typeof s.active_provider === 'string') settings.strings.active_provider = s.active_provider;
      }
      ensureProviders();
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

// ---------- Hugging Face Inference Providers (router) ----------
// Model Hub -> provider tujuan dari inferenceProviderMapping. Rute yang
// diimplementasikan: fal-ai (queue), replicate (predictions), hf-inference
// (binary). Provider mapping lain (wavespeed/novita/together) belum ada
// adapter-nya di aplikasi: error jujur, bukan diam-diam gagal.
async function hfResolve(model, task, key) {
  const res = await fetch('https://huggingface.co/api/models/' + model.split('/').map(encodeURIComponent).join('/')
    + '?expand[]=inferenceProviderMapping', { headers: key ? { Authorization: 'Bearer ' + key } : {} });
  if (!res.ok) throw new Error('Hugging Face: model ' + model + ' tidak ketemu / tidak bisa diakses (HTTP ' + res.status + '). Periksa id model Hub-nya.');
  const j = await res.json();
  const raw = j.inferenceProviderMapping || {};
  const entries = Array.isArray(raw)
    ? raw.map(m => [m.provider, m])
    : Object.entries(raw);
  const live = entries.filter(([, m]) => m && m.status === 'live' && m.task === task && m.providerId);
  if (!live.length) throw new Error('Hugging Face: model ' + model + ' tidak punya provider live untuk ' + task
    + '. Pilih model Hub lain yang warm untuk kategori ini.');
  const pref = ['fal-ai', 'replicate', 'hf-inference'];
  live.sort((a, b) => {
    const ia = pref.indexOf(a[0]), ib = pref.indexOf(b[0]);
    return (ia < 0 ? 99 : ia) - (ib < 0 ? 99 : ib);
  });
  const [provider, m] = live[0];
  if (!pref.includes(provider)) throw new Error('Hugging Face: model ' + model + ' hanya dilayani provider ' + provider
    + ' untuk ' + task + ', adapter-nya belum ada di aplikasi ini. Pilih model dengan rute fal-ai/replicate/hf-inference.');
  return { provider, providerId: m.providerId };
}
async function hfFalQueue(providerId, payload, key) {
  const headers = { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key };
  const sub = await fetch('https://router.huggingface.co/fal-ai/' + providerId.replace(/^\/+|\/+$/g, '') + '?_subdomain=queue',
    { method: 'POST', headers, body: JSON.stringify(payload) });
  if (!sub.ok) throw new Error('Hugging Face (fal-ai) HTTP ' + sub.status + ': ' + (await sub.text()).slice(0, 300)
    + ' (akun Free tanpa kredit inference akan ditolak — isi kredit/PRO dulu).');
  const sj = await sub.json();
  if (!sj.response_url) return sj;
  const pathOf = u => { try { return new URL(u).pathname; } catch { return ''; } };
  const statusUrl = 'https://router.huggingface.co/fal-ai' + pathOf(sj.response_url) + '/status?_subdomain=queue';
  const resultUrl = 'https://router.huggingface.co/fal-ai' + pathOf(sj.response_url) + '?_subdomain=queue';
  const deadline = Date.now() + 45 * 60 * 1000;
  for (;;) {
    if (Date.now() > deadline) throw new Error('Generate Hugging Face melewati batas 45 menit.');
    await new Promise(r => setTimeout(r, 4000));
    try {
      const st = await (await fetch(statusUrl, { headers })).json();
      send('media-progress', { status: st.status });
      if (st.status === 'COMPLETED') break;
      if (st.status === 'FAILED') throw new Error('Hugging Face (fal-ai) gagal: ' + JSON.stringify(st).slice(0, 250));
    } catch (e) { if (/gagal/.test(e.message)) throw e; }
  }
  return (await fetch(resultUrl, { headers })).json();
}
async function hfReplicate(providerId, input, key) {
  const headers = { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key, Prefer: 'wait' };
  const sub = await fetch('https://router.huggingface.co/replicate/v1/models/' + providerId + '/predictions',
    { method: 'POST', headers, body: JSON.stringify({ input }) });
  if (!sub.ok) throw new Error('Hugging Face (replicate) HTTP ' + sub.status + ': ' + (await sub.text()).slice(0, 300));
  let pred = await sub.json();
  const deadline = Date.now() + 45 * 60 * 1000;
  while (pred && !['succeeded', 'failed', 'canceled'].includes(pred.status)) {
    if (Date.now() > deadline) throw new Error('Generate Hugging Face melewati batas 45 menit.');
    await new Promise(r => setTimeout(r, 4000));
    const getUrl = pred.urls?.get
      ? 'https://router.huggingface.co/replicate' + new URL(pred.urls.get).pathname.replace(/^\/v1/, '/v1')
      : null;
    if (!getUrl) break;
    pred = await (await fetch(getUrl, { headers })).json();
    send('media-progress', { status: pred.status });
  }
  if (!pred || pred.status !== 'succeeded') throw new Error('Hugging Face (replicate) gagal: ' + (pred?.error || pred?.status || 'tidak ada hasil'));
  return pred;
}
async function hfInferenceBinary(model, body, key) {
  const res = await fetch('https://router.huggingface.co/hf-inference/models/' + model,
    { method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key },
      body: JSON.stringify(body) });
  if (!res.ok) throw new Error('Hugging Face (hf-inference) HTTP ' + res.status + ': ' + (await res.text()).slice(0, 300)
    + ' (akun Free tanpa kredit inference akan ditolak — isi kredit/PRO dulu).');
  return { buf: Buffer.from(await res.arrayBuffer()), ct: res.headers.get('content-type') || '' };
}
const videoUrlOf = j => j?.video?.url || j?.video_url || j?.videos?.[0]?.url
  || (typeof j?.output === 'string' ? j.output : j?.output?.[0]?.url || j?.output?.[0])
  || j?.url || j?.data?.[0]?.url || null;
async function saveVideoResult(buf, extHint) {
  fs.mkdirSync(mediaDir(), { recursive: true });
  const ext = ['mp4', 'webm', 'mov'].includes(extHint) ? extHint : 'mp4';
  const name = 'video-' + Date.now() + '.' + ext;
  fs.writeFileSync(path.join(mediaDir(), name), buf);
  notifyDone('Mz Local Agent', 'Video selesai dibuat.', '');
  return { file: name, path: path.join(mediaDir(), name), media: listMedia() };
}
async function saveVideoUrl(url, headers) {
  const res = await fetch(url, headers ? { headers } : undefined);
  if (!res.ok) throw new Error('Gagal mengunduh hasil video: HTTP ' + res.status);
  const ct = (res.headers.get('content-type') || '').split(';')[0];
  const ext = ct === 'video/webm' ? 'webm' : ct === 'video/quicktime' ? 'mov'
    : (/\.webm(\?|$)/i.test(url) ? 'webm' : /\.mov(\?|$)/i.test(url) ? 'mov' : 'mp4');
  return saveVideoResult(Buffer.from(await res.arrayBuffer()), ext);
}
function parseExtra(extra, label) {
  if (!extra) return {};
  try { const j = JSON.parse(extra); return j && typeof j === 'object' ? j : {}; }
  catch { throw new Error('JSON tambahan ' + label + ' tidak valid.'); }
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
async function mediaImage({ prompt, imageDataUrl, model, ratio, provider, base: baseOverride, apiKey, source, localModel, category }) {
  if (source === 'local') throw new Error('Mesin Local ' + (category === 'i2i' ? 'Image to Image' : 'Text to Image')
    + ' (stable-diffusion.cpp) belum terpasang di v1.8.4' + (localModel ? ' untuk model ' + localModel : '')
    + '. Pilih Cloud di pemilih model, atau tunggu mesin Local-nya.');
  const prov = IMAGE_PROVIDERS.find(p => p.id === (provider || settings.strings.media_image_provider)) || IMAGE_PROVIDERS[0];
  model = (model || settings.strings['media_img_model_' + prov.id] || (prov.id === 'openrouter' ? settings.strings.media_image_model : '') || prov.model || '').trim();
  if (!model) throw new Error('Model gambar ' + prov.name + ' belum diisi.');
  const key = apiKey || getSecret(prov.secret);
  if (!key) throw new Error('API key ' + prov.name + ' belum diisi. Isi di menu Provider.');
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
  if (prov.id === 'huggingface') {
    const task = imageDataUrl ? 'image-to-image' : 'text-to-image';
    const { provider, providerId } = await hfResolve(model, task, key);
    if (provider === 'fal-ai') {
      const payload = { prompt, image_size: { width: w, height: h }, num_images: 1 };
      if (imageDataUrl) { payload.image_url = imageDataUrl; payload.image_urls = [imageDataUrl]; }
      const rj = await hfFalQueue(providerId, payload, key);
      const url = rj.images?.[0]?.url || rj.image?.url;
      if (!url) throw new Error('Hugging Face tidak mengembalikan gambar. ' + JSON.stringify(rj).slice(0, 200));
      return saveImageUrl(url);
    }
    if (provider === 'replicate') {
      const input = { prompt, aspect_ratio: ratio || '1:1', output_format: 'png' };
      if (imageDataUrl) input.image = imageDataUrl;
      const pred = await hfReplicate(providerId, input, key);
      const url = Array.isArray(pred.output) ? pred.output[0] : pred.output;
      if (!url) throw new Error('Hugging Face tidak mengembalikan gambar.');
      return saveImageUrl(url);
    }
    // hf-inference: binary langsung.
    const body = imageDataUrl
      ? { inputs: dataUrlParts(imageDataUrl).buf.toString('base64'),
          parameters: { prompt, target_size: { width: w, height: h } } }
      : { inputs: prompt, parameters: { width: w, height: h } };
    const { buf, ct } = await hfInferenceBinary(model, body, key);
    if (ct.includes('application/json')) {
      const j = JSON.parse(buf.toString('utf8'));
      const b64 = j.data?.[0]?.b64_json; const url = j.output?.[0] || j.data?.[0]?.url;
      if (b64) return saveImageResult(Buffer.from(b64, 'base64'), 'png');
      if (url) return saveImageUrl(url);
      throw new Error('Hugging Face tidak mengembalikan gambar. ' + buf.toString('utf8').slice(0, 200));
    }
    return saveImageResult(buf, ct.split('/')[1]?.split(';')[0]);
  }
  throw new Error('Provider gambar tidak dikenal: ' + prov.id);
}
async function mediaVideo({ prompt, imageDataUrl, provider, model: modelOverride, endpoint: epOverride,
  base: baseOverride, duration, ratio, extra, falKey, apiKey, source, localModel }) {
  if (source === 'local') throw new Error('Mesin Local Text to Video (Wan) belum terpasang di v1.8.4'
    + (localModel ? ' untuk model ' + localModel : '')
    + '. Pilih Cloud (Gemini/fal.ai/Hugging Face/Replicate/Pollinations/Custom) di pemilih model, atau tunggu mesin Local-nya.');
  const prov = VIDEO_PROVIDERS.find(x => x.id === (provider || settings.strings.media_video_provider)) || VIDEO_PROVIDERS[0];
  const model = String(modelOverride || settings.strings['media_vid_model_' + prov.id]
    || (prov.id === 'fal' ? (epOverride || settings.strings.media_fal_endpoint) : '') || prov.model || '').trim();
  const key = apiKey || (prov.id === 'fal' ? falKey : '') || getSecret(prov.secret);
  const dur = parseInt(duration, 10) || 5;
  const extraObj = parseExtra(extra || settings.strings.media_fal_extra, prov.name);
  if (prov.id !== 'custom' && !key)
    throw new Error('API key ' + prov.name + ' belum diisi di menu Provider (Gambar & Video).');
  if (!model && prov.id !== 'custom') throw new Error('Model video ' + prov.name + ' belum diisi di menu Provider.');
  send('media-progress', { status: 'IN_PROGRESS' });

  if (prov.id === 'fal') {
    const endpoint = model.replace(/^\/+|\/+$/g, '');
    const payload = { prompt }; if (imageDataUrl) payload.image_url = imageDataUrl;
    if (duration) payload.duration = /^\d+$/.test(String(duration).trim()) ? dur : String(duration).trim();
    if (ratio) payload.aspect_ratio = ratio;
    Object.assign(payload, extraObj);
    const rj = await falQueue(endpoint, payload, key);
    const url = videoUrlOf(rj);
    if (!url) throw new Error('fal.ai tidak mengembalikan URL video. ' + JSON.stringify(rj).slice(0, 200));
    return saveVideoUrl(url);
  }

  if (prov.id === 'gemini') {
    const headers = { 'Content-Type': 'application/json', 'x-goog-api-key': key };
    const native = 'https://generativelanguage.googleapis.com/v1beta';
    if (/^veo[-/]/i.test(model)) {
      // Veo dicoba apa adanya bila API-nya tersedia untuk key user. Sejak
      // Okt 2026 Veo di Gemini API shutdown (404) — error-nya dijelaskan,
      // bukan disembunyikan. Veo GA: Vertex AI (OAuth + project Google Cloud).
      const instance = { prompt };
      if (imageDataUrl) { const { mime, buf } = dataUrlParts(imageDataUrl);
        instance.image = { bytesBase64Encoded: buf.toString('base64'), mimeType: mime }; }
      const params = { aspectRatio: ratio === '9:16' ? '9:16' : '16:9', durationSeconds: Math.min(8, Math.max(4, dur)), ...extraObj };
      const sub = await fetch(native + '/models/' + encodeURIComponent(model) + ':predictLongRunning',
        { method: 'POST', headers, body: JSON.stringify({ instances: [instance], parameters: params }) });
      if (!sub.ok) throw new Error('Gemini Veo HTTP ' + sub.status + ': ' + (await sub.text()).slice(0, 250)
        + ' — Veo kemungkinan tidak tersedia untuk key AI Studio ini (Veo di Gemini API shutdown Okt 2026; pakai model gemini-omni-1.2-flash, atau Veo lewat Vertex AI). Video Gemini tidak ada free tier.');
      let op = await sub.json();
      const deadline = Date.now() + 45 * 60 * 1000;
      while (!op.done) {
        if (Date.now() > deadline) throw new Error('Generate Veo melewati batas 45 menit.');
        await new Promise(r => setTimeout(r, 10000));
        op = await (await fetch(native + '/' + op.name, { headers })).json();
        send('media-progress', { status: op.done ? 'COMPLETED' : 'IN_PROGRESS' });
      }
      if (op.error) throw new Error('Gemini Veo gagal: ' + JSON.stringify(op.error).slice(0, 250));
      const uri = op.response?.generateVideoResponse?.generatedSamples?.[0]?.video?.uri;
      if (!uri) throw new Error('Gemini Veo tidak mengembalikan video. ' + JSON.stringify(op).slice(0, 200));
      return saveVideoUrl(uri, { 'x-goog-api-key': key });
    }
    // Gemini Omni Flash lewat Interactions API (pengganti Veo di Gemini API).
    const input = imageDataUrl
      ? [{ type: 'image', data: dataUrlParts(imageDataUrl).buf.toString('base64'),
           mime_type: dataUrlParts(imageDataUrl).mime }, { type: 'text', text: prompt }]
      : prompt;
    const body = { model, input,
      response_format: { type: 'video', aspect_ratio: ratio === '9:16' ? '9:16' : '16:9',
        duration: Math.min(15, Math.max(3, dur)) + 's' }, ...extraObj };
    const res = await fetch(native + '/interactions', { method: 'POST', headers, body: JSON.stringify(body) });
    if (!res.ok) throw new Error('Gemini video HTTP ' + res.status + ': ' + (await res.text()).slice(0, 300)
      + ' (video Gemini wajib project berbayar/billing dan kuota tier — tidak ada free tier video).');
    const j = await res.json();
    for (const step of j.steps || []) for (const c of step.content || []) {
      if (c.type === 'video' && c.data) return saveVideoResult(Buffer.from(c.data, 'base64'), 'mp4');
      if (c.type === 'video' && c.uri) return saveVideoUrl(c.uri, { 'x-goog-api-key': key });
    }
    if (j.output_video?.data) return saveVideoResult(Buffer.from(j.output_video.data, 'base64'), 'mp4');
    throw new Error('Gemini tidak mengembalikan video (status: ' + (j.status || '?') + '). ' + JSON.stringify(j).slice(0, 200));
  }

  if (prov.id === 'huggingface') {
    const { provider: route, providerId } = await hfResolve(model, 'text-to-video', key);
    if (route === 'fal-ai') {
      const payload = { prompt, aspect_ratio: ratio || '16:9', ...extraObj };
      if (imageDataUrl) payload.image_url = imageDataUrl;
      const rj = await hfFalQueue(providerId, payload, key);
      const url = videoUrlOf(rj);
      if (!url) throw new Error('Hugging Face tidak mengembalikan URL video. ' + JSON.stringify(rj).slice(0, 200));
      return saveVideoUrl(url);
    }
    if (route === 'replicate') {
      const input = { prompt, ...extraObj };
      if (imageDataUrl) input.image = imageDataUrl;
      const pred = await hfReplicate(providerId, input, key);
      const url = videoUrlOf(pred);
      if (!url) throw new Error('Hugging Face tidak mengembalikan URL video.');
      return saveVideoUrl(url);
    }
    const { buf, ct } = await hfInferenceBinary(model,
      { inputs: prompt, parameters: { ...extraObj } }, key);
    if (ct.includes('application/json')) {
      const j = JSON.parse(buf.toString('utf8')); const url = videoUrlOf(j);
      if (url) return saveVideoUrl(url);
      throw new Error('Hugging Face tidak mengembalikan video. ' + buf.toString('utf8').slice(0, 200));
    }
    return saveVideoResult(buf, ct.includes('webm') ? 'webm' : 'mp4');
  }

  if (prov.id === 'replicate') {
    if (!/^[\w.-]+\/[\w.-]+$/.test(model))
      throw new Error('Model Replicate harus format owner/nama, mis. wan-video/wan-2.2-5b-fast.');
    const input = { prompt };
    if (/(wan|kling|seedance|hailuo|veo|runway|minimax)/i.test(model)) {
      input.duration = dur; if (ratio) input.aspect_ratio = ratio;
    }
    if (imageDataUrl) input.first_frame_image = imageDataUrl;
    Object.assign(input, extraObj);
    const headers = { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key };
    const sub = await fetch(prov.base + '/models/' + model + '/predictions',
      { method: 'POST', headers, body: JSON.stringify({ input }) });
    if (!sub.ok) throw new Error('Replicate HTTP ' + sub.status + ': ' + (await sub.text()).slice(0, 300)
      + ' (cek saldo kredit Replicate dan skema input modelnya; JSON tambahan bisa menyesuaikan).');
    let pred = await sub.json();
    const deadline = Date.now() + 45 * 60 * 1000;
    while (!['succeeded', 'failed', 'canceled'].includes(pred.status)) {
      if (Date.now() > deadline) throw new Error('Replicate melewati batas 45 menit.');
      await new Promise(r => setTimeout(r, 4000));
      pred = await (await fetch(pred.urls.get, { headers })).json();
      send('media-progress', { status: pred.status });
    }
    if (pred.status !== 'succeeded') throw new Error('Replicate gagal: ' + (pred.error || pred.status));
    const url = videoUrlOf(pred);
    if (!url) throw new Error('Replicate tidak mengembalikan URL video.');
    return saveVideoUrl(url);
  }

  if (prov.id === 'pollinations') {
    if (imageDataUrl) throw new Error('Pollinations di aplikasi ini text-to-video saja, gambar sumber belum didukung. Hapus gambar sumber atau pilih provider lain.');
    const q = new URLSearchParams({ model, duration: String(dur) });
    if (ratio) q.set('aspect_ratio', ratio);
    for (const [k, v] of Object.entries(extraObj)) q.set(k, String(v));
    const res = await fetch(prov.base + '/video/' + encodeURIComponent(prompt) + '?' + q,
      { headers: { Authorization: 'Bearer ' + key } });
    if (!res.ok) throw new Error('Pollinations HTTP ' + res.status + ': ' + (await res.text()).slice(0, 250)
      + ' (video Pollinations paid-only — wajib saldo Pollen berbayar, Quest Pollen tidak bisa).');
    const ct = res.headers.get('content-type') || '';
    if (ct.includes('application/json')) {
      const j = await res.json(); const url = videoUrlOf(j);
      if (url) return saveVideoUrl(url);
      throw new Error('Pollinations tidak mengembalikan video. ' + JSON.stringify(j).slice(0, 200));
    }
    return saveVideoResult(Buffer.from(await res.arrayBuffer()), ct.includes('webm') ? 'webm' : 'mp4');
  }

  if (prov.id === 'custom') {
    const base = String(baseOverride || settings.strings.media_vid_base_custom || '').trim();
    if (!base) throw new Error('Endpoint video Custom belum diisi di menu Provider (Gambar & Video).');
    const headers = { 'Content-Type': 'application/json', ...(key ? { Authorization: 'Bearer ' + key } : {}) };
    const payload = { model, prompt, duration: dur, aspect_ratio: ratio || '16:9',
      ...(imageDataUrl ? { image_url: imageDataUrl } : {}), ...extraObj };
    const res = await fetch(base, { method: 'POST', headers, body: JSON.stringify(payload) });
    if (!res.ok) throw new Error('Custom video HTTP ' + res.status + ': ' + (await res.text()).slice(0, 300));
    const ct = res.headers.get('content-type') || '';
    if (ct.startsWith('video/')) return saveVideoResult(Buffer.from(await res.arrayBuffer()), ct.includes('webm') ? 'webm' : 'mp4');
    let j = await res.json();
    const deadline = Date.now() + 45 * 60 * 1000;
    while (j && !videoUrlOf(j) && (j.status_url || j.poll_url)) {
      if (Date.now() > deadline) throw new Error('Custom video melewati batas 45 menit.');
      await new Promise(r => setTimeout(r, 4000));
      const st = await (await fetch(j.status_url || j.poll_url, { headers })).json();
      send('media-progress', { status: st.status || 'IN_PROGRESS' });
      if (['FAILED', 'failed', 'error'].includes(st.status)) throw new Error('Custom video gagal: ' + JSON.stringify(st).slice(0, 250));
      if (videoUrlOf(st)) { j = st; break; }
      if (['COMPLETED', 'completed', 'succeeded'].includes(st.status) && j.response_url) {
        j = await (await fetch(j.response_url, { headers })).json(); break;
      }
      j = { ...j, ...st };
    }
    const url = videoUrlOf(j);
    if (url) return saveVideoUrl(url, key ? { Authorization: 'Bearer ' + key } : undefined);
    const b64 = j?.video?.data || j?.data?.[0]?.b64_json || j?.b64_json;
    if (b64) return saveVideoResult(Buffer.from(b64, 'base64'), 'mp4');
    throw new Error('Custom video tidak mengembalikan video (binary/URL/status_url). ' + JSON.stringify(j).slice(0, 200));
  }
  throw new Error('Provider video tidak dikenal: ' + prov.id);
}

function listMedia() {
  try { return fs.readdirSync(mediaDir()).filter(f => /\.(png|jpe?g|webp|gif|mp4|webm|mov|wav|mp3|m4a|ogg)$/i.test(f))
    .map(f => { const fp = path.join(mediaDir(), f); const st = fs.statSync(fp);
      return { file: f, path: fp, size: st.size, mtime: st.mtimeMs,
        kind: /\.(mp4|webm|mov)$/i.test(f) ? 'video' : /\.(wav|mp3|m4a|ogg)$/i.test(f) ? 'audio' : 'image' }; })
    .sort((a, b) => b.mtime - a.mtime); } catch { return []; }
}
// ---------- IPC ----------
function statePayload() {
  return { settings, presets: PRESETS, providerPresets: PROVIDER_PRESETS, imageProviders: IMAGE_PROVIDERS, videoProviders: VIDEO_PROVIDERS, ttsDefaults: TTS_DEFAULTS, catalog: CATALOG, extraCatalog: EXTRA_CATALOG, downloaded: downloadedModels(),
    convs: loadConvs(), locale: app.getLocale(), version: app.getVersion(),
    hasKeys: Object.fromEntries([...Array(8).keys()].map(i => ['apikey_' + i, !!getSecret('apikey_' + i)])
      .concat(IMAGE_PROVIDERS.map(p => [p.secret, !!getSecret(p.secret)]), VIDEO_PROVIDERS.map(p => [p.secret, !!getSecret(p.secret)]),
        (settings.providers || []).map(p => [p.secret, !!getSecret(p.secret)]))),
    backup: backupSummary(), partials: partialDownloads(), storage: modelsStorage(), media: listMedia(), totalRamGb: Math.round(os.totalmem() / 1073741824) };
}
ipcMain.handle('get-state', () => statePayload());
ipcMain.handle('save-settings', (_e, s) => {
  if (s && typeof s === 'object') {
    s.providers = sanitizeProviders(s.providers);
    settings = s; syncLegacy(settings); writeJson(setFile(), settings);
  }
  return true;
});
ipcMain.handle('set-secret', (_e, k, v) => { setSecret(k, v); return true; });
ipcMain.handle('save-convs', (_e, c) => { saveConvs(c); return true; });
ipcMain.handle('open-external', (_e, url) => shell.openExternal(url));
async function fetchProviderModels(req, baseOverride, keyOverride) {
  const prov = (settings.providers || []).find(p => p.id === req?.providerId)
    || (Number.isFinite(req?.presetIdx) ? null : activeProvider(settings));
  const presetIdx = Number.isFinite(req?.presetIdx) ? req.presetIdx : 0;
  const base = normalizeBase(baseOverride || prov?.base || settings.strings['base_' + presetIdx] || PRESETS[presetIdx].base);
  if (!base) throw new Error('Base URL masih kosong.');
  const key = keyOverride || getSecret(prov ? prov.secret : 'apikey_' + presetIdx);
  const kind = prov ? inferKind(prov) : 'custom';
  if (['fal', 'stability', 'replicate', 'pollinations'].includes(kind))
    throw new Error(prov.name + ' tidak punya daftar model yang bisa diambil di sini — model/endpoint-nya diisi manual (Gambar & Video / model default). Key tetap bisa dipakai generate.');
  const ctrl = new AbortController(); const to = setTimeout(() => ctrl.abort(), 20000);
  try {
    const headers = kind === 'claude'
      ? { 'x-api-key': key, 'anthropic-version': '2023-06-01' }
      : kind === 'elevenlabs' ? { 'xi-api-key': key }
      : (key ? { Authorization: 'Bearer ' + key } : {});
    const modelsUrl = kind === 'huggingface' ? 'https://router.huggingface.co/v1/models' : base + '/models';
    const res = await fetch(modelsUrl, { headers, signal: ctrl.signal });
    if (!res.ok) throw new Error('HTTP ' + res.status + ': ' + (await res.text()).slice(0, 200));
    const j = await res.json();
    return { base, models: (Array.isArray(j) ? j : (j.data || j.models || [])).map(m => m.id || m.model_id || m.name).filter(Boolean) };
  } catch (e) {
    if (e.name === 'AbortError') throw new Error('Koneksi timeout (20 dtk). Periksa Base URL / jaringan / IP PC untuk LAN.');
    throw new Error(String(e.message || e));
  } finally { clearTimeout(to); }
}
ipcMain.handle('list-provider-models', async (_e, req) => {
  const r = typeof req === 'number' ? { presetIdx: req } : (req || {});
  return (await fetchProviderModels(r, r.base, r.apiKey)).models;
});
ipcMain.handle('test-provider', async (_e, req) => {
  const t0 = Date.now();
  const r = await fetchProviderModels(req || {}, req?.base, req?.apiKey);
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
  const { convId, mode, presetIdx, providerId, localModel, messages, imageDataUrl, imageDataUrls } = req;
  const temp = Math.min(2, Math.max(0, parseFloat(settings.strings.temperature) || 0.7));
  const msgs = [];
  if (settings.strings.system) msgs.push({ role: 'system', content: settings.strings.system });
  for (const m of messages.slice(-30)) msgs.push({ role: m.role, content: m.content });
  const frames = (Array.isArray(imageDataUrls) ? imageDataUrls : []).filter(u => typeof u === 'string' && u.startsWith('data:image/')).slice(0, 8);
  if ((imageDataUrl || frames.length) && msgs.length) {
    const last = msgs[msgs.length - 1];
    last.content = [{ type: 'text', text: last.content },
      ...(imageDataUrl ? [{ type: 'image_url', image_url: { url: imageDataUrl } }] : []),
      ...frames.map(url => ({ type: 'image_url', image_url: { url } }))];
  }
  let full = '';
  const onToken = t => { full += t; send('chat-token', { convId, token: t }); };
  try {
    if (mode === 'local') {
      const file = path.basename(String(localModel || settings.strings.local_model || ''));
      if (!file || !fs.existsSync(path.join(modelsDir(), file)))
        throw new Error('Belum ada model Local terdownload untuk kategori ini. Download dulu di Kelola Model.');
      const port = await ensureLlama(file, req.category);
      const maxTokens = [256, 512, 1024][settings.ints.local_answer_length] || 512;
      await streamChat({ base: `http://127.0.0.1:${port}/v1`, key: '', model: file, messages: msgs, temperature: temp, maxTokens }, onToken);
    } else {
      const prov = (settings.providers || []).find(p => p.id === providerId) || activeProvider(settings);
      const base = normalizeBase(prov ? prov.base : (settings.strings['base_' + presetIdx] || PRESETS[presetIdx]?.base));
      const model = prov ? prov.model : (settings.strings['model_' + presetIdx] || PRESETS[presetIdx]?.model);
      if (!base || !model) throw new Error('Base URL / model provider belum diisi di menu Provider.');
      const mt = parseInt(settings.strings.max_tokens, 10) || 0;
      const key = getSecret(prov ? prov.secret : 'apikey_' + presetIdx);
      if (prov && inferKind(prov) === 'claude')
        await streamClaude({ base, key, model, messages: msgs, maxTokens: mt > 0 ? mt : undefined }, onToken);
      else
        await streamChat({ base, key, model, messages: msgs, temperature: temp, maxTokens: mt > 0 ? mt : undefined }, onToken);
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
ipcMain.handle('download-start', (_e, id) => {
  const m = MP.findPackage(ALL_CATALOG, id); // id paket / id pasangan lama / nama file
  if (m) startDownload(m);
  return true;
});
ipcMain.handle('download-pause', (_e, id) => {
  const m = MP.findPackage(ALL_CATALOG, id);
  const st = m && downloads.get(m.id);
  if (st) { st.paused = true; st.reqs.forEach(r => r.destroy()); if (st.emit) st.emit(); }
  return true;
});
ipcMain.handle('download-cancel', (_e, id) => {
  const m = MP.findPackage(ALL_CATALOG, id);
  const st = m && downloads.get(m.id);
  if (st) { st.cancelled = true; st.reqs.forEach(r => r.destroy()); }
  // Batal menghapus partial semua file paket; file paket yang sudah lengkap
  // tetap ada dan dikenali saat Download lagi (melengkapi yang kurang saja).
  if (m) for (const f of MP.packageFiles(m))
    for (const suf of ['.part', '.part.meta.json'])
      try { fs.unlinkSync(path.join(modelsDir(), f.file + suf)); } catch {}
  return true;
});
ipcMain.handle('model-delete', (_e, fileOrFiles) => {
  const files = (Array.isArray(fileOrFiles) ? fileOrFiles : [fileOrFiles])
    .map(f => path.basename(String(f || ''))).filter(Boolean);
  for (const file of files)
    if (llamaModel === file || (llamaModel || '').startsWith(file + '|') || (llamaModel || '').endsWith('|' + file)) stopLlama();
  for (const file of files) try { fs.unlinkSync(path.join(modelsDir(), file)); } catch {}
  return downloadedModels();
});
ipcMain.handle('backup-export', () => exportBackup());
ipcMain.handle('backup-import', async () => { const r = await importBackup(); return { ...r, state: statePayload() }; });
// Text to Speech jadi FILE audio: sintesis SAPI Windows (offline, suara yang
// terpasang) direkam ke WAV di folder media -> nempel di chat, Galeri, backup.
// Teks/suara/rate lewat env, bukan interpolasi perintah (anti-injeksi).
function saveAudioResult(buf, ext) {
  fs.mkdirSync(mediaDir(), { recursive: true });
  const name = 'tts-' + Date.now() + '.' + ext;
  fs.writeFileSync(path.join(mediaDir(), name), buf);
  const mime = ext === 'wav' ? 'audio/wav' : ext === 'ogg' ? 'audio/ogg' : 'audio/mpeg';
  const dataUrl = buf.length <= 16 * 1048576 ? 'data:' + mime + ';base64,' + buf.toString('base64') : null;
  return { file: name, path: path.join(mediaDir(), name), dataUrl, media: listMedia() };
}
function pcmToWav(pcm, rate = 24000) {
  const head = Buffer.alloc(44);
  head.write('RIFF', 0); head.writeUInt32LE(36 + pcm.length, 4); head.write('WAVEfmt ', 8);
  head.writeUInt32LE(16, 16); head.writeUInt16LE(1, 20); head.writeUInt16LE(1, 22);
  head.writeUInt32LE(rate, 24); head.writeUInt32LE(rate * 2, 28);
  head.writeUInt16LE(2, 32); head.writeUInt16LE(16, 34);
  head.write('data', 36); head.writeUInt32LE(pcm.length, 40);
  return Buffer.concat([head, pcm]);
}
// TTS Cloud per kind provider yang mampu: ElevenLabs / OpenAI / Gemini /
// Hugging Face / Custom OpenAI-compatible. Model+suara per kind tersimpan
// terpisah (tts_model_<kind>/tts_voice_<kind>), default dari TTS_DEFAULTS.
async function ttsCloudToFile({ text, providerId, model, cloudVoice }) {
  const prov = (settings.providers || []).find(p => p.id === providerId) || activeProvider(settings);
  if (!prov) throw new Error('Belum ada provider Cloud untuk Text to Speech. Tambah preset ElevenLabs/OpenAI/Gemini/Hugging Face di menu Provider.');
  const kind = inferKind(prov);
  if (!providerCaps(prov).includes('tts'))
    throw new Error(prov.name + ' tidak bisa Text to Speech. Pilih ElevenLabs/OpenAI/Gemini/Hugging Face/Custom di pemilih Cloud TTS.');
  const key = getSecret(prov.secret);
  if (!key && kind !== 'custom') throw new Error('API key ' + prov.name + ' belum diisi di menu Provider.');
  const dflt = TTS_DEFAULTS[kind] || TTS_DEFAULTS.custom;
  model = String(model || settings.strings['tts_model_' + kind] || dflt.model).trim();
  const voice = String(cloudVoice || settings.strings['tts_voice_' + kind] || dflt.voice || '').trim();
  const base = normalizeBase(prov.base);

  if (kind === 'elevenlabs') {
    if (!voice) throw new Error('Voice ID ElevenLabs belum diisi (Kelola Model > Text to Speech > Suara Cloud).');
    const res = await fetch(base + '/text-to-speech/' + encodeURIComponent(voice) + '?output_format=mp3_44100_128',
      { method: 'POST', headers: { 'Content-Type': 'application/json', 'xi-api-key': key },
        body: JSON.stringify({ text, model_id: model }) });
    if (!res.ok) throw new Error('ElevenLabs HTTP ' + res.status + ': ' + (await res.text()).slice(0, 250)
      + ' (cek kuota kredit plan dan voice ID; free plan ±10.000 kredit/bulan).');
    const buf = Buffer.from(await res.arrayBuffer());
    if (buf.length <= 100) throw new Error('ElevenLabs tidak mengembalikan audio.');
    return saveAudioResult(buf, 'mp3');
  }
  if (kind === 'gemini') {
    const res = await fetch('https://generativelanguage.googleapis.com/v1beta/models/'
      + encodeURIComponent(model) + ':generateContent',
      { method: 'POST', headers: { 'Content-Type': 'application/json', 'x-goog-api-key': key },
        body: JSON.stringify({ contents: [{ parts: [{ text }] }],
          generationConfig: { responseModalities: ['AUDIO'],
            speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName: voice || 'Kore' } } } } }) });
    if (!res.ok) throw new Error('Gemini TTS HTTP ' + res.status + ': ' + (await res.text()).slice(0, 250)
      + ' (free tier TTS terbatas per project; paid per token audio).');
    const j = await res.json();
    const part = (j.candidates?.[0]?.content?.parts || []).find(x => x.inlineData?.data);
    if (!part) throw new Error('Gemini TTS tidak mengembalikan audio. ' + JSON.stringify(j).slice(0, 200));
    const rate = parseInt(/rate=(\d+)/.exec(part.inlineData.mimeType || '')?.[1], 10) || 24000;
    return saveAudioResult(pcmToWav(Buffer.from(part.inlineData.data, 'base64'), rate), 'wav');
  }
  if (kind === 'huggingface') {
    // Model Hub text-to-speech: rute hf-inference bila mapping-nya ada,
    // selain itu router OpenAI-compatible /v1/audio/speech.
    let route = null;
    try { route = (await hfResolve(model, 'text-to-speech', key)).provider; } catch {}
    if (route === 'hf-inference' || !route) {
      try {
        const { buf, ct } = await hfInferenceBinary(model, { inputs: text }, key);
        if (!ct.includes('application/json') && buf.length > 100)
          return saveAudioResult(buf, ct.includes('wav') ? 'wav' : ct.includes('ogg') ? 'ogg' : 'mp3');
      } catch (e) { if (route === 'hf-inference') throw e; }
    }
    const res = await fetch('https://router.huggingface.co/v1/audio/speech',
      { method: 'POST', headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + key },
        body: JSON.stringify({ model, input: text, ...(voice ? { voice } : {}), response_format: 'mp3' }) });
    if (!res.ok) throw new Error('Hugging Face TTS HTTP ' + res.status + ': ' + (await res.text()).slice(0, 250)
      + ' (akun Free tanpa kredit inference — wajib kredit/PRO; cek model Hub text-to-speech yang warm).');
    const buf = Buffer.from(await res.arrayBuffer());
    if (buf.length <= 100) throw new Error('Hugging Face TTS tidak mengembalikan audio.');
    return saveAudioResult(buf, 'mp3');
  }
  // OpenAI / Custom OpenAI-compatible: /audio/speech.
  if (!base) throw new Error('Base URL provider TTS belum diisi di menu Provider.');
  const res = await fetch(base + '/audio/speech', { method: 'POST',
    headers: { 'Content-Type': 'application/json', ...(key ? { Authorization: 'Bearer ' + key } : {}) },
    body: JSON.stringify({ model, voice: voice || 'alloy', input: text, response_format: 'mp3' }) });
  if (!res.ok) throw new Error('TTS Cloud ' + prov.name + ' HTTP ' + res.status + ': ' + (await res.text()).slice(0, 250)
    + ' (provider harus mendukung /audio/speech; model/suara bisa diubah di Kelola Model > Text to Speech).');
  const buf = Buffer.from(await res.arrayBuffer());
  if (buf.length <= 100) throw new Error('TTS Cloud ' + prov.name + ' tidak mengembalikan audio.');
  return saveAudioResult(buf, 'mp3');
}

function ttsToFile(req) {
  const { text, voice, rate, lang: ttsLang, source, localModel } = req || {};
  const clean = String(text || '').trim().slice(0, 8000);
  if (!clean) return Promise.reject(new Error('Teks kosong.'));
  if (source === 'cloud') return ttsCloudToFile({ ...req, text: clean });
  if (source === 'local' && localModel) return Promise.reject(new Error(
    'Mesin Local Text to Speech (Piper/Kokoro ONNX) belum terpasang di Windows v1.8.4 untuk model ' + localModel
    + ', jadi belum bisa dipakai. Pilih Suara Windows (Local) atau Cloud di pemilih model.'));
  if (process.platform !== 'win32') return Promise.reject(new Error('File audio TTS memakai suara Windows (SAPI).'));
  fs.mkdirSync(mediaDir(), { recursive: true });
  const name = 'tts-' + Date.now() + '.wav';
  const out = path.join(mediaDir(), name);
  const script = [
    'Add-Type -AssemblyName System.Speech',
    '$s = New-Object System.Speech.Synthesis.SpeechSynthesizer',
    'try { if ($env:MZ_TTS_VOICE) { $s.SelectVoice($env:MZ_TTS_VOICE) } } catch {}',
    'try { if ($env:MZ_TTS_LANG) { $s.SelectVoiceByHints([System.Speech.Synthesis.VoiceGender]::NotSet, [System.Speech.Synthesis.VoiceAge]::NotSet, 0, [System.Globalization.CultureInfo]::GetCultureInfo($env:MZ_TTS_LANG)) } } catch {}',
    '$s.Rate = [int]$env:MZ_TTS_RATE',
    '$s.SetOutputToWaveFile($env:MZ_TTS_OUT)',
    '$s.Speak($env:MZ_TTS_TEXT)',
    '$s.SetOutputToNull(); $s.Dispose()',
  ].join('; ');
  const sapiRate = Math.max(-10, Math.min(10, Math.round(((parseFloat(rate) || 1) - 1) * 10)));
  const env = { ...process.env, MZ_TTS_TEXT: clean, MZ_TTS_OUT: out,
    MZ_TTS_VOICE: String(voice || ''), MZ_TTS_LANG: String(ttsLang || ''), MZ_TTS_RATE: String(sapiRate) };
  return new Promise((resolve, reject) => {
    execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-Command', script],
      { env, timeout: 180000, windowsHide: true }, err => {
        let size = 0; try { size = fs.statSync(out).size; } catch {}
        if (err || size <= 44) {
          try { fs.unlinkSync(out); } catch {}
          reject(new Error('Gagal membuat file audio TTS' + (err ? ': ' + String(err.message || err).slice(0, 200) : '.')));
          return;
        }
        const dataUrl = size <= 16 * 1048576
          ? 'data:audio/wav;base64,' + fs.readFileSync(out).toString('base64') : null;
        resolve({ file: name, path: out, dataUrl, media: listMedia() });
      });
  });
}
ipcMain.handle('tts-file', (_e, req) => ttsToFile(req || {}));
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
ipcMain.handle('read-media', (_e, file) => { // pratinjau gambar hasil generate di percakapan
  const name = path.basename(file || '');
  if (!/\.(png|jpe?g|webp|gif|wav|mp3|m4a|ogg)$/i.test(name)) return null;
  const fp = path.join(mediaDir(), name);
  try { const st = fs.statSync(fp); if (st.size > 16 * 1048576) return null;
    const ext = name.split('.').pop().toLowerCase();
    const mime = { jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png', webp: 'image/webp', gif: 'image/gif',
      wav: 'audio/wav', mp3: 'audio/mpeg', m4a: 'audio/mp4', ogg: 'audio/ogg' }[ext] || 'application/octet-stream';
    return `data:${mime};base64,` + fs.readFileSync(fp).toString('base64');
  } catch { return null; }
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
      ensureProviders(); // migrasi preset/key lama jadi entri provider
      fs.mkdirSync(modelsDir(), { recursive: true }); fs.mkdirSync(mediaDir(), { recursive: true });
      loadConvs(); // validasi + backup state rusak sejak awal
      await cleanOrphanLlama();
    } catch (e) { logLine('startup recovery error: ' + (e.stack || e)); if (!settings) settings = loadSettings(); }
    createWindow();
    app.on('activate', () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); else createWindow(); });
  });
}
app.on('window-all-closed', () => { cleanup(); app.quit(); });
app.on('before-quit', cleanup);
app.on('will-quit', cleanup);
