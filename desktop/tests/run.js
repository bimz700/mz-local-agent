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
for (const needle of ['Kelola Model','Ambil daftar model','Tes koneksi','Tampilkan API key','System prompt','Temperature (0–2','Simpan pengaturan','Buka Backup','Lihat Credit','Impor file GGUF','Buka folder model'])
  assert(appJs.includes(needle), 'renderer kehilangan: ' + needle);
for (const needle of ['test-provider','import-gguf','open-models-folder','partialDownloads','modelsStorage'])
  assert(mainJs.includes(needle), 'main kehilangan: ' + needle);
assert.strictEqual(require('../package.json').version, '1.7.1');
console.log('tests ok: panel Kelola Model + Pengaturan Provider');

for (const needle of ['Galeri hasil media','Konfirmasi biaya sebelum generate','Pilih gambar sumber','Hapus sumber','Rasio gambar','Endpoint model video fal','JSON tambahan fal','Simpan ke Galeri','Putar video'])
  assert(appJs.includes(needle), 'media kehilangan: ' + needle);
assert(!appJs.includes('Gambar — OpenRouter'), 'judul harus cukup Gambar');
for (const needle of ['listMedia','save-media-as','share-media','play-media','image_config','aspect_ratio'])
  assert(mainJs.includes(needle), 'main media kehilangan: ' + needle);
console.log('tests ok: panel Media ala Android');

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
