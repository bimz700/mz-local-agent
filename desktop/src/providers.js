// Provider chat: daftar entri bebas (nama/Base URL/API key/model default).
// API key TIDAK disimpan di sini — hanya nama secret-nya (safeStorage di main),
// jadi daftar provider aman ikut backup. Entri hasil migrasi dari preset lama
// memakai secret lama (apikey_0..7) supaya key lama + provider gambar yang
// berbagi secret yang sama tetap jalan tanpa isi ulang.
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
const PROVIDER_PRESETS = [
  { name: 'OpenRouter', base: LEGACY_PRESETS[0].base, model: LEGACY_PRESETS[0].model, legacy: 0 },
  { name: 'OpenAI', base: LEGACY_PRESETS[1].base, model: LEGACY_PRESETS[1].model, legacy: 1 },
  { name: 'Groq', base: LEGACY_PRESETS[2].base, model: LEGACY_PRESETS[2].model, legacy: 2 },
  { name: 'DeepSeek', base: LEGACY_PRESETS[3].base, model: LEGACY_PRESETS[3].model, legacy: 3 },
  { name: 'Together', base: LEGACY_PRESETS[4].base, model: LEGACY_PRESETS[4].model, legacy: 4 },
  { name: 'Ollama', base: LEGACY_PRESETS[5].base, model: LEGACY_PRESETS[5].model, legacy: 5 },
  { name: 'LM Studio', base: LEGACY_PRESETS[6].base, model: LEGACY_PRESETS[6].model, legacy: 6 },
  { name: 'Custom', base: '', model: '', legacy: -1 },
];

const cleanId = (v, fallback) => {
  const s = String(v || '').replace(/[^a-zA-Z0-9_-]/g, '').slice(0, 64);
  return s || fallback;
};
function sanitizeProviders(list) {
  if (!Array.isArray(list)) return [];
  const seen = new Set();
  const out = [];
  for (const raw of list.slice(0, 50)) {
    if (!raw || typeof raw !== 'object') continue;
    let id = cleanId(raw.id, 'prov-' + out.length);
    if (seen.has(id)) id = id + '-' + out.length;
    seen.add(id);
    const secret = /^(apikey_[0-7]|provkey_[a-zA-Z0-9_-]{1,64})$/.test(String(raw.secret || ''))
      ? String(raw.secret) : 'provkey_' + id;
    out.push({
      id,
      name: String(raw.name || 'Provider').trim().slice(0, 60) || 'Provider',
      base: String(raw.base || '').trim().slice(0, 500),
      model: String(raw.model || '').trim().slice(0, 200),
      secret,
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
    entries.push({
      id: 'legacy-' + i,
      name: PROVIDER_PRESETS[i].name,
      base: typeof base === 'string' && base ? base : preset.base,
      model: typeof model === 'string' && model ? model : preset.model,
      secret: 'apikey_' + i,
    });
  });
  settings.providers = entries;
  const active = entries.find(p => p.id === 'legacy-' + settings.ints.preset) || entries[0];
  if (active) settings.strings.active_provider = active.id;
  return syncLegacy(settings);
}
module.exports = { LEGACY_PRESETS, PROVIDER_PRESETS, sanitizeProviders, activeProvider, syncLegacy, migrateProviders };
