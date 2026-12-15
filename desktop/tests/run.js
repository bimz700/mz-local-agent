// Tes logika inti desktop (tanpa Electron GUI).
const assert = require('assert');
const CATALOG = require('../src/catalog');
assert.strictEqual(CATALOG.length, 14, 'katalog harus 14 model');
assert.strictEqual(new Set(CATALOG.map(m=>m.id)).size, 14);
for (const m of CATALOG) { assert(m.url.startsWith('https://huggingface.co/')); assert(m.size > 0); assert(m.file.endsWith('.gguf')); }
assert(CATALOG.some(m=>m.tier==='Uncensored'));
// Format backup: manifest persis Android
const manifest = {format:'mz-local-agent-backup',version:1,created_at:0,conversations:0,models:0,media:0,contains_api_keys:false};
assert.strictEqual(JSON.stringify(manifest).includes('"contains_api_keys":false'), true);
// Protokol edit file
const ans = 'penjelasan\n===FILE-REVISI-MULAI===\nisi baru\n===FILE-REVISI-SELESAI===';
const a = ans.indexOf('===FILE-REVISI-MULAI==='), b = ans.indexOf('===FILE-REVISI-SELESAI===');
assert.strictEqual(ans.slice(a+23, b).trim(), 'isi baru');
// adm-zip roundtrip entri backup
const AdmZip = require('adm-zip');
const zip = new AdmZip();
zip.addFile('manifest.json', Buffer.from(JSON.stringify(manifest)));
zip.addFile('models/x.gguf', Buffer.from('GGUFxxxx'));
zip.getEntries().forEach(e=>{ if(e.entryName.startsWith('models/')) e.header.method = 0; });
const zip2 = new AdmZip(zip.toBuffer());
assert.strictEqual(zip2.getEntries()[0].entryName, 'manifest.json');
assert.strictEqual(JSON.parse(zip2.getEntries()[0].getData().toString()).format, 'mz-local-agent-backup');
console.log('tests ok:', CATALOG.length, 'model katalog, backup manifest, edit protocol, zip roundtrip');

// v1.7.0: Kelola Model + Pengaturan Provider lengkap harus ada di renderer/main
const fs = require('fs');
const appJs = fs.readFileSync(__dirname + '/../renderer/app.js', 'utf8');
const mainJs = fs.readFileSync(__dirname + '/../src/main.js', 'utf8');
for (const needle of ['Kelola Model','Ambil daftar model','Tes koneksi','System prompt','Temperature (0–2','Impor GGUF','Folder model',"settings:'Provider'"])
  assert(appJs.includes(needle), 'renderer kehilangan: ' + needle);
for (const needle of ['test-provider','import-gguf','open-models-folder','partialDownloads','modelsStorage'])
  assert(mainJs.includes(needle), 'main kehilangan: ' + needle);
assert.strictEqual(require('../package.json').version, '1.8.0');
console.log('tests ok: panel Kelola Model + menu Provider');

for (const needle of ['Galeri hasil media','Konfirmasi biaya','Pilih gambar sumber','Hapus sumber','Rasio gambar','Endpoint video fal.ai','JSON tambahan fal','Simpan ke Galeri','Putar video'])
  assert(appJs.includes(needle), 'media kehilangan: ' + needle);
assert(!appJs.includes('Gambar — OpenRouter'), 'judul harus cukup Gambar');
for (const needle of ['listMedia','save-media-as','share-media','play-media','image_config','aspect_ratio'])
  assert(mainJs.includes(needle), 'main media kehilangan: ' + needle);
console.log('tests ok: galeri + pengaturan generate per kategori');

for (const needle of ['convMenu','msgMenu','Ganti nama','Hapus percakapan','Salin pesan','Hapus pesan','⋯'])
  assert(appJs.includes(needle), 'menu titik tiga kehilangan: ' + needle);
console.log('tests ok: menu titik tiga percakapan & pesan');

// v1.7.1: fokus mengetik, single-instance, pemulihan startup, provider gambar multi
for (const needle of ['askConfirm','askText','focusInput','Provider gambar','mediaImgProvider'])
  assert(appJs.includes(needle), 'renderer v1.7.1 kehilangan: ' + needle);
