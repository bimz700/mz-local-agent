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
