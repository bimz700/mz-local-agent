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
assert.strictEqual(require('../package.json').version, '1.8.4');
console.log('tests ok: panel Kelola Model + menu Provider');

for (const needle of ['Galeri hasil media','Konfirmasi biaya','Pilih gambar sumber','Hapus sumber','Rasio gambar','Provider video (Text to Video)','Model / endpoint video','JSON tambahan provider video','Simpan ke Galeri','Putar video'])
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
for (const prov of ['OpenRouter','OpenAI','fal.ai','Stability AI','Replicate','Together AI','Hugging Face','Custom (OpenAI-compatible)'])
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
assert.strictEqual(EXTRA.length, 54, 'katalog kategori = 54 paket (pasangan digabung, bukan entri terpisah)');
{
  const cnt = {};
  for (const m of EXTRA) for (const c of [m.category, ...(m.also || [])]) cnt[c] = (cnt[c] || 0) + 1;
  assert.deepStrictEqual(cnt, { tts: 10, i2t: 10, v2t: 13, t2i: 10, i2i: 10, t2v: 10, omni: 10 },
    '10 model per kategori (Video to Text 13: Whisper + vision/omni frame)');
  assert.strictEqual(CATALOG.length, 14, 'Chat 14 model');
  for (const m of EXTRA) {
    assert(m.name && !/Q4_K_M|Q8_0|gguf/i.test(m.name), 'nama manusiawi tanpa kode quant: ' + m.id);
    assert(m.engine && m.engineEn, 'status mesin jujur ID/EN: ' + m.id);
    if (!m.engineReady) assert(/belum|BELUM/.test(m.engine), 'mesin belum jalan harus jujur: ' + m.id);
  }
}
assert.strictEqual(new Set(EXTRA.map(m=>m.id)).size, EXTRA.length, 'id paket harus unik');
const allPkgFiles = EXTRA.flatMap(m => m.files);
assert.strictEqual(new Set(allPkgFiles.map(f=>f.file)).size, allPkgFiles.length, 'file paket harus unik');
assert(!EXTRA.some(m => m.mmprojOnly || m.badge === 'Wajib pasangan'),
  'entri pasangan terpisah harus sudah digabung ke paketnya');
for (const m of EXTRA) {
  assert(Array.isArray(m.files) && m.files.length >= 1, 'paket wajib punya files: ' + m.id);
  assert.strictEqual(m.file, m.files[0].file, 'file utama paket: ' + m.id);
  assert.strictEqual(m.size, m.files.reduce((a,f)=>a+f.size,0), 'ukuran paket = total semua file: ' + m.id);
  assert.strictEqual(typeof m.engineReady, 'boolean', 'status mesin jujur wajib: ' + m.id);
  assert(m.minRamGb >= 1 && m.license && m.engine && m.note && m.techName, 'RAM/lisensi/mesin/nama teknis wajib: ' + m.id);
  for (const f of m.files) {
    assert(f.url.startsWith('https://huggingface.co/'), 'URL bukan HF: ' + f.file);
    assert(Number.isInteger(f.size) && f.size > 0, 'ukuran byte persis wajib: ' + f.file);
    assert(!CATALOG.some(c => c.file === f.file), 'file bentrok katalog chat: ' + f.file);
  }
}
// Pasangan satu paket: Piper+config, Kokoro+voice+tokenizer, vision/omni+mmproj.
const pkgById = Object.fromEntries(EXTRA.map(m => [m.id, m]));
assert.deepStrictEqual(pkgById['piper-id-news'].files.map(f=>f.role), ['model','config']);
assert.deepStrictEqual(pkgById['kokoro-82m-q'].files.map(f=>f.role), ['model','voice','tokenizer']);
for (const id of ['qwen2.5-vl-3b','gemma3-4b-vision','qwen2.5-vl-7b','qwen2.5-omni-7b','minicpm-o-2.6']) {
  assert.deepStrictEqual(pkgById[id].files.map(f=>f.role), ['model','mmproj'], 'vision/omni satu paket: ' + id);
  assert.strictEqual(pkgById[id].engineReady, true, 'vision/omni jalan via llama-server --mmproj: ' + id);
}
for (const id of ['piper-id-news','piper-en-lessac','kokoro-82m-q','whisper-tiny-q5','whisper-base-q5',
  'whisper-small-q5','sd-turbo-q8','sdxl-turbo-q8','wan2.1-t2v-1.3b-q4'])
  assert.strictEqual(pkgById[id].engineReady, false, 'mesin belum jalan, tidak boleh dipilih: ' + id);
// Nama manusiawi, nama teknis terpisah.
assert.strictEqual(pkgById['piper-id-news'].name, 'Indonesia — Suara 1');
assert.strictEqual(pkgById['piper-en-lessac'].name, 'English — Lessac');
assert(pkgById['piper-id-news'].techName.includes('Piper'));
assert(pkgById['sd-turbo-q8'].name.includes('Gambar Cepat'));
assert(pkgById['wan2.1-t2v-1.3b-q4'].engine.includes('belum bisa dipilih'));
for (const needle of ['piper-id-news','kokoro-82m-q','qwen2.5-vl-3b','gemma3-4b-vision','whisper-base-q5','sd-turbo-q8','sdxl-turbo-q8','wan2.1-t2v-1.3b-q4','qwen2.5-omni-7b','minicpm-o-2.6'])
  assert(EXTRA.some(m=>m.id===needle), 'entri katalog hilang: ' + needle);
for (const m of EXTRA.filter(m=>m.mmproj))
  assert(m.files.some(f => f.file === m.mmproj && f.role === 'mmproj'), 'mmproj harus di dalam paket: ' + m.id);
for (const needle of ['Text to Image','Image to Image','Text to Video','Image to Text','Text to Speech','Video to Text',
  'speechSynthesis','Dengarkan','extractVideoFrames','imageDataUrls','audio TIDAK ditranskripsi','data-cathead','tts_voice','fillTtsVoices'])
  assert(appJs.includes(needle), 'renderer kategori kehilangan: ' + needle);
for (const needle of ['EXTRA_CATALOG','ALL_CATALOG','--mmproj','imageDataUrls','backupModelFiles','Ruang disk tidak cukup','tts_rate'])
  assert(mainJs.includes(needle), 'main kategori kehilangan: ' + needle);
