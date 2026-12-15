// Provider cloud: daftar entri bebas (nama/Base URL/API key/model default).
// API key TIDAK disimpan di sini — hanya nama secret-nya (safeStorage di main),
// jadi daftar provider aman ikut backup. Entri hasil migrasi dari preset lama
// memakai secret lama (apikey_0..7) supaya key lama + provider gambar yang
// berbagi secret yang sama tetap jalan tanpa isi ulang.
//
// Preset per kategori sesuai kemampuan (caps): pemilih Cloud tiap kategori
// hanya menampilkan provider yang caps-nya mencakup kategori itu.
//   Chat: OpenRouter/OpenAI/Groq/DeepSeek/Together/Ollama/LM Studio/Custom
//         + Claude + Gemini (+ Hugging Face router chat)
//   Image/Video to Text: Gemini/OpenRouter/OpenAI/Ollama/LM Studio/Claude/Custom
//   Text to Speech: ElevenLabs/OpenAI/Gemini/Hugging Face/Custom
//   Text/Image to Image: OpenRouter/OpenAI/fal/Stability/Replicate/Together/HF
//   Text to Video: Gemini (Omni/Veo bila tersedia)/fal/HF/Replicate/Pollinations/Custom
// Nama entri bebas diganti user; kind/caps tetap mengikuti preset asalnya.
// Catatan kuota jujur: tidak ada yang "gratis tanpa batas" — free tier/kuota
// tiap layanan terbatas dan bisa berubah; cek dashboard provider masing-masing.
const CAPS = ['chat', 'tts', 't2v', 't2i', 'i2i', 'i2t', 'v2t'];
const LEGACY_PRESETS = [
  { name: 'OpenRouter', base: 'https://openrouter.ai/api/v1', model: 'openai/gpt-4o-mini', key: true },
  { name: 'OpenAI', base: 'https://api.openai.com/v1', model: 'gpt-4o-mini', key: true },
  { name: 'Groq', base: 'https://api.groq.com/openai/v1', model: 'llama-3.3-70b-versatile', key: true },
  { name: 'DeepSeek', base: 'https://api.deepseek.com/v1', model: 'deepseek-chat', key: true },
  { name: 'Together AI', base: 'https://api.together.xyz/v1', model: 'meta-llama/Llama-3.3-70B-Instruct-Turbo', key: true },
  { name: 'Ollama (LAN PC)', base: 'http://192.168.1.10:11434/v1', model: 'llama3.2', key: false },
  { name: 'LM Studio (LAN PC)', base: 'http://192.168.1.10:1234/v1', model: '', key: false },
  { name: 'Custom', base: '', model: '', key: false },
];
// Preset sekali klik di menu Provider (nama ringkas, tanpa label LAN).
// secret: nama secret bersama kategori lain (gambar/video/TTS) bila ada,
// supaya satu API key user dipakai semua kategori yang mampu, tidak dobel isi.
const PROVIDER_PRESETS = [
  { name: 'OpenRouter', kind: 'openrouter', base: LEGACY_PRESETS[0].base, model: LEGACY_PRESETS[0].model, legacy: 0,
    caps: ['chat', 'i2t', 'v2t', 't2i', 'i2i'],
    note: 'Saldo prabayar milikmu; model :free ada tapi rate-limit ketat dan bisa hilang — bukan gratis tanpa batas.',
    noteEn: 'Your own prepaid balance; :free models exist but are tightly rate-limited and can disappear — not unlimited free.' },
  { name: 'OpenAI', kind: 'openai', base: LEGACY_PRESETS[1].base, model: LEGACY_PRESETS[1].model, legacy: 1,
    caps: ['chat', 'i2t', 'v2t', 't2i', 'i2i', 'tts'],
    note: 'Berbayar per token/gambar/karakter TTS, tanpa free tier API yang bisa diandalkan; saldo prabayar milikmu.',
    noteEn: 'Paid per token/image/TTS character, no dependable API free tier; your own prepaid balance.' },
  { name: 'Groq', kind: 'groq', base: LEGACY_PRESETS[2].base, model: LEGACY_PRESETS[2].model, legacy: 2,
    caps: ['chat'],
    note: 'Free tier terbatas (rate limit per menit/hari per model), selebihnya berbayar.',
    noteEn: 'Limited free tier (per-model minute/day rate limits), paid beyond that.' },
  { name: 'DeepSeek', kind: 'deepseek', base: LEGACY_PRESETS[3].base, model: LEGACY_PRESETS[3].model, legacy: 3,
    caps: ['chat'],
    note: 'Berbayar per token dari saldo milikmu; promo/kredit awal (bila ada) terbatas.',
    noteEn: 'Paid per token from your own balance; any starter credit is limited.' },
  { name: 'Together', kind: 'together', base: LEGACY_PRESETS[4].base, model: LEGACY_PRESETS[4].model, legacy: 4,
    caps: ['chat', 't2i'],
    note: 'Berbayar per token/gambar; model gambar "-Free" (bila masih ada) terbatas rate-limit.',
    noteEn: 'Paid per token/image; any "-Free" image model is rate-limited.' },
  { name: 'Ollama', kind: 'ollama', base: LEGACY_PRESETS[5].base, model: LEGACY_PRESETS[5].model, legacy: 5,
    caps: ['chat', 'i2t', 'v2t'],
    note: 'Server LAN milikmu sendiri (gratis, tanpa API key). Vision hanya bila modelnya vision (mis. llava, llama3.2-vision).',
    noteEn: 'Your own LAN server (free, no API key). Vision only with a vision model (e.g. llava, llama3.2-vision).' },
  { name: 'LM Studio', kind: 'lmstudio', base: LEGACY_PRESETS[6].base, model: LEGACY_PRESETS[6].model, legacy: 6,
    caps: ['chat', 'i2t', 'v2t'],
    note: 'Server LAN milikmu sendiri (gratis, tanpa API key). Vision hanya bila model yang dimuat mendukung gambar.',
    noteEn: 'Your own LAN server (free, no API key). Vision only if the loaded model supports images.' },
  { name: 'Custom', kind: 'custom', base: '', model: '', legacy: -1,
    caps: ['chat', 'i2t', 'v2t', 'tts'],
    note: 'Endpoint OpenAI-compatible milikmu (chat/vision/TTS /audio/speech). Kuota/biaya mengikuti layanan itu.',
    noteEn: 'Your own OpenAI-compatible endpoint (chat/vision/TTS /audio/speech). Quota/cost follows that service.' },
  { name: 'Gemini', kind: 'gemini', base: 'https://generativelanguage.googleapis.com/v1beta/openai',
    model: 'gemini-3.8-flash', legacy: -1, secret: 'gemini_apikey',
    caps: ['chat', 'i2t', 'v2t', 'tts', 't2v'],
    note: 'Google AI Studio: chat/vision/TTS ada free tier terbatas per project (bukan per key; data free tier dipakai Google untuk perbaikan produk). Video (Omni/Veo) TIDAK ada free tier — wajib project berbayar/billing, kuota per tier.',
    noteEn: 'Google AI Studio: chat/vision/TTS have a limited per-project free tier (not per key; free-tier data is used to improve Google products). Video (Omni/Veo) has NO free tier — paid/billing project required, quota by tier.' },
  { name: 'Claude', kind: 'claude', base: 'https://api.anthropic.com/v1', model: 'claude-sonnet-5-5', legacy: -1,
    secret: 'claude_apikey', caps: ['chat', 'i2t', 'v2t'],
    note: 'Anthropic API berbayar per token (kredit awal kecil untuk user baru, terbatas). Langganan claude.ai tidak otomatis jadi kredit API.',
    noteEn: 'Anthropic API is paid per token (small limited starter credit for new users). A claude.ai subscription is not automatically API credit.' },
  { name: 'ElevenLabs', kind: 'elevenlabs', base: 'https://api.elevenlabs.io/v1', model: 'eleven_multilingual_v2',
    legacy: -1, secret: 'elevenlabs_apikey', caps: ['tts'],
    note: 'Free plan ±10.000 kredit/karakter TTS per bulan (tanpa lisensi komersial), selebihnya plan berbayar; concurrency terbatas per plan.',
    noteEn: 'Free plan ~10,000 TTS credits/characters per month (no commercial licence), paid plans beyond that; concurrency limited per plan.' },
  { name: 'Hugging Face', kind: 'huggingface', base: 'https://router.huggingface.co/v1',
    model: 'Wan-AI/Wan2.2-TI2V-5B', legacy: -1, secret: 'hf_apikey',
    caps: ['chat', 'tts', 't2i', 'i2i', 't2v'],
    note: 'Inference Providers: akun Free TIDAK dapat kredit inference bulanan (harus beli kredit); PRO ±$2 kredit/bulan. Harga pass-through provider tujuan, bukan gratis tanpa batas.',
    noteEn: 'Inference Providers: Free accounts get NO monthly inference credits (buy credits); PRO ~$2 credits/month. Pass-through provider pricing, not unlimited free.' },
  { name: 'fal.ai', kind: 'fal', base: 'https://queue.fal.run',
    model: 'fal-ai/kling-video/v2.5-turbo/pro/text-to-video', legacy: -1, secret: 'fal_apikey',
    caps: ['t2i', 'i2i', 't2v'],
    note: 'Berbayar per generate/detik video dari saldo fal.ai milikmu; tidak ada kuota gratis tetap.',
    noteEn: 'Paid per generation/video second from your own fal.ai balance; no fixed free quota.' },
  { name: 'Stability AI', kind: 'stability', base: 'https://api.stability.ai/v2beta/stable-image/generate',
    model: 'core', legacy: -1, secret: 'imgkey_stability', caps: ['t2i'],
    note: 'Berbayar per gambar (kredit Stability milikmu); kredit awal (bila ada) terbatas.',
    noteEn: 'Paid per image (your own Stability credits); any starter credit is limited.' },
  { name: 'Replicate', kind: 'replicate', base: 'https://api.replicate.com/v1',
    model: 'wan-video/wan-2.2-5b-fast', legacy: -1, secret: 'imgkey_replicate',
    caps: ['t2i', 'i2i', 't2v'],
    note: 'Berbayar per detik output/GPU dari kredit Replicate milikmu; sebagian model bisa dicoba terbatas sebelum wajib billing.',
    noteEn: 'Paid per output/GPU second from your own Replicate credit; some models have limited try-before-billing runs.' },
  { name: 'Pollinations', kind: 'pollinations', base: 'https://gen.pollinations.ai', model: 'wan-fast',
    legacy: -1, secret: 'pollinations_apikey', caps: ['t2v'],
    note: 'Video Pollinations paid-only: wajib saldo Pollen berbayar (Quest Pollen gratis tidak bisa untuk model video). Bukan gratis tanpa batas.',
    noteEn: 'Pollinations video is paid-only: paid Pollen balance required (free Quest Pollen cannot pay for video models). Not unlimited free.' },
];
const presetByKind = kind => PROVIDER_PRESETS.find(p => p.kind === kind) || null;
// Tebak kind entri lama (sebelum ada field kind) dari secret/base/nama,
// supaya entri lama tetap masuk pemilih kategori yang benar.
function inferKind(p) {
  if (!p || typeof p !== 'object') return 'custom';
  if (presetByKind(p.kind)) return p.kind;
  const secret = String(p.secret || ''), base = String(p.base || '').toLowerCase(),
    name = String(p.name || '').toLowerCase();
  const bySecret = { apikey_0: 'openrouter', apikey_1: 'openai', apikey_2: 'groq', apikey_3: 'deepseek',
    apikey_4: 'together', apikey_5: 'ollama', apikey_6: 'lmstudio', fal_apikey: 'fal',
    imgkey_stability: 'stability', imgkey_replicate: 'replicate', gemini_apikey: 'gemini',
    claude_apikey: 'claude', elevenlabs_apikey: 'elevenlabs', hf_apikey: 'huggingface',
    pollinations_apikey: 'pollinations' };
  if (bySecret[secret]) return bySecret[secret];
  if (base.includes('openrouter.ai')) return 'openrouter';
  if (base.includes('api.openai.com')) return 'openai';
  if (base.includes('api.groq.com')) return 'groq';
  if (base.includes('api.deepseek.com')) return 'deepseek';
  if (base.includes('api.together')) return 'together';
  if (base.includes('generativelanguage.googleapis.com')) return 'gemini';
  if (base.includes('api.anthropic.com') || name === 'claude') return 'claude';
  if (base.includes('api.elevenlabs.io')) return 'elevenlabs';
  if (base.includes('huggingface.co')) return 'huggingface';
  if (base.includes('fal.run')) return 'fal';
  if (base.includes('api.stability.ai')) return 'stability';
  if (base.includes('api.replicate.com')) return 'replicate';
  if (base.includes('pollinations.ai')) return 'pollinations';
  if (/:11434\b/.test(base) || name.startsWith('ollama')) return 'ollama';
  if (/:1234\b/.test(base) || name.startsWith('lm studio')) return 'lmstudio';
  return 'custom';
}
const capsForKind = kind => (presetByKind(kind) || presetByKind('custom')).caps.slice();
function providerCaps(p) {
  const caps = Array.isArray(p?.caps) ? p.caps.filter(c => CAPS.includes(c)) : [];
  return caps.length ? caps : capsForKind(inferKind(p));
}