assert(!/(^|[^A-Za-z])confirm\(/.test(appJs) && !/(^|[^A-Za-z])prompt\(/.test(appJs), 'dialog native prompt/confirm harus diganti dialog aplikasi');
for (const needle of ['requestSingleInstanceLock','second-instance','cleanOrphanLlama','killTree','startup.log','corrupt-','IMAGE_PROVIDERS','imgkey_stability','imgkey_replicate','imgkey_custom','falQueue','openAiImages','/images/generations','/images/edits','stable-image/generate','api.replicate.com'])
  assert(mainJs.includes(needle), 'main v1.7.1 kehilangan: ' + needle);
for (const prov of ['OpenRouter','OpenAI','fal.ai','Stability AI','Replicate','Together AI','Custom (OpenAI-compatible)'])
  assert(mainJs.includes(prov), 'provider gambar kehilangan: ' + prov);
console.log('tests ok: v1.7.1 fokus, single-instance, pemulihan, provider gambar multi');

const wfPath = [__dirname + '/../../.github/workflows/desktop.yml', __dirname + '/../.github/workflows/desktop.yml'].find(p => fs.existsSync(p));
const wf = fs.readFileSync(wfPath, 'utf8');
assert(!wf.includes('macos'), 'workflow desktop hanya Windows, Linux/Mac dicoret user');
assert(wf.includes('windows-latest') && !wf.includes('ubuntu') && !wf.includes('macos'));
console.log('tests ok: workflow desktop hanya Windows');

const css = fs.readFileSync(__dirname + '/../renderer/style.css', 'utf8');
for (const needle of ['scrollbar-width:thin','::-webkit-scrollbar-thumb','scrollbar-color:#33333b transparent'])
  assert(css.includes(needle), 'scrollbar tipis gelap kehilangan: ' + needle);
console.log('tests ok: scrollbar tipis gelap elegan');

const pkg = require('../package.json');
assert.strictEqual(pkg.build.nsis.oneClick, false, 'installer Windows harus assisted wizard');
assert.strictEqual(pkg.build.nsis.allowToChangeInstallationDirectory, true);
assert.strictEqual(pkg.build.nsis.license, 'build/license.txt');
assert.strictEqual(pkg.build.nsis.deleteAppDataOnUninstall, false);
const lic = fs.readFileSync(__dirname + '/../build/license.txt', 'utf8');
assert(lic.includes('MIT') && lic.includes('Bima Aldyansyah'), 'license MIT atas nama Bima Aldyansyah');
const nsi = fs.readFileSync(__dirname + '/../build/uninstaller.nsi', 'utf8');
for (const needle of ['MzLocalAgent-Uninstaller.exe','taskkill /IM "Mz Local Agent.exe"','taskkill /IM "llama-server.exe"','MB_DEFBUTTON2','$APPDATA\\mz-local-agent','CurrentVersion\\Uninstall','MUI_PAGE_WELCOME','MUI_PAGE_FINISH'])
  assert(nsi.includes(needle), 'uninstaller mandiri kehilangan: ' + needle);
assert(wf.includes('uninstaller.nsi') && wf.includes('MzLocalAgent-Uninstaller.exe'), 'workflow harus membangun uninstaller mandiri');
console.log('tests ok: installer wizard NSIS + license + uninstaller mandiri');

// v1.8.0: 6 kategori model baru, katalog OFFLINE terverifikasi HEAD, cloud tetap ada
const EXTRA = require('../src/catalog-categories');
const cats = new Set(EXTRA.flatMap(m => [m.category, ...(m.also || [])]));
for (const c of ['t2i','i2i','t2v','i2t','tts','v2t','omni']) assert(cats.has(c), 'kategori offline hilang: ' + c);
assert.strictEqual(new Set(EXTRA.map(m=>m.id)).size, EXTRA.length, 'id katalog kategori harus unik');
assert.strictEqual(new Set(EXTRA.map(m=>m.file)).size, EXTRA.length, 'file katalog kategori harus unik');
for (const m of EXTRA) {
  assert(m.url.startsWith('https://huggingface.co/'), 'URL bukan HF: ' + m.id);
  assert(Number.isInteger(m.size) && m.size > 0, 'ukuran byte persis wajib: ' + m.id);
  assert(m.minRamGb >= 1 && m.license && m.engine && m.note, 'RAM/lisensi/status mesin wajib: ' + m.id);
  assert(!CATALOG.some(c => c.file === m.file), 'file bentrok katalog chat: ' + m.file);
}
for (const needle of ['piper-id-news','kokoro-82m-q','qwen2.5-vl-3b','gemma3-4b-vision','whisper-base-q5','sd-turbo-q8','sdxl-turbo-q8','wan2.1-t2v-1.3b-q4','qwen2.5-omni-7b','minicpm-o-2.6'])
  assert(EXTRA.some(m=>m.id===needle), 'entri katalog hilang: ' + needle);
for (const m of EXTRA.filter(m=>m.mmproj)) assert(EXTRA.some(x=>x.file===m.mmproj && x.mmprojOnly), 'mmproj pasangan hilang: ' + m.id);
for (const needle of ['Text to Image','Image to Image','Text to Video','Image to Text','Text to Speech','Video to Text',
  'speechSynthesis','Dengarkan','extractVideoFrames','imageDataUrls','audio TIDAK ditranskripsi','data-cathead','tts_voice','fillTtsVoices'])
  assert(appJs.includes(needle), 'renderer kategori kehilangan: ' + needle);
for (const needle of ['EXTRA_CATALOG','ALL_CATALOG','--mmproj','imageDataUrls','backupModelFiles','Ruang disk tidak cukup','tts_rate'])
  assert(mainJs.includes(needle), 'main kategori kehilangan: ' + needle);
assert.strictEqual(pkg.build.win.publisherName, 'Bimz');
assert.deepStrictEqual(pkg.build.win.target, ['nsis'], 'Windows NSIS wizard saja, tanpa portable');
assert(!pkg.build.linux && !pkg.build.mac, 'platform final hanya Windows');
assert(!JSON.stringify(pkg.build).includes('portable'), 'tanpa target portable');
console.log('tests ok: v1.8.0 enam kategori, katalog offline', EXTRA.length, 'entri, TTS, frame video, mmproj');

// Kategori di sebelah tombol + composer menggantikan menu Media terpisah;
// Kelola Model + Pengaturan Provider satu tempat di sidebar kiri bawah,
// topbar cukup chip mode/model aktif (tanpa duplikat kanan atas).
const indexHtml = fs.readFileSync(__dirname + '/../renderer/index.html', 'utf8');
const preloadJs = fs.readFileSync(__dirname + '/../src/preload.js', 'utf8');
assert(!appJs.includes("['media'") && !appJs.includes("openPanel('media'") && !appJs.includes("kind === 'media'"),
  'menu/panel Media terpisah harus sudah dihapus');
assert(!appJs.includes('panel Media'), 'tidak boleh ada rujukan panel Media di renderer');
assert(appJs.includes("['models'") && appJs.includes("['settings'"), 'Kelola Model + Provider tetap di sidebar');
for (const gone of ['topModels', 'topSettings']) {
  assert(!indexHtml.includes(gone) && !appJs.includes(gone) && !css.includes(gone),
    'duplikat topbar harus dihapus: ' + gone);
}
assert(indexHtml.includes('id="modeChip"'), 'topbar tetap chip mode/model aktif');
assert(indexHtml.indexOf('id="attachBtn"') < indexHtml.indexOf('id="catBtn"')
  && indexHtml.indexOf('id="catBtn"') < indexHtml.indexOf('id="input"'),
  'pemilih kategori harus di sebelah tombol + sebelum kolom teks');
for (const needle of ['id="catMenu"', 'id="modeBar"'])
  assert(indexHtml.includes(needle), 'index kehilangan: ' + needle);
const modeKeys = ['chat', 'tts', 't2v', 't2i', 'i2i', 'i2t', 'v2t'];
const modePos = modeKeys.map(k => appJs.indexOf(`key:'${k}'`));
assert(modePos.every((pos, i) => pos >= 0 && (i === 0 || pos > modePos[i - 1])),
  'urutan kategori composer: Chat, Text to Speech, Text to Video, Text to Image, Image to Image, Image to Text, Video to Text');
for (const needle of ['COMPOSER_MODES', 'setComposerMode', 'renderComposerMode', 'renderCatMenu', 'modeSummary',
  'Ganti mode tidak menghapus teks yang sudah diketik', 'sendMediaGenerate', 'sendVideoText', 'sendTts',
  'window.mz.mediaImage', 'window.mz.mediaVideo', 'mediaFile', 'Pakai di composer',
  'data-catuse', 'data-catgallery', "openPanel('gallery')", 'Pilih gambar sumber', 'Hapus sumber'])
  assert(appJs.includes(needle), 'kategori composer kehilangan: ' + needle);
for (const needle of ['#catBtn', '#catBtn.on', '#catMenu', '.catGrid', '.catCard', '.catCard.on',
  '.catCard.wide', '.catArt', '.catCheck', '.catActive', 'grid-template-columns:repeat(2,1fr)',
  '#modeBar', '.msgMedia'])
  assert(css.includes(needle), 'CSS kategori composer kehilangan: ' + needle);
// Grid kartu berilustrasi: nama di kartu, deskripsi hanya tooltip, chip ikon saja.
for (const needle of ['class="catGrid"', 'catCard', 'catArt', 'aria-checked', 'positionCatMenu',
  'chip.innerHTML = def.icon;', "chip.setAttribute('aria-label', chip.title)"])
  assert(appJs.includes(needle), 'grid kategori kehilangan: ' + needle);
assert(!appJs.includes('<small>${m.desc') && !appJs.includes('catItem'),
  'daftar teks kategori lama harus hilang, tanpa deskripsi panjang di kartu');
assert(!appJs.includes('${def.short[lang]}'),
  'chip composer ikon saja: tanpa nama/singkatan kategori (T2V/TTS/dll)');
assert(mainJs.includes('read-media') && preloadJs.includes('readMedia'), 'pratinjau gambar hasil di percakapan');
console.log('tests ok: kategori composer sebelah +, tanpa menu Media, tanpa duplikat topbar');

// Redesign ringkas: Kelola Model collapsible per kategori + menu Provider
// sederhana (tanpa langkah 1-4, tanpa panel Pengaturan Media terpisah,
// tanpa field gambar/video dobel). Harness DOM menjalankan renderer asli.
const providersJs = fs.readFileSync(__dirname + '/../src/providers.js', 'utf8');
for (const gone of ['Pengaturan Provider', 'Provider Settings', 'data-step', 'advToggle', 'Pengaturan Media',
  'catImgProvider', 'catFalEndpoint', "openPanel('media'", "kind === 'media'", "['media'"])
  assert(!appJs.includes(gone), 'UI lama harus hilang: ' + gone);
assert.strictEqual((appJs.match(/id="mediaImgProvider"/g) || []).length, 1, 'provider gambar satu field saja (menu Provider)');
assert.strictEqual((appJs.match(/id="mediaFalEndpoint"/g) || []).length, 1, 'endpoint fal satu field saja (menu Provider)');
assert.strictEqual((appJs.match(/id="mediaImgModel"/g) || []).length, 1, 'model gambar satu field saja (menu Provider)');
for (const needle of ['renderProviders', 'renderModels', 'openModelsCat', 'data-addpreset', 'data-provuse',
  'data-provedit', 'data-provdel', 'data-cathead', 'data-tierhead', 'data-info', 'catalogSearch', 'activeProv'])
  assert(appJs.includes(needle), 'redesign ringkas kehilangan: ' + needle);
for (const needle of ['migrateProviders', 'activeProvider', 'providerId', 's.providers = sanitizeProviders', 'ensureProviders',
  'tts-file', 'SpeechSynthesizer', 'SetOutputToWaveFile', "? 'audio'", 'mediaKind'])
  assert(mainJs.includes(needle), 'main TTS file kehilangan: ' + needle);
for (const needle of ['migrateProviders'])
  assert(mainJs.includes(needle), 'main provider kehilangan: ' + needle);
for (const name of ['OpenRouter','OpenAI','Groq','DeepSeek','Together','Ollama','LM Studio','Custom'])
  assert(providersJs.includes("name: '" + name + "'"), 'preset provider hilang: ' + name);
for (const needle of ['.catHead', '.tierHead', '.modelCard', '.infoBtn', '.provRow', '.presetChips',
  'body.sideCollapsed aside{width:64px', 'attr(data-tip)', 'body.sideCollapsed #sideNav button.on'])
  assert(css.includes(needle), 'CSS ringkas kehilangan: ' + needle);
assert(mainJs.includes("LOCAL_BOOL = ['sidebar_collapsed']"), 'status ciut sidebar tersimpan desktop-only');
assert(indexHtml.includes('id="sideToggle"') && indexHtml.includes('id="railSearch"'));

// Unit migrasi provider: key/base/model lama jadi entri, tidak hilang.
const P = require('../src/providers');
{
  const fresh = { strings: {}, ints: { preset: 0 }, providers: [] };
  P.migrateProviders(fresh, () => false);
  assert.strictEqual(fresh.providers.length, 1, 'install baru cukup satu provider aktif');
  assert.strictEqual(fresh.providers[0].name, 'OpenRouter');
  assert.strictEqual(fresh.strings.active_provider, fresh.providers[0].id);

  const old = { strings: { base_2: 'https://groq.contoh/v1', model_2: 'model-groq-ku', base_5: 'http://192.168.1.50:11434/v1' },
    ints: { preset: 5 }, providers: [] };
  P.migrateProviders(old, k => k === 'apikey_2' || k === 'apikey_0');
  const byName = Object.fromEntries(old.providers.map(p => [p.name, p]));
  assert.deepStrictEqual(Object.keys(byName).sort(), ['Groq', 'Ollama', 'OpenRouter'],
    'hanya preset aktif/diubah/ber-key yang dimigrasi');
  assert.strictEqual(byName.Groq.base, 'https://groq.contoh/v1');
  assert.strictEqual(byName.Groq.model, 'model-groq-ku');
  assert.strictEqual(byName.Groq.secret, 'apikey_2', 'key lama tetap di secret lama');
  assert.strictEqual(byName.Ollama.base, 'http://192.168.1.50:11434/v1');
  assert.strictEqual(P.activeProvider(old).name, 'Ollama', 'provider aktif lama dipertahankan');
  const snapshot = JSON.stringify(old.providers);
  P.migrateProviders(old, () => true);
  assert.strictEqual(JSON.stringify(old.providers), snapshot, 'migrasi idempoten');
  assert(!JSON.stringify(P.sanitizeProviders(old.providers)).includes('sk-'), 'daftar provider tanpa API key');
  const dirty = P.sanitizeProviders([{ id: 'x', name: 'Claude', base: 'https://api.anthropic.com/v1', model: 'claude-x', secret: 'sk-rahasia' }]);
  assert.strictEqual(dirty[0].secret, 'provkey_x', 'secret tidak valid diganti nama secret aman');
  const sync = { strings: {}, ints: {}, providers: [{ id: 'a', name: 'OpenRouter', base: 'https://proxy/v1', model: 'm1', secret: 'apikey_0' }] };
  P.syncLegacy(sync);
  assert.strictEqual(sync.strings.base_0, 'https://proxy/v1', 'base_0 legacy ikut provider OpenRouter (media gambar)');
  assert.strictEqual(sync.ints.preset, 0);
}
for (const m of EXTRA.filter(m => m.category === 'omni' && !m.mmprojOnly)) {
  assert(m.engine.includes('TIDAK bisa generate gambar/video'), 'omni harus jujur tidak bisa generate: ' + m.id);
  assert(m.also.includes('i2t') && m.also.includes('v2t'), 'omni mencakup i2t+v2t: ' + m.id);
}
console.log('tests ok: migrasi provider lama, preset, tanpa key di daftar/backup');

// Pilihan Cloud/Local per kategori: pemilih, tersimpan, dipakai generate.
for (const needle of ['cat_source_', 'cat_cloud_', 'cat_local_', 'srcPickHtml', 'wireSrcPick', 'renderModeMenu',
  'data-pick=', 'data-gomodels=', 'data-goprov=', 'Download di Kelola Model', 'Isi API key di Provider',
  'key belum ada', 'mesin belum ada', "category: 'v2t'", 'localModel: catLocalFile', 'source: src',
  'guardCatChoice', 'usecat', 'Belum ada model Local terdownload', 'Belum ada provider Cloud',
  'Model TTS Cloud', 'Suara Windows'])
  assert(appJs.includes(needle), 'pemilih Cloud/Local kehilangan: ' + needle);
for (const needle of ["'cat_source_'+c", "'cat_cloud_'+c", "'cat_local_'+c", 'ttsCloudToFile', '/audio/speech',
  'Mesin Local', 'stable-diffusion.cpp) belum terpasang', 'Piper/Kokoro ONNX) belum terpasang',
  'Belum ada model Local terdownload untuk kategori ini'])
  assert(mainJs.includes(needle), 'main Cloud/Local kehilangan: ' + needle);
for (const needle of ['.srcPick', '.srcRow', '.srcRow.on', '.srcBadge', '.srcHead.on', '#modeMenu{width:340px'])
  assert(css.includes(needle), 'CSS pemilih Cloud/Local kehilangan: ' + needle);
assert(mainJs.indexOf("if (source === 'local') throw") < mainJs.indexOf("if (!key) throw new Error('API key ' + prov.name"),
  'Local gambar harus routing local (error jujur), bukan diam-diam cloud');
console.log('tests ok: pemilih Cloud/Local per kategori (statis)');

// Model tidak cocok kategori: ganti terlihat / tawaran, bukan error diam-diam.
for (const needle of ['ensureCatFit', 'catFit', 'renderFitBar', 'fitBarAction', 'tidak cocok',
  'tidak bisa', 'diganti ke', 'Belum ada model cocok untuk', 'Kembalikan', 'Pakai', 'Pilih lain',
  "ensureCatFit(composerMode)", "ensureCatFit('tts')", 'ensureCatFit(kind)'])
  assert(appJs.includes(needle), 'ganti model cocok kehilangan: ' + needle);
assert(indexHtml.includes('id="fitBar"'), 'bar ganti model di atas composer harus ada');
assert(indexHtml.indexOf('id="fitBar"') < indexHtml.indexOf('id="composer"'), 'fitBar di atas composer');
for (const needle of ['#fitBar{', '#fitBar button.fitUse', '.fitDot'])
  assert(css.includes(needle), 'CSS fitBar kehilangan: ' + needle);
console.log('tests ok: ganti model cocok per kategori (statis)');

const vm = require('vm');
class FakeEl {
  constructor(id) { this.id = id || ''; this._html = ''; this.textContent = ''; this.value = ''; this.checked = false;
    this.type = ''; this.disabled = false; this.dataset = {}; this.style = {}; this.attrs = {}; this._cls = new Set();
    this.scrollTop = 0; this.scrollHeight = 0; this.placeholder = ''; this.title = '';
    const self = this;
    this.classList = { add: (...c) => c.forEach(x => self._cls.add(x)), remove: (...c) => c.forEach(x => self._cls.delete(x)),
      contains: c => self._cls.has(c),
      toggle: (c, f) => { const on = f === undefined ? !self._cls.has(c) : !!f; on ? self._cls.add(c) : self._cls.delete(c); return on; } }; }
  set innerHTML(v) { const old = this._html; this._html = String(v); if (this._onHtml) this._onHtml(this, old); }
  get innerHTML() { return this._html; }
  setAttribute(k, v) { this.attrs[k] = String(v); } getAttribute(k) { return this.attrs[k]; }
  addEventListener() {} focus() {} click() { if (this.onclick) this.onclick(); }
  querySelector() { return new FakeEl(); } querySelectorAll() { return []; }
}
async function loadRenderer(state) {
  const cache = new Map(), registry = new Map(), calls = { secrets: [], saved: [], chat: [], tts: null, media: [] }, docHandlers = {};
  const staticIds = new Set([...indexHtml.matchAll(/id="([^"]+)"/g)].map(m => m[1]));
  const getElementById = id => {
    if (cache.has(id)) return cache.get(id);
    const src = [indexHtml, ...[...cache.values()].map(e => e._html)].join('\n');
    const m = src.match(new RegExp('<[^>]*id="' + id + '"[^>]*>'));
    if (!m) return null;
    const el = new FakeEl(id);
    const cls = m[0].match(/class="([^"]*)"/); if (cls) cls[1].split(/\s+/).filter(Boolean).forEach(c => el._cls.add(c));
    const val = m[0].match(/value="([^"]*)"/); if (val) el.value = val[1].replace(/&quot;/g, '"').replace(/&amp;/g, '&');
    el._onHtml = (e, old) => {
      if (e.id === 'panelBody') { const keep = registry.get('#sideNav button'); registry.clear(); if (keep) registry.set('#sideNav button', keep); }
      if (e.id === 'sideNav') registry.delete('#sideNav button');
      if (e.id === 'modelList' || e.id === 'modelItems') registry.delete('#modelItems button');
      for (const mm of old.matchAll(/id="([^"]+)"/g)) if (!staticIds.has(mm[1])) cache.delete(mm[1]); };
    cache.set(id, el); return el;
  };
  const parseEls = (sel, html, attr) => {
    if (registry.has(sel)) return registry.get(sel);
    const els = [...html.matchAll(new RegExp('<\\w+[^>]*' + attr + '="([^"]*)"[^>]*>', 'g'))].map(m => {
      const el = new FakeEl();
      for (const dm of m[0].matchAll(/data-([\w-]+)="([^"]*)"/g))
        el.dataset[dm[1].replace(/-(\w)/g, (_, c) => c.toUpperCase())] = dm[2];
      const cls = m[0].match(/class="([^"]*)"/); if (cls) cls[1].split(/\s+/).filter(Boolean).forEach(c => el._cls.add(c));
      return el; });
    registry.set(sel, els); return els;
  };
  const document = { body: new FakeEl('body'), activeElement: null, getElementById,
    createElement: () => new FakeEl(),
    addEventListener: (t, f) => { docHandlers[t] = f; },
    querySelectorAll: sel => {
      if (sel === '#sideNav button') return parseEls(sel, getElementById('sideNav').innerHTML, 'data-panel');
      if (sel === '#modelItems button') { const mi = getElementById('modelItems'); return mi ? parseEls(sel, mi.innerHTML, 'data-m') : []; }
      const dm = sel.match(/^\[data-([\w-]+)\]$/);
      if (dm) return parseEls(sel, getElementById('panelBody').innerHTML, 'data-' + dm[1]);
      return []; } };
  const mz = { getState: async () => state, saveSettings: s => calls.saved.push(JSON.parse(JSON.stringify(s))),
    saveConvs() {}, setSecret: async (k, v) => calls.secrets.push([k, v]),
    testProvider: async () => ({ count: 3, ms: 42, sample: ['m1'] }),
    listModels: async () => ['model-a', 'model-b'], on() {}, pickImage: async () => null, pickFile: async () => null,
    chatSend: async req => { calls.chat.push(req); return { ok: true, text: 'ok' }; },
    downloadStart() {}, downloadPause() {}, downloadCancel() {}, modelDelete: async () => [],
    ttsFile: async req => { calls.tts = req; return { file: 'tts-1.wav', dataUrl: 'data:audio/wav;base64,AAAA', media: [] }; },
    mediaImage: async req => { calls.media.push(['image', req]); return { file: 'img-1.png', dataUrl: 'data:image/png;base64,AAAA', media: [] }; },
    mediaVideo: async req => { calls.media.push(['video', req]); return { file: 'video-1.mp4', media: [] }; },
    openModelsFolder() {}, importGguf: async () => ({ ok: false }) };
  const sandbox = { console, document, mz, setTimeout: () => 0, clearTimeout() {}, setInterval: () => 0,
    clearInterval() {}, crypto, URL, addEventListener() {}, innerWidth: 1280, innerHeight: 800 };
  sandbox.window = sandbox; vm.createContext(sandbox); vm.runInContext(appJs, sandbox);
  await new Promise(r => setImmediate(r)); await new Promise(r => setImmediate(r));
  return { sandbox, document, calls, state, docHandlers, el: getElementById,
    body: () => getElementById('panelBody').innerHTML };
}
function mkState(mut) {
  const presets = P.LEGACY_PRESETS.map(p => ({ ...p }));
  const s = { version: '1.8.0', locale: 'id-ID', totalRamGb: 16, presets,
    providerPresets: P.PROVIDER_PRESETS.map(p => ({ ...p })),
    imageProviders: [['openrouter','OpenRouter','apikey_0'],['openai','OpenAI','apikey_1'],['fal','fal.ai','fal_apikey'],
      ['stability','Stability AI','imgkey_stability'],['replicate','Replicate','imgkey_replicate'],
      ['together','Together AI','apikey_4'],['custom','Custom (OpenAI-compatible)','imgkey_custom']]
      .map(([id, name, secret]) => ({ id, name, secret, model: 'img-model', note: 'note ' + id, edit: true })),
    settings: { strings: { temperature: '0.7', max_tokens: '0', ui_language: 'id', media_image_provider: 'openrouter',
        media_fal_endpoint: 'fal-ai/kling-video/v2.5-turbo/pro/text-to-video', local_model: 'qwen.gguf',
        active_provider: 'legacy-0' },
      ints: { mode: 0, preset: 0, local_answer_length: 1 }, bools: { media_cost_confirm: true, sidebar_collapsed: false },
      providers: [{ id: 'legacy-0', name: 'OpenRouter', base: 'https://openrouter.ai/api/v1', model: 'openai/gpt-4o-mini', secret: 'apikey_0' }] },
    downloaded: [{ file: 'qwen.gguf', name: 'Qwen Local', size: 1000 }],
    catalog: [
      { id: 'q1', tier: 'Ringan', name: 'Qwen Kecil', badge: 'Ringan', file: 'q1.gguf', size: 1073741824, minRamGb: 4, note: 'catatan qwen' },
      { id: 'd1', tier: 'Uncensored', name: 'Dolphin Bebas', badge: 'Uncensored', file: 'd1.gguf', size: 2147483648, minRamGb: 6, note: 'catatan dolphin' }],
    extraCatalog: [
      { id: 'piper1', category: 'tts', name: 'Piper ID', badge: 'Indonesia', file: 'piper.onnx', size: 62914560, minRamGb: 2,
        license: 'MIT', note: 'suara piper', engine: 'mesin belum ada' }],
    media: [],
    convs: { active_id: 'c1', conversations: [{ id: 'c1', title: 'Halo', created: 1, updated: 1, messages: [] }] },
    hasKeys: { apikey_0: true }, backup: { conversations: 1, models: 1, modelsSize: 1, media: 0, mediaSize: 0 },
    partials: {}, storage: { freeSize: 10737418240 } };
  if (mut) mut(s); return s;
}
(async () => {
  const watchdog = setTimeout(() => { console.error('tes async timeout'); process.exit(1); }, 15000);
  // Menu Provider: daftar + preset sekali klik, tanpa langkah.
  let h = await loadRenderer(mkState());
  h.sandbox.openPanel('settings');
  let body = h.body();
  assert(body.includes('OpenRouter') && body.includes('openai/gpt-4o-mini') && body.includes('key ✓'));
  assert.strictEqual(h.document.querySelectorAll('[data-addpreset]').length, 8, '8 preset sekali klik');
  for (const name of ['+ OpenRouter','+ OpenAI','+ Groq','+ DeepSeek','+ Together','+ Ollama','+ LM Studio','+ Custom'])
    assert(body.includes(name), 'preset hilang: ' + name);
  assert(h.el('provExtra-media').classList.contains('hidden') && h.el('provExtra-more').classList.contains('hidden'),
    'Gambar & Video + Lainnya terlipat default');
  assert(!body.includes('id="mediaImgKey"') && body.includes('API key sama dengan provider OpenRouter'),
    'key gambar berbagi secret tidak diduplikat');
  assert(body.includes('id="falkey"') && body.includes('id="mediaImgProvider"') && body.includes('id="system"'),
    'pengaturan gambar/video + lain-lain tetap ada, ringkas');
  // Tambah Custom -> nama bebas Claude, simpan key+base+model, lalu Pakai.
  h.document.querySelectorAll('[data-addpreset]')[7].onclick();
  assert(h.body().includes('id="provName"'), 'form edit provider baru terbuka');
  h.el('provName').value = 'Claude'; h.el('provBase').value = 'https://api.anthropic.com/v1';
  h.el('provKey').value = 'sk-claude'; h.el('provModel').value = 'claude-sonnet';
  await h.el('provSave').onclick();
  const claude = h.state.settings.providers.find(p => p.name === 'Claude');
  assert(claude && claude.base === 'https://api.anthropic.com/v1' && claude.model === 'claude-sonnet');
  assert.deepStrictEqual(h.calls.secrets, [[claude.secret, 'sk-claude']]);
  assert(claude.secret.startsWith('provkey_'), 'key provider baru di secret sendiri (safeStorage)');
  const useBtn = h.document.querySelectorAll('[data-provuse]').find(b => b.dataset.provuse === claude.id);
  useBtn.onclick();
  assert.strictEqual(h.state.settings.strings.active_provider, claude.id);
  assert.strictEqual(h.el('modeChip').textContent, 'Cloud · Claude · claude-sonnet', 'chip mode menunjukkan Cloud + provider aktif');
  // Kirim chat memakai provider aktif itu.
  h.el('input').value = 'halo';
  await h.sandbox.sendChat();
  assert.strictEqual(h.calls.chat.at(-1).providerId, claude.id, 'chat-send membawa provider aktif');
  // Edit provider lama: ambil daftar model, klik, tes koneksi, simpan.
  h.sandbox.openPanel('settings');
  h.document.querySelectorAll('[data-provedit]')[0].onclick();
  await h.el('provFetch').onclick();
  h.document.querySelectorAll('#modelItems button')[1].onclick();
  assert.strictEqual(h.el('provModel').value, 'model-b');
  await h.el('provTest').onclick();
  assert(h.el('provStat').textContent.includes('Terhubung'));
  await h.el('provSave').onclick();
  assert.strictEqual(h.state.settings.providers[0].model, 'model-b');
  // Preset yang sudah ada membuka edit, bukan duplikat.
  const before = h.state.settings.providers.length;
  h.document.querySelectorAll('[data-addpreset]')[0].onclick();
  assert.strictEqual(h.state.settings.providers.length, before, 'preset OpenRouter tidak diduplikat');
  assert(h.body().includes('id="provName"'));
  h.el('provCancel').onclick();
  // Hapus provider custom: entri + key-nya hilang, aktif jatuh ke sisanya.
  const delBtn = h.document.querySelectorAll('[data-provdel]').find(b => b.dataset.provdel === claude.id);
  const delPromise = delBtn.onclick();
  h.el('dlgOk').onclick(); // konfirmasi dialog dalam aplikasi
  await delPromise;
  assert(!h.state.settings.providers.some(p => p.id === claude.id));
  assert(h.calls.secrets.some(([k, v]) => k === claude.secret && v === ''), 'key provider terhapus ikut dihapus');
  assert.strictEqual(h.state.settings.strings.active_provider, 'legacy-0');
  // Bahasa Inggris.
  h = await loadRenderer(mkState(s => { s.settings.strings.ui_language = 'en'; }));
  h.sandbox.openPanel('settings');
  assert(h.body().includes('Image & Video') && h.body().includes('Add:'));

  // Kelola Model: 7 kategori collapsible terlipat, subkategori Chat, kartu ringkas.
  h = await loadRenderer(mkState());
  h.sandbox.openPanel('models');
  body = h.body();
  assert.strictEqual(h.document.querySelectorAll('[data-cathead]').length, 8, 'delapan kategori termasuk Semua dalam Satu');
  for (const cat of ['chat','omni','tts','t2v','t2i','i2i','i2t','v2t'])
    assert(h.el('catbody-' + cat).classList.contains('hidden'), 'kategori terlipat default: ' + cat);
  for (const tier of ['Ringan','Uncensored'])
    assert(body.includes('data-tierhead="' + tier + '"'), 'subkategori Chat: ' + tier);
  assert(body.includes('Qwen Kecil') && body.includes('1.00 GB · RAM 4 GB') && body.includes('Belum ada')
    && body.includes('>Download</button>'), 'kartu cukup nama/ukuran/RAM/status/tombol');
  assert(/class="infoBox hidden" id="info-q1">Ringan — catatan qwen/.test(body), 'detail hanya di info terlipat');
  assert(body.includes('id="catalogSearch"'), 'pencarian katalog tetap');
  // Buka kategori + subkategori + info tanpa render ulang.
  h.document.querySelectorAll('[data-cathead]')[0].onclick();
  assert(!h.el('catbody-chat').classList.contains('hidden'));
  h.document.querySelectorAll('[data-tierhead]')[0].onclick();
  assert(!h.el('tierbody-Ringan').classList.contains('hidden'));
  h.document.querySelectorAll('[data-info]')[0].onclick();
  assert(!h.el('info-q1').classList.contains('hidden'));
  // Pencarian menyaring lintas kategori dan membuka yang cocok.
  h.el('catalogSearch').value = 'piper'; h.el('catalogSearch').oninput();
  const cards = h.document.querySelectorAll('[data-search]');
  assert.strictEqual(cards.find(c => c.dataset.search.includes('piper')).style.display, '');
  assert.strictEqual(cards.find(c => c.dataset.search.includes('qwen kecil')).style.display, 'none');
  assert(!h.el('catbody-tts').classList.contains('hidden'), 'kategori hasil cari terbuka');
  assert.strictEqual(h.document.querySelectorAll('[data-catsection]')[0].style.display, 'none');
  // Dari composer: hanya kategori itu terbuka.
  h.sandbox.openModelsCat('tts');
  assert(!h.el('catbody-tts').classList.contains('hidden') && h.el('catbody-chat').classList.contains('hidden'));
  assert(h.body().includes('Piper ID') && h.body().includes('60 MB · RAM 2 GB'));

  // Pemilih kategori: grid kartu 2 kolom berilustrasi, chip ikon saja.
  h = await loadRenderer(mkState());
  h.sandbox.renderCatMenu();
  const catHtml = h.el('catMenu').innerHTML;
  assert.strictEqual((catHtml.match(/data-mode=/g) || []).length, 7, 'tujuh kartu kategori');
  assert.strictEqual((catHtml.match(/<svg /g) || []).length, 7, 'tiap kartu ada ilustrasi SVG');
  assert.strictEqual((catHtml.match(/catCard on/g) || []).length, 1, 'satu kartu aktif (Chat)');
  assert.strictEqual((catHtml.match(/aria-checked="true"/g) || []).length, 1, 'status aktif jelas');
  assert(catHtml.includes('catCard on wide') && catHtml.includes('>Aktif</span>'), 'Chat lebar + label Aktif');
  for (const name of ['Chat','Text to Speech','Text to Video','Text to Image','Image to Image','Image to Text','Video to Text'])
    assert(catHtml.includes('>' + name), 'nama kategori di grid: ' + name);
  assert(!catHtml.includes('<small>'), 'tanpa teks penjelasan panjang di kartu');
  h.sandbox.setComposerMode('t2v', false);
  const chipHtml = h.el('catBtn').innerHTML;
  assert(chipHtml.startsWith('<svg ') && !/[A-Za-z]{2,}/.test(chipHtml.replace(/<[^>]*>/g, '')),
    'chip composer ikon saja, tanpa tulisan apa pun');
  assert(!chipHtml.includes('T2V') && !chipHtml.includes('Video'), 'chip tanpa singkatan/nama');
  assert(h.el('catBtn').title.includes('Text to Video'), 'nama kategori hanya di tooltip chip');
  assert(h.el('catBtn').classList.contains('on'), 'chip aktif terbalik putih');
  h.sandbox.renderCatMenu();
  assert(h.el('catMenu').innerHTML.includes('data-mode="t2v"') &&
    (h.el('catMenu').innerHTML.match(/catCard on/g) || []).length === 1, 'kartu aktif pindah ke Text to Video');

  // Text to Speech menghasilkan file audio di percakapan (bukan cuma dibacakan).
  h = await loadRenderer(mkState());
  await h.sandbox.sendTts('Halo dunia');
  assert.strictEqual(h.calls.tts.text, 'Halo dunia');
  const ttsMsg = h.state.convs.conversations[0].messages.at(-1);
  assert.strictEqual(ttsMsg.mediaKind, 'audio');
  assert.strictEqual(ttsMsg.mediaFile, 'tts-1.wav');
  assert(h.el('messages').innerHTML.includes('<audio controls'), 'pemutar audio nempel di chat');
  assert(h.el('messages').innerHTML.includes('Putar audio') && h.el('messages').innerHTML.includes('Bagikan'));
  // Sidebar ciut tetap: tooltip Provider, toggle + Ctrl+B + ikon cari.
  h = await loadRenderer(mkState(s => { s.settings.bools.sidebar_collapsed = true; }));
  assert(h.document.body.classList.contains('sideCollapsed'));
  const nav = h.el('sideNav').innerHTML;
  for (const tip of ['Kelola Model', 'Provider', 'Backup', 'Credit'])
    assert(nav.includes('data-tip="' + tip + '"') || nav.includes('data-tip="' + tip + ' ·'), 'tooltip rel: ' + tip);
  assert(!nav.includes('Pengaturan Provider'));
  h.sandbox.openPanel('settings');
  assert(h.document.querySelectorAll('#sideNav button').find(b => b.dataset.panel === 'settings').classList.contains('on'));
  h.el('sideToggle').onclick();
  assert(!h.document.body.classList.contains('sideCollapsed') && h.calls.saved.at(-1).bools.sidebar_collapsed === false);
  h.sandbox.closePanel();
  h.docHandlers.keydown({ ctrlKey: true, key: 'b', preventDefault() {} });
  assert(h.document.body.classList.contains('sideCollapsed') && h.calls.saved.at(-1).bools.sidebar_collapsed === true);
  h.el('railSearch').onclick();
  assert(!h.document.body.classList.contains('sideCollapsed'));
  // Cloud/Local per kategori: default lama, independen, tersimpan, dipakai.
  const richState = () => mkState(s => {
    s.settings.bools.media_cost_confirm = false;
    s.settings.providers.push({ id: 'p2', name: 'GroqKu', base: 'https://api.groq.com/openai/v1', model: 'llama-x', secret: 'provkey_p2' });
    s.hasKeys.provkey_p2 = true;
    s.extraCatalog = [
      { id: 'vis1', category: 'i2t', name: 'Vision Local', badge: 'Vision', file: 'vision.gguf', mmproj: 'mmproj.gguf', size: 2000, minRamGb: 6, license: 'Apache-2.0', note: 'n', engine: 'e' },
      { id: 'vis1m', category: 'i2t', name: 'mmproj', badge: 'Wajib pasangan', mmprojOnly: true, file: 'mmproj.gguf', size: 1000, minRamGb: 6, license: 'Apache-2.0', note: 'n', engine: 'e' },
      { id: 'sd1', category: 't2i', also: ['i2i'], name: 'SD Turbo', badge: 'Gambar', file: 'sd.gguf', size: 3000, minRamGb: 8, license: 'x', note: 'n', engine: 'e' },
      { id: 'piper1', category: 'tts', name: 'Piper ID', badge: 'Indonesia', file: 'piper.onnx', size: 4000, minRamGb: 2, license: 'MIT', note: 'n', engine: 'e' },
      { id: 'wan1', category: 't2v', name: 'Wan Local', badge: 'Video', file: 'wan.gguf', size: 5000, minRamGb: 16, license: 'Apache-2.0', note: 'n', engine: 'e' }];
    s.downloaded.push(
      { file: 'vision.gguf', name: 'Vision Local', size: 2000, catalogId: 'vis1', category: 'i2t', mmproj: 'mmproj.gguf' },
      { file: 'mmproj.gguf', name: 'mmproj', size: 1000, catalogId: 'vis1m', category: 'i2t', mmprojOnly: true },
      { file: 'sd.gguf', name: 'SD Turbo', size: 3000, catalogId: 'sd1', category: 't2i' },
      { file: 'piper.onnx', name: 'Piper ID', size: 4000, catalogId: 'piper1', category: 'tts' },
      { file: 'wan.gguf', name: 'Wan Local', size: 5000, catalogId: 'wan1', category: 't2v' });
  });
  h = await loadRenderer(richState());
  // Default mengikuti perilaku lama.
  assert.strictEqual(h.sandbox.catSource('chat'), 'cloud');
  assert.strictEqual(h.sandbox.catSource('tts'), 'local');
  assert.strictEqual(h.sandbox.catSource('t2i'), 'cloud');
  assert.strictEqual(h.sandbox.catChoiceLabel('tts'), 'Local · Suara Windows');
  // Chip mode = pemilih kategori aktif, dua kolom Cloud | Local.
  h.sandbox.setComposerMode('i2t', false);
  assert(h.el('modeChip').textContent.startsWith('Cloud · OpenRouter'), 'chip ikut kategori composer');
  h.sandbox.renderModeMenu();
  let menu = h.el('modeMenu').innerHTML;
  assert(menu.includes('Image to Text') && menu.includes('>Cloud</div>') && menu.includes('>Local</div>'));
  assert(menu.includes('data-pick="i2t|cloud|legacy-0"') && menu.includes('data-pick="i2t|cloud|p2"'));
  assert(menu.includes('data-pick="i2t|local|vision.gguf"'), 'local terdownload kategori itu tampil');
  assert(!menu.includes('mmproj.gguf"'), 'file pasangan mmproj tidak jadi pilihan model');
  // Independen per kategori + tersimpan.
  h.sandbox.setCatChoice('chat', 'local', 'qwen.gguf');
  h.sandbox.setCatChoice('i2t', 'cloud', 'p2');
  h.sandbox.setCatChoice('v2t', 'local', 'vision.gguf');
  assert.strictEqual(h.state.settings.strings.cat_source_chat, 'local');
  assert.strictEqual(h.state.settings.strings.cat_cloud_i2t, 'p2');
  assert.strictEqual(h.calls.saved.at(-1).strings.cat_local_v2t, 'vision.gguf', 'pilihan tersimpan per kategori');
  assert.strictEqual(h.sandbox.catSource('chat'), 'local');
  assert.strictEqual(h.sandbox.catSource('i2t'), 'cloud', 'ganti i2t tidak mengubah Chat');
  // Chat memakai Local-nya, Image to Text memakai Cloud provider pilihannya.
  h.sandbox.setComposerMode('chat', false);
  h.el('input').value = 'halo local';
  await h.sandbox.sendChat();
  assert.strictEqual(h.calls.chat.at(-1).mode, 'local');
  assert.strictEqual(h.calls.chat.at(-1).localModel, 'qwen.gguf');
  assert.strictEqual(h.calls.chat.at(-1).category, 'chat');
  h.sandbox.setComposerMode('i2t', false);
  h.el('input').value = 'jelaskan';
  await h.sandbox.sendChat();
  assert.strictEqual(h.calls.chat.at(-1).mode, 'cloud');
  assert.strictEqual(h.calls.chat.at(-1).providerId, 'p2', 'i2t memakai provider Cloud pilihannya sendiri');
  assert.strictEqual(h.calls.chat.at(-1).category, 'i2t');
  // Gambar Local: routing local + modelnya, tanpa konfirmasi biaya cloud.
  h.sandbox.setCatChoice('t2i', 'local', 'sd.gguf');
  h.sandbox.setComposerMode('t2i', false);
  assert(h.el('modeBar').innerHTML.includes('Local · SD Turbo'), 'ringkasan composer menunjukkan Local');
  await h.sandbox.sendMediaGenerate('t2i', 'kucing');
  assert.strictEqual(h.calls.media.at(-1)[1].source, 'local');
  assert.strictEqual(h.calls.media.at(-1)[1].localModel, 'sd.gguf');
  // Gambar Cloud: provider gambar pilihan kategori itu (i2i jalurnya sama,
  // butuh gambar sumber; pilihan Cloud-nya tersimpan terpisah dari t2i).
  h.sandbox.setCatChoice('i2i', 'cloud', 'openai');
  assert.strictEqual(h.state.settings.strings.cat_cloud_i2i, 'openai');
  assert.strictEqual(h.sandbox.catSource('t2i'), 'local', 't2i tetap Local, i2i Cloud');
  h.sandbox.setCatChoice('t2i', 'cloud', 'openai');
  await h.sandbox.sendMediaGenerate('t2i', 'kucing cloud');
  assert.strictEqual(h.calls.media.at(-1)[1].source, 'cloud');
  assert.strictEqual(h.calls.media.at(-1)[1].provider, 'openai');
  h.sandbox.setCatChoice('t2i', 'local', 'sd.gguf');
  // Video Local + TTS Cloud/Local routing.
  h.sandbox.setCatChoice('t2v', 'local', 'wan.gguf');
  await h.sandbox.sendMediaGenerate('t2v', 'ombak');
  assert.strictEqual(h.calls.media.at(-1)[0], 'video');
  assert.strictEqual(h.calls.media.at(-1)[1].source, 'local');
  assert.strictEqual(h.calls.media.at(-1)[1].localModel, 'wan.gguf');
  h.sandbox.setCatChoice('tts', 'cloud', 'p2');
  await h.sandbox.sendTts('halo cloud');
  assert.strictEqual(h.calls.tts.source, 'cloud');
  assert.strictEqual(h.calls.tts.providerId, 'p2');
  assert.strictEqual(h.calls.tts.model, 'tts-1');
  h.sandbox.setCatChoice('tts', 'local', 'piper.onnx');
  await h.sandbox.sendTts('halo piper');
  assert.strictEqual(h.calls.tts.source, 'local');
  assert.strictEqual(h.calls.tts.localModel, 'piper.onnx');
  // Kelola Model: blok Cloud|Local di tiap kategori, klik benar-benar memilih.
  h.sandbox.openPanel('models');
  body = h.body();
  for (const cat of ['chat','tts','t2v','t2i','i2i','i2t','v2t'])
    assert(body.includes('data-pick="' + cat + '|'), 'pemilih di Kelola Model: ' + cat);
  assert(body.includes('mesin belum ada'), 'local tanpa mesin diberi badge jujur');
  const pickBtn = h.document.querySelectorAll('[data-pick]')
    .find(b => b.dataset.pick === 't2v|cloud|fal');
  pickBtn.onclick();
  assert.strictEqual(h.state.settings.strings.cat_source_t2v, 'cloud', 'klik pemilih Kelola Model tersimpan');
  // Kosong: jalan ke Kelola Model kategori itu / menu Provider.
  h = await loadRenderer(mkState(s => {
    s.settings.providers = []; s.downloaded = []; s.hasKeys = {}; s.extraCatalog = [];
  }));
  h.sandbox.setComposerMode('chat', false);
  h.sandbox.renderModeMenu();
  menu = h.el('modeMenu').innerHTML;
  assert(menu.includes('data-goprov="chat"') && menu.includes('+ Tambah provider'), 'cloud kosong -> Provider');
  assert(menu.includes('data-gomodels="chat"') && menu.includes('Download di Kelola Model'), 'local kosong -> Kelola Model');
  h.sandbox.setComposerMode('t2i', false);
  h.sandbox.renderModeMenu();
  menu = h.el('modeMenu').innerHTML;
  assert(menu.includes('key belum ada') && menu.includes('Isi API key di Provider'), 'key kosong -> Provider');
  assert(menu.includes('data-gomodels="t2i"'), 'local gambar kosong -> Kelola Model t2i');
  console.log('tests ok: Cloud/Local per kategori tersimpan + dipakai generate/chat');

  // Model tidak cocok kategori: warisan diganti terlihat, eksplisit ditawari.
  const deepseek = { id: 'ds', name: 'DeepSeek', base: 'https://api.deepseek.com/v1', model: 'deepseek-chat', secret: 'provkey_ds' };
  const visionDl = s => {
    s.extraCatalog = [
      { id: 'vis1', category: 'i2t', name: 'Vision Local', badge: 'Vision', file: 'vision.gguf', mmproj: 'mmproj.gguf', size: 2000, minRamGb: 6, license: 'Apache-2.0', note: 'n', engine: 'e' },
      { id: 'vis1m', category: 'i2t', name: 'mmproj', badge: 'Wajib pasangan', mmprojOnly: true, file: 'mmproj.gguf', size: 1000, minRamGb: 6, license: 'Apache-2.0', note: 'n', engine: 'e' }];
    s.downloaded.push(
      { file: 'vision.gguf', name: 'Vision Local', size: 2000, catalogId: 'vis1', category: 'i2t', mmproj: 'mmproj.gguf' },
      { file: 'mmproj.gguf', name: 'mmproj', size: 1000, catalogId: 'vis1m', category: 'i2t', mmprojOnly: true });
  };
  // A. Warisan Cloud teks-saja -> Image to Text: auto-ganti provider vision,
  // chip berubah, bar terlihat, tersimpan, bisa dikembalikan (lalu tidak nagging).
  h = await loadRenderer(mkState(s => {
    s.settings.providers = [deepseek, s.settings.providers[0]];
    s.settings.strings.active_provider = 'ds'; s.hasKeys.provkey_ds = true;
  }));
  h.sandbox.setComposerMode('i2t', false);
  assert.strictEqual(h.state.settings.strings.cat_cloud_i2t, 'legacy-0', 'warisan tidak cocok diganti ke provider vision');
  assert.strictEqual(h.state.settings.strings.cat_source_i2t, 'cloud', 'tetap Cloud, tidak pindah sumber');
  assert(h.el('modeChip').textContent.includes('OpenRouter') && h.el('modeChip').textContent.includes('gpt-4o-mini'),
    'chip model ikut berubah');
  assert(h.el('modeBar').innerHTML.includes('OpenRouter'), 'ringkasan di atas composer ikut berubah');
  assert(!h.el('fitBar').classList.contains('hidden') && h.el('fitBar').innerHTML.includes('tidak bisa Image to Text')
    && h.el('fitBar').innerHTML.includes('diganti ke') && h.el('fitBar').innerHTML.includes('Kembalikan'),
    'penggantian terlihat, bukan diam-diam');
  assert.strictEqual(h.calls.saved.at(-1).strings.cat_cloud_i2t, 'legacy-0', 'penggantian tersimpan');
  h.sandbox.fitBarAction('undo');
  assert.strictEqual(h.state.settings.strings.cat_cloud_i2t, 'ds', 'Kembalikan memulihkan model lama');
  assert(h.el('fitBar').classList.contains('hidden'));
  h.sandbox.setComposerMode('chat', false); h.sandbox.setComposerMode('i2t', false);
  assert.strictEqual(h.state.settings.strings.cat_cloud_i2t, 'ds', 'setelah Kembalikan tidak diganti lagi sesi ini');
  assert(h.el('fitBar').classList.contains('hidden'), 'tidak nagging setelah Kembalikan');
  // B. Pilihan eksplisit tidak cocok: tidak dioverride, ditawari Local cocok.
  h = await loadRenderer(mkState(s => {
    s.settings.providers = [deepseek]; s.settings.strings.active_provider = 'ds';
    s.hasKeys = { provkey_ds: true }; visionDl(s);
  }));
  h.sandbox.setCatChoice('i2t', 'cloud', 'ds');
  h.sandbox.setComposerMode('i2t', false);
  assert.strictEqual(h.sandbox.catSource('i2t'), 'cloud', 'pilihan eksplisit tidak dioverride diam-diam');
  assert(h.el('fitBar').innerHTML.includes('Pakai Local · Vision Local'), 'tawaran model Local cocok terlihat');
  h.sandbox.fitBarAction('use');
  assert.strictEqual(h.state.settings.strings.cat_source_i2t, 'local');
  assert.strictEqual(h.state.settings.strings.cat_local_i2t, 'vision.gguf');
  assert(h.el('modeChip').textContent.includes('Local · Vision Local'), 'chip berubah ke Local setelah Pakai');
  assert(h.el('fitBar').innerHTML.includes('diganti ke') && h.el('fitBar').innerHTML.includes('Kembalikan'));
  // TTS Cloud eksplisit DeepSeek (tidak ada /audio/speech): tawarkan Suara Windows.
  h.sandbox.setCatChoice('tts', 'cloud', 'ds');
  h.sandbox.setComposerMode('tts', false);
  assert(h.el('fitBar').innerHTML.includes('Pakai Local · Suara Windows'), 'TTS tidak cocok ditawari Suara Windows');
  h.sandbox.fitBarAction('use');
  assert.strictEqual(h.state.settings.strings.cat_source_tts, 'local');
  assert.strictEqual(h.state.settings.strings.cat_local_tts, '');
  // C. Warisan Local teks-saja, tidak ada vision Local -> Cloud vision, terlihat.
  h = await loadRenderer(mkState(s => { s.settings.ints.mode = 1; }));
  h.sandbox.setComposerMode('i2t', false);
  assert.strictEqual(h.state.settings.strings.cat_source_i2t, 'cloud', 'local tidak cocok diganti cloud cocok');
  assert(h.el('modeChip').textContent.startsWith('Cloud · OpenRouter'));
  assert(h.el('fitBar').innerHTML.includes('diganti ke') && h.el('fitBar').innerHTML.includes('Cloud · OpenRouter'), 'pindah Local->Cloud terlihat');
  // D. Image to Image warisan provider tanpa edit -> provider edit-capable.
  h = await loadRenderer(mkState(s => {
    s.imageProviders.forEach(p => { if (p.id === 'stability' || p.id === 'together') p.edit = false; });
    s.settings.strings.media_image_provider = 'stability'; s.hasKeys.imgkey_stability = true;
  }));
  h.sandbox.setComposerMode('i2i', false);
  assert.strictEqual(h.state.settings.strings.cat_cloud_i2i, 'openrouter', 'i2i diganti ke provider yang bisa edit');
  assert(h.el('modeChip').textContent.includes('OpenRouter'));
  h.sandbox.renderModeMenu();
  assert(h.el('modeMenu').innerHTML.includes('tidak cocok'), 'pemilih menandai provider tidak cocok');
  // E. Tidak ada kandidat: jujur di bar, model tidak berubah diam-diam.
  h = await loadRenderer(mkState(s => {
    s.settings.providers = [deepseek]; s.settings.strings.active_provider = 'ds';
    s.hasKeys = { provkey_ds: true }; s.downloaded = [];
  }));
  h.sandbox.setComposerMode('i2t', false);
  assert(h.el('fitBar').innerHTML.includes('tidak bisa Image to Text')
    && h.el('fitBar').innerHTML.includes('Pilih model'), 'tanpa kandidat: bar jujur + jalan ke pemilih');
  assert(h.el('modeChip').textContent.includes('DeepSeek'), 'tanpa kandidat chip tidak berubah diam-diam');
  h.sandbox.fitBarAction('close');
  assert(h.el('fitBar').classList.contains('hidden'));
  // F. Model gambar jadi model Chat aktif: saat aplikasi dibuka diganti terlihat.
  h = await loadRenderer(mkState(s => {
    s.settings.providers = [{ id: 'imgp', name: 'ImgProv', base: 'https://api.example.com/v1', model: 'flux-pro', secret: 'provkey_imgp' },
      s.settings.providers[0]];
    s.settings.strings.active_provider = 'imgp'; s.hasKeys.provkey_imgp = true;
  }));
  assert.strictEqual(h.state.settings.strings.cat_cloud_chat, 'legacy-0', 'chat diganti dari model gambar ke model teks');
  assert(h.el('fitBar').innerHTML.includes('tidak bisa Chat') && h.el('fitBar').innerHTML.includes('diganti ke'));
  // G. Pilihan Local tersimpan sudah terhapus: diganti yang ada + pemberitahuan.
  h = await loadRenderer(mkState(s => {
    visionDl(s);
    s.settings.strings.cat_source_i2t = 'local'; s.settings.strings.cat_local_i2t = 'gone.gguf';
  }));
  h.sandbox.setComposerMode('i2t', false);
  assert.strictEqual(h.state.settings.strings.cat_local_i2t, 'vision.gguf', 'model terhapus diganti model cocok yang ada');
  assert(h.el('fitBar').innerHTML.includes('Model lama tidak ada lagi')
    && !h.el('fitBar').innerHTML.includes('Kembalikan'), 'stale: terlihat, tanpa Kembalikan ke file hilang');
  // H. Model custom tidak dikenal: tidak diganggu.
  h = await loadRenderer(mkState(s => {
    s.settings.providers = [{ id: 'cu', name: 'CustomKu', base: 'https://api.example.com/v1', model: 'model-xyz', secret: 'provkey_cu' }];
    s.settings.strings.active_provider = 'cu'; s.hasKeys = { provkey_cu: true };
  }));
  h.sandbox.setComposerMode('i2t', false);
  assert(h.el('modeChip').textContent.includes('CustomKu'), 'model custom tidak dikenal tetap dipakai');
  assert(h.el('fitBar').classList.contains('hidden'), 'model custom tidak dikenal tidak di-nagging');
  console.log('tests ok: model tidak cocok diganti terlihat / ditawari yang cocok');

  clearTimeout(watchdog);
  console.log('tests ok: Provider sederhana + Kelola Model collapsible + tanpa panel media/dobel, sidebar rel ikon');
})().catch(e => { console.error(e); process.exit(1); });