assert.strictEqual(pkg.build.win.publisherName, 'Bimz');
assert.deepStrictEqual(pkg.build.win.target, ['nsis'], 'Windows NSIS wizard saja, tanpa portable');
assert(!pkg.build.linux && !pkg.build.mac, 'platform final hanya Windows');
assert(!JSON.stringify(pkg.build).includes('portable'), 'tanpa target portable');
console.log('tests ok: v1.8.0 enam kategori, katalog offline', EXTRA.length, 'paket, TTS, frame video, mmproj');
// Unit logika paket: lengkap hanya semua file, file lama dikenali, progress gabungan.
const MP = require('../src/model-packages');
{
  const piper = pkgById['piper-id-news'];
  const [onnx, cfg] = piper.files;
  let st = MP.packageStatus(piper, { [onnx.file]: onnx.size });
  assert.strictEqual(st.complete, false, 'satu file saja belum lengkap');
  assert.deepStrictEqual(st.missing.map(f=>f.file), [cfg.file], 'yang kurang hanya config');
  st = MP.packageStatus(piper, { [onnx.file]: onnx.size, [cfg.file]: cfg.size });
  assert.strictEqual(st.complete, true, 'semua file ada = lengkap');
  st = MP.packageStatus(piper, { [onnx.file]: 123, [cfg.file]: cfg.size });
  assert.strictEqual(st.complete, false, 'ukuran salah = belum lengkap');
  const prog = MP.combinedProgress(piper, { [onnx.file]: onnx.size }, { [cfg.file]: 1000 });
  assert.strictEqual(prog.done, onnx.size + 1000, 'progress gabungan file lengkap + partial');
  assert.strictEqual(prog.size, piper.size);
  assert.strictEqual(MP.findPackage(EXTRA, 'piper-id-news-json').id, 'piper-id-news', 'id pasangan lama dikenali');
  assert.strictEqual(MP.findPackage(EXTRA, cfg.file).id, 'piper-id-news', 'file lama dikenali paketnya');
  assert.strictEqual(MP.engineReady(pkgById['qwen2.5-vl-3b']), true);
  assert.strictEqual(MP.engineReady(pkgById['kokoro-82m-q']), false);
  assert.strictEqual(MP.engineReady({ category: 'tts' }), false, 'entri lama tts tanpa flag = belum jalan');
  assert.strictEqual(MP.engineReady({ category: 'chat' }), true);
}
for (const needle of ['Download sisanya','Belum bisa dipakai','tidak bisa dipilih','Putar sample',
  'data-sample','Contoh ilustrasi','bukan hasil model ini','voiceDisplayList','humanVoiceName',
  'speakVoiceSample','redirectEngineDeadLocals','packageState','entryEngineReady','modelSampleHtml',
  'Sebagian ada','satu paket','mesin Local-nya belum terpasang'])
  assert(appJs.includes(needle), 'renderer paket/sample kehilangan: ' + needle);
for (const needle of ['model-packages','downloadOneFile','packageStatus','combinedProgress',
  'findPackage','Paket ','belum lengkap','melengkapi yang kurang'])
  assert(mainJs.includes(needle), 'main paket kehilangan: ' + needle);
console.log('tests ok: paket berpasangan satu Download, status lengkap, mesin belum jalan tidak bisa dipilih');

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
assert.strictEqual((appJs.match(/id="mediaVidProvider"/g) || []).length, 1, 'provider video satu field saja (menu Provider)');
assert.strictEqual((appJs.match(/id="mediaVidModel"/g) || []).length, 1, 'model video satu field saja (menu Provider)');
assert.strictEqual((appJs.match(/id="mediaImgModel"/g) || []).length, 1, 'model gambar satu field saja (menu Provider)');
for (const needle of ['renderProviders', 'renderModels', 'openModelsCat', 'resetModelFolds', 'data-addpreset', 'data-provuse',
  'data-provedit', 'data-provdel', 'data-cathead', 'data-info', 'catalogSearch', 'activeProv', 'modelTag'])
  assert(appJs.includes(needle), 'redesign ringkas kehilangan: ' + needle);
// Tanpa subkategori bersarang (Ringan/Seimbang/Berat/Eksperimental/Uncensored
// bukan lipatan): tidak ada tier head/body/section sama sekali.
for (const gone of ['data-tierhead', 'data-tiersection', 'tierbody-', 'openTiers', 'class="tier"'])
  assert(!appJs.includes(gone), 'subkategori bersarang harus hilang: ' + gone);
for (const needle of ['migrateProviders', 'activeProvider', 'providerId', 's.providers = sanitizeProviders', 'ensureProviders',
  'tts-file', 'SpeechSynthesizer', 'SetOutputToWaveFile', "? 'audio'", 'mediaKind'])
  assert(mainJs.includes(needle), 'main TTS file kehilangan: ' + needle);
for (const needle of ['migrateProviders'])
  assert(mainJs.includes(needle), 'main provider kehilangan: ' + needle);
for (const name of ['OpenRouter','OpenAI','Groq','DeepSeek','Together','Ollama','LM Studio','Custom',
  'Gemini','Claude','ElevenLabs','Hugging Face','fal.ai','Stability AI','Replicate','Pollinations'])
  assert(providersJs.includes("name: '" + name + "'"), 'preset provider hilang: ' + name);
for (const needle of ['.catHead', '.catSection', '.catIcon', '.catCount', '.catChevron', '.modelCard', '.modelTag', '.infoBtn', '.provRow', '.presetChips',
  'body.sideCollapsed aside{width:64px', 'attr(data-tip)', 'body.sideCollapsed #sideNav button.on'])
  assert(css.includes(needle), 'CSS ringkas kehilangan: ' + needle);