const cleanId = (v, fallback) => {
  const s = String(v || '').replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 64);
  return s || fallback;
};
const SECRET_RE = /^(apikey_[0-7]|provkey_[a-zA-Z0-9_-]{1,64}|fal_apikey|imgkey_[a-z]{1,32}|gemini_apikey|claude_apikey|elevenlabs_apikey|hf_apikey|pollinations_apikey|vidkey_custom)$/;
function sanitizeProviders(list) {
  if (!Array.isArray(list)) return [];
  const seen = new Set();
  const out = [];
  for (const raw of list.slice(0, 50)) {
    if (!raw || typeof raw !== 'object') continue;
    let id = cleanId(raw.id, 'prov-' + out.length);
    if (seen.has(id)) id = id + '-' + out.length;
    seen.add(id);
    const kind = inferKind(raw);
    const secret = SECRET_RE.test(String(raw.secret || ''))
      ? String(raw.secret)
      : (presetByKind(kind)?.secret || 'provkey_' + id);
    out.push({
      id,
      name: String(raw.name || 'Provider').trim().slice(0, 60) || 'Provider',
      base: String(raw.base || '').trim().slice(0, 500),
      model: String(raw.model || '').trim().slice(0, 200),
      secret,
      kind,
      caps: providerCaps({ ...raw, kind }),
    });
  }
  return out;
}
const activeProvider = settings => {
  const list = settings.providers || [];
  return list.find(p => p.id === settings.strings.active_provider) || list[0] || null;
};
// Samakan field legacy (base_N/model_N/preset) dengan entri bersecret lama,
// supaya backup Android + provider gambar OpenRouter (base_0) tetap benar.
function syncLegacy(settings) {
  for (const p of settings.providers || []) {
    const m = /^apikey_([0-7])$/.exec(p.secret || '');
    if (!m) continue;
    settings.strings['base_' + m[1]] = p.base;
    settings.strings['model_' + m[1]] = p.model;
  }
  const act = activeProvider(settings);
  const m = act && /^apikey_([0-7])$/.exec(act.secret || '');
  if (m) settings.ints.preset = +m[1];
  if (act) settings.strings.active_provider = act.id;
  return settings;
}
// Migrasi pengaturan lama: preset yang aktif / diubah user / punya API key
// tersimpan jadi entri provider. Yang tidak pernah disentuh tidak dimunculkan
// (bisa ditambah sekali klik dari preset). Idempoten.
function migrateProviders(settings, hasSecret) {
  settings.strings = settings.strings || {};
  settings.ints = settings.ints || {};
  const existing = sanitizeProviders(settings.providers);
  if (existing.length) {
    settings.providers = existing;
    return syncLegacy(settings);
  }
  const entries = [];
  LEGACY_PRESETS.forEach((preset, i) => {
    const base = settings.strings['base_' + i];
    const model = settings.strings['model_' + i];
    const touched = i === settings.ints.preset
      || (typeof base === 'string' && base && base !== preset.base)
      || (typeof model === 'string' && model && model !== preset.model)
      || !!(hasSecret && hasSecret('apikey_' + i));
    if (!touched) return;
    const pp = PROVIDER_PRESETS[i];
    entries.push({
      id: 'legacy-' + i,
      name: pp.name,
      base: typeof base === 'string' && base ? base : preset.base,
      model: typeof model === 'string' && model ? model : preset.model,
      secret: 'apikey_' + i,
      kind: pp.kind,
      caps: pp.caps.slice(),
    });
  });
  settings.providers = entries;
  const active = entries.find(p => p.id === 'legacy-' + settings.ints.preset) || entries[0];
  if (active) settings.strings.active_provider = active.id;
  return syncLegacy(settings);
}
module.exports = { CAPS, LEGACY_PRESETS, PROVIDER_PRESETS, presetByKind, inferKind, capsForKind,
  providerCaps, sanitizeProviders, activeProvider, syncLegacy, migrateProviders };