assert(!css.includes('.tierHead') && !/^\.tier\{/m.test(css), 'CSS subkategori bersarang harus hilang');
// Aksen redup berbeda tiap kategori (ikon/outline/titik), 8 warna unik.
{
  const accents = [...css.matchAll(/\.catSection\[data-catsection="(\w+)"\]\{--cat-accent:(#[0-9a-f]{6})\}/g)];
  assert.strictEqual(accents.length, 8, 'delapan aksen kategori');
  assert.deepStrictEqual(accents.map(a => a[1]), ['chat','omni','tts','t2v','t2i','i2i','i2t','v2t']);
  assert.strictEqual(new Set(accents.map(a => a[2])).size, 8, 'aksen tiap kategori berbeda');
  for (const [, , hex] of accents) { // redup: bukan neon (kanal tidak ekstrem jenuh)
    const [r, g, b] = [1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16));
    assert(Math.max(r, g, b) - Math.min(r, g, b) <= 90 && Math.max(r, g, b) <= 210,
      'aksen harus redup, bukan neon: ' + hex);
  }
  assert(css.includes('color:var(--cat-accent') && css.includes('.catCount::before')
    && css.includes('border:1px solid color-mix(in srgb,var(--cat-accent)'),
    'aksen dipakai ikon + outline + titik label jumlah');
}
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
  assert.strictEqual(dirty[0].secret, 'claude_apikey', 'secret tidak valid diganti secret bersama preset (Claude)');
  assert.strictEqual(dirty[0].kind, 'claude'); assert(!JSON.stringify(dirty).includes('sk-rahasia'), 'nilai key tidak ikut daftar provider');
  const sync = { strings: {}, ints: {}, providers: [{ id: 'a', name: 'OpenRouter', base: 'https://proxy/v1', model: 'm1', secret: 'apikey_0' }] };
  P.syncLegacy(sync);
  assert.strictEqual(sync.strings.base_0, 'https://proxy/v1', 'base_0 legacy ikut provider OpenRouter (media gambar)');
  assert.strictEqual(sync.ints.preset, 0);
}
for (const m of EXTRA.filter(m => m.category === 'omni' && !m.mmprojOnly)) {
  assert(m.engine.includes('TIDAK bisa generate gambar/video'), 'omni harus jujur tidak bisa generate: ' + m.id);
  assert(m.mmproj, 'omni paket mmproj (Pakai mengaktifkan Chat+i2t+v2t): ' + m.id);
}
console.log('tests ok: migrasi provider lama, preset, tanpa key di daftar/backup');
// Preset per kategori sesuai kemampuan + kuota jujur + nama bebas.
{
  assert.strictEqual(P.PROVIDER_PRESETS.length, 16, '16 preset sekali klik');
  const byKind = Object.fromEntries(P.PROVIDER_PRESETS.map(x => [x.kind, x]));
  const caps = k => byKind[k].caps;
  for (const k of ['elevenlabs','openai','gemini','huggingface']) assert(caps(k).includes('tts'), 'TTS mampu: ' + k);
  for (const k of ['gemini','fal','huggingface','replicate','pollinations']) assert(caps(k).includes('t2v'), 'T2V mampu: ' + k);
  for (const k of ['openrouter','openai','fal','stability','replicate','together','huggingface']) assert(caps(k).includes('t2i'), 'T2I mampu: ' + k);
  for (const k of ['gemini','openrouter','openai','ollama','lmstudio']) assert(caps(k).includes('i2t') && caps(k).includes('v2t'), 'vision mampu: ' + k);
  for (const k of ['openrouter','openai','groq','deepseek','together','ollama','lmstudio','custom','claude','gemini']) assert(caps(k).includes('chat'), 'chat mampu: ' + k);
  for (const k of ['groq','deepseek','claude','fal']) assert(!caps(k).includes('tts'), 'bukan TTS: ' + k);
  for (const k of ['elevenlabs','fal','stability','replicate','pollinations']) assert(!caps(k).includes('chat'), 'bukan chat: ' + k);
  for (const x of P.PROVIDER_PRESETS) {
    assert(x.note && x.noteEn, 'catatan kuota jujur wajib: ' + x.name);
    assert(!x.note.includes('gratis tanpa batas') || /bukan gratis tanpa batas|tidak ada yang/i.test(x.note),
      'tidak klaim gratis tanpa batas: ' + x.name);
  }
  // Nama bebas tidak mengubah kind/caps; secret bersama lintas kategori.
  const renamed = P.sanitizeProviders([{ id: 'g1', name: 'GeminiKu Bebas', base: byKind.gemini.base,
    model: 'gemini-3.8-flash', secret: 'gemini_apikey', kind: 'gemini', caps: byKind.gemini.caps }])[0];
  assert.strictEqual(renamed.name, 'GeminiKu Bebas'); assert.strictEqual(renamed.kind, 'gemini');
  assert.deepStrictEqual(renamed.caps, byKind.gemini.caps);
  assert.strictEqual(byKind.gemini.secret, 'gemini_apikey');
  assert.strictEqual(byKind.huggingface.secret, 'hf_apikey');
  assert.strictEqual(byKind.fal.secret, 'fal_apikey');
  assert.strictEqual(P.inferKind({ base: 'https://api.anthropic.com/v1', secret: 'x' }), 'claude');
  assert.strictEqual(P.inferKind({ base: 'https://generativelanguage.googleapis.com/v1beta/openai', secret: 'x' }), 'gemini');
}
for (const needle of ['VIDEO_PROVIDERS','gemini-omni-1.2-flash','predictLongRunning','inferenceProviderMapping',
  'router.huggingface.co','gen.pollinations.ai','text-to-speech/','xi-api-key','/messages','generateContent',
  'anthropic-version','streamClaude','TTS_DEFAULTS','tidak ada free tier','tanpa kredit inference',
  'paid-only','media_video_provider','tts_model_'])
  assert(mainJs.includes(needle), 'main provider per kategori kehilangan: ' + needle);
for (const needle of ['SAMPLE_PHRASE','hai aku ai agent mu siap melayani','data-samplecloud','sampleCloud',
  'sampleConfirmed','konfirmasi biaya/kuota','bukan gratis tanpa batas','provCaps','KIND_CAPS','mediaVidProvider'])
  assert(appJs.includes(needle), 'renderer sample/caps kehilangan: ' + needle);
assert(css.includes('.srcSample') && css.includes('.srcRowWrap'), 'CSS tombol Sample Cloud');
console.log('tests ok: preset per kategori, caps, kuota jujur, sample persis');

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
  const cache = new Map(), registry = new Map(), calls = { secrets: [], saved: [], chat: [], tts: null, media: [], spoken: [] }, docHandlers = {};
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
    clearInterval() {}, crypto, URL, addEventListener() {}, innerWidth: 1280, innerHeight: 800,
    speechSynthesis: { getVoices: () => state.__voices || [], cancel() {},
      speak: u => calls.spoken.push(u) },
    SpeechSynthesisUtterance: class { constructor(text) { this.text = text; } } };
  sandbox.window = sandbox; vm.createContext(sandbox); vm.runInContext(appJs, sandbox);
  await new Promise(r => setImmediate(r)); await new Promise(r => setImmediate(r));
  return { sandbox, document, calls, state, docHandlers, el: getElementById,
    body: () => getElementById('panelBody').innerHTML };
}
function mkState(mut) {
  const presets = P.LEGACY_PRESETS.map(p => ({ ...p }));
  const s = { version: '1.8.4', locale: 'id-ID', totalRamGb: 16, presets,
    providerPresets: P.PROVIDER_PRESETS.map(p => ({ ...p })),
    imageProviders: [['openrouter','OpenRouter','apikey_0',true],['openai','OpenAI','apikey_1',true],['fal','fal.ai','fal_apikey',true],
      ['stability','Stability AI','imgkey_stability',false],['replicate','Replicate','imgkey_replicate',true],
      ['together','Together AI','apikey_4',false],['huggingface','Hugging Face','hf_apikey',true],
      ['custom','Custom (OpenAI-compatible)','imgkey_custom',true]]
      .map(([id, name, secret, edit]) => ({ id, kind: id, name, secret,
        model: id === 'huggingface' ? 'black-forest-labs/FLUX.1-schnell' : 'img-model',
        note: 'note ' + id, noteEn: 'note ' + id, edit })),
    videoProviders: [['fal','fal.ai','fal_apikey','fal-ai/kling-video/v2.5-turbo/pro/text-to-video'],
      ['gemini','Google Gemini / AI Studio','gemini_apikey','gemini-omni-1.2-flash'],
      ['huggingface','Hugging Face','hf_apikey','Wan-AI/Wan2.2-TI2V-5B'],
      ['replicate','Replicate','imgkey_replicate','wan-video/wan-2.2-5b-fast'],
      ['pollinations','Pollinations','pollinations_apikey','wan-fast'],
      ['custom','Custom (endpoint video sendiri)','vidkey_custom','']]
      .map(([id, name, secret, model]) => ({ id, kind: id, name, secret, model,
        note: 'kuota ' + id + ' terbatas, bukan gratis tanpa batas', noteEn: 'quota ' + id })),
    ttsDefaults: { elevenlabs: { model: 'eleven_multilingual_v2', voice: 'voice-el', note: 'free terbatas' },
      openai: { model: 'gpt-4o-mini-tts', voice: 'alloy', note: 'berbayar' },
      gemini: { model: 'gemini-3.8-flash-lite-tts', voice: 'Kore', note: 'free terbatas' },
      huggingface: { model: 'hexgrad/Kokoro-82M', voice: 'af_heart', note: 'tanpa kredit free' },
      custom: { model: 'tts-1', voice: 'alloy', note: 'endpoint sendiri' } },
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
  assert.strictEqual(h.document.querySelectorAll('[data-addpreset]').length, 16, '16 preset sekali klik');
  for (const name of ['+ OpenRouter','+ OpenAI','+ Groq','+ DeepSeek','+ Together','+ Ollama','+ LM Studio','+ Custom','+ Gemini','+ Claude','+ ElevenLabs','+ Hugging Face','+ fal.ai','+ Stability AI','+ Replicate','+ Pollinations'])
    assert(body.includes(name), 'preset hilang: ' + name);
  assert(h.el('provExtra-media').classList.contains('hidden') && h.el('provExtra-more').classList.contains('hidden'),
    'Gambar & Video + Lainnya terlipat default');
  assert(!body.includes('id="mediaImgKey"') && body.includes('API key sama dengan provider OpenRouter'),
    'key gambar berbagi secret tidak diduplikat');
  assert(body.includes('id="mediaVidProvider"') && body.includes('id="mediaVidModel"')
    && body.includes('id="mediaImgProvider"') && body.includes('id="system"')
    && body.includes('Google Gemini / AI Studio') && body.includes('Pollinations'),
    'pengaturan gambar/video multi-provider tetap ada, ringkas');
  assert(body.includes('tidak ada yang gratis tanpa batas'), 'catatan kuota jujur di menu Provider');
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

  // Kelola Model: 8 kategori, SEMUA terlipat saat pertama dibuka, tanpa
  // subkategori bersarang; baris kategori ikon + nama + jumlah + chevron.
  h = await loadRenderer(mkState());
  h.sandbox.openPanel('models');
  body = h.body();
  const CAT_ORDER = ['chat','omni','tts','t2v','t2i','i2i','i2t','v2t'];
  const CAT_NAMES = ['Chat','Semua dalam Satu','Text to Speech','Text to Video',
    'Text to Image','Image to Image','Image to Text','Video to Text'];
  assert.strictEqual(h.document.querySelectorAll('[data-cathead]').length, 8, 'delapan kategori termasuk Semua dalam Satu');
  assert.deepStrictEqual(h.document.querySelectorAll('[data-cathead]').map(b => b.dataset.cathead), CAT_ORDER,
    'urutan kategori Kelola Model');
  for (const cat of CAT_ORDER)
    assert(h.el('catbody-' + cat).classList.contains('hidden'), 'kategori terlipat saat pertama dibuka: ' + cat);
  assert.strictEqual((body.match(/data-cathead="\w+" aria-expanded="false"/g) || []).length, 8,
    'tidak ada kategori sudah terbuka (aria-expanded semua false)');
  assert(!/data-cathead="\w+" aria-expanded="true"/.test(body), 'tidak ada kategori terbuka di awal');
  // Tiap baris: ikon SVG, nama, jumlah terdownload, chevron — berurutan.
  assert.strictEqual((body.match(/class="catIcon"/g) || []).length, 8, 'ikon tiap kategori');
  assert.strictEqual((body.match(/class="catHeadName"/g) || []).length, 8, 'nama tiap kategori');
  assert.strictEqual((body.match(/class="catCount">\d+\/\d+ terdownload</g) || []).length, 8,
    'jumlah terdownload tiap kategori');
  assert.strictEqual((body.match(/class="catChevron/g) || []).length, 8, 'chevron tiap kategori (tanpa chevron subkategori)');
  let pos = -1;
  for (const name of CAT_NAMES) {
    const i = body.indexOf('class="catHeadName">' + name + '<');
    assert(i > pos, 'nama kategori urut: ' + name); pos = i;
  }
  assert(/data-cathead="chat" aria-expanded="false">\s*<span class="catIcon"[^>]*><svg /.test(body),
    'baris Chat mulai ikon kategori');
  // mkState: 1 model impor terdownload, katalog Chat 2 belum -> 1/3; TTS 0/1.
  assert(body.includes('class="catCount">1/3 terdownload<'), 'jumlah Chat termasuk impor');
  assert(body.includes('class="catCount">0/1 terdownload<'), 'jumlah TTS');
  // Tanpa subkategori: tier/Impor label kecil di kartu, daftar langsung.
  for (const gone of ['data-tierhead', 'data-tiersection', 'tierbody-', 'class="tier"'])
    assert(!body.includes(gone), 'tanpa subkategori bersarang: ' + gone);
  assert(body.includes('class="modelTag">Ringan<') && body.includes('class="modelTag">Uncensored<')
    && body.includes('class="modelTag">Impor<'), 'tier/Impor label kecil di kartu');
  assert(body.includes('Qwen Kecil') && body.includes('1.00 GB · RAM 4 GB') && body.includes('Belum ada')
    && body.includes('>Download</button>'), 'kartu cukup nama/ukuran/RAM/status/tombol');
  assert(/class="infoBox hidden" id="info-q1">Ringan — catatan qwen/.test(body), 'detail hanya di info terlipat');
  assert(body.includes('id="catalogSearch"'), 'pencarian katalog tetap');
  // Buka kategori: langsung daftar model (tanpa lipatan tambahan) + info.
  h.document.querySelectorAll('[data-cathead]')[0].onclick();
  assert(!h.el('catbody-chat').classList.contains('hidden'));
  h.document.querySelectorAll('[data-info]')[0].onclick();
  assert(!h.el('info-q1').classList.contains('hidden'));
  // Render ulang di dalam panel (Pakai/Download/pilih Cloud+Local) mempertahankan lipatan user.
  h.sandbox.openPanel('models');
  assert(!h.el('catbody-chat').classList.contains('hidden'), 'render ulang dalam panel tidak melipat lagi');
  // Pencarian menyaring lintas kategori dan membuka yang cocok; tier ikut dicari.
  h.el('catalogSearch').value = 'piper'; h.el('catalogSearch').oninput();
  const cards = h.document.querySelectorAll('[data-search]');
  assert.strictEqual(cards.find(c => c.dataset.search.includes('piper')).style.display, '');
  assert.strictEqual(cards.find(c => c.dataset.search.includes('qwen kecil')).style.display, 'none');
  assert(!h.el('catbody-tts').classList.contains('hidden'), 'kategori hasil cari terbuka');
  assert.strictEqual(h.document.querySelectorAll('[data-catsection]')[0].style.display, 'none');
  // Masuk lagi dari composer/pemilih: SEMUA terlipat lagi, pencarian bersih,
  // kategori tujuan pun tidak sudah terbuka.
  h.sandbox.openModelsCat('tts');
  for (const cat of CAT_ORDER)
    assert(h.el('catbody-' + cat).classList.contains('hidden'), 'masuk dari composer semua terlipat: ' + cat);
  assert(h.body().includes('id="catalogSearch" placeholder="Cari model…" value=""'), 'pencarian direset saat masuk lagi');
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
    s.settings.providers.push({ id: 'p2', name: 'OpenAIKu', base: 'https://api.openai.com/v1', model: 'gpt-4o-mini', secret: 'apikey_1', kind: 'openai', caps: ['chat','i2t','v2t','t2i','i2i','tts'] });
    s.hasKeys.apikey_1 = true;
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
  // Gambar Local mesinnya belum ada: TIDAK bisa dipilih aktif, tetap Cloud.
  assert.strictEqual(h.sandbox.setCatChoice('t2i', 'local', 'sd.gguf'), false,
    'SD Local belum bisa dipilih aktif');
  assert.strictEqual(h.sandbox.catSource('t2i'), 'cloud', 'pilihan ditolak, sumber tidak berubah');
  assert(h.el('status').textContent.includes('belum bisa dipilih'), 'penolakan jujur terlihat');
  h.sandbox.setComposerMode('t2i', false);
  assert(!h.el('modeBar').innerHTML.includes('Local · SD Turbo'), 'chip tidak menunjukkan model belum-jalan');
  await h.sandbox.sendMediaGenerate('t2i', 'kucing');
  assert.strictEqual(h.calls.media.at(-1)[1].source, 'cloud', 'generate gambar lewat jalur Cloud yang berfungsi');
  // Gambar Cloud: provider gambar pilihan kategori itu (i2i jalurnya sama,
  // butuh gambar sumber; pilihan Cloud-nya tersimpan terpisah dari t2i).
  h.sandbox.setCatChoice('i2i', 'cloud', 'openai');
  assert.strictEqual(h.state.settings.strings.cat_cloud_i2i, 'openai');
  assert.strictEqual(h.sandbox.catSource('t2i'), 'cloud', 't2i Cloud (Local belum bisa dipilih), i2i Cloud');
  h.sandbox.setCatChoice('t2i', 'cloud', 'openai');
  await h.sandbox.sendMediaGenerate('t2i', 'kucing cloud');
  assert.strictEqual(h.calls.media.at(-1)[1].source, 'cloud');
  assert.strictEqual(h.calls.media.at(-1)[1].provider, 'openai');
  // Video Local (Wan) mesinnya belum ada: ditolak, tetap Cloud fal.ai.
  assert.strictEqual(h.sandbox.setCatChoice('t2v', 'local', 'wan.gguf'), false,
    'Wan Local belum bisa dipilih aktif');
  await h.sandbox.sendMediaGenerate('t2v', 'ombak');
  assert.strictEqual(h.calls.media.at(-1)[0], 'video');
  assert.strictEqual(h.calls.media.at(-1)[1].source, 'cloud', 'video lewat Cloud yang berfungsi');
  h.sandbox.setCatChoice('tts', 'cloud', 'p2');
  await h.sandbox.sendTts('halo cloud');
  assert.strictEqual(h.calls.tts.source, 'cloud');
  assert.strictEqual(h.calls.tts.providerId, 'p2');
  assert.strictEqual(h.calls.tts.model, 'gpt-4o-mini-tts', 'model TTS per provider terpilih');
  // Piper mesinnya belum ada: ditolak; Suara Windows yang berfungsi.
  assert.strictEqual(h.sandbox.setCatChoice('tts', 'local', 'piper.onnx'), false,
    'Piper belum bisa dipilih aktif');
  h.sandbox.setCatChoice('tts', 'local', '');
  await h.sandbox.sendTts('halo suara windows');
  assert.strictEqual(h.calls.tts.source, 'local');
  assert.strictEqual(h.calls.tts.localModel, '', 'TTS Local = Suara Windows, bukan Piper belum-jalan');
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
  assert(!h.el('modeMenu').innerHTML.includes('data-pick="i2i|cloud|stability"')
    && !h.el('modeMenu').innerHTML.includes('data-pick="i2i|cloud|together"')
    && h.el('modeMenu').innerHTML.includes('data-pick="i2i|cloud|huggingface"'),
    'pemilih i2i hanya provider yang bisa edit (Stability/Together sembunyi, HF tampil)');
  // E. Tidak ada kandidat: jujur di bar, model tidak berubah diam-diam.
  h = await loadRenderer(mkState(s => {
    s.settings.providers = [deepseek]; s.settings.strings.active_provider = 'ds';
    s.hasKeys = { provkey_ds: true }; s.downloaded = [];
  }));
  h.sandbox.setComposerMode('i2t', false);
  assert(h.el('fitBar').innerHTML.includes('tidak bisa Image to Text')
    && h.el('fitBar').innerHTML.includes('Pilih model'), 'tanpa kandidat: bar jujur + jalan ke pemilih');
  assert(!h.el('modeChip').textContent.includes('DeepSeek'), 'provider tak mampu tidak dipakai diam-diam');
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

  // Paket berpasangan di kartu + Contoh tiap model + pengalihan otomatis.
  const pkgState = mut => mkState(s => {
    s.extraCatalog = [
      { id:'piper1', category:'tts', name:'Indonesia — Suara 1', techName:'Piper id_ID news_tts medium',
        badge:'Indonesia', engineReady:false, size:63228125, minRamGb:2, license:'MIT', note:'n', engine:'mesin belum ada',
        file:'piper.onnx', files:[{role:'model',file:'piper.onnx',size:63221984,url:'https://x/piper.onnx'},
          {role:'config',file:'piper.onnx.json',size:6141,url:'https://x/piper.onnx.json'}] },
      { id:'vis1', category:'i2t', name:'Baca Gambar 3B — Qwen2.5-VL', techName:'Qwen2.5-VL 3B + mmproj',
        badge:'Vision', engineReady:true, mmproj:'mmproj.gguf', size:3000, minRamGb:6, license:'Apache-2.0', note:'n', engine:'jalan',
        file:'vision.gguf', files:[{role:'model',file:'vision.gguf',size:2000,url:'https://x/v.gguf'},
          {role:'mmproj',file:'mmproj.gguf',size:1000,url:'https://x/m.gguf'}] },
      { id:'sd1', category:'t2i', also:['i2i'], name:'Gambar Cepat — SD-Turbo', techName:'SD-Turbo GGUF',
        badge:'Gambar', engineReady:false, size:3000, minRamGb:8, license:'x', note:'n', engine:'mesin belum ada',
        file:'sd.gguf', files:[{role:'model',file:'sd.gguf',size:3000,url:'https://x/sd.gguf'}] },
      { id:'wan1', category:'t2v', name:'Video Pendek — Wan2.1', techName:'Wan2.1 GGUF',
        badge:'Video', engineReady:false, size:5000, minRamGb:16, license:'Apache-2.0', note:'n', engine:'mesin belum ada',
        file:'wan.gguf', files:[{role:'model',file:'wan.gguf',size:5000,url:'https://x/wan.gguf'}] },
      { id:'wh1', category:'v2t', name:'Transkripsi Sedang — Whisper base', techName:'Whisper base GGML',
        badge:'Transkripsi', engineReady:false, size:4000, minRamGb:2, license:'MIT', note:'n', engine:'mesin belum ada',
        file:'whisper.bin', files:[{role:'model',file:'whisper.bin',size:4000,url:'https://x/w.bin'}] },
      { id:'omni1', category:'omni', also:['i2t','v2t'], name:'Semua dalam Satu 7B — Qwen2.5-Omni', techName:'Omni + mmproj',
        badge:'Omni', engineReady:true, mmproj:'omni-mmproj.gguf', size:9000, minRamGb:12, license:'Apache-2.0', note:'n', engine:'jalan',
        file:'omni.gguf', files:[{role:'model',file:'omni.gguf',size:6000,url:'https://x/o.gguf'},
          {role:'mmproj',file:'omni-mmproj.gguf',size:3000,url:'https://x/om.gguf'}] }];
    if (mut) mut(s);
  });
  // Belum download: satu kartu paket, satu tombol Download, ada Contoh.
  h = await loadRenderer(pkgState());
  h.sandbox.openPanel('models');
  body = h.body();
  assert.strictEqual((body.match(/data-id="piper1"/g) || []).length >= 1, true);
  assert(body.includes('Indonesia — Suara 1') && body.includes('2 file · satu paket'),
    'Piper satu kartu paket bernama manusiawi');
  assert(!body.includes('Wajib pasangan'), 'tidak ada kartu pasangan terpisah');
  assert(body.includes('data-sample="piper1"') && body.includes('>Contoh</button>'), 'tombol Contoh di kartu TTS');
  assert(body.includes('Contoh ilustrasi — bukan hasil model ini'), 'sample jujur berlabel contoh');
  assert(body.includes('Play sample') && body.includes('hai aku ai agent mu siap melayani') && /data-dlact="ttssample" data-id="piper1" disabled/.test(body),
    'sample Piper mati jujur (mesin belum ada), bukan pura-pura bunyi');
  assert(body.includes('data-sample="q1"'), 'model Chat juga punya Contoh');
  assert(body.includes('Sebelum') && body.includes('Sesudah'), 'Image to Image contoh sebelum-sesudah');
  assert(body.includes('contoh poster klip'), 'Text to Video contoh poster');
  assert(body.includes('Contoh transkrip'), 'Whisper contoh transkrip');
  assert(body.includes('Baca gambar') && body.includes('Baca video (frame)'), 'omni contoh kemampuan');
  // Sebagian ada (file lama dikenali): Download sisanya, belum bisa Pakai.
  h = await loadRenderer(pkgState(s => {
    s.downloaded.push({ file:'vision.gguf', name:'Baca Gambar 3B — Qwen2.5-VL', size:2000, catalogId:'vis1', category:'i2t' });
  }));
  h.sandbox.openPanel('models');
  body = h.body();
  assert(body.includes('Sebagian ada 1/2 file — belum lengkap'), 'status sebagian jujur');
  assert(body.includes('Download sisanya'), 'satu tombol melengkapi yang kurang');
  assert(!body.includes('data-dlact="usevision" data-id="vis1"'), 'paket belum lengkap tidak bisa Pakai');
  // Lengkap + mesin jalan: bisa Pakai. Lengkap + mesin belum ada: tidak bisa.
  h = await loadRenderer(pkgState(s => {
    s.downloaded.push(
      { file:'vision.gguf', name:'Baca Gambar 3B — Qwen2.5-VL', size:2000, catalogId:'vis1', category:'i2t' },
      { file:'mmproj.gguf', name:'mmproj', size:1000, catalogId:'vis1', category:'i2t', companion:true },
      { file:'piper.onnx', name:'Indonesia — Suara 1', size:63221984, catalogId:'piper1', category:'tts' },
      { file:'piper.onnx.json', name:'config', size:6141, catalogId:'piper1', category:'tts', companion:true });
  }));
  h.sandbox.openPanel('models');
  body = h.body();
  assert(body.includes('Sudah ada · lengkap 2/2 file'), 'vision lengkap statusnya lengkap');
  assert(body.includes('data-dlact="usevision" data-id="vis1"'), 'vision lengkap bisa dipilih (llama-server --mmproj)');
  assert(body.includes('lengkap, tapi belum bisa dipakai (mesin belum ada)'), 'Piper lengkap tetap belum bisa dipakai');
  assert(body.includes('Belum bisa dipakai'), 'tombol Pakai Piper diganti status jujur');
  // Terlanjur tersimpan aktif (Piper + SD): dialihkan otomatis + pemberitahuan.
  h = await loadRenderer(pkgState(s => {
    s.downloaded.push(
      { file:'piper.onnx', name:'Indonesia — Suara 1', size:63221984, catalogId:'piper1', category:'tts' },
      { file:'piper.onnx.json', name:'config', size:6141, catalogId:'piper1', category:'tts', companion:true },
      { file:'sd.gguf', name:'Gambar Cepat — SD-Turbo', size:3000, catalogId:'sd1', category:'t2i' });
    s.settings.strings.cat_source_tts = 'local'; s.settings.strings.cat_local_tts = 'piper.onnx';
    s.settings.strings.cat_source_t2i = 'local'; s.settings.strings.cat_local_t2i = 'sd.gguf';
  }));
  assert.strictEqual(h.state.settings.strings.cat_local_tts, '', 'Piper tersimpan dialihkan ke Suara Windows');
  assert.strictEqual(h.state.settings.strings.cat_source_tts, 'local');
  assert.strictEqual(h.state.settings.strings.cat_source_t2i, 'cloud', 'SD tersimpan dialihkan ke Cloud');
  assert(h.el('status').textContent.includes('dialihkan'), 'pengalihan diberi tahu di status');
  h.sandbox.setComposerMode('tts', false);
  assert(h.el('fitBar').innerHTML.includes('mesin Local-nya belum terpasang')
    && h.el('fitBar').innerHTML.includes('diganti ke') && h.el('fitBar').innerHTML.includes('Suara Windows')
    && !h.el('fitBar').innerHTML.includes('Kembalikan'),
    'bar pemberitahuan pengalihan TTS, tanpa Kembalikan ke model belum-jalan');
  assert(h.el('modeChip').textContent.includes('Suara Windows'), 'chip menunjukkan jalur berfungsi');
  // Suara Windows: nama manusiawi + Putar sample kalimat sesuai bahasa.
  h = await loadRenderer(mkState(s => {
    s.__voices = [
      { name:'Microsoft Andika - Indonesian (Indonesia)', lang:'id-ID', voiceURI:'andika', default:false },
      { name:'Microsoft Zira Desktop - English (United States)', lang:'en-US', voiceURI:'zira', default:true },
      { name:'Microsoft David Desktop - English (United States)', lang:'en-US', voiceURI:'david', default:false },
      { name:'Suara Teknis 12345 Neural Online', lang:'id-ID', voiceURI:'tech', default:false }];
  }));
  const vlist = h.sandbox.voiceDisplayList();
  assert.strictEqual(vlist[0].human, 'Indonesia — Andika');
  assert.strictEqual(vlist[1].human, 'English — Zira');
  assert.strictEqual(vlist[3].human, 'Indonesia — Suara 1', 'nama teknis diganti penomoran manusiawi');
  assert(vlist[0].tech.includes('Microsoft Andika'), 'nama teknis tetap ada kecil di info');
  h.sandbox.openModelsCat('tts');
  body = h.body();
  const voiceBox = h.el('ttsVoice-tts').innerHTML;
  assert(voiceBox.includes('Indonesia — Andika') && voiceBox.includes('English — Zira')
    && (voiceBox.match(/Putar sample/g) || []).length === 4,
    'daftar suara manusiawi + tombol Putar sample tiap suara');
  h.sandbox.speakVoiceSample(vlist[0].voice);
  assert.strictEqual(h.calls.spoken.map(u => u.text).join(' '),
    'hai aku ai agent mu siap melayani',
    'Play sample suara Windows mengucapkan persis kalimat sample');
  assert.strictEqual(h.calls.spoken.at(-1).voice.voiceURI, 'andika', 'sample memakai suara itu sendiri');
  h.sandbox.speakVoiceSample(vlist[1].voice);
  assert.strictEqual(h.calls.spoken.at(-1).text, 'hai aku ai agent mu siap melayani',
    'semua suara sample persis kalimat yang sama');
  // Pemilih SELALU Cloud + Local di semua kategori (key kosong / local
  // belum didownload / mesin belum siap tidak menyembunyikan jalur mana pun).
  h = await loadRenderer(pkgState(s => {
    s.settings.providers = []; s.hasKeys = {}; s.downloaded = [];
  }));
  for (const cat of ['chat','tts','t2v','t2i','i2i','i2t','v2t']) {
    const html = h.sandbox.srcPickHtml(cat, false);
    assert(html.includes('>Cloud</div>') && html.includes('>Local</div>'),
      'Cloud dan Local selalu tampil: ' + cat);
    assert(html.includes('data-gomodels="' + cat + '"') || html.includes('data-pick="' + cat + '|local|'),
      'baris Local mengarah ke download/pilihan kategori itu: ' + cat);
  }
  let pick = h.sandbox.srcPickHtml('t2v', false);
  assert(pick.includes('fal.ai') && pick.includes('key belum ada') && pick.includes('Isi API key di Provider'),
    'Text to Video: Cloud fal.ai tetap tampil walau key kosong');
  assert(pick.includes('Video Pendek — Wan2.1') && pick.includes('belum didownload · mesin belum ada')
    && pick.includes('data-gomodels="t2v"'),
    'Text to Video: baris Local Wan tampil, status jujur, klik ke Kelola Model t2v');
  pick = h.sandbox.srcPickHtml('tts', false);
  assert(pick.includes('Suara Windows') && pick.includes('Indonesia — Suara 1')
    && pick.includes('belum didownload · mesin belum ada'),
    'TTS: Suara Windows + model Piper belum download sama-sama tampil');
  pick = h.sandbox.srcPickHtml('i2t', false);
  assert(pick.includes('Baca Gambar 3B — Qwen2.5-VL') && pick.includes('belum didownload'),
    'vision belum didownload tampil sebagai baris Local ke download');
  pick = h.sandbox.srcPickHtml('chat', false);
  assert(pick.includes('+ Tambah provider') && pick.includes('Download di Kelola Model'),
    'Chat tanpa provider/model: dua jalur tetap tampil');
  // Sudah didownload tapi mesin belum ada: baris Local klik ke Kelola Model,
  // bukan tombol mati dan bukan pilihan aktif.
  h = await loadRenderer(pkgState(s => {
    s.downloaded.push(
      { file:'piper.onnx', name:'Indonesia — Suara 1', size:63221984, catalogId:'piper1', category:'tts' },
      { file:'piper.onnx.json', name:'config', size:6141, catalogId:'piper1', category:'tts', companion:true });
  }));
  pick = h.sandbox.srcPickHtml('tts', false);
  assert(pick.includes('mesin belum ada — tidak bisa dipilih') && pick.includes('data-gomodels="tts"')
    && !pick.includes('data-pick="tts|local|piper.onnx"'),
    'Piper terdownload: status jujur, tidak bisa dipilih, klik ke Kelola Model');
  console.log('tests ok: paket satu Download, Contoh tiap model, sample suara manusiawi, pengalihan otomatis');
  console.log('tests ok: pemilih selalu Cloud + Local semua kategori');

  // Pemilih Cloud per kategori HANYA yang mampu + tombol Sample per baris.
  h = await loadRenderer(mkState(s => {
    s.settings.bools.media_cost_confirm = false; // Sample tetap wajib konfirmasi
    const mk = (id, name, kind, base, model, secret, caps) => ({ id, name, kind, base, model, secret, caps });
    s.settings.providers = [
      mk('or','OpenRouter','openrouter','https://openrouter.ai/api/v1','openai/gpt-4o-mini','apikey_0',['chat','i2t','v2t','t2i','i2i']),
      mk('oa','OpenAI','openai','https://api.openai.com/v1','gpt-4o-mini','apikey_1',['chat','i2t','v2t','t2i','i2i','tts']),
      mk('gr','Groq','groq','https://api.groq.com/openai/v1','llama-3.3-70b','apikey_2',['chat']),
      mk('ds','DeepSeek','deepseek','https://api.deepseek.com/v1','deepseek-chat','apikey_3',['chat']),
      mk('ge','GeminiKu','gemini','https://generativelanguage.googleapis.com/v1beta/openai','gemini-3.8-flash','gemini_apikey',['chat','i2t','v2t','tts','t2v']),
      mk('cl','Claude','claude','https://api.anthropic.com/v1','claude-sonnet-5-5','claude_apikey',['chat','i2t','v2t']),
      mk('el','ElevenLabs','elevenlabs','https://api.elevenlabs.io/v1','eleven_multilingual_v2','elevenlabs_apikey',['tts']),
      mk('hf','Hugging Face','huggingface','https://router.huggingface.co/v1','x/y','hf_apikey',['chat','tts','t2i','i2i','t2v']),
      mk('fa','fal.ai','fal','https://fal.run','','fal_apikey',['t2i','i2i','t2v']),
      mk('ol','Ollama','ollama','http://192.168.1.10:11434/v1','llama3.2','apikey_5',['chat','i2t','v2t']),
      mk('lm','LM Studio','lmstudio','http://192.168.1.10:1234/v1','qwen2.5-vl-7b','apikey_6',['chat','i2t','v2t'])];
    s.settings.strings.active_provider = 'or';
    s.hasKeys = { apikey_0:1, apikey_1:1, apikey_2:1, apikey_3:1, gemini_apikey:1, claude_apikey:1,
      elevenlabs_apikey:1, hf_apikey:1, fal_apikey:1, imgkey_stability:1, imgkey_replicate:1,
      apikey_4:1, pollinations_apikey:1 };
  }));
  const pickOf = cat => h.sandbox.srcPickHtml(cat, false);
  let pk = pickOf('chat');
  for (const id of ['or','oa','gr','ds','ge','cl','hf','ol','lm'])
    assert(pk.includes('data-pick="chat|cloud|' + id + '"'), 'chat picker mampu: ' + id);
  for (const id of ['el','fa']) assert(!pk.includes('data-pick="chat|cloud|' + id + '"'), 'chat picker sembunyi: ' + id);
  pk = pickOf('tts');
  for (const id of ['el','oa','ge','hf']) assert(pk.includes('data-pick="tts|cloud|' + id + '"'), 'tts picker mampu: ' + id);
  for (const id of ['gr','ds','cl','fa','or']) assert(!pk.includes('data-pick="tts|cloud|' + id + '"'), 'tts picker sembunyi: ' + id);
  assert(pk.includes('data-samplecloud="tts|el"'), 'tombol Sample per provider TTS Cloud');
  pk = pickOf('i2t');
  for (const id of ['ge','or','oa','lm']) assert(pk.includes('data-pick="i2t|cloud|' + id + '"'), 'vision picker mampu: ' + id);
  for (const id of ['ds','gr','el','fa','ol']) assert(!pk.includes('data-pick="i2t|cloud|' + id + '"'),
    'vision picker sembunyi (termasuk Ollama model teks): ' + id);
  pk = pickOf('t2v');
  for (const id of ['fal','gemini','huggingface','replicate','pollinations','custom']) {
    assert(pk.includes('data-pick="t2v|cloud|' + id + '"'), 't2v picker tampil: ' + id);
    assert(pk.includes('data-samplecloud="t2v|' + id + '"'), 't2v Sample per provider: ' + id);
  }
  assert(pk.includes('GeminiKu'), 'nama bebas provider tampil di pemilih video');
  assert(pk.includes('>Local</div>'), 'Local tetap tampil di T2V');
  pk = pickOf('t2i');
  for (const id of ['openrouter','openai','fal','stability','replicate','together','huggingface'])
    assert(pk.includes('data-pick="t2i|cloud|' + id + '"'), 't2i picker mampu: ' + id);
  pk = pickOf('i2i');
  for (const id of ['stability','together'])
    assert(!pk.includes('data-pick="i2i|cloud|' + id + '"'), 'i2i picker sembunyi: ' + id);
  assert(pk.includes('data-pick="i2i|cloud|huggingface"'), 'i2i HF tampil');
  // Sample TTS Cloud: konfirmasi kuota dulu walau konfirmasi biaya dimatikan;
  // batal = tidak generate; setuju = kalimat persis ke provider itu.
  let sampleP = h.sandbox.sampleCloud('tts', 'el');
  assert(h.el('dlgMsg').textContent.includes('hai aku ai agent mu siap melayani')
    && h.el('dlgMsg').textContent.includes('kuota'), 'dialog Sample TTS: kalimat persis + kuota');
  h.el('dlgCancel').onclick(); await sampleP;
  assert.strictEqual(h.calls.tts, null, 'batal konfirmasi = tidak generate sample');
  sampleP = h.sandbox.sampleCloud('tts', 'el');
  h.el('dlgOk').onclick(); await sampleP;
  assert.strictEqual(h.calls.tts.text, 'hai aku ai agent mu siap melayani', 'sample TTS kalimat persis');
  assert.strictEqual(h.calls.tts.providerId, 'el');
  assert.strictEqual(h.calls.tts.model, 'eleven_multilingual_v2', 'model TTS per provider');
  // Sample T2V Gemini: prompt persis, provider+model video terpilih.
  sampleP = h.sandbox.sampleCloud('t2v', 'gemini');
  assert(h.el('dlgMsg').textContent.includes('bukan gratis tanpa batas'), 'dialog Sample video jujur kuota');
  h.el('dlgOk').onclick(); await sampleP;
  assert.strictEqual(h.calls.media.at(-1)[0], 'video');
  assert.strictEqual(h.calls.media.at(-1)[1].prompt, 'hai aku ai agent mu siap melayani', 'sample T2V prompt persis');
  assert.strictEqual(h.calls.media.at(-1)[1].provider, 'gemini');
  assert.strictEqual(h.calls.media.at(-1)[1].model, 'gemini-omni-1.2-flash');
  assert.strictEqual(h.state.settings.strings.media_video_provider, 'gemini', 'provider video tersinkron');
  console.log('tests ok: pemilih Cloud hanya yang mampu + Sample persis + konfirmasi kuota');

  clearTimeout(watchdog);
  console.log('tests ok: Provider sederhana + Kelola Model collapsible + tanpa panel media/dobel, sidebar rel ikon');
})().catch(e => { console.error(e); process.exit(1); });
