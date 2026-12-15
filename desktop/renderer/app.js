// Mz Local Agent Desktop — renderer.
const $ = id => document.getElementById(id);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const fmtSize = b => b >= 1073741824 ? (b/1073741824).toFixed(2)+' GB' : b >= 1048576 ? (b/1048576).toFixed(0)+' MB' : Math.round(b/1024)+' KB';
let S = null, lang = 'id', activeId = '', generating = false, attach = null, dlState = {};
let speakingIdx = -1, composerMode = 'chat', generatingKind = 'chat';
const mediaPreview = {}; // file galeri -> dataUrl pratinjau sesi ini (tidak disimpan ke percakapan)
let panelKind = ''; // panel terbuka (untuk ikon aktif di rel sidebar)
let openCats = new Set(), modelQuery = ''; // lipatan kategori Kelola Model (tanpa subkategori bersarang)
// Daftar suara perangkat (bisa puluhan) + model suara unduhan Piper/Kokoro
// (mesinnya belum jalan) sama-sama terlipat default: yang tampil ringkas
// jalur yang berfungsi (suara aktif), daftar panjang dibuka manual.
let deviceVoicesOpen = false, ttsDownloadsOpen = false;
// Kelola Model SELALU mulai semua kategori terlipat saat pertama dibuka,
// dari jalur mana pun (sidebar / composer / pemilih Cloud+Local): tidak ada
// kategori yang sudah terbuka. Render ulang di dalam panel (Pakai, Download,
// Pause, pilih Cloud/Local) tidak memanggil ini, jadi lipatan pilihan user
// selama panel terbuka tetap dipertahankan.
function resetModelFolds() { openCats = new Set(); modelQuery = '';
  deviceVoicesOpen = false; ttsDownloadsOpen = false; }
let provEditId = '', provDraft = {}, provExtra = { media: false, more: false }; // menu Provider
let provAddOpen = false; // pilihan preset Tambah provider (terlipat default)
let fitNotice = null; const fitDismissed = new Set(); // pemberitahuan ganti model per kategori
const T = {
  id: { newChat:'+ Chat baru', search:'Cari percakapan…', input:'Tulis pesan…', settings:'Provider', models:'Kelola Model', gallery:'Galeri hasil media', backup:'Backup', credit:'Credit',
    typing:'Agent mengetik…', cloud:'Cloud / LAN', local:'Local Offline', noLocal:'Belum ada model local — download di Kelola Model', download:'Download', use:'Pakai', active:'Aktif', del:'Hapus',
    pause:'Pause', resume:'Lanjut', cancelDl:'Batal', notDl:'Belum ada', downloaded:'Sudah ada', ram:'RAM perangkat',
    empty:'Mau mulai dari mana?', emptySub:'Tulis pesan, atau pilih kategori di sebelah tombol +.',
    photo:'Foto', file:'File', editFile:'Edit file ini', askFile:'Tanya isi file', save:'Simpan', close:'Tutup', listen:'Dengarkan', stopListen:'Berhenti' },
  en: { newChat:'+ New chat', search:'Search conversations…', input:'Write a message…', settings:'Provider', models:'Manage Models', gallery:'Media gallery', backup:'Backup', credit:'Credit',
    typing:'Agent is typing…', cloud:'Cloud / LAN', local:'Local Offline', noLocal:'No local model yet — download one in Manage Models', download:'Download', use:'Use', active:'Active', del:'Delete',
    pause:'Pause', resume:'Resume', cancelDl:'Cancel', notDl:'Not downloaded', downloaded:'Downloaded', ram:'Device RAM',
    empty:'Where do you want to start?', emptySub:'Write a message, or pick a category next to the + button.',
    photo:'Photo', file:'File', editFile:'Edit this file', askFile:'Ask about file', save:'Save', close:'Close', listen:'Listen', stopListen:'Stop' },
};
const t = k => T[lang][k] || k;
const fmtEta = sec => sec >= 3600 ? Math.floor(sec/3600)+'j '+Math.round(sec%3600/60)+'m' : sec >= 60 ? Math.floor(sec/60)+'m '+Math.round(sec%60)+'d' : Math.round(sec)+' dtk';
const conv = () => S.convs.conversations.find(c => c.id === activeId);
function persistConvs() { S.convs.active_id = activeId; window.mz.saveConvs(S.convs); }
function persistSettings() { window.mz.saveSettings(S.settings); }
// Dialog dalam aplikasi (bukan prompt/confirm native Electron yang di Windows
// bisa mencuri fokus jendela sehingga composer terasa tidak bisa diketik).
let dlgResolve = null;
function showDlg({ title, msg, inputValue, okText }) {
  return new Promise(resolve => {
    dlgResolve = resolve;
    $('dlgTitle').textContent = title || 'Mz Local Agent';
    $('dlgMsg').textContent = msg || '';
    const inp = $('dlgInput');
    inp.classList.toggle('hidden', inputValue === undefined);
    if (inputValue !== undefined) inp.value = inputValue;
    $('dlgOk').textContent = okText || 'OK';
    $('dlgCancel').textContent = lang === 'id' ? 'Batal' : 'Cancel';
    $('dlg').classList.remove('hidden');
    setTimeout(() => (inputValue !== undefined ? inp : $('dlgOk')).focus(), 30);
  });
}
function endDlg(val) { $('dlg').classList.add('hidden'); const r = dlgResolve; dlgResolve = null; focusInput(); if (r) r(val); }
$('dlgOk').onclick = () => endDlg($('dlgInput').classList.contains('hidden') ? true : $('dlgInput').value);
$('dlgCancel').onclick = () => endDlg($('dlgInput').classList.contains('hidden') ? false : null);
$('dlgInput').addEventListener('keydown', e => { if (e.key === 'Enter') $('dlgOk').click(); if (e.key === 'Escape') $('dlgCancel').click(); });
const askConfirm = msg => showDlg({ msg });
const askText = (title, value) => showDlg({ title, inputValue: value || '' });
function focusInput() { const el = $('input'); if (el && $('panel').classList.contains('hidden')) setTimeout(() => el.focus(), 30); }
// ---------- Text to Speech: speechSynthesis bawaan Windows/Chromium, tanpa API key ----------
const ttsAvailable = () => 'speechSynthesis' in window && typeof SpeechSynthesisUtterance !== 'undefined';
function ttsVoices() { try { return window.speechSynthesis.getVoices() || []; } catch { return []; } }
function ttsPickVoice() {
  const vs = ttsVoices(); if (!vs.length) return null;
  const saved = S?.settings.strings.tts_voice;
  return vs.find(v => v.voiceURI === saved || v.name === saved)
    || vs.find(v => v.lang && v.lang.toLowerCase().startsWith(lang === 'id' ? 'id' : 'en'))
    || vs.find(v => v.default) || vs[0];
}
// Nama suara manusiawi: "Indonesia — Suara 1" / "English — Lessac".
// Nama teknis asli Windows hanya tampil kecil di bawahnya.
const VOICE_LANG_NAMES = { id:'Indonesia', en:'English', ms:'Bahasa Melayu', jv:'Basa Jawa', su:'Basa Sunda',
  ar:'العربية', zh:'中文', ja:'日本語', ko:'한국어', es:'Español', fr:'Français', de:'Deutsch',
  pt:'Português', nl:'Nederlands', it:'Italiano', ru:'Русский', hi:'हिन्दी', th:'ไทย', vi:'Tiếng Việt', fil:'Filipino' };
const voiceLangBase = v => String(v?.lang || '').toLowerCase().split(/[-_]/)[0];
function voiceShortName(v) {
  let n = String(v?.name || '')
    .replace(/\b(Microsoft|Google|Apple)\b/gi, ' ')
    .replace(/\([^)]*\)/g, ' ')
    .split(/\s[-–—]\s/)[0]
    .replace(/\b(Desktop|Neural|Online|Natural|Multilingual|Voice|TTS)\b/gi, ' ')
    .replace(/\s+/g, ' ').trim();
  // Nama teknis panjang/kode bukan nama manusiawi -> pakai penomoran.
  if (!n || n.length > 24 || /\d/.test(n) || n.split(' ').length > 2) return '';
  return n;
}
function voiceDisplayList() {
  const vs = ttsVoices();
  const counters = {}, seen = new Set();
  return vs.map(v => {
    const base = voiceLangBase(v);
    const langName = VOICE_LANG_NAMES[base] || (v.lang || (lang === 'id' ? 'Suara Windows' : 'Windows voice'));
    let short = voiceShortName(v);
    const key = langName + '|' + short.toLowerCase();
    if (!short || seen.has(key)) {
      counters[base] = (counters[base] || 0) + 1;
      short = (lang === 'id' ? 'Suara ' : 'Voice ') + counters[base];
    }
    seen.add(key);
    return { voice: v, human: langName + ' — ' + short,
      tech: String(v.name || '') + (v.lang ? ' · ' + v.lang : '') };
  });
}
const humanVoiceName = v => (voiceDisplayList().find(x => x.voice === v
  || x.voice.voiceURI === v?.voiceURI) || {}).human
  || (lang === 'id' ? 'Suara Windows' : 'Windows voice');
// Sample tiap kategori BEDA sesuai kemampuannya (local + cloud).
// Kalimat sample suara HANYA untuk Text to Speech:
// Play sample suara Windows/model local dan Sample TTS Cloud selalu
// mengucapkan kalimat ini apa adanya, bukan file statis.
const TTS_SAMPLE_PHRASE = 'hai aku ai agent mu siap melayani';
// Prompt sample kategori lain: Chat tanya-jawab, gambar prompt gambar,
// edit gaya/warna, video prompt adegan, baca gambar/video contoh
// penjelasan, Semua dalam Satu contoh multimodal.
const SAMPLE_PROMPTS = {
  chat: { id: 'Jelaskan fotosintesis dalam satu kalimat.',
          en: 'Explain photosynthesis in one sentence.' },
  omni: { id: 'Jelaskan gambar atau video yang aku lampirkan, lalu jawab pertanyaanku tentang isinya.',
          en: 'Explain the image or video I attach, then answer my question about it.' },
  tts: { id: TTS_SAMPLE_PHRASE, en: TTS_SAMPLE_PHRASE },
  t2v: { id: 'Ombak pelan di pantai saat senja, kamera bergerak perlahan ke arah matahari terbenam, klip 5 detik.',
         en: 'Gentle waves on a beach at dusk, camera slowly moving toward the sunset, 5 second clip.' },
  t2i: { id: 'Gunung dan matahari terbit di atas danau yang tenang, gaya lukisan, warna hangat.',
         en: 'Mountains and sunrise over a calm lake, painting style, warm colors.' },
  i2i: { id: 'Ubah gambar ini jadi gaya lukisan cat air dengan warna cerah saat matahari terbit, komposisinya tetap sama.',
         en: 'Turn this image into a bright sunrise watercolor painting style, keep the same composition.' },
  i2t: { id: 'Jelaskan gambar ini: apa saja yang terlihat, warna dominannya, dan suasana gambarnya.',
         en: 'Explain this image: what is visible, its dominant colors, and its mood.' },
  v2t: { id: 'Jelaskan isi video ini secara runtut dari awal sampai akhir berdasarkan frame-nya.',
         en: 'Explain this video in order from start to finish based on its frames.' },
};
const samplePrompt = cat => (SAMPLE_PROMPTS[cat] || SAMPLE_PROMPTS.chat)[lang === 'id' ? 'id' : 'en'];
let sampleConfirmed = false; // konfirmasi biaya/kuota sample sudah dijawab
const voiceSampleText = () => TTS_SAMPLE_PHRASE;
function speakVoiceSample(v) {
  if (!v) return;
  $('status').textContent = (lang === 'id' ? 'Sample: ' : 'Sample: ') + humanVoiceName(v)
    + ' — “' + voiceSampleText(v) + '”';
  speakText(voiceSampleText(v), -3, v);
}
function refreshSpeakBtns() {
  document.querySelectorAll('[data-speak]').forEach(b => {
    const on = +b.dataset.speak === speakingIdx;
    b.textContent = on ? '■ ' + t('stopListen') : '▶ ' + t('listen');
    b.classList.toggle('on', on);
  });
}
function stopSpeak() { if (ttsAvailable()) window.speechSynthesis.cancel(); speakingIdx = -1; refreshSpeakBtns(); }
function speakText(text, idx = -2, voiceOverride = null) {
  if (!ttsAvailable()) { $('status').textContent = lang === 'id' ? 'Text to Speech tidak tersedia di perangkat ini.' : 'Text to Speech is not available on this device.'; return; }
  if (speakingIdx === idx && idx >= 0) { stopSpeak(); return; }
  window.speechSynthesis.cancel();
  const clean = String(text || '').replace(/```[\s\S]*?```/g, ' ').replace(/[#>*_`|]/g, ' ').replace(/\s+/g, ' ').trim();
  if (!clean) return;
  // Potong per kalimat supaya ucapan panjang tidak terpotong mesin TTS Chromium.
  const chunks = clean.match(/[^.!?\n]{1,220}[.!?]?/g) || [clean.slice(0, 220)];
  const voice = voiceOverride || ttsPickVoice();
  const rate = Math.min(2, Math.max(0.5, parseFloat(S?.settings.strings.tts_rate) || 1));
  speakingIdx = idx; refreshSpeakBtns();
  chunks.forEach((chunk, i) => {
    const u = new SpeechSynthesisUtterance(chunk.trim());
    if (voice) u.voice = voice;
    u.lang = voice?.lang || (lang === 'id' ? 'id-ID' : 'en-US');
    u.rate = rate;
    if (i === chunks.length - 1) { u.onend = u.onerror = () => { if (speakingIdx === idx) { speakingIdx = -1; refreshSpeakBtns(); } }; }
    window.speechSynthesis.speak(u);
  });
}
if (ttsAvailable() && window.speechSynthesis.onvoiceschanged !== undefined)
  window.speechSynthesis.onvoiceschanged = () => { const sel = $('ttsVoice-tts'); if (sel) fillTtsVoices(sel); };

// ---------- pemilih kategori composer (pengganti menu Media) ----------
// Kategori dipilih di sebelah tombol + sebelum mengirim; tidak ada menu
// Media terpisah di sidebar/topbar. Hasil generate masuk percakapan + Galeri.
const svgIcon = paths => `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${paths}</svg>`;
const COMPOSER_MODES = [
  { key:'chat', name:'Chat', short:{id:'Chat',en:'Chat'}, icon:svgIcon('<path d="M4 5.5A1.5 1.5 0 0 1 5.5 4h13A1.5 1.5 0 0 1 20 5.5v8A1.5 1.5 0 0 1 18.5 15H10l-5 4v-4H5.5A1.5 1.5 0 0 1 4 13.5z"/><path d="M8 8.5h8M8 11.5h5"/>'),
    desc:{id:'Ngobrol dengan model aktif',en:'Chat with the active model'},
    ph:{id:'Tulis pesan…',en:'Write a message…'} },
  { key:'tts', name:'Text to Speech', short:{id:'Suara',en:'Speech'}, icon:svgIcon('<path d="M3.5 10v4M7 7.5v9M10.5 4.5v15M14 8v8M17.5 6v12M21 10v4"/>'),
    desc:{id:'Kirim teks untuk didengarkan',en:'Send text to hear it spoken'},
    ph:{id:'Tulis teks yang mau didengarkan…',en:'Write the text to hear spoken…'} },
  { key:'t2v', name:'Text to Video', short:{id:'Video',en:'Video'}, icon:svgIcon('<rect x="3" y="5" width="18" height="14" rx="2"/><path d="M7 5v14M17 5v14M3 9h4M3 15h4M17 9h4M17 15h4"/><path d="M10.8 9.8v4.4L14.6 12z"/>'),
    desc:{id:'Buat video dari prompt lewat provider Cloud pilihanmu',en:'Create a video from a prompt via your chosen Cloud provider'},
    ph:{id:'Jelaskan video yang mau dibuat…',en:'Describe the video to create…'} },
  { key:'t2i', name:'Text to Image', short:{id:'Gambar',en:'Image'}, icon:svgIcon('<rect x="3" y="5" width="18" height="14" rx="2"/><circle cx="8.5" cy="9.5" r="1.5"/><path d="M4.5 17.5l4.5-4.5 3 3 2.5-2.5 5 4"/><path d="M17.5 7.3v2.4M16.3 8.5h2.4"/>'),
    desc:{id:'Buat gambar dari prompt',en:'Create an image from a prompt'},
    ph:{id:'Jelaskan gambar yang mau dibuat…',en:'Describe the image to create…'} },
  { key:'i2i', name:'Image to Image', short:{id:'Edit gambar',en:'Edit image'}, icon:svgIcon('<rect x="3" y="5" width="14" height="14" rx="2"/><circle cx="7.5" cy="9.5" r="1.3"/><path d="M4 17l4-4 2.5 2.5 2-2 2.5 2.5"/><path d="M15.5 20.5l.7-2.8 5-5a1.6 1.6 0 0 1 2.3 2.3l-5 5z"/>'),
    desc:{id:'Edit gambar sumber dengan prompt',en:'Edit a source image with a prompt'},
    ph:{id:'Tulis perintah edit untuk gambar sumber…',en:'Write the edit instruction for the source image…'} },
  { key:'i2t', name:'Image to Text', short:{id:'Baca gambar',en:'Read image'}, icon:svgIcon('<rect x="3" y="4" width="11" height="10" rx="2"/><circle cx="6.8" cy="7.8" r="1.2"/><path d="M4 12.5l3-3 2.2 2.2 1.8-1.8 2 2"/><path d="M16.5 9H21M18.8 6.8L21 9l-2.2 2.2"/><path d="M4 18h16M4 21h10"/>'),
    desc:{id:'Jelaskan gambar yang dilampirkan',en:'Explain an attached image'},
    ph:{id:'Tanya tentang gambar ini… (boleh kosong)',en:'Ask about this image… (can be empty)'} },
  { key:'v2t', name:'Video to Text', short:{id:'Baca video',en:'Read video'}, icon:svgIcon('<rect x="3" y="4" width="12" height="10" rx="2"/><path d="M8 7.3v4.4L11.8 9.5z"/><path d="M16.5 9H21M18.8 6.8L21 9l-2.2 2.2"/><path d="M4 18h16M4 21h10"/>'),
    desc:{id:'Jelaskan video dari frame-nya',en:'Explain a video from its frames'},
    ph:{id:'Tanya tentang video ini… (boleh kosong)',en:'Ask about this video… (can be empty)'} },
];
const composerModeDef = () => COMPOSER_MODES.find(m => m.key === composerMode) || COMPOSER_MODES[0];
function modeSummary() {
  if (!S) return '';
  const idn = lang === 'id';
  if (composerMode === 't2i' || composerMode === 'i2i')
    return catChoiceLabel(composerMode) + (catSource(composerMode) === 'cloud'
      ? ` · ${idn ? 'Rasio' : 'Ratio'} ${S.settings.strings.media_ratio || '1:1'}` : '');
  if (composerMode === 't2v')
    return catChoiceLabel('t2v') + (catSource('t2v') === 'cloud'
      ? ` · ${S.settings.strings.media_video_duration || '5'} ${idn ? 'dtk' : 's'} · ${S.settings.strings.media_video_ratio || '16:9'}` : '');
  if (composerMode === 'tts') {
    if (catSource('tts') === 'cloud') return catChoiceLabel('tts');
    const v = ttsPickVoice();
    return `Local · ${catLocalFile('tts') ? localOptName('tts') : (v ? humanVoiceName(v) : (idn ? 'Suara Windows' : 'Windows voice'))} · ${S.settings.strings.tts_rate || '1'}x`;
  }
  if (composerMode === 'i2t' || composerMode === 'v2t') return catChoiceLabel(composerMode);
  return '';
}
function renderComposerMode() {
  const def = composerModeDef(), idn = lang === 'id';
  if (S) { $('modeChip').textContent = catChoiceLabel(composerMode);
    $('modeChip').title = def.name + ' — Cloud / Local'; }
  const chip = $('catBtn');
  chip.innerHTML = def.icon;
  chip.classList.toggle('on', composerMode !== 'chat');
  chip.title = def.name + (idn ? ' — ganti kategori' : ' — switch category');
  chip.setAttribute('aria-label', chip.title);
  $('input').placeholder = def.ph[lang];
  $('sendBtn').title = composerMode === 'tts' ? (idn ? 'Dengarkan' : 'Listen') : def.name;
  const bar = $('modeBar');
  if (composerMode === 'chat') { bar.classList.add('hidden'); bar.innerHTML = ''; renderFitBar(); return; }
  bar.classList.remove('hidden');
  bar.innerHTML = `<span class="modeBarName">${def.icon}${def.name}</span><span class="modeBarSum">${esc(modeSummary())}</span>
    <span style="flex:1"></span>
    ${['t2i','i2i','t2v','tts'].includes(composerMode) ? `<button data-modeact="gallery">${t('gallery')}</button>` : ''}
    <button data-modeact="settings">${idn ? 'Pengaturan kategori' : 'Category settings'}</button>
    <button data-modeact="reset" title="${idn ? 'Kembali ke Chat' : 'Back to Chat'}">✕</button>`;
  bar.querySelectorAll('[data-modeact]').forEach(b => b.onclick = () => {
    if (b.dataset.modeact === 'reset') setComposerMode('chat', false);
    if (b.dataset.modeact === 'gallery') openPanel('gallery');
    if (b.dataset.modeact === 'settings') openModelsCat(composerMode);
  });
  renderFitBar();
}
function setComposerMode(key, openFlow = true) {
  // Ganti mode tidak menghapus teks yang sudah diketik maupun lampiran.
  composerMode = COMPOSER_MODES.some(m => m.key === key) ? key : 'chat';
  $('catMenu').classList.add('hidden'); $('attachMenu').classList.add('hidden');
  $('catBtn').setAttribute('aria-expanded', 'false');
  // Model aktif tidak cocok dengan kategori ini? Ganti/tawarkan yang cocok
  // secara terlihat (chip + bar di atas composer), jangan error diam-diam.
  if (S) {
    ensureCatFit(composerMode);
    if (pendingFitNotices[composerMode] && !fitNotice) {
      fitNotice = pendingFitNotices[composerMode]; delete pendingFitNotices[composerMode];
    }
  }
  renderComposerMode();
  if (openFlow && (composerMode === 'i2i' || composerMode === 'i2t') && attach?.kind !== 'photo') { pickPhotoAttach(); return; }
  if (openFlow && composerMode === 'v2t' && attach?.kind !== 'video') { pickVideoAttach(); return; }
  if (composerMode === 'tts' && !(fitNotice && fitNotice.cat === 'tts')) $('status').textContent = lang === 'id'
    ? 'Mode Text to Speech: tulis teks lalu tekan kirim untuk dengarkan.' : 'Text to Speech mode: write text, then send to listen.';
  focusInput();
}
function renderCatMenu() {
  const idn = lang === 'id';
  $('catMenu').innerHTML = `<div class="menuHead">${idn ? 'Kategori' : 'Category'}</div><div class="catGrid">` +
    COMPOSER_MODES.map(m => { const on = m.key === composerMode; return `<button class="catCard${on ? ' on' : ''}${m.key === 'chat' ? ' wide' : ''}" data-mode="${m.key}" role="menuitemradio" aria-checked="${on}" title="${m.desc[lang]}">
      <span class="catArt">${m.icon}${on ? '<span class="catCheck">✓</span>' : ''}</span>
      <span class="catName">${m.name}${on ? `<span class="catActive">${idn ? 'Aktif' : 'Active'}</span>` : ''}</span></button>`; }).join('') +
    `</div><div class="catFoot"><button data-catfoot="gallery">${t('gallery')}</button>
     <button data-catfoot="settings">${idn ? 'Pengaturan kategori' : 'Category settings'}</button></div>`;
  $('catMenu').querySelectorAll('[data-mode]').forEach(b => b.onclick = () => setComposerMode(b.dataset.mode, true));
  $('catMenu').querySelectorAll('[data-catfoot]').forEach(b => b.onclick = () => {
    $('catMenu').classList.add('hidden'); $('catBtn').setAttribute('aria-expanded', 'false');
    if (b.dataset.catfoot === 'gallery') openPanel('gallery');
    else openModelsCat(composerMode);
  });
}
// Popover menempel di atas chip kategori composer, ter-clamp di dalam main.
function positionCatMenu() {
  const btn = $('catBtn'), menu = $('catMenu');
  if (!btn.getBoundingClientRect || !menu.parentElement?.getBoundingClientRect) return;
  const b = btn.getBoundingClientRect(), p = menu.parentElement.getBoundingClientRect();
  const w = menu.offsetWidth || 372;
  menu.style.left = Math.max(12, Math.min(b.left - p.left, p.width - w - 12)) + 'px';
  menu.style.bottom = (p.bottom - b.top + 10) + 'px';
}
// ---------- lampiran composer (foto / file / video-frame) ----------
function renderAttach() {
  const bar = $('attachBar'), idn = lang === 'id';
  if (!attach) { bar.innerHTML = ''; return; }
  if (attach.kind === 'photo') {
    bar.innerHTML = `<span class="chip"><img class="attThumb" src="${attach.dataUrl}">${esc(attach.name)} <a id="rmAtt">✕</a></span>`;
  } else if (attach.kind === 'video') {
    bar.innerHTML = `<span class="chip">${esc(attach.name)} · ${attach.frames.length} frame <a id="rmAtt">✕</a></span>
      <span class="seg">${[4, 6, 8].map(n => `<button data-frames="${n}" class="${attach.frameCount === n ? 'on' : ''}">${n} frame</button>`).join('')}</span>
      <div class="attFrames">${attach.frames.map(f => `<img src="${f}">`).join('')}</div>`;
    bar.querySelectorAll('[data-frames]').forEach(b => b.onclick = async () => {
      if (!attach.fileObj || +b.dataset.frames === attach.frameCount) return;
      $('status').textContent = idn ? 'Mengambil frame dari video…' : 'Extracting frames…';
      try { attach.frames = await extractVideoFrames(attach.fileObj, +b.dataset.frames);
        attach.frameCount = +b.dataset.frames; $('status').textContent = ''; renderAttach(); }
      catch (e) { $('status').textContent = e.message; }
      focusInput();
    });
  } else {
    bar.innerHTML = `<span class="chip">${esc(attach.name)}</span>
      <span class="seg"><button id="attEdit" class="${attach.edit ? 'on' : ''}">${t('editFile')}</button><button id="attAsk" class="${attach.edit ? '' : 'on'}">${t('askFile')}</button></span>
      <span class="chip"><a id="rmAtt">✕</a></span>`;
    $('attEdit').onclick = () => { attach.edit = true; renderAttach(); focusInput(); };
    $('attAsk').onclick = () => { attach.edit = false; renderAttach(); focusInput(); };
  }
  $('rmAtt').onclick = () => { clearAttach(); focusInput(); };
}
async function pickPhotoAttach() {
  const p = await window.mz.pickImage();
  if (p) { attach = { kind: 'photo', ...p }; renderAttach(); }
  else if (composerMode === 'i2i' || composerMode === 'i2t')
    $('status').textContent = lang === 'id' ? 'Belum ada gambar — pilih lewat tombol + sebelum mengirim.' : 'No image yet — pick one with the + button before sending.';
  focusInput();
}
async function pickFileAttach() {
  try { const f = await window.mz.pickFile(); if (!f) return;
    attach = { kind: 'file', ...f, edit: true }; renderAttach();
  } catch (e) { $('status').textContent = e.message; }
  focusInput();
}
function pickVideoAttach() { $('videoFile').click(); }
$('videoFile').addEventListener('change', async () => {
  const f = $('videoFile').files[0]; $('videoFile').value = ''; if (!f) {
    if (composerMode === 'v2t') $('status').textContent = lang === 'id'
      ? 'Belum ada video — pilih lewat tombol + sebelum mengirim.' : 'No video yet — pick one with the + button before sending.';
    focusInput(); return;
  }
  const idn = lang === 'id';
  $('status').textContent = idn ? 'Mengambil frame dari video…' : 'Extracting frames…';
  try {
    const count = attach?.kind === 'video' ? attach.frameCount : 6;
    const frames = await extractVideoFrames(f, count);
    attach = { kind: 'video', name: f.name, frames, frameCount: count, fileObj: f };
    $('status').textContent = idn
      ? `${frames.length} frame diambil. Audio TIDAK ditranskripsi — hanya frame yang dijelaskan.`
      : `${frames.length} frames extracted. Audio is NOT transcribed — only frames are explained.`;
    renderAttach();
  } catch (e) { $('status').textContent = e.message; }
  focusInput();
});

// ---------- pilihan Cloud / Local per kategori ----------
// Tersimpan per kategori: cat_source_<kat>, cat_cloud_<kat>, cat_local_<kat>.
// Default mengikuti perilaku lama (Chat/Image/Video-to-Text ikut mode global
// lama, gambar/video Cloud, TTS Local suara Windows) supaya tidak ada yang
// berubah sebelum user memilih sendiri.
const CAT_KEYS = ['chat', 'tts', 't2v', 't2i', 'i2i', 'i2t', 'v2t'];
const catName = cat => (COMPOSER_MODES.find(m => m.key === cat) || {}).name || cat;
function catSource(cat) {
  const v = S.settings.strings['cat_source_' + cat];
  if (v === 'cloud' || v === 'local') return v;
  if (cat === 'tts') return 'local';
  if (cat === 't2i' || cat === 'i2i' || cat === 't2v') return 'cloud';
  return S.settings.ints.mode === 1 ? 'local' : 'cloud';
}
const catalogEntry = file => [...(S.catalog || []), ...(S.extraCatalog || [])]
  .find(m => m.file === file || entryFiles(m).some(f => f.file === file));
// File-file satu paket; entri lama (mmproj terpisah) tetap dikenali.
function entryFiles(m) {
  if (!m) return [];
  if (Array.isArray(m.files) && m.files.length) return m.files;
  const files = [{ role: 'model', file: m.file, url: m.url, size: m.size }];
  if (m.mmproj) {
    const comp = (S?.extraCatalog || []).find(x => x.file === m.mmproj);
    files.push({ role: 'mmproj', file: m.mmproj, url: comp?.url || '', size: comp?.size || 0 });
  }
  return files;
}
const entrySize = m => entryFiles(m).reduce((a, f) => a + (f.size || 0), 0);
// Mesin offline-nya benar-benar bisa jalan? Chat + vision/omni (llama-server
// --mmproj) jalan; Piper/Kokoro/Whisper/SD/Wan belum -> tidak boleh dipilih.
function entryEngineReady(m) {
  if (!m) return false;
  if (typeof m.engineReady === 'boolean') return m.engineReady;
  return ['chat', 'i2t', 'omni'].includes(m.category || 'chat');
}
// Lengkap hanya bila SEMUA file paket ada dengan ukuran katalog.
function packageState(m) {
  const files = entryFiles(m).map(f => {
    const d = (S.downloaded || []).find(x => x.file === f.file);
    return { ...f, present: !!d, ok: !!d && (!f.size || d.size === f.size) };
  });
  const okCount = files.filter(f => f.ok).length;
  return { files, okCount, fileCount: files.length,
    complete: files.length > 0 && okCount === files.length,
    anyPresent: files.some(f => f.present) };
}
const isCompanion = d => {
  if (d.companion || d.mmprojOnly) return true;
  const e = catalogEntry(d.file);
  return !!(e && (e.mmprojOnly || e.badge === 'Wajib pasangan'
    || entryFiles(e).some(f => f.file === d.file && f.role !== 'model')));
};
// Model offline terdownload yang relevan untuk kategori itu.
function localOptions(cat) {
  const idn = lang === 'id';
  const dl = (S.downloaded || []).filter(d => !isCompanion(d));
  // Opsi dari file terdownload + status paket/mesin katalognya.
  const opt = d => {
    const e = catalogEntry(d.file);
    const ready = e ? entryEngineReady(e) : true; // impor GGUF: chat jalan
    const complete = e ? packageState(e).complete : true;
    const disabled = !ready || !complete;
    return { value: d.file, name: (e?.name || d.name).replace(/ Q4_K_M| TQ2_0/g, ''),
      sub: fmtSize(e ? entrySize(e) : d.size),
      badge: !ready ? (idn ? 'mesin belum ada — tidak bisa dipilih' : 'engine not bundled — cannot select')
        : !complete ? (idn ? 'paket belum lengkap' : 'package incomplete') : '',
      disabled, engineDead: !ready, incomplete: ready && !complete,
      fit: disabled ? 'no' : 'yes' };
  };
  // TTS Local yang berfungsi = suara perangkat (SAPI/Windows). Model unduhan
  // Piper/Kokoro yang mesinnya belum jalan TIDAK ditampilkan sebagai pilihan
  // di pemilih (tetap ada di Kelola Model, terlipat + berlabel jujur, bisa
  // dihapus); hanya model TTS yang mesinnya benar-benar jalan yang muncul.
  if (cat === 'tts') return [{ value: '', name: idn ? 'Suara Windows' : 'Windows voice',
      sub: idn ? 'suara perangkat, offline, jalan sekarang' : 'device voice, offline, works now', fit: 'yes' },
    ...dl.filter(d => d.category === 'tts').map(opt).filter(o => !o.disabled)];
  if (cat === 'chat') return dl.filter(d => !d.category || ['chat', 'i2t', 'omni'].includes(d.category)).map(opt);
  if (cat === 'i2t' || cat === 'v2t') {
    const vision = dl.filter(d => { const e = catalogEntry(d.file); return e && e.mmproj; }).map(opt);
    const whisper = cat === 'v2t' ? dl.filter(d => d.category === 'v2t').map(opt) : [];
    return [...vision, ...whisper];
  }
  if (cat === 't2i' || cat === 'i2i')
    return dl.filter(d => d.category === 't2i' || d.category === 'i2i').map(opt);
  if (cat === 't2v') return dl.filter(d => d.category === 't2v').map(opt);
  return [];
}
function catLocalFile(cat) {
  const opts = localOptions(cat).filter(o => !o.disabled);
  const saved = S.settings.strings['cat_local_' + cat];
  if (saved !== undefined && opts.some(o => o.value === saved)) return saved;
  if (cat === 'tts') return '';
  const legacy = S.settings.strings.local_model;
  if (legacy && opts.some(o => o.value === legacy)) return legacy;
  return opts.length ? opts[0].value : '';
}
const localOptName = cat => (localOptions(cat).find(o => o.value === catLocalFile(cat)) || {}).name || '—';
const provNeedsKey = p => !!p.base && !/(localhost|127\.|192\.168\.|10\.|172\.(1[6-9]|2\d|3[01])\.)/.test(p.base);
// Kecocokan model Cloud dengan kategori: 'yes' terbukti bisa, 'no' terbukti
// tidak bisa, 'unknown' model custom yang tidak dikenal (tidak diganggu —
// user yang tahu endpoint-nya). Hanya 'no' yang memicu ganti/tawaran model.
const VISION_YES = /(gpt-4o|gpt-4\.1|gpt-5|chatgpt-4o|\bo[134]\b|o[134]-|claude|gemini|qwen[^ ]*-?vl|qwen2\.5-omni|omni|llava|pixtral|minicpm-(o|v)|llama-3\.2[^ ]*vision|llama-4|vision|multimodal|-vl\b|glm-4v|internvl|molmo|phi-3\.5-vision|phi-4-multimodal|deepseek-vl|kimi-vl|grok-4|grok-[^ ]*vision|gemma-?3)/;
const VISION_NO = /(deepseek-(chat|reasoner|v3|r1)|llama-?3(\.|-|$)|llama-?2|mistral-(7b|medium|large)|mixtral|codestral|qwen-?2\.5|qwen3|gemma-?2|phi-[34]|gpt-3\.5|command-r|sonar|grok-[23]\b|dall-e|flux|stable-diffusion|gpt-image|imagen|whisper|embedding)/;
const NONCHAT_MODEL = /(flux|stable-diffusion|sd-?turbo|sdxl|dall-e|gpt-image|imagen|seedream|recraft|ideogram|qwen-image|-image\b|kling|wan2|veo-|sora|runway|tts|kokoro|piper|whisper|embedding|rerank)/;
const IMAGE_YES = /(flux|stable-diffusion|sd-?turbo|sdxl|dall-e|gpt-image|imagen|image|img|seedream|recraft|ideogram|hidream|kontext|photon)/;
const IMAGE_NO = /(claude|llama|deepseek|mistral|qwen|gpt-4o|gpt-4\.1|gpt-5|gemini|command|sonar)/;
// Kemampuan provider (caps preset): pemilih Cloud per kategori HANYA
// menampilkan provider yang mampu kategori itu. Nama bebas tidak mengubah
// kind/caps. Entri lama tanpa kind/caps ditebak dari secret/base.
const KIND_CAPS = {
  openrouter: ['chat', 'i2t', 'v2t', 't2i', 'i2i'], openai: ['chat', 'i2t', 'v2t', 't2i', 'i2i', 'tts'],
  groq: ['chat'], deepseek: ['chat'], together: ['chat', 't2i'],
  ollama: ['chat', 'i2t', 'v2t'], lmstudio: ['chat', 'i2t', 'v2t'],
  custom: ['chat', 'i2t', 'v2t', 'tts'], gemini: ['chat', 'i2t', 'v2t', 'tts', 't2v'],
  claude: ['chat', 'i2t', 'v2t'], elevenlabs: ['tts'],
  huggingface: ['chat', 'tts', 't2i', 'i2i', 't2v'], fal: ['t2i', 'i2i', 't2v'],
  stability: ['t2i'], replicate: ['t2i', 'i2i', 't2v'], pollinations: ['t2v'],
};
function provKind(p) {
  if (!p) return 'custom';
  if (KIND_CAPS[p.kind]) return p.kind;
  const preset = (S?.providerPresets || []).find(x => x.secret && x.secret === p.secret);
  if (preset?.kind) return preset.kind;
  const base = String(p.base || '').toLowerCase(), name = String(p.name || '').toLowerCase();
  if (base.includes('openrouter.ai') || p.secret === 'apikey_0') return 'openrouter';
  if (base.includes('api.openai.com') || p.secret === 'apikey_1') return 'openai';
  if (base.includes('api.groq.com') || p.secret === 'apikey_2') return 'groq';
  if (base.includes('api.deepseek.com') || p.secret === 'apikey_3') return 'deepseek';
  if (base.includes('api.together') || p.secret === 'apikey_4') return 'together';
  if (base.includes('generativelanguage.googleapis.com')) return 'gemini';
  if (base.includes('api.anthropic.com') || name === 'claude') return 'claude';
  if (base.includes('api.elevenlabs.io')) return 'elevenlabs';
  if (base.includes('huggingface.co')) return 'huggingface';
  if (base.includes('fal.run')) return 'fal';
  if (base.includes('api.stability.ai')) return 'stability';
  if (base.includes('api.replicate.com')) return 'replicate';
  if (base.includes('pollinations.ai')) return 'pollinations';
  if (/:11434\b/.test(base) || p.secret === 'apikey_5' || name.startsWith('ollama')) return 'ollama';
  if (/:1234\b/.test(base) || p.secret === 'apikey_6' || name.startsWith('lm studio')) return 'lmstudio';
  return 'custom';
}
function provCaps(p) {
  const caps = Array.isArray(p?.caps) ? p.caps.filter(c => CAT_KEYS.includes(c)) : [];
  return caps.length ? caps : (KIND_CAPS[provKind(p)] || KIND_CAPS.custom);
}
const provPreset = p => (S?.providerPresets || []).find(x => x.kind === provKind(p)) || null;
// Nama bebas entri provider untuk provider media tetap (gambar/video):
// bila user menambah preset-nya dan mengganti nama, nama itu yang tampil.
const mediaProvName = p => (providers().find(x => provKind(x) === (p.kind || p.id)) || {}).name || p.name;
function providerFit(cat, p) {
  const model = String(p.model || '').toLowerCase(), base = String(p.base || '').toLowerCase();
  if (!provCaps(p).includes(cat)) return 'no';
  if (!base) return 'no';
  if (cat === 'tts') return 'yes'; // kind-nya memang TTS (caps)
  if (!model) return 'no';
  if (cat === 'chat') return NONCHAT_MODEL.test(model) ? 'no' : 'yes';
  // i2t / v2t butuh vision: model teks-saja yang dikenal tidak ditampilkan.
  if (VISION_YES.test(model)) return 'yes';
  if (VISION_NO.test(model)) return 'no';
  return 'unknown';
}
function imageProvFit(cat, p) {
  if (cat === 'i2i' && p.edit === false) return 'no'; // provider ini tidak bisa edit di aplikasi
  const model = String(imgModelVal(p) || '').toLowerCase();
  if (!model) return 'no';
  if (p.id === 'huggingface') return /^[\w.-]+\/[\w.-]+/.test(model) ? 'yes' : 'unknown';
  if (IMAGE_YES.test(model)) return 'yes';
  if (IMAGE_NO.test(model)) return 'no';
  return 'unknown';
}
const vidModelVal = p => S.settings.strings['media_vid_model_' + p.id]
  || (p.id === 'fal' ? S.settings.strings.media_fal_endpoint : '') || p.model || '';
function videoProvFit(p) {
  const model = String(vidModelVal(p) || '').toLowerCase();
  if (p.id === 'custom') return 'unknown'; // tetap tampil; badge bila endpoint belum diisi
  if (!model) return 'no';
  if (p.id === 'fal') {
    if (/(text-to-video|image-to-video)/.test(model)) return 'yes';
    if (/(flux|text-to-image|image-to-image|stable-diffusion)/.test(model)) return 'no';
    return 'unknown';
  }
  if (p.id === 'gemini') return /(gemini-omni|veo)/.test(model) ? 'yes' : 'no';
  if (p.id === 'huggingface' || p.id === 'replicate') return /^[\w.-]+\/[\w.-]+/.test(model) ? 'yes' : 'unknown';
  return 'unknown';
}
const ttsModelVal = p => {
  const kind = provKind(p);
  return S.settings.strings['tts_model_' + kind] || S.ttsDefaults?.[kind]?.model || p.model || '';
};
const ttsVoiceVal = p => {
  const kind = provKind(p);
  return S.settings.strings['tts_voice_' + kind] || S.ttsDefaults?.[kind]?.voice || '';
};
// Pilihan Cloud per kategori: hanya yang mampu (caps + model cocok).
// Gambar/video dari daftar provider media; kategori lain dari entri Provider.
function cloudOptions(cat) {
  if (cat === 't2i' || cat === 'i2i')
    return (S.imageProviders || [])
      .map(p => ({ value: p.id, name: mediaProvName(p), sub: imgModelVal(p),
        keyMissing: !S.hasKeys[p.secret], fit: imageProvFit(cat, p), note: p.note }))
      .filter(o => o.fit !== 'no');
  if (cat === 't2v')
    return (S.videoProviders || [{ id: 'fal', kind: 'fal', name: 'fal.ai', secret: 'fal_apikey', model: '' }])
      .map(p => ({ value: p.id, name: mediaProvName(p), sub: vidModelVal(p),
        keyMissing: p.id === 'custom' ? !S.settings.strings.media_vid_base_custom : !S.hasKeys[p.secret],
        fit: videoProvFit(p), note: p.note }))
      .filter(o => o.fit !== 'no');
  return providers()
    .map(p => ({ value: p.id, name: p.name,
      sub: cat === 'tts' ? ttsModelVal(p) : (p.model || '—'),
      keyMissing: provNeedsKey(p) && !S.hasKeys[p.secret], fit: providerFit(cat, p),
      note: provPreset(p)?.[lang === 'id' ? 'note' : 'noteEn'] || provPreset(p)?.note || '' }))
    .filter(o => o.fit !== 'no');
}
function catCloudId(cat) {
  const opts = cloudOptions(cat);
  const saved = S.settings.strings['cat_cloud_' + cat];
  if (saved && opts.some(o => o.value === saved)) return saved;
  if (cat === 't2i' || cat === 'i2i') {
    const cur = S.settings.strings.media_image_provider;
    return opts.some(o => o.value === cur) ? cur : (opts[0]?.value || '');
  }
  if (cat === 't2v') {
    const cur = S.settings.strings.media_video_provider || 'fal';
    return opts.some(o => o.value === cur) ? cur : (opts[0]?.value || '');
  }
  const act = activeProv();
  return (act && opts.some(o => o.value === act.id)) ? act.id : (opts[0]?.value || '');
}
const cloudOpt = cat => cloudOptions(cat).find(o => o.value === catCloudId(cat)) || null;
function catChoiceLabel(cat) {
  if (!S) return '';
  if (catSource(cat) === 'local') {
    const opts = localOptions(cat);
    return 'Local · ' + (opts.length ? localOptName(cat) : (lang === 'id' ? 'belum ada model' : 'no model yet'));
  }
  const o = cloudOpt(cat);
  return 'Cloud · ' + (o ? o.name + (o.sub ? ' · ' + o.sub : '') : (lang === 'id' ? 'belum ada provider' : 'no provider yet'));
}
function setCatChoice(cat, source, value) {
  // Model yang mesinnya belum jalan / paketnya belum lengkap tidak boleh
  // dipilih aktif — tolak di sini juga, bukan cuma tombolnya dimatikan.
  if (source === 'local' && value) {
    const o = localOptions(cat).find(x => x.value === value);
    const e = catalogEntry(value);
    if ((o && o.disabled) || (e && !entryEngineReady(e))) {
      const idn = lang === 'id';
      $('status').textContent = idn
        ? `${e?.name || value} belum bisa dipilih: mesin Local-nya belum terpasang di Windows v1.8.5. `
          + (cat === 'tts' ? 'Pakai Suara Windows (Local) atau Cloud.'
            : cat === 'v2t' ? 'Pakai vision Local/Cloud dari frame video.'
            : 'Pakai Cloud di pemilih model.')
        : `${e?.name || value} cannot be selected yet: its Local engine is not bundled on Windows v1.8.5. `
          + (cat === 'tts' ? 'Use the Windows voice (Local) or Cloud.' : 'Use Cloud in the model picker.');
      return false;
    }
    if (e && !packageState(e).complete) {
      $('status').textContent = lang === 'id'
        ? `Paket ${e.name} belum lengkap — Download sisanya dulu di Kelola Model.`
        : `${e.name} package is incomplete — download the rest in Manage Models first.`;
      return false;
    }
  }
  S.settings.strings['cat_source_' + cat] = source;
  if (source === 'cloud') S.settings.strings['cat_cloud_' + cat] = value;
  else S.settings.strings['cat_local_' + cat] = value;
  // Sinkron warisan: kategori Chat tetap menggerakkan mode/provider/model lama.
  if (cat === 'chat') {
    S.settings.ints.mode = source === 'local' ? 1 : 0;
    if (source === 'local') S.settings.strings.local_model = value;
    else S.settings.strings.active_provider = value;
  }
  if ((cat === 't2i' || cat === 'i2i') && source === 'cloud')
    S.settings.strings.media_image_provider = value;
  if (cat === 't2v' && source === 'cloud')
    S.settings.strings.media_video_provider = value;
  persistSettings(); renderAll(); renderComposerMode();
  return true;
}
// ---------- model tidak cocok kategori: ganti / tawarkan yang cocok ----------
// Pilihan warisan/default (user belum memilih sendiri untuk kategori ini) atau
// pilihan lama yang sudah tidak ada: langsung diganti ke model cocok, tapi
// TERLIHAT — chip berubah + bar di atas composer + tombol Kembalikan.
// Pilihan eksplisit user yang tidak cocok tidak dioverride: ditawari tombol
// Pakai model cocoknya. Tidak ada kandidat: bar jujur + jalan ke pemilih.
const optLabel = (source, o) => (source === 'cloud' ? 'Cloud' : 'Local') + ' · ' + o.name
  + (source === 'cloud' && o.sub ? ' · ' + o.sub : '');
const optShort = (source, o) => (source === 'cloud' ? 'Cloud' : 'Local') + ' · ' + o.name;
function catFit(cat) {
  const source = catSource(cat);
  const opts = source === 'cloud' ? cloudOptions(cat) : localOptions(cat);
  const savedVal = S.settings.strings[(source === 'cloud' ? 'cat_cloud_' : 'cat_local_') + cat];
  const explicitSource = ['cloud', 'local'].includes(S.settings.strings['cat_source_' + cat]);
  const value = source === 'cloud' ? catCloudId(cat) : catLocalFile(cat);
  const cur = opts.find(o => o.value === value && !o.disabled);
  // Pilihan tersimpan sudah tidak ada (provider/model dihapus) = stale.
  // Tersimpan tapi tidak mampu kategori ini (caps/model) = fit: providernya
  // tidak ditampilkan di pemilih Cloud kategori ini, pilihan eksplisit
  // ditawari pengganti, warisan diganti terlihat.
  const savedExists = savedVal !== undefined && (source === 'cloud'
    ? providers().some(x => x.id === savedVal)
      || (S.imageProviders || []).some(x => x.id === savedVal)
      || (S.videoProviders || []).some(x => x.id === savedVal)
    : !!catalogEntry(savedVal) || (S.downloaded || []).some(d => d.file === savedVal));
  const savedBad = savedVal !== undefined && !opts.some(o => o.value === savedVal && !o.disabled);
  const stale = savedBad && !savedExists;
  const incapable = savedBad && savedExists && source === 'cloud';
  // Warisan (belum memilih untuk kategori ini): provider aktif/media lama
  // yang tidak mampu kategori ini memicu ganti terlihat, bukan fallback diam.
  const inherited = source === 'cloud' && savedVal === undefined
    ? (cat === 't2i' || cat === 'i2i' ? S.settings.strings.media_image_provider
      : cat === 't2v' ? (S.settings.strings.media_video_provider || 'fal')
      : activeProv()?.id)
    : undefined;
  const inheritedBad = !!inherited && !opts.some(o => o.value === inherited && !o.disabled)
    && (providers().some(x => x.id === inherited)
      || (S.imageProviders || []).some(x => x.id === inherited)
      || (S.videoProviders || []).some(x => x.id === inherited));
  // Tersimpan aktif tapi mesinnya belum jalan / paket belum lengkap:
  // wajib dialihkan otomatis ke jalur berfungsi, dengan pemberitahuan.
  const savedOpt = source === 'local' && savedVal !== undefined
    ? opts.find(o => o.value === savedVal) : null;
  // Cek juga langsung ke katalog: model mesin-mati yang sudah tidak
  // ditampilkan di pemilih (mis. Piper/Kokoro TTS) tetap harus dialihkan
  // terlihat bila terlanjur tersimpan aktif, bukan diam-diam jatuh.
  const savedEntry = source === 'local' && savedVal ? catalogEntry(savedVal) : null;
  const engineDead = !!((savedOpt && savedOpt.engineDead)
    || (savedEntry && !entryEngineReady(savedEntry)));
  const incomplete = !!((savedOpt && savedOpt.incomplete)
    || (savedEntry && entryEngineReady(savedEntry) && !packageState(savedEntry).complete));
  let reason = '';
  if (engineDead) reason = 'engine';
  else if (incomplete) reason = 'incomplete';
  else if (stale) reason = 'stale';
  else if (incapable || inheritedBad) reason = 'fit';
  else if (!cur) reason = 'none';
  else if (cur.fit === 'no') reason = 'fit';
  else if (cur.keyMissing) reason = 'key';
  const fromValue = (stale || incapable) ? savedVal : inheritedBad ? inherited : value;
  const badProv = (incapable || inheritedBad)
    ? providers().find(x => x.id === fromValue)
      || (S.imageProviders || []).find(x => x.id === fromValue)
      || (S.videoProviders || []).find(x => x.id === fromValue) : null;
  const fromLabel = savedOpt
    ? optLabel(source, savedOpt)
    : savedEntry && (engineDead || incomplete)
    ? 'Local · ' + savedEntry.name
    : badProv
    ? 'Cloud · ' + (badProv.name || fromValue) + (badProv.model ? ' · ' + badProv.model : '')
    : stale
    ? (source === 'cloud' ? 'Cloud' : 'Local') + ' · ' + ((catalogEntry(savedVal) || {}).name || savedVal || '—')
    : (cur ? optLabel(source, cur) : (source === 'cloud' ? 'Cloud' : 'Local'));
  const candidates = [];
  for (const src of ['cloud', 'local']) {
    const list = src === 'cloud' ? cloudOptions(cat) : localOptions(cat);
    for (const o of list) {
      if (o.disabled || o.fit === 'no' || o.keyMissing) continue;
      if (src === source && o.value === value && !stale && !incapable && !inheritedBad
        && !engineDead && !incomplete) continue; // yang sekarang (kecuali yang sekarang mesin-mati: jalur berfungsi bawaan tetap kandidat)
      candidates.push({ source: src, value: o.value, fit: o.fit || 'unknown',
        label: optLabel(src, o), short: optShort(src, o) });
    }
  }
  // Terbukti cocok dulu, lalu sumber yang sama (tidak pindah Cloud/Local
  // kalau di sumber yang sama ada yang cocok).
  candidates.sort((a, b) => (a.fit === 'yes' ? 0 : 1) - (b.fit === 'yes' ? 0 : 1)
    || (a.source === source ? 0 : 1) - (b.source === source ? 0 : 1));
  return { ok: !reason, cat, source, value, fromValue, fromLabel, reason, stale,
    explicit: explicitSource && savedVal !== undefined && !stale,
    engineDead, incomplete,
    candidate: candidates[0] || null, candidates };
}
function ensureCatFit(cat) {
  if (!S || !CAT_KEYS.includes(cat)) return null;
  const f = catFit(cat);
  const dismissKey = cat + '|' + f.source + '|' + f.fromValue + '|'
    + (f.candidate ? f.candidate.source + ':' + f.candidate.value : 'none');
  if (f.ok || fitDismissed.has(dismissKey)) {
    // Pemberitahuan pengalihan tetap tampil sampai ditutup user.
    if (fitNotice && fitNotice.cat === cat && fitNotice.kind !== 'switched') fitNotice = null;
    renderFitBar(); return f;
  }
  let cand = f.candidate;
  // Mesin belum jalan / paket belum lengkap: alihkan otomatis walau pilihan
  // lama eksplisit; tanpa kandidat pun pindah ke jalur berfungsi bawaan
  // (TTS: Suara Windows; gambar/video: Cloud; sisanya Cloud pertama).
  if ((f.reason === 'engine' || f.reason === 'incomplete') && !cand) {
    if (cat === 'tts') cand = { source: 'local', value: '', fit: 'yes',
      label: 'Local · ' + (lang === 'id' ? 'Suara Windows' : 'Windows voice'),
      short: 'Local · ' + (lang === 'id' ? 'Suara Windows' : 'Windows voice') };
    else {
      const cloud = cloudOptions(cat).find(o => o.fit !== 'no');
      if (cloud) cand = { source: 'cloud', value: cloud.value, fit: cloud.fit || 'unknown',
        label: optLabel('cloud', cloud), short: optShort('cloud', cloud) };
    }
  }
  if (cand && ((f.reason === 'engine' || f.reason === 'incomplete')
      || (cand.fit === 'yes' && (!f.explicit || f.stale)))) {
    const from = { source: f.source, value: f.fromValue };
    setCatChoice(cat, cand.source, cand.value); // chip + ringkasan composer ikut berubah
    fitNotice = { cat, kind: 'switched', reason: f.reason, from, fromLabel: f.fromLabel,
      to: { source: cand.source, value: cand.value }, toLabel: cand.label,
      restorable: !f.stale && f.reason !== 'none' && f.reason !== 'engine' && f.reason !== 'incomplete' };
    $('status').textContent = (lang === 'id' ? 'Diganti ke ' : 'Switched to ') + cand.label;
  } else {
    fitNotice = { cat, kind: 'offer', reason: f.reason, fromLabel: f.fromLabel,
      from: { source: f.source, value: f.fromValue }, candidate: cand };
  }
  renderFitBar();
  return f;
}
// Model belum-jalan yang terlanjur tersimpan aktif di kategori mana pun
// dialihkan otomatis ke jalur berfungsi; pemberitahuannya tampil di bar
// kategori itu + ringkasan di status. Mengembalikan daftar pengalihan.
function redirectEngineDeadLocals() {
  if (!S) return [];
  const switched = [];
  for (const cat of CAT_KEYS) {
    if (catSource(cat) !== 'local') continue;
    const saved = S.settings.strings['cat_local_' + cat];
    if (saved === undefined || saved === '') continue;
    const o = localOptions(cat).find(x => x.value === saved);
    const e = catalogEntry(saved);
    if (!((o && o.disabled) || (e && !entryEngineReady(e)))) continue;
    ensureCatFit(cat);
    if (fitNotice && fitNotice.cat === cat && fitNotice.kind === 'switched') {
      switched.push({ cat, fromLabel: fitNotice.fromLabel, toLabel: fitNotice.toLabel });
      if (cat !== composerMode) { pendingFitNotices[cat] = fitNotice; fitNotice = null; }
    }
  }
  if (switched.length) {
    $('status').textContent = (lang === 'id'
      ? 'Model Local yang mesinnya belum jalan dialihkan: '
      : 'Local models whose engine is not bundled were redirected: ')
      + switched.map(x => `${catName(x.cat)} → ${x.toLabel}`).join(' · ');
  }
  renderFitBar();
  return switched;
}
const pendingFitNotices = {}; // pemberitahuan pengalihan per kategori
function renderFitBar() {
  const bar = $('fitBar'); if (!bar) return;
  if (!fitNotice || fitNotice.cat !== composerMode) { bar.classList.add('hidden'); bar.innerHTML = ''; return; }
  const idn = lang === 'id', n = fitNotice, name = catName(n.cat);
  const why = n.reason === 'engine' ? (idn ? `${n.fromLabel} — mesin Local-nya belum terpasang, belum bisa dipakai` : `${n.fromLabel} — its Local engine is not bundled yet, cannot be used`)
    : n.reason === 'incomplete' ? (idn ? `${n.fromLabel} — paketnya belum lengkap` : `${n.fromLabel} — its package is incomplete`)
    : n.reason === 'stale' ? (idn ? 'Model lama tidak ada lagi' : 'The previous model is gone')
    : n.reason === 'key' ? `${n.fromLabel} — ${idn ? 'key belum ada' : 'no key yet'}`
    : n.reason === 'none' ? (idn ? `Belum ada model cocok untuk ${name}` : `No suitable model for ${name} yet`)
    : (idn ? `${n.fromLabel} tidak bisa ${name}` : `${n.fromLabel} can't do ${name}`);
  let html;
  if (n.kind === 'switched') {
    html = `<span class="fitDot ok">●</span><span class="fitText">${esc(why)} — ${idn ? 'diganti ke' : 'switched to'} <b>${esc(n.toLabel)}</b>.</span>
      <span style="flex:1"></span>
      ${n.restorable ? `<button data-fitact="undo">${idn ? 'Kembalikan' : 'Undo'}</button>` : ''}
      <button data-fitact="close" title="${idn ? 'Tutup' : 'Close'}">✕</button>`;
  } else if (n.candidate) {
    html = `<span class="fitDot">●</span><span class="fitText">${esc(why)}.</span>
      <span style="flex:1"></span>
      <button class="fitUse" data-fitact="use">${idn ? 'Pakai' : 'Use'} ${esc(n.candidate.short)}</button>
      <button data-fitact="pick">${idn ? 'Pilih lain' : 'Choose another'}</button>
      <button data-fitact="close" title="${idn ? 'Tetap pakai yang sekarang' : 'Keep current'}">✕</button>`;
  } else {
    html = `<span class="fitDot">●</span><span class="fitText">${esc(why)}.</span>
      <span style="flex:1"></span>
      <button class="fitUse" data-fitact="pick">${idn ? 'Pilih model' : 'Choose a model'}</button>
      <button data-fitact="close" title="${idn ? 'Tutup' : 'Close'}">✕</button>`;
  }
  bar.innerHTML = html;
  bar.classList.remove('hidden');
  bar.querySelectorAll('[data-fitact]').forEach(b => b.onclick = () => fitBarAction(b.dataset.fitact));
}
function fitBarAction(act) {
  const n = fitNotice; if (!n) return;
  const idn = lang === 'id';
  if (act === 'use' && n.candidate) {
    const from = n.from, fromLabel = n.fromLabel, cand = n.candidate;
    setCatChoice(n.cat, cand.source, cand.value);
    fitNotice = { cat: n.cat, kind: 'switched', reason: n.reason, from, fromLabel,
      to: { source: cand.source, value: cand.value }, toLabel: cand.label,
      restorable: n.reason !== 'none' && n.reason !== 'stale' };
    $('status').textContent = (idn ? 'Diganti ke ' : 'Switched to ') + cand.label;
    renderComposerMode(); return;
  }
  if (act === 'undo') {
    fitDismissed.add(n.cat + '|' + n.from.source + '|' + n.from.value + '|'
      + (n.to ? n.to.source + ':' + n.to.value : 'none')); // jangan ditawari lagi sesi ini
    setCatChoice(n.cat, n.from.source, n.from.value);
    fitNotice = null; renderComposerMode(); focusInput(); return;
  }
  if (act === 'pick') { renderModeMenu(); $('modeMenu').classList.remove('hidden'); return; }
  // close: tetap pakai yang sekarang, jangan nagging lagi sesi ini.
  if (n.kind === 'offer') fitDismissed.add(n.cat + '|' + n.from.source + '|' + n.from.value + '|'
    + (n.candidate ? n.candidate.source + ':' + n.candidate.value : 'none'));
  fitNotice = null; renderFitBar(); focusInput();
}
// Blok pemilih ringkas: dua kolom Cloud | Local. Dipakai chip mode (menu)
// dan tiap kategori di Kelola Model.
// Baris katalog Local kategori itu yang belum terdownload lengkap: tetap
// tampil di pemilih (jalur Local tidak disembunyikan), klik mengarah ke
// download-nya di Kelola Model, statusnya jujur di baris itu sendiri.
function localCatalogRows(cat) {
  const idn = lang === 'id';
  if (cat === 'chat') return []; // katalog chat banyak: cukup baris Download
  // TTS: model unduhan Piper/Kokoro mesinnya belum jalan, jadi tidak
  // dipajang di pemilih sebagai pilihan Local; Local TTS = suara perangkat
  // yang berfungsi. Katalog unduhannya tetap di Kelola Model (terlipat,
  // berlabel belum bisa dipakai + peringatan sebelum download).
  if (cat === 'tts') return [];
  const entries = (S.extraCatalog || []).filter(m =>
    m.category === cat || (m.also || []).includes(cat));
  const downloadedPrimary = new Set(localOptions(cat).map(o => o.value));
  return entries.filter(m => !downloadedPrimary.has(m.file)).map(m => {
    const st = packageState(m), ready = entryEngineReady(m);
    return { name: m.name, sub: `${fmtSize(entrySize(m))} · RAM ${m.minRamGb} GB`,
      badge: st.anyPresent
        ? (idn ? `sebagian ${st.okCount}/${st.fileCount} file — download sisanya` : `partial ${st.okCount}/${st.fileCount} files — download the rest`)
        : ready ? (idn ? 'belum didownload' : 'not downloaded')
        : (idn ? 'belum didownload · mesin belum ada' : 'not downloaded · engine not bundled') };
  });
}
function srcPickHtml(cat, inPanel) {
  const idn = lang === 'id', src = catSource(cat);
  // Cloud DAN Local selalu tampil di semua kategori, walau API key kosong,
  // model local belum didownload, atau mesinnya belum siap.
  const row = (source, o, selected) => {
    // Baris Local yang belum bisa dipakai (mesin belum ada / paket belum
    // lengkap) tidak dimatikan diam-diam: klik mengarah ke Kelola Model
    // kategori itu, badge-nya menjelaskan status jujurnya.
    if (source === 'local' && o.disabled)
      return `<button class="srcRow srcGo" data-gomodels="${cat}" aria-pressed="false"
        title="${esc(o.badge || '')}">
        <span class="srcDot">○</span>
        <span class="srcMain"><b>${esc(o.name)}</b>${o.sub ? `<small>${esc(o.sub)}</small>` : ''}</span>
        ${o.badge ? `<span class="srcBadge warn">${esc(o.badge)}</span>` : ''}</button>`;
    const pickBtn = `<button class="srcRow${selected ? ' on' : ''}" data-pick="${cat}|${source}|${esc(o.value)}"
      aria-pressed="${selected}" ${o.note ? `title="${esc(o.note)}"` : ''}>
      <span class="srcDot">${selected ? '●' : '○'}</span>
      <span class="srcMain"><b>${esc(o.name)}</b>${o.sub ? `<small>${esc(o.sub)}</small>` : ''}</span>
      ${o.badge ? `<span class="srcBadge">${esc(o.badge)}</span>` : ''}
      ${o.keyMissing ? `<span class="srcBadge warn">${idn ? 'key belum ada' : 'no key'}</span>` : ''}</button>`;
    // Tombol Sample per provider/model Cloud: generate prompt sample
    // kategori itu (frasa TTS hanya untuk Text to Speech), setelah
    // konfirmasi biaya/kuota (lihat sampleCloud).
    if (source !== 'cloud') return pickBtn;
    return `<div class="srcRowWrap">${pickBtn}<button class="srcSample" data-samplecloud="${cat}|${esc(o.value)}"
      title="${esc(idn ? 'Sample ' + catName(cat) + ': “' + samplePrompt(cat) + '” dengan provider ini (konfirmasi biaya/kuota dulu)'
                       : catName(cat) + ' sample: “' + samplePrompt(cat) + '” with this provider (cost/quota confirmation first)')}">▶ Sample</button></div>`;
  };
  const goRow = (name, sub, badge) => `<button class="srcRow srcGo" data-gomodels="${cat}">
      <span class="srcDot">○</span>
      <span class="srcMain"><b>${esc(name)}</b>${sub ? `<small>${esc(sub)}</small>` : ''}</span>
      ${badge ? `<span class="srcBadge warn">${esc(badge)}</span>` : ''}</button>`;
  const cloud = cloudOptions(cat), local = localOptions(cat);
  const catalogRows = localCatalogRows(cat);
  const cloudEmpty = !cloud.length
    ? `<button class="srcRow srcGo" data-goprov="${cat}">${idn ? '+ Tambah provider' : '+ Add provider'}</button>` : '';
  const cloudKey = cloud.some(o => o.keyMissing)
    ? `<button class="srcRow srcGo" data-goprov="${cat}">${idn ? 'Isi API key di Provider →' : 'Add API key in Provider →'}</button>` : '';
  // Jalur download Local selalu ada: baris katalog per model, atau baris
  // Download umum (Chat / katalog kosong).
  const localGo = catalogRows.map(r => goRow(r.name, r.sub, r.badge)).join('')
    + (cat === 'chat' || (!local.length && !catalogRows.length)
      ? goRow(idn ? 'Download di Kelola Model →' : 'Download in Manage Models →',
          idn ? 'model Local kategori ini' : 'Local models for this category',
          local.length ? '' : (idn ? 'belum didownload' : 'not downloaded'))
      : '');
  return `<div class="srcPick">
    <div class="srcCol"><div class="srcHead${src === 'cloud' ? ' on' : ''}">Cloud</div>
      ${cloud.map(o => row('cloud', o, src === 'cloud' && o.value === catCloudId(cat))).join('')}${cloudEmpty}${cloudKey}</div>
    <div class="srcCol"><div class="srcHead${src === 'local' ? ' on' : ''}">Local</div>
      ${local.map(o => row('local', o, src === 'local' && o.value === catLocalFile(cat))).join('')}${localGo}</div>
  </div>`;
}
// Sample Cloud per provider/model: prompt sample SESUAI KATEGORI
// (samplePrompt; frasa "hai aku…" hanya Text to Speech). Wajib konfirmasi
// biaya/kuota dulu (sample bisa berbayar
// atau makan free tier terbatas — tidak ada yang gratis tanpa batas),
// termasuk TTS Cloud. Server LAN (Ollama/LM Studio) tanpa biaya API.
async function sampleCloud(cat, value) {
  const idn = lang === 'id';
  const o = cloudOptions(cat).find(x => x.value === value);
  if (!o) return;
  $('modeMenu').classList.add('hidden');
  if (o.keyMissing) {
    $('status').textContent = idn
      ? `Sample ${o.name}: API key/endpoint belum diisi — isi dulu di menu Provider.`
      : `Sample ${o.name}: API key/endpoint missing — add it in Provider first.`;
    provEditId = ''; provDraft = {};
    if (['t2i', 'i2i', 't2v'].includes(cat)) provExtra.media = true;
    openPanel('settings'); return;
  }
  const lan = /ollama|lm studio/i.test(o.name) && cat !== 't2i' && cat !== 't2v';
  const prompt = samplePrompt(cat);
  const needAttach = (cat === 'i2i' || cat === 'i2t') && attach?.kind !== 'photo'
    ? (idn ? '\n\nKamu akan diminta memilih gambar sumber dulu.' : '\n\nYou will be asked to pick a source image first.')
    : cat === 'v2t' && attach?.kind !== 'video'
    ? (idn ? '\n\nKamu akan diminta memilih file video dulu.' : '\n\nYou will be asked to pick a video file first.') : '';
  const ok = await askConfirm(idn
    ? `Sample ${catName(cat)} lewat ${o.name}${o.sub ? ' · ' + o.sub : ''} dengan prompt sample:\n“${prompt}”\n\n`
      + (lan ? 'Server LAN milikmu: tanpa biaya API, tapi memakai PC server itu. Lanjut?'
             : 'Generate ini memakai API key/saldo/kuota provider itu dan bisa berbayar; free tier (bila ada) terbatas, bukan gratis tanpa batas. Lanjut?')
      + needAttach + (o.note ? '\n\n' + o.note : '')
    : `Sample ${catName(cat)} via ${o.name}${o.sub ? ' · ' + o.sub : ''} with the sample prompt:\n“${prompt}”\n\n`
      + (lan ? 'Your LAN server: no API cost, but it uses that PC. Continue?'
             : 'This generation uses that provider API key/balance/quota and may cost money; any free tier is limited, not unlimited free. Continue?')
      + needAttach);
  if (!ok) { focusInput(); return; }
  setCatChoice(cat, 'cloud', value);
  closePanel();
  setComposerMode(cat, false);
  $('input').value = prompt;
  sampleConfirmed = true; // jangan konfirmasi biaya dua kali di send*
  try { await send(); } finally { sampleConfirmed = false; }
}
function wireSrcPick(root, after) {
  root.querySelectorAll('[data-pick]').forEach(b => b.onclick = () => {
    const [cat, source, ...rest] = b.dataset.pick.split('|');
    setCatChoice(cat, source, rest.join('|'));
    if (cat === composerMode) ensureCatFit(cat); // pilihan tidak cocok -> tawaran terlihat
    if (after) after(cat);
  });
  root.querySelectorAll('[data-samplecloud]').forEach(b => b.onclick = () => {
    const [cat, ...rest] = b.dataset.samplecloud.split('|');
    sampleCloud(cat, rest.join('|'));
  });
  root.querySelectorAll('[data-goprov]').forEach(b => b.onclick = () => {
    $('modeMenu').classList.add('hidden');
    provEditId = ''; provDraft = {};
    if (['t2i', 'i2i', 't2v'].includes(b.dataset.goprov)) provExtra.media = true;
    openPanel('settings');
  });
  root.querySelectorAll('[data-gomodels]').forEach(b => b.onclick = () => {
    $('modeMenu').classList.add('hidden'); openModelsCat(b.dataset.gomodels);
  });
}
function mode() { return catSource('chat'); }
function modeLabel() { return catChoiceLabel('chat'); }
// ---------- sidebar ciut: rel ikon sempit, status tersimpan antar sesi ----------
const NAV_ICONS = {
  newChat: svgIcon('<path d="M12 20h9"/><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z"/>'),
  search: svgIcon('<circle cx="11" cy="11" r="7"/><path d="M21 21l-4.3-4.3"/>'),
  models: svgIcon('<path d="M12 3l9 5-9 5-9-5z"/><path d="M3 13l9 5 9-5"/>'),
  settings: svgIcon('<path d="M4 7h9M17 7h3M4 17h3M11 17h9"/><circle cx="15" cy="7" r="2.2"/><circle cx="9" cy="17" r="2.2"/>'),
  backup: svgIcon('<path d="M12 3v10m0 0l-4-4m4 4l4-4"/><path d="M4 17v2a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-2"/>'),
  credit: svgIcon('<circle cx="12" cy="12" r="9"/><path d="M12 11v5"/><path d="M12 8h.01"/>'),
  collapse: svgIcon('<path d="M11 6l-6 6 6 6M18 6l-6 6 6 6"/>'),
  expand: svgIcon('<path d="M6 6l6 6-6 6M13 6l6 6-6 6"/>'),
};
const sidebarCollapsed = () => !!(S && S.settings.bools.sidebar_collapsed);
function applySidebar() {
  if (!S) return;
  const idn = lang === 'id', collapsed = sidebarCollapsed();
  document.body.classList.toggle('sideCollapsed', collapsed);
  const tog = $('sideToggle');
  tog.innerHTML = collapsed ? NAV_ICONS.expand : NAV_ICONS.collapse;
  tog.dataset.tip = collapsed ? (idn ? 'Buka sidebar' : 'Expand sidebar') : (idn ? 'Ciutkan sidebar' : 'Collapse sidebar');
  tog.setAttribute('aria-label', tog.dataset.tip);
  tog.setAttribute('aria-expanded', String(!collapsed));
  const rs = $('railSearch');
  rs.innerHTML = NAV_ICONS.search;
  rs.dataset.tip = idn ? 'Cari percakapan' : 'Search conversations';
  rs.setAttribute('aria-label', rs.dataset.tip);
  const nc = $('newChat');
  nc.dataset.tip = t('newChat').replace(/^\+\s*/, '');
  nc.setAttribute('aria-label', nc.dataset.tip);
}
function setSidebarCollapsed(collapsed) {
  S.settings.bools.sidebar_collapsed = collapsed;
  persistSettings(); applySidebar();
}
$('sideToggle').onclick = () => { setSidebarCollapsed(!sidebarCollapsed()); focusInput(); };
$('railSearch').onclick = () => { setSidebarCollapsed(false); setTimeout(() => $('search').focus(), 240); };
function renderSidebar() {
  const q = $('search').value.toLowerCase();
  $('convList').innerHTML = [...S.convs.conversations].sort((a,b)=>b.updated-a.updated)
    .filter(c => !q || String(c.title||'').toLowerCase().includes(q) || (c.messages||[]).some(m=>String(m.content||'').toLowerCase().includes(q)))
    .map(c => `<div class="conv ${c.id===activeId?'active':''}" data-id="${c.id}"><b>${c.id===activeId?'<span class="dot">●</span> ':''}${esc(c.title)}</b><small>${esc(c.messages?.[c.messages.length-1]?.content || '')}</small><button class="convMenuBtn" data-convmenu="${c.id}" title="⋯">⋯</button></div>`).join('');
  document.querySelectorAll('.conv').forEach(el => el.onclick = e => { if (e.target.closest('[data-convmenu]')) return; activeId = el.dataset.id; persistConvs(); renderAll(); });
  document.querySelectorAll('[data-convmenu]').forEach(b => b.onclick = e => { e.stopPropagation(); convMenu(b.dataset.convmenu, b); });
  $('sideNav').innerHTML = [['models',t('models') + (S.downloaded.length ? ' · ' + S.downloaded.length : ''),'navMain'],['settings',t('settings'),''],['backup',t('backup'),''],['credit',t('credit'),'']]
    .map(([k,v,c])=>`<button data-panel="${k}" class="${c}${panelKind===k?' on':''}" data-tip="${esc(v)}" aria-label="${esc(v)}"><span class="navIcon">${NAV_ICONS[k]}</span><span class="navLabel">${esc(v)}</span></button>`).join('');
  document.querySelectorAll('#sideNav button').forEach(b => b.onclick = () => {
    if (b.dataset.panel === 'models') resetModelFolds();
    if (b.dataset.panel === 'settings') { provEditId = ''; provDraft = {}; provAddOpen = false; }
    openPanel(b.dataset.panel);
  });
}
function renderMessages() {
  const c = conv();
  $('modeChip').textContent = catChoiceLabel(composerMode);
  if ((!c || !c.messages.length) && !generating) { $('messages').innerHTML = `<h2>${t('empty')}</h2><p class="muted">${t('emptySub')}</p>`; return; }
  const idn = lang === 'id';
  $('messages').innerHTML = (c ? c.messages : []).map((m, idx) => {
    const media = m.mediaFile ? `<div class="msgMedia">${m.mediaKind === 'video'
        ? `<button class="mediaPlay" data-mediaact="open" data-f="${esc(m.mediaFile)}">▶ ${idn ? 'Putar video' : 'Play video'}</button>`
        : m.mediaKind === 'audio'
        ? `<audio controls preload="none" data-mediafile="${esc(m.mediaFile)}" ${mediaPreview[m.mediaFile] ? `src="${mediaPreview[m.mediaFile]}"` : ''}></audio>`
        : `<img data-mediafile="${esc(m.mediaFile)}" ${mediaPreview[m.mediaFile] ? `src="${mediaPreview[m.mediaFile]}"` : ''} alt="${esc(m.mediaFile)}">`}
      <div class="mediaActions">
        <button data-mediaact="open" data-f="${esc(m.mediaFile)}">${m.mediaKind === 'video' ? (idn ? 'Putar video' : 'Play video') : m.mediaKind === 'audio' ? (idn ? 'Putar audio' : 'Play audio') : (idn ? 'Buka' : 'Open')}</button>
        <button data-mediaact="save" data-f="${esc(m.mediaFile)}">${idn ? 'Simpan ke Galeri' : 'Save to Gallery'}</button>
        <button data-mediaact="share" data-f="${esc(m.mediaFile)}">${idn ? 'Bagikan' : 'Share'}</button>
        ${m.mediaKind === 'image' || !m.mediaKind ? `<button data-mediaact="edit" data-f="${esc(m.mediaFile)}">${idn ? 'Edit hasil ini' : 'Edit this result'}</button>` : ''}
        <button data-mediaact="gallery">${idn ? 'Galeri hasil media' : 'Media gallery'}</button>
      </div></div>` : '';
    return `<div class="msgWrap"><div class="msg ${m.role}">${esc(m.content)}</div>${media}<button class="msgMenuBtn" data-msgmenu="${idx}" title="⋯">⋯</button><div class="msgActions"><button class="speakBtn" data-speak="${idx}">▶ ${t('listen')}</button></div></div>`;
  }).join('') + (generating ? `<div class="msg assistant typing" id="typing"></div>` : '');
  $('messages').scrollTop = $('messages').scrollHeight;
  document.querySelectorAll('[data-msgmenu]').forEach(b => b.onclick = () => msgMenu(+b.dataset.msgmenu, b));
  document.querySelectorAll('[data-speak]').forEach(b => b.onclick = () => speakText(c.messages[+b.dataset.speak]?.content, +b.dataset.speak));
  document.querySelectorAll('[data-mediaact]').forEach(b => b.onclick = async () => {
    const f = b.dataset.f;
    if (b.dataset.mediaact === 'open') window.mz.playMedia(f);
    if (b.dataset.mediaact === 'save') window.mz.saveMediaAs(f);
    if (b.dataset.mediaact === 'share') { await window.mz.shareMedia(f); $('status').textContent = idn ? 'Path file disalin, folder dibuka.' : 'File path copied, folder opened.'; }
    if (b.dataset.mediaact === 'gallery') openPanel('gallery');
    if (b.dataset.mediaact === 'edit') {
      const dataUrl = mediaPreview[f] || await window.mz.readMedia(f);
      if (!dataUrl) { $('status').textContent = idn ? 'File hasil tidak ditemukan di galeri.' : 'Result file not found in gallery.'; return; }
      mediaPreview[f] = dataUrl;
      attach = { kind: 'photo', name: f, dataUrl }; renderAttach(); setComposerMode('i2i', false);
    }
  });
  document.querySelectorAll('[data-mediafile]:not([src])').forEach(img => {
    const f = img.dataset.mediafile;
    if (mediaPreview[f] === null) return;
    window.mz.readMedia(f).then(u => { mediaPreview[f] = u; if (u && img.isConnected) img.src = u; }).catch(() => { mediaPreview[f] = null; });
  });
  refreshSpeakBtns();
}
function renderAll() { renderSidebar(); renderMessages(); }
function newChat() {
  const empty = S.convs.conversations.find(c => !c.messages.length);
  if (empty) { activeId = empty.id; }
  else { const c = { id: crypto.randomUUID(), title: lang==='id'?'Percakapan baru':'New conversation', created: Date.now(), updated: Date.now(), messages: [] };
    S.convs.conversations.push(c); activeId = c.id; }
  persistConvs(); renderAll(); $('input').focus();
}
let typingTimer = null, typingStart = 0, streamText = '';
function setGenerating(on) {
  generating = on;
  $('sendBtn').textContent = on ? '■' : '↑'; $('sendBtn').classList.toggle('stop', on);
  if (on) { typingStart = Date.now(); streamText = '';
    typingTimer = setInterval(() => { const el = $('typing'); if (el) el.textContent = streamText || `${t('typing')} ${Math.floor((Date.now()-typingStart)/1000)} dtk`; }, 250);
  } else clearInterval(typingTimer);
}
// Kirim mengikuti kategori composer yang aktif.
async function send() {
  const idn = lang === 'id';
  if (generating) {
    if (generatingKind === 'media') { $('status').textContent = idn
      ? 'Generate media sedang jalan dan tidak bisa dibatalkan dari sini — tunggu selesai.' : 'Media generation is running and cannot be cancelled here — please wait.'; return; }
    window.mz.chatStop(); return;
  }
  const text = $('input').value.trim();
  if (composerMode === 'tts') return sendTts(text);
  if (composerMode === 't2i' || composerMode === 'i2i' || composerMode === 't2v') return sendMediaGenerate(composerMode, text);
  if (composerMode === 'i2t') {
    if (attach?.kind !== 'photo') { $('status').textContent = idn ? 'Pilih gambar dulu untuk Image to Text.' : 'Pick an image first for Image to Text.'; return pickPhotoAttach(); }
    if (!text) $('input').value = idn ? 'Jelaskan gambar ini.' : 'Explain this image.';
    return sendChat();
  }
  if (composerMode === 'v2t' || attach?.kind === 'video') return sendVideoText(text);
  return sendChat();
}
async function sendTts(text) {
  const idn = lang === 'id';
  if (!text) { $('status').textContent = idn ? 'Tulis teks dulu, lalu kirim.' : 'Write some text first, then send.'; focusInput(); return; }
  ensureCatFit('tts');
  const src = catSource('tts');
  if (src === 'cloud' && !sampleConfirmed && S.settings.bools.media_cost_confirm !== false && !await askConfirm(idn
    ? 'Text to Speech Cloud memakai API key/kuota provider pilihanmu dan bisa berbayar (free tier terbatas). Lanjut?'
    : 'Cloud Text to Speech uses your provider API key/quota and may cost money (limited free tier). Continue?')) { focusInput(); return; }
  if (!conv()) newChat();
  const c = conv();
  c.messages.push({ role: 'user', content: text, ts: Date.now() });
  if (c.messages.length === 1) c.title = text.slice(0, 47);
  c.updated = Date.now(); persistConvs();
  $('input').value = ''; $('input').style.height = 'auto';
  generatingKind = 'media'; setGenerating(true);
  streamText = idn ? 'Membuat file audio…' : 'Creating audio file…';
  renderAll(); const typingEl = $('typing'); if (typingEl) typingEl.textContent = streamText;
  try {
    const voice = ttsPickVoice();
    const ttsProv = providers().find(x => x.id === catCloudId('tts'));
    const r = await window.mz.ttsFile({ text, source: src, category: 'tts',
      providerId: src === 'cloud' ? catCloudId('tts') : '',
      model: ttsProv ? ttsModelVal(ttsProv) : (S.settings.strings.tts_cloud_model || 'gpt-4o-mini-tts'),
      cloudVoice: ttsProv ? ttsVoiceVal(ttsProv) : (S.settings.strings.tts_cloud_voice || 'alloy'),
      localModel: src === 'local' ? catLocalFile('tts') : '',
      voice: voice?.name || '',
      rate: S.settings.strings.tts_rate || '1', lang: idn ? 'id-ID' : 'en-US' });
    S.media = r.media;
    if (r.dataUrl) mediaPreview[r.file] = r.dataUrl;
    c.messages.push({ role: 'assistant', ts: Date.now(), mediaFile: r.file, mediaKind: 'audio',
      content: (idn ? 'Audio selesai dibuat' : 'Audio created') + ' · ' + r.file });
    c.updated = Date.now(); persistConvs();
    $('status').textContent = idn ? 'File audio masuk percakapan dan Galeri.' : 'Audio file added to the conversation and gallery.';
  } catch (e) {
    // Jujur di status, tanpa diam-diam pindah Cloud/Local. Cadangan dibacakan
    // langsung hanya untuk suara Windows (sumber yang sama).
    $('status').textContent = 'Error: ' + e.message;
    if (src === 'local' && !catLocalFile('tts')) speakText(text, c.messages.length - 1);
  }
  generatingKind = 'chat'; setGenerating(false); renderAll(); focusInput();
}
async function sendVideoText(text) {
  const idn = lang === 'id';
  if (attach?.kind !== 'video' || !attach.frames?.length) {
    $('status').textContent = idn ? 'Pilih file video dulu untuk Video to Text.' : 'Pick a video file first for Video to Text.';
    return pickVideoAttach();
  }
  if (!guardCatChoice('v2t')) return;
  if (!conv()) newChat();
  const c = conv(), vid = attach;
  const prompt = text || (idn ? 'Jelaskan isi video ini dari frame-frame berikut secara runtut.' : 'Explain this video from the following frames in order.');
  attach = null; renderAttach(); $('input').value = ''; $('input').style.height = 'auto';
  c.messages.push({ role: 'user', content: `Video: ${vid.name}\n${prompt}`, ts: Date.now() });
  if (c.messages.length === 1) c.title = prompt.slice(0, 47);
  c.updated = Date.now(); persistConvs();
  generatingKind = 'chat'; setGenerating(true); renderAll();
  const r = await window.mz.chatSend({ convId: c.id, category: 'v2t', mode: catSource('v2t'),
    presetIdx: S.settings.ints.preset, providerId: catCloudId('v2t'), localModel: catLocalFile('v2t'),
    messages: [{ role: 'user', content: prompt + (idn
      ? `\n(${vid.frames.length} frame dari video "${vid.name}", urut dari awal ke akhir. Audio TIDAK ditranskripsi dan tidak tersedia.)`
      : `\n(${vid.frames.length} frames from video "${vid.name}", in order. Audio is NOT transcribed and not available.)`) }],
    imageDataUrls: vid.frames });
  setGenerating(false);
  let answer = r.text || '';
  if (r.error) answer += (answer ? '\n' : '') + '[Error: ' + r.error + ']';
  if (answer) c.messages.push({ role: 'assistant', content: answer, ts: Date.now() });
  c.updated = Date.now(); persistConvs(); renderAll(); focusInput();
}
// Text to Image / Image to Image / Text to Video dari composer: prompt dari
// kolom teks, provider/model/rasio dari pengaturan kategori (Kelola Model).
async function sendMediaGenerate(kind, text) {
  const idn = lang === 'id';
  if (!text) { $('status').textContent = idn ? 'Prompt masih kosong.' : 'Prompt is empty.'; focusInput(); return; }
  if (kind === 'i2i' && attach?.kind !== 'photo') {
    $('status').textContent = idn ? 'Pilih gambar sumber dulu, wajib untuk Image to Image.' : 'Choose a source image first, required for Image to Image.';
    return pickPhotoAttach();
  }
  ensureCatFit(kind);
  const src = catSource(kind);
  if (src === 'cloud' && !sampleConfirmed && S.settings.bools.media_cost_confirm !== false && !await askConfirm(idn
    ? 'Generate media memakai API key/saldo/kuota provider pilihanmu dan bisa berbayar (free tier terbatas, bukan gratis tanpa batas). Lanjut?'
    : 'Media generation uses your chosen provider API key/balance/quota and may cost money (limited free tier, not unlimited free). Continue?')) { focusInput(); return; }
  if (!conv()) newChat();
  const c = conv(), srcImg = attach?.kind === 'photo' ? attach : null;
  const vidProv = (S.videoProviders || []).find(x => x.id === catCloudId('t2v'));
  const label = kind === 't2v' ? (idn ? `Generate video lewat ${vidProv ? mediaProvName(vidProv) : 'Cloud'}…` : `Generating video via ${vidProv ? mediaProvName(vidProv) : 'Cloud'}…`)
    : kind === 'i2i' ? (idn ? 'Mengedit gambar…' : 'Editing image…') : (idn ? 'Generate gambar…' : 'Generating image…');
  generatingKind = 'media'; setGenerating(true); streamText = label; renderAll();
  const typingEl = $('typing'); if (typingEl) typingEl.textContent = label;
  $('status').textContent = label;
  try {
    let r;
    if (kind === 't2v') {
      r = await window.mz.mediaVideo({ prompt: text, imageDataUrl: srcImg?.dataUrl, category: kind,
        source: src, localModel: src === 'local' ? catLocalFile(kind) : '',
        provider: vidProv?.id || catCloudId('t2v'),
        model: vidProv ? vidModelVal(vidProv) : '',
        endpoint: S.settings.strings.media_fal_endpoint,
        base: S.settings.strings.media_vid_base_custom || '',
        duration: S.settings.strings.media_video_duration,
        ratio: S.settings.strings.media_video_ratio, extra: S.settings.strings.media_fal_extra });
    } else {
      const prov = (S.imageProviders || []).find(x => x.id === catCloudId(kind)) || imgProv();
      r = await window.mz.mediaImage({ prompt: text, imageDataUrl: kind === 'i2i' ? srcImg.dataUrl : null,
        category: kind, source: src, localModel: src === 'local' ? catLocalFile(kind) : '',
        provider: prov.id,
        model: imgModelVal(prov), base: S.settings.strings.media_img_base_custom || '',
        ratio: S.settings.strings.media_ratio || '1:1' });
    }
    S.media = r.media;
    if (r.dataUrl) mediaPreview[r.file] = r.dataUrl;
    c.messages.push({ role: 'user', content: (srcImg && kind !== 't2i' ? `${idn ? 'Gambar sumber' : 'Source image'}: ${srcImg.name}\n` : '') + text, ts: Date.now() });
    if (c.messages.length === 1) c.title = text.slice(0, 47);
    c.messages.push({ role: 'assistant', ts: Date.now(), mediaFile: r.file, mediaKind: kind === 't2v' ? 'video' : 'image',
      content: (kind === 't2v' ? (idn ? 'Video selesai dibuat' : 'Video created') : (idn ? 'Gambar selesai dibuat' : 'Image created'))
        + ' · ' + r.file + (r.text ? '\n' + r.text : '') });
    c.updated = Date.now(); persistConvs();
    $('input').value = ''; $('input').style.height = 'auto';
    $('status').textContent = idn ? 'Selesai, hasil masuk percakapan dan Galeri hasil media.' : 'Done, result added to the conversation and media gallery.';
  } catch (e) {
    // Prompt tidak dihapus supaya bisa diperbaiki dan dikirim ulang.
    $('status').textContent = 'Error: ' + e.message;
  }
  generatingKind = 'chat'; setGenerating(false); renderAll(); focusInput();
}
function guardCatChoice(cat) {
  const idn = lang === 'id';
  ensureCatFit(cat); // warisan tidak cocok diganti terlihat sebelum kirim
  if (catSource(cat) === 'cloud' && !cloudOptions(cat).length) {
    $('status').textContent = idn ? 'Belum ada provider Cloud — tambah di menu Provider.' : 'No Cloud provider yet — add one in Provider.';
    provEditId = ''; provDraft = {}; openPanel('settings'); return false;
  }
  if (catSource(cat) === 'local' && !localOptions(cat).some(o => !o.disabled)) {
    // Ada model cocok di sumber lain: tawarkan di bar, jangan diam-diam pindah.
    if (fitNotice && fitNotice.cat === cat && fitNotice.candidate) {
      $('status').textContent = idn ? 'Belum ada model Local cocok — pakai tawaran di atas composer, atau download di Kelola Model.'
        : 'No suitable Local model — use the offer above the composer, or download one in Manage Models.';
      return false;
    }
    $('status').textContent = idn ? 'Belum ada model Local terdownload — download di Kelola Model.' : 'No downloaded Local model yet — download one in Manage Models.';
    openModelsCat(cat); return false;
  }
  return true;
}
async function sendChat() {
  const text = $('input').value.trim(); if (!text && !attach) return;
  if (!guardCatChoice(composerMode === 'i2t' ? 'i2t' : 'chat')) return;
  if (!conv()) newChat();
  const c = conv();
  let content = text, augmented = null, imageDataUrl = null;
  if (attach?.kind === 'photo') { imageDataUrl = attach.dataUrl; content = `Foto: ${attach.name}\n${text}`; }
  if (attach?.kind === 'file') {
    content = `File: ${attach.name}\n${text}`;
    augmented = attach.edit
      ? `Tolong edit file berikut sesuai instruksi saya.\n\nINSTRUKSI: ${text}\n\nATURAN OUTPUT (wajib diikuti persis):\n1. Tulis penjelasan singkat perubahanmu (maksimal 5 kalimat) di awal.\n2. Setelah itu tulis baris penanda persis: ===FILE-REVISI-MULAI===\n3. Lalu isi file hasil revisi SECARA UTUH (seluruh file, bukan potongan/diff).\n4. Akhiri dengan baris penanda persis: ===FILE-REVISI-SELESAI===\n5. Jangan membungkus isi file revisi dengan blok kode markdown (\`\`\`).\n6. Jangan mengubah bagian yang tidak diminta instruksi.\n\nNAMA FILE: ${attach.name}\nISI FILE SAAT INI:\n----- AWAL FILE -----\n${attach.content}\n----- AKHIR FILE -----`
      : `Saya melampirkan file "${attach.name}". Jawab pertanyaan saya berdasarkan isi file ini.\n\nPERTANYAAN: ${text}\n\n----- AWAL FILE -----\n${attach.content}\n----- AKHIR FILE -----`;
  }
  const fileAttach = attach?.kind === 'file' && attach.edit ? attach : null;
  attach = null; renderAttach(); $('input').value = ''; $('input').style.height = 'auto';
  c.messages.push({ role: 'user', content, ts: Date.now() });
  if (c.messages.length === 1) c.title = (text || content).slice(0, 47);
  c.updated = Date.now(); persistConvs();
  setGenerating(true); renderAll();
  const history = c.messages.map((m, i) => i === c.messages.length - 1 && augmented ? { role: m.role, content: augmented } : m);
  const cat = composerMode === 'i2t' ? 'i2t' : 'chat';
  const r = await window.mz.chatSend({ convId: c.id, category: cat, mode: catSource(cat),
    presetIdx: S.settings.ints.preset, providerId: catCloudId(cat), localModel: catLocalFile(cat),
    messages: history, imageDataUrl });
  setGenerating(false);
  let answer = r.text || '';
  if (r.error) answer += (answer ? '\n' : '') + '[Error: ' + r.error + ']';
  if (answer) c.messages.push({ role: 'assistant', content: answer, ts: Date.now() });
  c.updated = Date.now(); persistConvs(); renderAll();
  focusInput();
  if (fileAttach && answer.includes('===FILE-REVISI-MULAI===')) showDiff(fileAttach, answer);
}
function showDiff(fileAttach, answer) {
  const a = answer.indexOf('===FILE-REVISI-MULAI==='), b = answer.indexOf('===FILE-REVISI-SELESAI===', a);
  if (a < 0 || b < 0) return;
  let revised = answer.slice(a + '===FILE-REVISI-MULAI==='.length, b).replace(/^\n/, '');
  if (!revised.endsWith('\n')) revised += '\n';
  const oldL = fileAttach.content.split('\n'), newL = revised.split('\n');
  const diff = [];
  const setNew = new Set(newL), setOld = new Set(oldL);
  for (const l of oldL) if (!setNew.has(l)) diff.push('<span class="del">- ' + esc(l) + '</span>');
  for (const l of newL) if (!setOld.has(l)) diff.push('<span class="add">+ ' + esc(l) + '</span>');
  openPanelHtml(lang==='id'?'Pratinjau revisi':'Revision preview',
    `<p class="muted">${esc(fileAttach.name)} — ${lang==='id'?'file asal dibackup .bak sebelum ditimpa.':'original backed up as .bak before overwrite.'}</p>
     <div class="diff">${diff.join('\n') || '(tidak ada perubahan baris)'}</div>
     <div class="row" style="margin-top:14px"><button class="primary" id="saveRev">${t('save')}</button><button id="cancelRev">${t('close')}</button></div>`);
  $('saveRev').onclick = async () => { await window.mz.saveEditedFile({ filePath: fileAttach.path, content: revised }); closePanel(); };
  $('cancelRev').onclick = closePanel;
}


// ---------- menu titik tiga percakapan & pesan ----------
function showCtxMenu(anchor, items) {
  const m = $('ctxMenu');
  m.innerHTML = items.map(([k, label]) => `<button class="menuItem" data-ctx="${k}">${label}</button>`).join('');
  m.classList.remove('hidden');
  const r = anchor.getBoundingClientRect();
  m.style.left = Math.min(r.left, window.innerWidth - 210) + 'px';
  m.style.top = Math.min(r.bottom + 4, window.innerHeight - items.length * 44 - 16) + 'px';
  m.querySelectorAll('[data-ctx]').forEach(b => b.onclick = () => { m.classList.add('hidden');
    const it = items.find(x => x[0] === b.dataset.ctx); if (it && it[2]) it[2](); });
}
document.addEventListener('click', e => { if (!e.target.closest('#ctxMenu,[data-convmenu],[data-msgmenu]')) $('ctxMenu').classList.add('hidden'); });
function convMenu(id, anchor) {
  const idn = lang === 'id';
  const c = S.convs.conversations.find(x => x.id === id); if (!c) return;
  showCtxMenu(anchor, [
    ['open', idn ? 'Buka' : 'Open', () => { activeId = id; persistConvs(); renderAll(); }],
    ['rename', idn ? 'Ganti nama' : 'Rename', async () => {
      const name = await askText(idn ? 'Ganti nama percakapan' : 'Rename conversation', c.title);
      if (name && name.trim()) { c.title = name.trim().slice(0, 80); c.updated = Date.now(); persistConvs(); renderAll(); }
    }],
    ['del', idn ? 'Hapus percakapan' : 'Delete conversation', async () => {
      if (!await askConfirm((idn ? 'Hapus percakapan ini?\n\n' : 'Delete this conversation?\n\n') + c.title)) return;
      S.convs.conversations = S.convs.conversations.filter(x => x.id !== id);
      if (activeId === id) activeId = S.convs.conversations[0]?.id || '';
      persistConvs(); if (!activeId) newChat(); else renderAll();
    }],
  ]);
}
function msgMenu(idx, anchor) {
  const idn = lang === 'id';
  const c = conv(); if (!c || !c.messages[idx]) return;
  showCtxMenu(anchor, [
    ['speak', (idn ? 'Dengarkan' : 'Listen') + ' (Text to Speech)', () => speakText(c.messages[idx].content, idx)],
    ['copy', idn ? 'Salin pesan' : 'Copy message', async () => {
      try { await navigator.clipboard.writeText(c.messages[idx].content); $('status').textContent = idn ? 'Pesan disalin.' : 'Message copied.'; } catch {}
    }],
    ['del', idn ? 'Hapus pesan' : 'Delete message', async () => {
      if (!await askConfirm(idn ? 'Hapus pesan ini?' : 'Delete this message?')) return;
      c.messages.splice(idx, 1); c.updated = Date.now(); persistConvs(); renderAll();
    }],
  ]);
}

// ---------- panel ----------
function openPanelHtml(title, html, foot = '') {
  $('panelTitle').textContent = title; $('panelBody').innerHTML = html;
  $('panelFoot').innerHTML = foot; $('panelFoot').classList.toggle('hidden', !foot);
  $('panelBody').scrollTop = 0;
  $('panel').classList.remove('hidden');
}
function closePanel() {
  panelKind = ''; provEditId = ''; provDraft = {}; provAddOpen = false;
  $('panel').classList.add('hidden'); $('ctxMenu').classList.add('hidden'); $('modeMenu').classList.add('hidden'); $('attachMenu').classList.add('hidden'); $('catMenu').classList.add('hidden');
  document.querySelectorAll('#sideNav button').forEach(b => b.classList.remove('on'));
  focusInput();
}
$('panelClose').onclick = closePanel;
$('panel').onclick = e => { if (e.target === $('panel')) closePanel(); };
const imgProv = () => (S.imageProviders || []).find(p => p.id === S.settings.strings.media_image_provider) || (S.imageProviders || [])[0];
const imgModelVal = p => S.settings.strings['media_img_model_' + p.id] || (p.id === 'openrouter' ? S.settings.strings.media_image_model : '') || p.model;
const field = (label, inner, hint) => `<div class="field"><label>${label}</label>${inner}${hint ? `<p class="fieldHint">${hint}</p>` : ''}</div>`;


// ---------- Kelola Model: kategori collapsible, kartu ringkas ----------
// Semua kategori selalu terlipat saat panel pertama dibuka (resetModelFolds),
// termasuk bila masuk dari composer/pemilih Cloud+Local — user membuka sendiri
// kategori yang mau dilihat. Render ulang di dalam panel mempertahankan
// lipatan yang sudah dibuka user.
const MODEL_CATS = [
  ['chat', 'Chat'], ['omni', 'Semua dalam Satu'], ['tts', 'Text to Speech'], ['t2v', 'Text to Video'],
  ['t2i', 'Text to Image'], ['i2i', 'Image to Image'],
  ['i2t', 'Image to Text'], ['v2t', 'Video to Text'],
];
// Ikon baris kategori: sama dengan pemilih kategori composer; Semua dalam
// Satu tidak ada di composer, jadi ikon sparkle-dalam-kotak sendiri.
const MODEL_CAT_ICONS = Object.fromEntries([
  ...COMPOSER_MODES.map(m => [m.key, m.icon]),
  ['omni', svgIcon('<rect x="3" y="3" width="18" height="18" rx="5"/><path d="M12 7l1.4 3.6L17 12l-3.6 1.4L12 17l-1.4-3.6L7 12l3.6-1.4z"/>')],
]);
// Tingkat model local semua kategori (Ringan -> Uncensored), BUKAN
// subkategori bersarang: membuka kategori langsung daftar model, tingkat
// jadi label kecil di kartu + chip filter satu baris di atas daftarnya.
const MODEL_TIERS = ['Ringan', 'Seimbang', 'Berat', 'Eksperimental', 'Uncensored'];
const tierRank = m => { const i = MODEL_TIERS.indexOf(m.tier); return i < 0 ? MODEL_TIERS.length : i; };
const tierFilter = {}; // cat -> tingkat terpilih ('' = Semua), per sesi panel
function tierChipsHtml(cat, entries, idn) {
  const cur = tierFilter[cat] || '';
  const counts = {};
  for (const m of entries) if (m.tier) counts[m.tier] = (counts[m.tier] || 0) + 1;
  const chip = (val, label) => `<button class="tierChip${cur === val ? ' on' : ''}" data-tierfilter="${cat}|${val}"
    aria-pressed="${cur === val}">${label}</button>`;
  return `<div class="tierChips" role="group" aria-label="${idn ? 'Filter tingkat model' : 'Model tier filter'}">`
    + chip('', idn ? 'Semua' : 'All')
    + MODEL_TIERS.filter(tier => counts[tier]).map(tier => chip(tier, tier + ' · ' + counts[tier])).join('')
    + `</div><p class="muted tierNote">${idn
      ? 'Tingkat = beban relatif di kategori ini; cek ukuran + RAM di kartu. Uncensored hanya varian yang memang bebas.'
      : 'Tier = relative load within this category; check size + RAM on the card. Uncensored only for genuinely free variants.'}</p>`;
}
// Buka/lipat daftar suara perangkat; default terlipat ringkas (suara aktif
// + Sample + tombol lihat), daftar panjangnya dibuka manual saja.
function toggleDeviceVoices() {
  deviceVoicesOpen = !deviceVoicesOpen;
  const box = $('ttsVoice-tts'); if (box) fillTtsVoices(box);
  return deviceVoicesOpen;
}
function fillTtsVoices(box) {
  const idn = lang === 'id';
  const list = voiceDisplayList();
  const cur = ttsPickVoice();
  const curHuman = cur ? humanVoiceName(cur)
    : (idn ? 'Suara bawaan Windows' : 'Windows default voice');
  // Ringkasan selalu tampil: ini jalur TTS Local yang benar-benar jalan.
  const head = `<div class="voiceHead">
      <span class="voiceMain"><small>${idn ? 'Suara perangkat (Windows/SAPI) — jalan sekarang, offline' : 'Device voices (Windows/SAPI) — work now, offline'}</small>
      <b>${esc(curHuman)}</b><small>${list.length} ${idn ? 'suara di perangkat ini' : 'voices on this device'}</small></span>
      <button data-voiceactivesample="1" title="${esc(idn ? 'Sample suara aktif: “' + TTS_SAMPLE_PHRASE + '”' : 'Active voice sample: “' + TTS_SAMPLE_PHRASE + '”')}">▶ Sample</button>
      ${list.length ? `<button data-voicetoggle="1" aria-expanded="${deviceVoicesOpen}">${deviceVoicesOpen
        ? (idn ? 'Sembunyikan ▴' : 'Hide ▴')
        : (idn ? `Lihat ${list.length} suara ▾` : `Show ${list.length} voices ▾`)}</button>` : ''}
    </div>`;
  box.innerHTML = head + (list.length
    ? `<div class="voiceList${deviceVoicesOpen ? '' : ' hidden'}" id="deviceVoiceList">`
      + list.map(({ voice: v, human, tech }, i) => {
        const on = cur && (v.voiceURI === cur.voiceURI || v.name === cur.name);
        return `<div class="voiceRow${on ? ' on' : ''}">
          <span class="voiceMain"><b>${esc(human)}</b><small>${esc(tech)}</small></span>
          <button data-voicesample="${i}">▶ ${idn ? 'Putar sample' : 'Play sample'}</button>
          <button data-voicepick="${i}" ${on ? 'disabled' : ''}>${on ? t('active') : t('use')}</button>
        </div>`;
      }).join('') + `</div>`
    : '');
  box.querySelectorAll('[data-voicetoggle]').forEach(b => b.onclick = toggleDeviceVoices);
  box.querySelectorAll('[data-voiceactivesample]').forEach(b => b.onclick = () =>
    cur ? speakVoiceSample(cur) : speakText(TTS_SAMPLE_PHRASE));
  box.querySelectorAll('[data-voicesample]').forEach(b => b.onclick = () =>
    speakVoiceSample(list[+b.dataset.voicesample].voice));
  box.querySelectorAll('[data-voicepick]').forEach(b => b.onclick = () => {
    const v = list[+b.dataset.voicepick].voice;
    S.settings.strings.tts_voice = v.voiceURI || v.name;
    // Memilih suara Windows = jalur Local yang berfungsi.
    S.settings.strings.cat_source_tts = 'local'; S.settings.strings.cat_local_tts = '';
    persistSettings(); fillTtsVoices(box); renderComposerMode();
    $('status').textContent = (idn ? 'Suara aktif: ' : 'Active voice: ') + list[+b.dataset.voicepick].human;
  });
}
async function extractVideoFrames(file, count) {
  const url = URL.createObjectURL(file);
  try {
    const video = document.createElement('video');
    video.muted = true; video.playsInline = true; video.preload = 'auto'; video.src = url;
    await new Promise((res, rej) => {
      const to = setTimeout(() => rej(new Error(lang === 'id' ? 'Video tidak bisa dibaca (format tidak didukung Chromium?). Coba MP4/WebM.' : 'Video could not be read (unsupported format?). Try MP4/WebM.')), 20000);
      video.onloadedmetadata = () => { clearTimeout(to); res(); };
      video.onerror = () => { clearTimeout(to); rej(new Error(lang === 'id' ? 'Video tidak bisa dibaca. Coba MP4/WebM.' : 'Video could not be read. Try MP4/WebM.')); };
    });
    const dur = video.duration;
    if (!Number.isFinite(dur) || dur <= 0) throw new Error(lang === 'id' ? 'Durasi video tidak terbaca, frame tidak bisa diambil.' : 'Video duration unreadable, cannot extract frames.');
    const scale = Math.min(1, 768 / (video.videoWidth || 768));
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(2, Math.round((video.videoWidth || 640) * scale));
    canvas.height = Math.max(2, Math.round((video.videoHeight || 360) * scale));
    const ctx = canvas.getContext('2d');
    const frames = [];
    for (let i = 0; i < count; i++) {
      const at = dur * (i + 0.5) / count;
      await new Promise((res, rej) => {
        const to = setTimeout(() => rej(new Error('Seek video timeout.')), 15000);
        video.onseeked = () => { clearTimeout(to); res(); };
        video.currentTime = Math.min(at, Math.max(0, dur - 0.05));
      });
      ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
      frames.push(canvas.toDataURL('image/jpeg', 0.72));
    }
    return frames;
  } finally { URL.revokeObjectURL(url); }
}
// Kartu model ringkas: nama (+ label kecil mis. tier Chat), ukuran · RAM,
// status, tombol Contoh + info. Tanpa subkategori/lipatan di dalam kategori.
function modelCard({ id, name, meta, status, buttons, info, search, barPct, cats, tag, sample, tier, section, warn }) {
  const idn = lang === 'id';
  return `<div class="card modelCard" data-search="${esc(search)}" data-cats="${cats || ''}" data-tier="${esc(tier || tag || '')}" data-section="${esc(section || '')}">
    <div class="modelTop"><b>${esc(name)}</b>${tag ? `<span class="modelTag">${esc(tag)}</span>` : ''}<span style="flex:1"></span>
      ${sample ? `<button class="sampleBtn" data-sample="${id}">${idn ? 'Contoh' : 'Sample'}</button>` : ''}
      ${info ? `<button class="infoBtn" data-info="${id}" title="Info" aria-label="Info">i</button>` : ''}</div>
    <div class="muted">${meta} · <span id="dlstat-${id}">${status}</span></div>
    ${warn ? `<p class="modelWarn">${warn}</p>` : ''}
    ${barPct !== undefined ? `<div class="bar"><i id="dlbar-${id}" style="width:${barPct}%"></i></div>` : ''}
    ${sample ? `<div class="sampleBox hidden" id="sample-${id}">${sample}</div>` : ''}
    ${info ? `<div class="infoBox hidden" id="info-${id}">${info}</div>` : ''}
    <div class="row modelBtns">${buttons}</div></div>`;
}
// Contoh hasil tiap model local: ilustrasi kecil tertanam (SVG), TIDAK
// mengunduh aset, dan jujur berlabel contoh — bukan hasil model itu sendiri.
function sampleArt(hue, gray) {
  const c1 = gray ? '#3a3a40' : `hsl(${hue} 55% 42%)`, c2 = gray ? '#55555e' : `hsl(${(hue + 60) % 360} 70% 62%)`,
    c3 = gray ? '#77777f' : `hsl(${(hue + 140) % 360} 60% 55%)`;
  return `<svg class="sampleArt" viewBox="0 0 160 90" role="img" aria-label="contoh ilustrasi">
    <rect width="160" height="90" fill="${c1}"/><circle cx="126" cy="22" r="11" fill="${c2}"/>
    <path d="M0 90 L48 38 L84 90 Z" fill="${c3}"/><path d="M52 90 L104 30 L160 90 Z" fill="${c1}"/>
    <path d="M0 90 L160 90 L160 78 Q80 66 0 80 Z" fill="${c2}" opacity=".65"/></svg>`;
}
function modelSampleHtml(m) {
  const idn = lang === 'id';
  const cat = m.category || 'chat';
  const hue = [...String(m.id || m.name || 'x')].reduce((a, ch) => a + ch.charCodeAt(0) * 37, 0) % 360;
  const label = `<div class="sampleLabel">${idn
    ? 'Contoh ilustrasi — bukan hasil model ini, hanya gambaran jenis hasilnya.'
    : 'Illustrative sample — not output from this model, just the kind of result.'}</div>`;
  const q = samplePrompt('chat');
  const a = idn ? 'Fotosintesis adalah cara tumbuhan mengubah cahaya matahari, air, dan CO₂ menjadi makanan dan oksigen.'
    : 'Photosynthesis is how plants turn sunlight, water, and CO₂ into food and oxygen.';
  if (cat === 'chat') return `${label}<div class="sampleChat"><p><b>${idn ? 'Kamu' : 'You'}:</b> ${q}</p><p><b>Agent:</b> ${a}</p></div>`;
  if (cat === 'tts') {
    const sentence = samplePrompt('tts');
    const bars = Array.from({ length: 28 }, (_, i) =>
      `<i style="height:${6 + Math.round(14 * Math.abs(Math.sin(i * 1.7 + hue)))}px"></i>`).join('');
    return `${label}<div class="sampleWave" aria-hidden="true">${bars}</div>
      <p class="sampleText">“${esc(sentence)}”</p>
      <p class="muted">${entryEngineReady(m)
        ? (idn ? 'Tekan Play: kalimat ini di-generate langsung dengan suara model ini (bukan file statis).'
               : 'Press Play: this sentence is generated live with this model voice (not a static file).')
        : (idn ? 'Play belum bisa jalan: mesin suara model ini belum terpasang, walau modelnya sudah didownload. Suara Windows di atas punya Play sample yang jalan.'
               : 'Play cannot run yet: this model voice engine is not bundled, even if downloaded. The Windows voices above have a working Play sample.')}</p>`;
  }
  if (cat === 't2i') return `${label}${sampleArt(hue)}
    <p class="sampleText">${idn ? 'Prompt sample: “' + esc(samplePrompt('t2i')) + '” → gambar seperti ilustrasi di atas.' : 'Sample prompt: “' + esc(samplePrompt('t2i')) + '” → an image like the illustration above.'}</p>`;
  if (cat === 'i2i') return `${label}<div class="samplePair">
      <figure>${sampleArt(hue, true)}<figcaption>${idn ? 'Sebelum' : 'Before'}</figcaption></figure>
      <span class="sampleArrow">→</span>
      <figure>${sampleArt(hue)}<figcaption>${idn ? 'Sesudah' : 'After'}</figcaption></figure></div>
    <p class="sampleText">${idn ? 'Prompt sample edit gaya/warna: “' + esc(samplePrompt('i2i')) + '”' : 'Sample style/color edit prompt: “' + esc(samplePrompt('i2i')) + '”'}</p>`;
  if (cat === 't2v') return `${label}<div class="samplePoster">${sampleArt(hue)}
      <span class="samplePlay">▶</span><span class="sampleDur">${idn ? 'contoh poster klip · 5 dtk' : 'sample clip poster · 5s'}</span></div>
    <p class="sampleText">${idn ? 'Prompt sample adegan: “' + esc(samplePrompt('t2v')) + '” → klip pendek.' : 'Sample scene prompt: “' + esc(samplePrompt('t2v')) + '” → a short clip.'}</p>`;
  if (cat === 'i2t') return `${label}${sampleArt(hue)}
    <p class="sampleText">${idn ? 'Prompt sample: “' + esc(samplePrompt('i2t')) + '”' : 'Sample prompt: “' + esc(samplePrompt('i2t')) + '”'}</p>
    <p class="sampleText"><b>${idn ? 'Contoh hasil teks' : 'Sample text result'}:</b> ${idn
      ? '“Ilustrasi pegunungan dengan matahari terbit dan lembah hijau di bawahnya.”'
      : '“An illustration of mountains at sunrise with a green valley below.”'}</p>`;
  if (cat === 'v2t' && /whisper/i.test(m.id + ' ' + (m.techName || '')))
    return `${label}<p class="sampleText">${idn ? 'Prompt sample: “' + esc(samplePrompt('v2t')) + '”' : 'Sample prompt: “' + esc(samplePrompt('v2t')) + '”'}</p>
      <p class="sampleText"><b>${idn ? 'Contoh transkrip' : 'Sample transcript'}:</b> ${
      idn ? '“[00:00] Halo semuanya, hari ini kita akan membahas…”' : '“[00:00] Hello everyone, today we will talk about…”'}</p>
      <p class="muted">${idn ? 'Mesin transkripsinya belum terpasang; Video to Text sekarang menjelaskan frame via vision.' : 'Its transcription engine is not bundled yet; Video to Text currently explains frames via vision.'}</p>`;
  if (cat === 'v2t') return `${label}<div class="sampleFrames">${sampleArt(hue)}${sampleArt((hue + 40) % 360)}${sampleArt((hue + 80) % 360)}</div>
    <p class="sampleText">${idn ? 'Prompt sample: “' + esc(samplePrompt('v2t')) + '”' : 'Sample prompt: “' + esc(samplePrompt('v2t')) + '”'}</p>
    <p class="sampleText"><b>${idn ? 'Contoh hasil teks' : 'Sample text result'}:</b> ${idn
      ? '“Video memperlihatkan pegunungan saat matahari terbit, lalu kamera bergerak ke lembah.” Audio tidak ditranskripsi.'
      : '“The video shows mountains at sunrise, then the camera moves to the valley.” Audio is not transcribed.'}</p>`;
  if (cat === 'omni') return `${label}<div class="sampleChips">
      <span>Chat</span><span>${idn ? 'Baca gambar' : 'Read images'}</span><span>${idn ? 'Baca video (frame)' : 'Read video (frames)'}</span></div>
    <p class="sampleText">${idn ? 'Prompt sample multimodal: “' + esc(samplePrompt('omni')) + '”' : 'Multimodal sample prompt: “' + esc(samplePrompt('omni')) + '”'}</p>
    <div class="sampleChat"><p><b>${idn ? 'Kamu' : 'You'}:</b> ${q}</p><p><b>Agent:</b> ${a}</p></div>
    ${sampleArt(hue)}
    <p class="sampleText">${idn
      ? 'Satu model yang sama juga bisa menjelaskan gambar/video di atas. Generate gambar/video dan suara keluar tetap butuh model/jalur lain.'
      : 'The same model can also explain the image/video above. Image/video generation and speech output still need another model/path.'}</p>`;
  return label;
}
function dlButtons(id, dst, dl, useBtn, idn) {
  if (dst) return (dst.paused
      ? `<button class="primary" data-dlact="start" data-id="${id}">${t('resume')}</button>`
      : `<button data-dlact="pause" data-id="${id}">${t('pause')}</button>`)
    + `<button data-dlact="cancel" data-id="${id}">${t('cancelDl')}</button>`;
  if (dl) return useBtn + `<button data-dlact="del" data-id="${id}">${t('del')}</button>`;
  return `<button class="primary" data-dlact="start" data-id="${id}">${t('download')}</button>`;
}
function dlStatus(dst, dl, size, idn, active) {
  if (dst) { const pct = Math.round(dst.done / size * 100);
    return `${dst.paused ? (idn ? 'Dijeda' : 'Paused') : (idn ? 'Mendownload' : 'Downloading')} ${pct}%`; }
  if (dl) return active ? t('active') : t('downloaded');
  return t('notDl');
}
function chatCard(m, idn) {
  const dl = S.downloaded.find(d => d.file === m.file), dst = dlState[m.id];
  const isActive = catSource('chat') === 'local' && catLocalFile('chat') === m.file;
  return modelCard({ id: m.id, name: m.name,
    meta: `${fmtSize(m.size)} · RAM ${m.minRamGb} GB`,
    status: dlStatus(dst, dl, m.size, idn, isActive),
    barPct: dst ? Math.round(dst.done / m.size * 100) : undefined,
    search: (m.name + ' chat ' + m.tier + ' ' + m.badge + ' ' + (m.techName || '')).toLowerCase(), cats: 'chat', tag: m.tier, tier: m.tier, section: 'chat',
    info: `${esc(m.badge)} — ${esc(m.note)}<br><small>${esc(m.techName || m.file)}</small>`,
    sample: modelSampleHtml(m),
    buttons: dlButtons(m.id, dst, dl,
      `<button class="primary" data-dlact="use" data-id="${m.id}" ${isActive ? 'disabled' : ''}>${isActive ? t('active') : t('use')}</button>`, idn) });
}
function extraCard(m, idn, sectionCat) {
  const dst = dlState[m.id];
  const st = packageState(m);
  const ready = entryEngineReady(m);
  const total = entrySize(m);
  const myCats = [m.category, ...(m.also || [])].filter(c => CAT_KEYS.includes(c));
  const isActive = ready && st.complete && [...myCats, 'i2t', 'v2t', 'chat']
    .some(c => catSource(c) === 'local' && catLocalFile(c) === m.file);
  const status = dst
    ? `${dst.paused ? (idn ? 'Dijeda' : 'Paused') : (idn ? 'Mendownload' : 'Downloading')} ${Math.round(dst.done / total * 100)}% · ${st.okCount}/${st.fileCount} ${idn ? 'file lengkap' : 'files complete'}`
    : st.complete
      ? (isActive ? t('active')
        : ready ? `${t('downloaded')} · ${idn ? 'lengkap' : 'complete'} ${st.fileCount}/${st.fileCount} file`
        : `${t('downloaded')} · ${idn ? 'lengkap, tapi belum bisa dipakai (mesin belum ada)' : 'complete, but cannot be used yet (engine not bundled)'}`)
      : st.anyPresent
        ? `${idn ? 'Sebagian ada' : 'Partially present'} ${st.okCount}/${st.fileCount} file — ${idn ? 'belum lengkap' : 'incomplete'}`
        : t('notDl');
  const useBtn = !st.complete ? ''
    : !ready ? `<button class="primary" disabled title="${esc(idn ? m.engine : (m.engineEn || m.engine))}">${idn ? 'Belum bisa dipakai' : 'Cannot use yet'}</button>`
    : `<button class="primary" data-dlact="${m.mmproj ? 'usevision' : 'usecat'}" data-id="${m.id}" ${isActive ? 'disabled' : ''}>${isActive ? t('active') : t('use')}</button>`;
  const canPlay = ready && st.complete;
  const sampleBtn = m.category === 'tts'
    ? `<button data-dlact="ttssample" data-id="${m.id}" ${canPlay ? '' : 'disabled'}
        title="${esc(canPlay ? (idn ? 'Generate langsung: “' + TTS_SAMPLE_PHRASE + '” dengan suara model ini' : 'Generate live: “' + TTS_SAMPLE_PHRASE + '” with this model voice')
          : !st.complete ? (idn ? 'Download modelnya dulu sampai lengkap, lalu Play meng-generate kalimat sample dengan suara model ini.' : 'Download the complete model first; Play then generates the sample sentence with this model voice.')
          : (idn ? 'Model sudah lengkap, tapi mesin suaranya belum terpasang — Play jujur nonaktif. Pakai Play sample Suara Windows di atas.' : 'Model is complete, but its voice engine is not bundled — Play stays honestly disabled. Use the Windows voice Play sample above.'))}">▶ ${idn ? 'Play sample' : 'Play sample'}</button>`
    : '';
  // Mesin belum jalan: label tombol download-nya sendiri sudah memperingatkan
  // (kliknya pun wajib konfirmasi dulu, lihat handler 'start').
  const dlSuffix = ready ? '' : (idn ? ' (belum bisa dipakai)' : ' (cannot use yet)');
  const buttons = dst
    ? (dst.paused
        ? `<button class="primary" data-dlact="start" data-id="${m.id}">${t('resume')}${dlSuffix}</button>`
        : `<button data-dlact="pause" data-id="${m.id}">${t('pause')}</button>`)
      + `<button data-dlact="cancel" data-id="${m.id}">${t('cancelDl')}</button>` + sampleBtn
    : st.complete
      ? useBtn + sampleBtn + `<button data-dlact="del" data-id="${m.id}">${t('del')}</button>`
      : st.anyPresent
        ? `<button class="primary" data-dlact="start" data-id="${m.id}">${idn ? 'Download sisanya' : 'Download the rest'}${dlSuffix}</button>`
          + sampleBtn + `<button data-dlact="del" data-id="${m.id}">${t('del')}</button>`
        : `<button class="primary" data-dlact="start" data-id="${m.id}">${t('download')}${dlSuffix}</button>` + sampleBtn;
  const fileList = st.files.map(f =>
    `<br><small>${f.ok ? '✓' : '○'} ${esc(f.file)} · ${fmtSize(f.size)}</small>`).join('');
  return modelCard({ id: m.id, name: m.name,
    meta: `${fmtSize(total)} · RAM ${m.minRamGb} GB${st.fileCount > 1 ? ` · ${st.fileCount} file · ${idn ? 'satu paket' : 'one package'}` : ''}`,
    status,
    barPct: dst ? Math.round(dst.done / total * 100) : undefined,
    search: (m.name + ' ' + (m.techName || '') + ' ' + m.category + ' ' + (m.also || []).join(' ') + ' ' + m.badge + ' ' + (m.tier || '')).toLowerCase(),
    cats: [m.category, ...(m.also || [])].join(' '), tag: m.tier, tier: m.tier, section: sectionCat || m.category,
    info: `${esc(m.badge)} — ${esc(idn ? m.note : (m.noteEn || m.note))}<br>${esc(idn ? m.engine : (m.engineEn || m.engine))}`
      + (m.techName ? `<br><small>${esc(m.techName)}</small>` : '') + fileList
      + `<br>${idn ? 'Lisensi' : 'License'}: ${esc(m.license)}`,
    sample: modelSampleHtml(sectionCat ? { ...m, category: sectionCat } : m),
    // Peringatan TERLIHAT di kartu TTS mesin-mati (bukan cuma tooltip/info
    // terlipat): Play nonaktif itu disengaja, bukan bug download.
    warn: m.category === 'tts' && !ready
      ? (idn ? '⚠ Belum bisa dipakai di v1.8.5 — mesin suara (ONNX + fonemizer) belum terpasang, jadi Play sample nonaktif walau sudah didownload. Yang jalan: Suara perangkat di atas / Cloud.'
             : '⚠ Cannot be used in v1.8.5 yet — the voice engine (ONNX + phonemizer) is not bundled, so Play sample stays disabled even when downloaded. What works: device voices above / Cloud.')
      : '',
    buttons });
}
// Pengaturan ringkas per kategori (cloud/suara yang jalan sekarang).
function catSettingsHtml(cat, idn) {
  const ratios = ['1:1','16:9','9:16','4:3','3:4','3:2','2:3','21:9'];
  const ratioSel = (idAttr, cur) => `<select id="${idAttr}">${ratios.map(o => `<option ${o === cur ? 'selected' : ''}>${o}</option>`).join('')}</select>`;
  const cost = `<label class="checkRow"><input type="checkbox" id="catCost-${cat}" ${S.settings.bools.media_cost_confirm !== false ? 'checked' : ''}> ${idn ? 'Konfirmasi biaya' : 'Confirm cost'}</label>`;
  const useMode = `<button class="primary" data-catuse="${cat}" style="flex:1">${idn ? 'Pakai di composer' : 'Use in composer'}</button>`;
  const gallery = `<button data-catgallery="${cat}" style="flex:1">${t('gallery')}</button>`;
  if (cat === 'chat') return `<div class="row">
      <button id="openFolder-${cat}">${idn ? 'Folder model' : 'Models folder'}</button>
      <button id="importGguf-${cat}">${idn ? 'Impor GGUF' : 'Import GGUF'}</button>
      <span style="flex:1"></span>
      <span class="seg">${[idn ? 'Singkat' : 'Short', 'Normal', idn ? 'Panjang' : 'Long'].map((n, idx) =>
        `<button data-len="${idx}" class="${S.settings.ints.local_answer_length === idx ? 'on' : ''}" title="${[256,512,1024][idx]} token">${n}</button>`).join('')}</span>
    </div><p class="muted" id="modelStat-${cat}"></p>`;
  if (cat === 't2i' || cat === 'i2i') return `
    ${field(idn ? 'Rasio gambar' : 'Image ratio', ratioSel('catRatio-${cat}', S.settings.strings.media_ratio || '1:1'))}
    ${cost}<div class="row">${useMode}${gallery}</div>`;
  if (cat === 't2v') return `
    <div class="row"><div style="flex:1">${field(idn ? 'Durasi (detik)' : 'Duration (seconds)', `<select id="catDuration-${cat}">${['5','10'].map(o => `<option ${o === (S.settings.strings.media_video_duration || '5') ? 'selected' : ''}>${o}</option>`).join('')}</select>`)}</div>
    <div style="flex:1">${field(idn ? 'Rasio video' : 'Video ratio', ratioSel('catVidRatio-${cat}', S.settings.strings.media_video_ratio || '16:9'))}</div></div>
    ${field(idn ? 'JSON tambahan provider video (opsional)' : 'Extra video provider JSON (optional)', `<input id="catFalExtra-${cat}" placeholder='{"negative_prompt":"blur"}' value="${esc(S.settings.strings.media_fal_extra || '')}">`)}
    ${cost}<div class="row">${useMode}${gallery}</div>`;
  if (cat === 'tts') return ttsAvailable() ? `
    <div class="field"><div id="ttsVoice-${cat}"></div></div>
    ${field(idn ? 'Kecepatan' : 'Speed', `<div class="row"><input type="range" id="ttsRate-${cat}" min="0.5" max="2" step="0.1" style="flex:1" value="${esc(S.settings.strings.tts_rate || '1')}"><span id="ttsRateVal-${cat}" style="width:52px">${esc(S.settings.strings.tts_rate || '1')}x</span></div>`)}
    <div class="row"><button id="ttsTest-${cat}">${idn ? 'Tes suara' : 'Test voice'}</button><button id="ttsStop-${cat}">${idn ? 'Berhenti' : 'Stop'}</button>${useMode}</div>
    ${(() => { const cp = providers().find(x => x.id === catCloudId('tts'));
      return cp ? `<div class="row"><div style="flex:1">${field((idn ? 'Model TTS Cloud · ' : 'Cloud TTS model · ') + cp.name, `<input id="ttsCloudModel-${cat}" value="${esc(ttsModelVal(cp))}">`)}</div>
    <div style="flex:1">${field(idn ? 'Suara Cloud (voice/voice ID)' : 'Cloud voice (voice/voice ID)', `<input id="ttsCloudVoice-${cat}" value="${esc(ttsVoiceVal(cp))}">`)}</div></div>
    <p class="muted">${esc(provPreset(cp)?.[idn ? 'note' : 'noteEn'] || '')} ${idn ? 'Sample Text to Speech Cloud di pemilih Cloud mengucapkan persis “' + TTS_SAMPLE_PHRASE + '” setelah konfirmasi kuota/biaya (sample kategori lain beda, sesuai kemampuannya).' : 'The Cloud Text to Speech Sample in the picker speaks exactly “' + TTS_SAMPLE_PHRASE + '” after cost/quota confirmation (other categories have their own samples).'}</p>`
      : `<p class="muted">${idn ? 'Belum ada provider TTS Cloud — tambah preset ElevenLabs/OpenAI/Gemini/Hugging Face di menu Provider.' : 'No Cloud TTS provider yet — add an ElevenLabs/OpenAI/Gemini/Hugging Face preset in Provider.'}</p>`; })()}`
    : `<p class="statusErr">${idn ? 'Text to Speech tidak tersedia di perangkat ini.' : 'Text to Speech is not available on this device.'}</p>`;
  if (cat === 'i2t') {
    const act = activeProv();
    const suggestions = [
      [0, 'openai/gpt-4o-mini', 'OpenRouter'], [0, 'google/gemini-2.5-flash', 'OpenRouter'],
      [0, 'qwen/qwen2.5-vl-72b-instruct', 'OpenRouter'], [1, 'gpt-4o-mini', 'OpenAI'],
      [5, 'llava', 'Ollama'], [5, 'llama3.2-vision', 'Ollama'], [5, 'moondream', 'Ollama'],
    ];
    return `<p class="muted" style="margin-top:0">${idn ? 'Saran model Cloud vision:' : 'Cloud vision model suggestions:'}</p>
      ${suggestions.map(([pi, model, prov]) => `<div class="row" style="justify-content:space-between;margin:4px 0"><span class="mono">${esc(model)} <span class="muted">· ${prov}</span></span><button data-vision="${pi}|${esc(model)}">${t('use')}</button></div>`).join('')}
      <div class="row" style="margin-top:8px">${useMode}</div>`;
  }
  if (cat === 'omni') return `<p class="muted" style="margin-top:0">${idn
      ? 'Satu model: Chat + Image to Text + Video to Text. Generate gambar/video tetap model khusus.'
      : 'One model: Chat + Image to Text + Video to Text. Image/video generation still needs a specialized model.'}</p>
    <div class="row"><button class="primary" data-catuse="chat" style="flex:1">${idn ? 'Pakai di composer' : 'Use in composer'}</button></div>`;
  if (cat === 'v2t') return `<p class="muted" style="margin-top:0">${idn
      ? 'Dari frame video saja — audio TIDAK ditranskripsi.' : 'From video frames only — audio is NOT transcribed.'}</p>
    <div class="row">${useMode}</div>`;
  return '';
}
function catEntries(cat) {
  return cat === 'chat' ? S.catalog
    : (S.extraCatalog || []).filter(m => m.category === cat || (m.also || []).includes(cat));
}
function renderModels() {
  const idn = lang === 'id', st = S.storage || {};
  const imported = S.downloaded.filter(d => !d.catalogId && (!d.category || d.category === 'chat'));
  const sections = MODEL_CATS.map(([cat, name]) => {
    const entries = catEntries(cat);
    // Jumlah terdownload lengkap; model Chat hasil impor ikut terhitung.
    const extra = cat === 'chat' ? imported.length : 0;
    const dlCount = entries.filter(m => packageState(m).complete).length + extra;
    const totalCount = entries.length + extra;
    let cards = '';
    const sorted = [...entries].sort((a, b) => tierRank(a) - tierRank(b));
    if (cat === 'chat') {
      // Langsung daftar model (urut Ringan -> Uncensored), tanpa lipatan
      // subkategori; tingkat/Impor cukup label kecil di kartu.
      cards = sorted.map(m => chatCard(m, idn)).join('');
      if (imported.length) cards += imported.map(d => {
        const isActive = catSource('chat') === 'local' && catLocalFile('chat') === d.file;
        return modelCard({ id: 'imp-' + d.file, name: d.name, meta: fmtSize(d.size),
          status: isActive ? t('active') : t('downloaded'), tag: idn ? 'Impor' : 'Imported',
          search: (d.name + ' chat impor import').toLowerCase(), cats: 'chat', tier: 'Impor', section: 'chat', info: '',
          sample: modelSampleHtml({ id: d.file, name: d.name, category: 'chat' }),
          buttons: `<button class="primary" data-dlact="usefile" data-file="${esc(d.file)}" ${isActive ? 'disabled' : ''}>${isActive ? t('active') : t('use')}</button>
            <button data-dlact="delfile" data-file="${esc(d.file)}">${t('del')}</button>` });
      }).join('');
    } else {
      cards = sorted.map(m => extraCard(m, idn, cat)).join('')
        || `<p class="muted">${idn ? 'Belum ada model offline untuk kategori ini.' : 'No offline model for this category yet.'}</p>`;
    }
    // TTS: katalog unduhan Piper/Kokoro BUKAN pilihan utama — mesinnya belum
    // jalan, jadi ditaruh paling bawah, terlipat default, dengan banner
    // peringatan yang terlihat sebelum kartu/tombol Download mana pun.
    // Di atasnya yang berfungsi: pemilih Cloud/Local (Local = suara
    // perangkat) + daftar suara perangkat ringkas. Katalognya tetap
    // 10 model bertingkat; yang sudah terdownload tetap bisa dihapus.
    const tierCards = cat !== 'tts' ? tierChipsHtml(cat, entries, idn) + cards
      : `<div class="ttsDl">
          <button class="ttsDlHead" data-ttsdl-toggle="1" aria-expanded="${ttsDownloadsOpen}">
            <span>${idn ? 'Model suara unduhan (Piper/Kokoro) — belum bisa dipakai di v1.8.5' : 'Downloadable voice models (Piper/Kokoro) — cannot be used in v1.8.5 yet'} · ${entries.length} model</span>
            <span style="flex:1"></span><span class="ttsDlChevron ${ttsDownloadsOpen ? 'open' : ''}" aria-hidden="true">▾</span></button>
          <p class="modelWarn">${idn
            ? '⚠ Jangan download kalau mau langsung pakai: mesin suara model-model ini (ONNX + fonemizer) belum terpasang di v1.8.5, jadi walau download selesai, modelnya belum bisa dipilih dan Play sample-nya nonaktif. Yang jalan sekarang: Suara perangkat (Local) di atas atau Text to Speech Cloud. Download di sini hanya untuk persiapan, dan akan diminta konfirmasi dulu.'
            : '⚠ Do not download these if you want to use them right away: their voice engine (ONNX + phonemizer) is not bundled in v1.8.5, so even after downloading they cannot be selected and Play sample stays disabled. What works now: device voices (Local) above or Cloud Text to Speech. Downloading here is only for later, and asks for confirmation first.'}</p>
          <div id="ttsDlBody" class="${ttsDownloadsOpen ? '' : 'hidden'}">${tierChipsHtml(cat, entries, idn)}${cards}</div>
        </div>`;
    return `<div class="catSection" data-catsection="${cat}">
      <button class="catHead" data-cathead="${cat}" aria-expanded="${openCats.has(cat)}">
        <span class="catIcon" aria-hidden="true">${MODEL_CAT_ICONS[cat] || ''}</span>
        <span class="catHeadName">${name}</span>
        <span class="catCount">${dlCount}/${totalCount} ${idn ? 'terdownload' : 'downloaded'}</span>
        <span style="flex:1"></span>
        <span class="catChevron ${openCats.has(cat) ? 'open' : ''}" aria-hidden="true">▾</span></button>
      <div id="catbody-${cat}" class="catBody ${openCats.has(cat) ? '' : 'hidden'}">
        ${CAT_KEYS.includes(cat) ? srcPickHtml(cat, true) : ''}${catSettingsHtml(cat, idn)}${tierCards}</div></div>`;
  }).join('');
  openPanelHtml(t('models'), `
    <input id="catalogSearch" placeholder="${idn ? 'Cari model…' : 'Search models…'}" value="${esc(modelQuery)}">
    <p class="muted modelMeta">RAM ${S.totalRamGb} GB${st.freeSize ? ' · ' + (idn ? 'bebas' : 'free') + ' ' + fmtSize(st.freeSize) : ''}</p>
    ${sections}<p class="muted" id="catStat"></p>`);
  wireSrcPick(document, () => openPanel('models'));
  // Lipat/buka tanpa render ulang.
  document.querySelectorAll('[data-cathead]').forEach(b => b.onclick = () => {
    const cat = b.dataset.cathead, open = !openCats.has(cat);
    open ? openCats.add(cat) : openCats.delete(cat);
    $('catbody-' + cat).classList.toggle('hidden', !open);
    b.setAttribute('aria-expanded', String(open));
    b.querySelector('.catChevron').classList.toggle('open', open);
  });
  // Lipat/buka katalog unduhan TTS tanpa render ulang.
  document.querySelectorAll('[data-ttsdl-toggle]').forEach(b => b.onclick = () => {
    ttsDownloadsOpen = !ttsDownloadsOpen;
    const bodyEl = $('ttsDlBody'); if (bodyEl) bodyEl.classList.toggle('hidden', !ttsDownloadsOpen);
    b.setAttribute('aria-expanded', String(ttsDownloadsOpen));
    const chev = b.querySelector('.ttsDlChevron'); if (chev) chev.classList.toggle('open', ttsDownloadsOpen);
  });
  document.querySelectorAll('[data-info]').forEach(b => b.onclick = () => $('info-' + b.dataset.info).classList.toggle('hidden'));
  document.querySelectorAll('[data-sample]').forEach(b => b.onclick = () => {
    const box = $('sample-' + b.dataset.sample); if (box) box.classList.toggle('hidden'); });
  const applyFilter = () => {
    const q = modelQuery.trim().toLowerCase();
    const anyByCat = {};
    document.querySelectorAll('[data-search]').forEach(c => {
      const tier = tierFilter[c.dataset.section] || '';
      const show = (!q || c.dataset.search.includes(q)) && (!tier || c.dataset.tier === tier);
      c.style.display = show ? '' : 'none';
      if (show) anyByCat[c.dataset.section] = true;
    });
    document.querySelectorAll('[data-catsection]').forEach(sec => {
      const cat = sec.dataset.catsection, any = !!anyByCat[cat];
      sec.style.display = !q || any ? '' : 'none';
      $('catbody-' + cat).classList.toggle('hidden', q ? !any : !openCats.has(cat));
    });
    // Hasil cari model suara unduhan harus terlihat: buka lipatannya selama
    // pencarian cocok; tanpa pencarian kembali ke pilihan lipatan user.
    const dlBody = $('ttsDlBody');
    if (dlBody) dlBody.classList.toggle('hidden', q ? !anyByCat.tts : !ttsDownloadsOpen);
  };
  document.querySelectorAll('[data-tierfilter]').forEach(b => b.onclick = () => {
    const [cat, tier] = b.dataset.tierfilter.split('|');
    tierFilter[cat] = tier;
    document.querySelectorAll('[data-tierfilter]').forEach(x => {
      if (!x.dataset.tierfilter.startsWith(cat + '|')) return;
      const on = x.dataset.tierfilter === cat + '|' + tier;
      x.classList.toggle('on', on); x.setAttribute('aria-pressed', String(on));
    });
    applyFilter();
  });
  $('catalogSearch').oninput = () => { modelQuery = $('catalogSearch').value; applyFilter(); };
  applyFilter();
  const refresh = async () => { S = await window.mz.getState(); dlState = S.partials || {}; renderAll(); openPanel('models'); };
  document.querySelectorAll('[data-dlact]').forEach(b => b.onclick = async () => {
    const m = [...S.catalog, ...(S.extraCatalog || [])].find(x => x.id === b.dataset.id);
    const act = b.dataset.dlact;
    if (act === 'usefile' || act === 'delfile') {
      if (act === 'delfile' && !await askConfirm((idn ? 'Hapus model ' : 'Delete model ') + b.dataset.file + '?')) return;
      if (act === 'usefile') setCatChoice('chat', 'local', b.dataset.file);
      else { await window.mz.modelDelete(b.dataset.file); clearDeletedLocal(b.dataset.file); }
      persistSettings(); renderAll(); if (act === 'delfile') refresh(); else openPanel('models');
      return;
    }
    if (!m) return;
    if (act === 'ttssample') {
      // Hanya jalan bila mesinnya benar-benar ada; selain itu tombol mati.
      if (entryEngineReady(m) && packageState(m).complete) {
        // Generate langsung dengan suara model ini, bukan file statis.
        $('status').textContent = (idn ? 'Sample ' : 'Sample ') + m.name + ': “' + TTS_SAMPLE_PHRASE + '”';
        try {
          const r = await window.mz.ttsFile({ text: TTS_SAMPLE_PHRASE, source: 'local', category: 'tts',
            localModel: m.file, rate: S.settings.strings.tts_rate || '1', lang: idn ? 'id-ID' : 'en-US' });
          if (r.dataUrl) { mediaPreview[r.file] = r.dataUrl; new Audio(r.dataUrl).play(); }
          S.media = r.media;
        } catch (e) { $('status').textContent = 'Error: ' + e.message; }
      }
      return;
    }
    if (act === 'start') {
      const free = (S.storage || {}).freeSize || 0;
      const pkgSize = entrySize(m);
      const missingBytes = packageState(m).files.filter(f => !f.ok).reduce((a, f) => a + f.size, 0);
      // PERINGATAN SEBELUM download model yang mesinnya belum jalan (Piper/
      // Kokoro, Whisper, SD, Wan): download selesai pun belum bisa dipakai,
      // jadi user harus menyetujui itu secara eksplisit dulu — bukan baru
      // tahu setelah file-nya turun dan Play-nya nonaktif.
      if (!entryEngineReady(m) && !await askConfirm(idn
        ? `⚠ ${m.name} (${fmtSize(missingBytes)}) BELUM BISA DIPAKAI di v1.8.5.\n\n`
          + 'Mesin Local model ini belum terpasang, jadi setelah download selesai pun modelnya belum bisa dipilih'
          + (m.category === 'tts' ? ' dan Play sample-nya tetap nonaktif' : '') + '.\n\n'
          + (m.category === 'tts'
            ? 'Yang jalan sekarang: Suara perangkat (Local) atau Text to Speech Cloud.\n\n'
            : 'Pakai jalur Cloud di pemilih model untuk sekarang.\n\n')
          + 'Tetap download hanya untuk persiapan nanti?'
        : `⚠ ${m.name} (${fmtSize(missingBytes)}) CANNOT BE USED in v1.8.5 yet.\n\n`
          + 'Its Local engine is not bundled, so even after the download finishes it cannot be selected'
          + (m.category === 'tts' ? ' and its Play sample stays disabled' : '') + '.\n\n'
          + (m.category === 'tts'
            ? 'What works now: device voices (Local) or Cloud Text to Speech.\n\n'
            : 'Use the Cloud path in the model picker for now.\n\n')
          + 'Download anyway, only to prepare for later?')) return;
      if (free && free < missingBytes * 1.05) { $('catStat').className = 'statusErr';
        $('catStat').textContent = (idn ? 'Ruang disk tidak cukup untuk ' : 'Not enough disk space for ') + m.name + '.'; return; }
      if (S.totalRamGb && S.totalRamGb < m.minRamGb && !await askConfirm(idn
        ? `RAM ${S.totalRamGb} GB di bawah minimum ${m.minRamGb} GB untuk ${m.name}. Tetap download?`
        : `RAM ${S.totalRamGb} GB is below the ${m.minRamGb} GB minimum for ${m.name}. Download anyway?`)) return;
      dlState[m.id] = { done: dlState[m.id]?.done || packageState(m).files.filter(f => f.ok).reduce((a, f) => a + f.size, 0), size: pkgSize, paused: false };
      window.mz.downloadStart(m.id); openPanel('models');
    }
    if (act === 'pause') { if (dlState[m.id]) dlState[m.id].paused = true; window.mz.downloadPause(m.id); openPanel('models'); }
    if (act === 'cancel') { if (!await askConfirm((idn ? 'Batalkan download ' : 'Cancel download ') + m.name + '?')) return;
      window.mz.downloadCancel(m.id); delete dlState[m.id]; setTimeout(refresh, 400); }
    if (act === 'use') { setCatChoice('chat', 'local', m.file); openPanel('models'); }
    if (act === 'usecat') {
      for (const c of [m.category, ...(m.also || [])].filter(c => CAT_KEYS.includes(c)))
        setCatChoice(c, 'local', m.file);
      openPanel('models');
    }
    if (act === 'usevision') {
      // Vision dipakai Image to Text + Video to Text; omni juga Chat.
      setCatChoice('i2t', 'local', m.file); setCatChoice('v2t', 'local', m.file);
      if (m.category === 'omni') setCatChoice('chat', 'local', m.file);
      openPanel('models');
    }
    if (act === 'del') { if (!await askConfirm((idn ? 'Hapus model ' : 'Delete model ') + m.name + '?')) return;
      const files = entryFiles(m).map(f => f.file);
      await window.mz.modelDelete(files); clearDeletedLocal(files);
      refresh(); }
  });
  // Pengaturan per kategori (ID bersuffix kategori, aman dibuka bersamaan).
  const saveCatFields = cat => {
    const g = idAttr => $(idAttr + '-' + cat);
    if (g('catRatio')) S.settings.strings.media_ratio = g('catRatio').value;
    if (g('catDuration')) S.settings.strings.media_video_duration = g('catDuration').value;
    if (g('catVidRatio')) S.settings.strings.media_video_ratio = g('catVidRatio').value;
    if (g('catFalExtra')) S.settings.strings.media_fal_extra = g('catFalExtra').value.trim();
    if (g('catCost')) S.settings.bools.media_cost_confirm = g('catCost').checked;
    persistSettings(); renderComposerMode();
  };
  for (const [cat] of MODEL_CATS) {
    const g = idAttr => $(idAttr + '-' + cat);
    ['catRatio','catDuration','catVidRatio','catFalExtra','catCost'].forEach(idAttr => {
      if (g(idAttr)) g(idAttr).onchange = () => saveCatFields(cat);
    });
  }
  document.querySelectorAll('[data-catuse]').forEach(b => b.onclick = () => {
    saveCatFields(b.dataset.catuse); closePanel(); setComposerMode(b.dataset.catuse, true);
  });
  document.querySelectorAll('[data-catgallery]').forEach(b => b.onclick = () => { saveCatFields(b.dataset.catgallery); openPanel('gallery'); });
  if ($('openFolder-chat')) $('openFolder-chat').onclick = () => window.mz.openModelsFolder();
  if ($('importGguf-chat')) $('importGguf-chat').onclick = async () => {
    try { const r = await window.mz.importGguf();
      if (r.ok) { S = await window.mz.getState(); renderAll(); openPanel('models');
        $('modelStat-chat').textContent = (idn ? 'Terimpor: ' : 'Imported: ') + r.imported.join(', '); }
    } catch (e) { $('modelStat-chat').className = 'statusErr'; $('modelStat-chat').textContent = e.message; }
  };
  document.querySelectorAll('[data-len]').forEach(b => b.onclick = () => {
    S.settings.ints.local_answer_length = +b.dataset.len; persistSettings(); openPanel('models');
  });
  document.querySelectorAll('[data-vision]').forEach(b => b.onclick = () => {
    const [pi, model] = b.dataset.vision.split('|');
    const p = ensurePresetProv(+pi, model, false);
    setCatChoice('i2t', 'cloud', p.id); openPanel('models');
  });
  if ($('ttsVoice-tts')) {
    fillTtsVoices($('ttsVoice-tts'));
    $('ttsRate-tts').oninput = () => { $('ttsRateVal-tts').textContent = $('ttsRate-tts').value + 'x'; };
    $('ttsRate-tts').onchange = () => { S.settings.strings.tts_rate = $('ttsRate-tts').value; persistSettings(); renderComposerMode(); };
    $('ttsTest-tts').onclick = () => speakText(TTS_SAMPLE_PHRASE);
    $('ttsStop-tts').onclick = stopSpeak;
    if ($('ttsCloudModel-tts')) $('ttsCloudModel-tts').onchange = () => {
      const cp = providers().find(x => x.id === catCloudId('tts'));
      if (cp) S.settings.strings['tts_model_' + provKind(cp)] = $('ttsCloudModel-tts').value.trim();
      persistSettings(); renderComposerMode(); };
    if ($('ttsCloudVoice-tts')) $('ttsCloudVoice-tts').onchange = () => {
      const cp = providers().find(x => x.id === catCloudId('tts'));
      if (cp) S.settings.strings['tts_voice_' + provKind(cp)] = $('ttsCloudVoice-tts').value.trim();
      persistSettings(); };
  }
}
function clearDeletedLocal(fileOrFiles) {
  const files = Array.isArray(fileOrFiles) ? fileOrFiles : [fileOrFiles];
  for (const cat of CAT_KEYS)
    if (files.includes(S.settings.strings['cat_local_' + cat])) delete S.settings.strings['cat_local_' + cat];
  if (files.includes(S.settings.strings.local_model)) {
    S.settings.strings.local_model = '';
    if (S.settings.ints.mode === 1) S.settings.ints.mode = 0;
  }
  persistSettings(); renderAll(); renderComposerMode();
}
// Masuk Kelola Model dari composer/pemilih: tetap semua kategori terlipat
// (argumen kategori hanya konteks pemanggil, tidak membuka kategori itu).
function openModelsCat(cat) {
  resetModelFolds();
  openPanel('models');
}

// ---------- Provider: daftar sederhana, tambah/edit/hapus ----------
// Tiap entri: nama bebas, Base URL, API key (safeStorage, tidak ikut backup),
// model default. Provider aktif dipilih di sini atau dari chip mode di chat;
// memilihnya benar-benar memakai Base URL + key + model entri itu.
const providers = () => (Array.isArray(S.settings.providers) ? S.settings.providers : []);
const activeProv = () => providers().find(p => p.id === S.settings.strings.active_provider) || providers()[0] || null;
function setActiveProv(id) { setCatChoice('chat', 'cloud', id); }
const newProvId = () => 'p' + Date.now().toString(36) + Math.floor(Math.random() * 9999);
// Entri untuk preset legacy (saran vision): pakai yang ada, atau buat baru
// dengan secret lama supaya API key tersimpan langsung kepakai.
function ensurePresetProv(legacyIdx, model, activateChat = true) {
  let p = providers().find(x => x.secret === 'apikey_' + legacyIdx);
  if (!p) {
    const preset = (S.providerPresets || []).find(x => x.legacy === legacyIdx) || S.presets[legacyIdx];
    p = { id: 'legacy-' + legacyIdx, name: preset.name.replace(/ \(LAN PC\)$/, ''),
      base: S.settings.strings['base_' + legacyIdx] || preset.base, model: model || preset.model,
      secret: 'apikey_' + legacyIdx, kind: preset.kind, caps: preset.caps };
    S.settings.providers = [...providers(), p];
  }
  if (model) p.model = model;
  if (activateChat) setActiveProv(p.id); else { persistSettings(); renderAll(); }
  return p;
}
// Chip kategori ringkas (konsisten Android): Chat · TTS · Video · Gambar ·
// Edit gambar · Vision (Image/Video to Text digabung satu chip Vision).
const CAP_CHIP = { chat: ['Chat', 'Chat'], tts: ['TTS', 'TTS'], t2v: ['Video', 'Video'],
  t2i: ['Gambar', 'Image'], i2i: ['Edit gambar', 'Edit image'],
  i2t: ['Vision', 'Vision'], v2t: ['Vision', 'Vision'] };
function capsChips(caps) {
  const seen = [];
  for (const c of caps || []) {
    const label = (CAP_CHIP[c] || [c, c])[lang === 'id' ? 0 : 1];
    if (!seen.includes(label)) seen.push(label);
  }
  return `<span class="capsChips">${seen.map(l => `<span class="capChip">${esc(l)}</span>`).join('')}</span>`;
}
// Grup preset Tambah provider per kategori (ikon sama dengan composer):
// preset tampil di tiap grup yang memang mampu ia layani.
const PROV_GROUPS = [
  { key: 'chat', label: ['Chat', 'Chat'], icon: 'chat', match: caps => caps.includes('chat') },
  { key: 'tts', label: ['TTS', 'TTS'], icon: 'tts', match: caps => caps.includes('tts') },
  { key: 'video', label: ['Video', 'Video'], icon: 't2v', match: caps => caps.includes('t2v') },
  { key: 'gambar', label: ['Gambar', 'Image'], icon: 't2i', match: caps => caps.includes('t2i') || caps.includes('i2i') },
  { key: 'vision', label: ['Vision', 'Vision'], icon: 'i2t', match: caps => caps.includes('i2t') || caps.includes('v2t') },
];
// Kategori Sample utama provider ini (prompt sample-nya sesuai kategori itu;
// frasa sapaan hanya untuk TTS). Media: value = id provider media (= kind).
function provSampleTarget(p) {
  const kind = provKind(p), caps = provCaps(p);
  const byKind = { elevenlabs: 'tts', fal: 't2v', stability: 't2i',
    pollinations: 't2v', replicate: 't2v', huggingface: 't2v' };
  const cat = byKind[kind] && caps.includes(byKind[kind]) ? byKind[kind]
    : caps.includes('chat') ? 'chat' : caps[0];
  if (!cat) return null;
  return { cat, value: (cat === 't2i' || cat === 'i2i' || cat === 't2v') ? kind : p.id };
}
function renderProviders() {
  const idn = lang === 'id';
  const list = providers(), act = activeProv();
  const imgP = imgProv();
  const vidP = (S.videoProviders || []).find(x => x.id === (S.settings.strings.media_video_provider || 'fal'))
    || (S.videoProviders || [])[0];
  const imgShared = providers().find(p => p.secret === imgP?.secret);
  const vidShared = providers().find(p => p.secret === vidP?.secret)
    || (imgP?.secret === vidP?.secret ? { name: mediaProvName(imgP) } : null);
  const noteOf = x => x?.[idn ? 'note' : 'noteEn'] || x?.note || '';
  const d = provDraft; // isian form edit yang belum disimpan (anti hilang saat render ulang)
  const keyInput = (inputId, secret, label) => field(label + (S.hasKeys[secret] ? ` <span class="savedBadge">${idn ? 'tersimpan' : 'saved'}</span>` : ''),
    `<input id="${inputId}" type="password" autocomplete="off" placeholder="${S.hasKeys[secret] ? '••••••••' : 'API key'}">`);
  // Form ringkas: nama + Base URL + kategori sudah terisi dari preset,
  // user tinggal API key + model (nama/Base URL tetap bisa diedit).
  const editForm = p => `<div class="provEdit">
    <div class="row" style="margin-bottom:10px">${capsChips(provCaps(p))}
      <span class="muted">${idn ? 'kategori otomatis dari preset' : 'categories auto-filled from the preset'}</span></div>
    ${keyInput('provKey', p.secret, 'API key')}
    <div class="keyRow"><label class="checkRow"><input type="checkbox" id="provShowKey"> ${idn ? 'Tampilkan' : 'Show'}</label>
      ${S.hasKeys[p.secret] ? `<button id="provDelKey" class="quietBtn">${idn ? 'Hapus key' : 'Delete key'}</button>` : ''}</div>
    ${field(idn ? 'Model' : 'Model', `<input id="provModel" value="${esc(d.model ?? p.model)}">`)}
    <div class="row"><div style="flex:1">${field(idn ? 'Nama' : 'Name', `<input id="provName" value="${esc(d.name ?? p.name)}">`)}</div>
      <div style="flex:2">${field('Base URL', `<input id="provBase" placeholder="https://…/v1" value="${esc(d.base ?? p.base)}">`)}</div></div>
    <p class="muted">${esc(noteOf(provPreset(p)))} ${idn ? 'Key milikmu, tidak ikut backup.' : 'Your key, never in backups.'}</p>
    ${['fal','stability','replicate','pollinations'].includes(provKind(p))
      ? `<p class="muted">${idn ? 'Model/endpoint diisi manual.' : 'Set the model/endpoint manually.'}</p>`
      : `<div class="row"><button id="provFetch">${idn ? 'Ambil daftar model' : 'Fetch models'}</button>
      <button id="provTest">${idn ? 'Tes koneksi' : 'Test connection'}</button></div>`}
    <div id="modelList"></div>
    <p class="muted" id="provStat"></p>
    <div class="row"><button class="primary" id="provSave" style="flex:1">${t('save')}</button>
      <button id="provCancel" style="flex:1">${idn ? 'Batal' : 'Cancel'}</button></div>
  </div>`;
  const rows = list.map(p => {
    const isAct = catSource('chat') === 'cloud' && p.id === catCloudId('chat');
    const smp = provSampleTarget(p);
    return `<div class="provRow ${isAct ? 'on' : ''}">
      <span class="provInitial" aria-hidden="true">${esc((p.name || '?').trim().charAt(0).toUpperCase())}</span>
      <div class="provMain"><b>${esc(p.name)}</b>${isAct ? ` <span class="savedBadge">${t('active')}</span>` : ''}
        ${S.hasKeys[p.secret] ? '<span class="savedBadge">key ✓</span>' : `<span class="srcBadge warn">${idn ? 'key belum ada' : 'no key'}</span>`}
        <small>${esc(p.model || '—')}</small>${capsChips(provCaps(p))}</div>
      ${smp ? `<button data-provsample="${smp.cat}|${esc(smp.value)}"
        title="${esc(idn ? 'Sample ' + catName(smp.cat) + ': “' + samplePrompt(smp.cat) + '” (konfirmasi biaya/kuota dulu)'
                         : catName(smp.cat) + ' sample: “' + samplePrompt(smp.cat) + '” (cost/quota confirmation first)')}">▶ Sample</button>` : ''}
      ${provCaps(p).includes('chat') ? `<button data-provuse="${p.id}" ${isAct ? 'disabled' : ''}>${t('use')}</button>` : ''}
      <button data-provedit="${p.id}">Edit</button>
      <button data-provdel="${p.id}">${t('del')}</button>
    </div>${provEditId === p.id ? editForm(p) : ''}`;
  }).join('');
  // Pilihan preset berkelompok per kategori: ikon grup + nama ringkas.
  const presetPicker = `<div id="provPresetPicker" class="${provAddOpen || !list.length ? '' : 'hidden'}">
    ${PROV_GROUPS.map(g => {
      const items = (S.providerPresets || []).map((p, i) => ({ p, i }))
        .filter(({ p }) => g.match(p.caps || []));
      if (!items.length) return '';
      const icon = (COMPOSER_MODES.find(m => m.key === g.icon) || {}).icon || '';
      return `<div class="presetGroup" data-presetgroup="${g.key}">
        <div class="presetGroupHead"><span class="presetGroupIcon" aria-hidden="true">${icon}</span>${esc(g.label[idn ? 0 : 1])}</div>
        <div class="presetBtns">${items.map(({ p, i }) =>
          `<button data-addpreset="${i}" title="${esc(noteOf(p))}"><span class="provInitial" aria-hidden="true">${esc(p.name.charAt(0))}</span>${esc(p.name)}</button>`).join('')}</div>
      </div>`;
    }).join('')}
  </div>`;
  const extraHead = (key, title) => `<button class="catHead" data-provextra="${key}" aria-expanded="${provExtra[key]}">
    <span>${title}</span><span style="flex:1"></span><span class="catChevron ${provExtra[key] ? 'open' : ''}" id="provChev-${key}">▾</span></button>`;
  const langBtn = (v, n) => `<button data-uilang="${v}" class="${(S.settings.strings.ui_language || 'auto') === v ? 'on' : ''}">${n}</button>`;
  openPanelHtml(t('settings'), `
    <p class="muted" style="margin-top:0">${idn
      ? 'Pilih preset — nama, Base URL, dan kategori terisi otomatis; tinggal API key + model. Kuota terbatas/bisa berbayar, bukan gratis tanpa batas.'
      : 'Pick a preset — name, Base URL, and categories auto-fill; just add your API key + model. Quotas are limited/may cost money, not unlimited free.'}</p>
    <button class="primary provAddBtn" data-provadd="1" aria-expanded="${provAddOpen || !list.length}">+ ${idn ? 'Tambah provider' : 'Add provider'} <span aria-hidden="true">${provAddOpen || !list.length ? '▴' : '▾'}</span></button>
    ${presetPicker}
    ${rows || `<p class="muted">${idn ? 'Belum ada provider — pilih preset di atas.' : 'No provider yet — pick a preset above.'}</p>`}
    <div class="catSection">${extraHead('media', idn ? 'Gambar & Video' : 'Image & Video')}
      <div id="provExtra-media" class="catBody ${provExtra.media ? '' : 'hidden'}">
        ${field(idn ? 'Provider gambar' : 'Image provider', `<select id="mediaImgProvider">${(S.imageProviders || []).map(p =>
          `<option value="${p.id}" ${p.id === (S.settings.strings.media_image_provider || 'openrouter') ? 'selected' : ''}>${esc(mediaProvName(p))}</option>`).join('')}</select>`)}
        ${field(idn ? 'Model gambar' : 'Image model', `<input id="mediaImgModel" value="${esc(imgModelVal(imgP))}">`)}
        ${imgP?.id === 'custom' ? field('Base URL', `<input id="mediaImgBase" placeholder="https://…/v1" value="${esc(S.settings.strings.media_img_base_custom || '')}">`) : ''}
        ${imgShared
          ? `<p class="muted">${idn ? 'API key sama dengan provider' : 'Same API key as provider'} ${esc(imgShared.name)}.</p>`
          : keyInput('mediaImgKey', imgP.secret, 'API key ' + esc(mediaProvName(imgP)))}
        <p class="muted">${esc(noteOf(imgP))}</p>
        ${field(idn ? 'Provider video (Text to Video)' : 'Video provider (Text to Video)', `<select id="mediaVidProvider">${(S.videoProviders || []).map(p =>
          `<option value="${p.id}" ${p.id === vidP?.id ? 'selected' : ''}>${esc(mediaProvName(p))}</option>`).join('')}</select>`)}
        ${field(idn ? 'Model / endpoint video' : 'Video model / endpoint', `<input id="mediaVidModel" value="${esc(vidP ? vidModelVal(vidP) : '')}">`)}
        ${vidP?.id === 'custom' ? field(idn ? 'Endpoint video custom (POST JSON)' : 'Custom video endpoint (POST JSON)', `<input id="mediaVidBase" placeholder="https://…/generate" value="${esc(S.settings.strings.media_vid_base_custom || '')}">`) : ''}
        ${vidP?.id === 'custom'
          ? keyInput('mediaVidKey', vidP.secret, idn ? 'API key custom (opsional)' : 'Custom API key (optional)')
          : vidShared
            ? `<p class="muted">${idn ? 'API key sama dengan provider' : 'Same API key as provider'} ${esc(vidShared.name)}.</p>`
            : keyInput('mediaVidKey', vidP.secret, 'API key ' + esc(mediaProvName(vidP)))}
        <p class="muted">${esc(noteOf(vidP))}</p>
      </div></div>
    <div class="catSection">${extraHead('more', idn ? 'Lainnya' : 'More')}
      <div id="provExtra-more" class="catBody ${provExtra.more ? '' : 'hidden'}">
        ${field('System prompt', `<textarea id="system" rows="3">${esc(S.settings.strings.system || '')}</textarea>`)}
        ${field('Temperature (0–2)', `<div class="row"><input type="range" id="tempRange" min="0" max="2" step="0.05" style="flex:1" value="${esc(S.settings.strings.temperature || '0.7')}"><input id="temp" style="width:76px" value="${esc(S.settings.strings.temperature || '0.7')}"></div>`)}
        ${field('Max tokens (0 = default)', `<input id="maxTokens" type="number" min="0" value="${esc(S.settings.strings.max_tokens || '0')}">`)}
        ${field(idn ? 'Bahasa' : 'Language', `<div class="seg wide">${langBtn('auto', idn ? 'Otomatis' : 'Automatic')}${langBtn('id', 'Indonesia')}${langBtn('en', 'English')}</div>`)}
        <div class="row"><button id="goBackup" style="flex:1">${t('backup')}</button>
          <button id="goCredit" style="flex:1">${t('credit')}</button></div>
      </div></div>`);
  const stashDraft = () => {
    if ($('provName')) provDraft = { name: $('provName').value, base: $('provBase').value, model: $('provModel').value };
  };
  document.querySelectorAll('[data-provadd]').forEach(b => b.onclick = () => {
    provAddOpen = !provAddOpen;
    const picker = $('provPresetPicker');
    if (picker) picker.classList.toggle('hidden', !provAddOpen && !!list.length);
    b.setAttribute('aria-expanded', String(provAddOpen || !list.length));
  });
  document.querySelectorAll('[data-provsample]').forEach(b => b.onclick = () => {
    const [cat, ...rest] = b.dataset.provsample.split('|');
    sampleCloud(cat, rest.join('|'));
  });
  document.querySelectorAll('[data-addpreset]').forEach(b => b.onclick = () => {
    stashDraft();
    const preset = S.providerPresets[+b.dataset.addpreset];
    // Satu entri per preset (key bersama lintas kategori); Custom boleh banyak.
    let p = preset.kind === 'custom' ? null
      : providers().find(x => provKind(x) === preset.kind
          || (preset.secret && x.secret === preset.secret));
    const existed = !!p;
    if (!p) {
      const id = newProvId();
      const sameName = providers().filter(x => x.name === preset.name).length;
      // Nama + Base URL + kategori (caps) + model bawaan terisi otomatis.
      p = { id, name: sameName ? preset.name + ' ' + (sameName + 1) : preset.name,
        base: preset.base, model: preset.model, kind: preset.kind, caps: preset.caps,
        secret: preset.secret || (preset.legacy >= 0 ? 'apikey_' + preset.legacy : 'provkey_' + id) };
      S.settings.providers = [...providers(), p];
      if (!act && (preset.caps || []).includes('chat')) S.settings.strings.active_provider = p.id;
      persistSettings(); renderAll();
    }
    provAddOpen = false;
    provEditId = p.id; provDraft = {}; openPanel('settings');
    $('status').textContent = existed
      ? (idn ? p.name + ' sudah ada — edit API key/model-nya di sini.' : p.name + ' already exists — edit its API key/model here.')
      : (idn ? 'Preset ' + p.name + ' terisi — tinggal API key + model.' : p.name + ' preset filled in — just add your API key + model.');
    const keyEl = $('provKey'); if (keyEl && !S.hasKeys[p.secret]) keyEl.focus();
  });
  document.querySelectorAll('[data-provuse]').forEach(b => b.onclick = () => {
    stashDraft(); setActiveProv(b.dataset.provuse); openPanel('settings');
  });
  document.querySelectorAll('[data-provedit]').forEach(b => b.onclick = () => {
    provEditId = provEditId === b.dataset.provedit ? '' : b.dataset.provedit;
    provDraft = {}; openPanel('settings');
  });
  document.querySelectorAll('[data-provdel]').forEach(b => b.onclick = async () => {
    const p = providers().find(x => x.id === b.dataset.provdel); if (!p) return;
    if (!await askConfirm((idn ? 'Hapus provider ' : 'Delete provider ') + p.name + '?')) return;
    S.settings.providers = providers().filter(x => x.id !== p.id);
    if (S.settings.strings.active_provider === p.id)
      S.settings.strings.active_provider = S.settings.providers[0]?.id || '';
    if (p.secret.startsWith('provkey_')) { await window.mz.setSecret(p.secret, ''); S.hasKeys[p.secret] = false; }
    if (provEditId === p.id) { provEditId = ''; provDraft = {}; }
    persistSettings(); renderAll(); openPanel('settings');
  });
  document.querySelectorAll('[data-provextra]').forEach(b => b.onclick = () => {
    const key = b.dataset.provextra;
    provExtra[key] = !provExtra[key];
    $('provExtra-' + key).classList.toggle('hidden', !provExtra[key]);
    $('provChev-' + key).classList.toggle('open', provExtra[key]);
    b.setAttribute('aria-expanded', String(provExtra[key]));
  });
  const editing = providers().find(p => p.id === provEditId);
  if (editing) {
    if ($('provShowKey')) $('provShowKey').onchange = () => { $('provKey').type = $('provShowKey').checked ? 'text' : 'password'; };
    if ($('provDelKey')) $('provDelKey').onclick = async () => {
      stashDraft(); await window.mz.setSecret(editing.secret, ''); S.hasKeys[editing.secret] = false; openPanel('settings');
    };
    $('provCancel').onclick = () => { provEditId = ''; provDraft = {}; openPanel('settings'); };
    $('provSave').onclick = async () => {
      editing.name = $('provName').value.trim() || editing.name;
      editing.base = $('provBase').value.trim();
      editing.model = $('provModel').value.trim();
      const key = $('provKey').value.trim();
      if (key) { await window.mz.setSecret(editing.secret, key); S.hasKeys[editing.secret] = true; }
      provEditId = ''; provDraft = {};
      persistSettings(); renderAll(); openPanel('settings');
    };
    if ($('provTest')) $('provTest').onclick = async () => {
      const btn = $('provTest'); btn.disabled = true;
      $('provStat').className = 'muted'; $('provStat').textContent = idn ? 'Menghubungi…' : 'Contacting…';
      try {
        const r = await window.mz.testProvider({ providerId: editing.id, base: $('provBase').value, apiKey: $('provKey').value });
        $('provStat').className = 'statusOk';
        $('provStat').textContent = '✓ ' + (idn ? 'Terhubung' : 'Connected') + ' · ' + r.count + ' model · ' + r.ms + ' ms';
      } catch (e) { $('provStat').className = 'statusErr'; $('provStat').textContent = '✕ ' + e.message; }
      btn.disabled = false;
    };
    if ($('provFetch')) $('provFetch').onclick = async () => {
      const btn = $('provFetch'); btn.disabled = true;
      $('modelList').innerHTML = '<p class="muted">' + (idn ? 'Mengambil daftar…' : 'Fetching…') + '</p>';
      try {
        const ms = await window.mz.listModels({ providerId: editing.id, base: $('provBase').value, apiKey: $('provKey').value });
        if (!ms.length) $('modelList').innerHTML = '<p class="muted">' + (idn ? 'Tidak ada model.' : 'No models.') + '</p>';
        else {
          $('modelList').innerHTML = `<input id="modelFilter" placeholder="${idn ? 'Cari model…' : 'Search models…'}"><div id="modelItems"></div>
            <p class="muted">${ms.length} model · ${idn ? 'klik untuk memakai' : 'click to use'}</p>`;
          const renderItems = q => {
            $('modelItems').innerHTML = ms.filter(m => m.toLowerCase().includes(q))
              .map(m => `<button class="menuItem ${m === $('provModel').value ? 'on' : ''}" data-m="${esc(m)}">${esc(m)}</button>`).join('')
              || `<p class="muted">${idn ? 'Tidak ada yang cocok.' : 'No matches.'}</p>`;
            document.querySelectorAll('#modelItems button').forEach(x => x.onclick = () => {
              $('provModel').value = x.dataset.m; renderItems($('modelFilter').value.toLowerCase());
            });
          };
          renderItems('');
          $('modelFilter').oninput = () => renderItems($('modelFilter').value.toLowerCase());
        }
      } catch (e) { $('modelList').innerHTML = '<p class="statusErr">' + esc(e.message) + '</p>'; }
      btn.disabled = false;
    };
  }
  // Gambar & Video + Lainnya: simpan langsung saat diubah.
  const saveExtra = () => {
    if ($('mediaImgProvider')) {
      S.settings.strings.media_image_provider = $('mediaImgProvider').value;
      S.settings.strings['media_img_model_' + $('mediaImgProvider').value] = $('mediaImgModel').value.trim();
      if ($('mediaImgProvider').value === 'openrouter') S.settings.strings.media_image_model = $('mediaImgModel').value.trim();
    }
    if ($('mediaImgBase')) S.settings.strings.media_img_base_custom = $('mediaImgBase').value.trim();
    if ($('mediaVidProvider')) {
      S.settings.strings.media_video_provider = $('mediaVidProvider').value;
      S.settings.strings['media_vid_model_' + $('mediaVidProvider').value] = $('mediaVidModel').value.trim();
      if ($('mediaVidProvider').value === 'fal') S.settings.strings.media_fal_endpoint = $('mediaVidModel').value.trim();
    }
    if ($('mediaVidBase')) S.settings.strings.media_vid_base_custom = $('mediaVidBase').value.trim();
    if ($('system')) S.settings.strings.system = $('system').value;
    if ($('temp')) S.settings.strings.temperature = $('temp').value.trim() || '0.7';
    if ($('maxTokens')) S.settings.strings.max_tokens = String(Math.max(0, parseInt($('maxTokens').value, 10) || 0));
    persistSettings(); renderComposerMode();
  };
  if ($('mediaImgProvider')) $('mediaImgProvider').onchange = () => {
    stashDraft();
    S.settings.strings['media_img_model_' + (S.settings.strings.media_image_provider || 'openrouter')] = $('mediaImgModel').value.trim();
    S.settings.strings.media_image_provider = $('mediaImgProvider').value;
    S.settings.strings.cat_cloud_t2i = $('mediaImgProvider').value;
    S.settings.strings.cat_cloud_i2i = $('mediaImgProvider').value;
    persistSettings(); renderComposerMode(); openPanel('settings');
  };
  if ($('mediaVidProvider')) $('mediaVidProvider').onchange = () => {
    stashDraft();
    const prev = S.settings.strings.media_video_provider || 'fal';
    S.settings.strings['media_vid_model_' + prev] = $('mediaVidModel').value.trim();
    if (prev === 'fal') S.settings.strings.media_fal_endpoint = $('mediaVidModel').value.trim();
    S.settings.strings.media_video_provider = $('mediaVidProvider').value;
    S.settings.strings.cat_cloud_t2v = $('mediaVidProvider').value;
    persistSettings(); renderComposerMode(); openPanel('settings');
  };
  ['mediaImgModel','mediaImgBase','mediaVidModel','mediaVidBase','system','temp','maxTokens'].forEach(idAttr => {
    if ($(idAttr)) $(idAttr).onchange = saveExtra;
  });
  for (const [inputId, secret] of [['mediaImgKey', imgP?.secret], ['mediaVidKey', vidP?.secret]])
    if ($(inputId) && secret) $(inputId).onchange = async () => {
      const v = $(inputId).value.trim(); if (!v) return;
      await window.mz.setSecret(secret, v); S.hasKeys[secret] = true;
    };
  if ($('tempRange')) {
    $('tempRange').oninput = () => { $('temp').value = $('tempRange').value; };
    $('temp').oninput = () => { const v = parseFloat($('temp').value); if (Number.isFinite(v)) $('tempRange').value = Math.min(2, Math.max(0, v)); };
  }
  document.querySelectorAll('[data-uilang]').forEach(b => b.onclick = () => {
    stashDraft(); saveExtra();
    S.settings.strings.ui_language = b.dataset.uilang;
    persistSettings(); applyLang(); renderAll(); renderComposerMode(); openPanel('settings');
  });
  if ($('goBackup')) $('goBackup').onclick = () => { saveExtra(); openPanel('backup'); };
  if ($('goCredit')) $('goCredit').onclick = () => { saveExtra(); openPanel('credit'); };
}

function openPanel(kind, arg) {
  panelKind = kind;
  document.querySelectorAll('#sideNav button').forEach(b => b.classList.toggle('on', b.dataset.panel === kind));
  if (kind === 'settings') renderProviders();
  if (kind === 'models') renderModels();
  if (kind === 'gallery') {
    const id = lang === 'id';
    const renderGallery = () => {
      const items = S.media || [];
      $('galleryList').innerHTML = items.length ? items.map(m => `<div class="card"><b>${esc(m.file)}</b>
        <div class="muted">${m.kind} · ${fmtSize(m.size)} · ${new Date(m.mtime).toLocaleString()}</div>
        <div class="row"><button data-g="open" data-f="${esc(m.file)}">${m.kind==='video'?(id?'Putar video':'Play video'):m.kind==='audio'?(id?'Putar audio':'Play audio'):(id?'Buka':'Open')}</button>
        <button data-g="save" data-f="${esc(m.file)}">${id?'Simpan ke Galeri':'Save to Gallery'}</button>
        <button data-g="share" data-f="${esc(m.file)}">${id?'Bagikan':'Share'}</button>
        <button data-g="del" data-f="${esc(m.file)}">${t('del')}</button></div></div>`).join('')
        : `<p class="muted">${id?'Belum ada hasil. Pilih kategori Text to Image / Image to Image / Text to Video di sebelah tombol + composer, lalu generate dari sana.':'No results yet. Pick the Text to Image / Image to Image / Text to Video category next to the composer + button and generate from there.'}</p>`;
      document.querySelectorAll('[data-g]').forEach(b => b.onclick = async () => {
        if (b.dataset.g === 'open') window.mz.playMedia(b.dataset.f);
        if (b.dataset.g === 'save') window.mz.saveMediaAs(b.dataset.f);
        if (b.dataset.g === 'share') { await window.mz.shareMedia(b.dataset.f); $('galleryStat').textContent = id?'Path file disalin, folder dibuka.':'File path copied, folder opened.'; }
        if (b.dataset.g === 'del') { if (await askConfirm((id?'Hapus ':'Delete ') + b.dataset.f + '?')) { S.media = await window.mz.deleteMedia(b.dataset.f); delete mediaPreview[b.dataset.f]; renderGallery(); } }
      });
    };
    openPanelHtml(t('gallery'), `
      
      <p class="muted" id="galleryStat"></p>
      <div id="galleryList"></div>`);
    renderGallery();
    window.mz.listMedia().then(items => { S.media = items; if ($('galleryList')) renderGallery(); }).catch(() => {});
  }
  if (kind === 'backup') {
    const b = S.backup;
    openPanelHtml(t('backup'), `
      <p>${lang==='id'?'Percakapan, pengaturan, model, galeri. API key tidak ikut.':'Conversations, settings, models, gallery. API keys are not included.'}</p>
      <div class="card"><b>${b.conversations}</b> ${lang==='id'?'percakapan':'conversations'} · <b>${b.models}</b> model (${fmtSize(b.modelsSize)}) · <b>${b.media}</b> media (${fmtSize(b.mediaSize)})</div>
      <div class="row"><button class="primary" id="expB">${lang==='id'?'Ekspor backup':'Export backup'}</button>
      <button id="impB">${lang==='id'?'Impor backup':'Import backup'}</button></div>
      <p class="muted" id="backupStat"></p>`);
    $('expB').onclick = async () => { const r = await window.mz.backupExport(); $('backupStat').textContent = r.ok ? r.path : ''; };
    $('impB').onclick = async () => { try { const r = await window.mz.backupImport(); if (r.ok) { S = r.state; dlState = S.partials || {};
  activeId = S.convs.active_id || S.convs.conversations[0]?.id || ''; renderAll(); openPanel('backup'); } }
      catch (e) { $('backupStat').textContent = e.message; } };
  }
  if (kind === 'credit') {
    const link = (n,u) => `<div><a data-url="${u}">${n}</a></div>`;
    openPanelHtml(t('credit'), `
      <div style="text-align:center;padding:8px 0"><span class="logo" style="width:56px;height:56px;font-size:30px;margin:auto">M</span>
      <h2 style="margin:10px 0 2px">Mz Local Agent</h2><div class="muted">v${S.version} · Desktop</div>
      <p><b>${lang==='id'?'Dibuat oleh Bima Aldyansyah bersama Muse (Meta AI)':'Created by Bima Aldyansyah with Muse (Meta AI)'}</b></p>
      <p class="muted">${lang==='id'?'Aplikasi chat AI cloud, local server, dan local offline.':'AI chat app: cloud, local server, and offline local models.'}</p></div>
      <h3>${lang==='id'?'Dukung Kreator':'Support the Creator'}</h3>
      ${link('Sociabuzz · bimaldysh','https://sociabuzz.com/bimaldysh')}${link('Saweria · BimaGigu','https://saweria.co/BimaGigu')}
      <h3>${lang==='id'?'Media Sosial':'Social Media'}</h3>
      ${link('Facebook · bima.aldyansyah','https://www.facebook.com/bima.aldyansyah')}
      ${link('TikTok · @bimasianakpintar','https://www.tiktok.com/@bimasianakpintar')}
      ${link('Instagram · bimaldysh','https://www.instagram.com/bimaldysh')}
      ${link('GitHub · bimz700','https://github.com/bimz700')}
      <h3>${lang==='id'?'Kontributor':'Contributors'}</h3>
      <div>Bima Aldyansyah — ${lang==='id'?'pembuat & pemilik':'creator & owner'}</div>
      <div>Muse (Meta AI) — ${lang==='id'?'kontributor / pengembang bersama':'contributor / co-developer'}</div>
      <h3>${lang==='id'?'Teknologi':'Technology'}</h3>
      <p class="muted">llama.cpp (MIT) · model katalog dari pembuatnya via Hugging Face (Qwen/Alibaba, Llama/Meta, Gemma/Google, Phi/Microsoft, DeepSeek, Dolphin/Cognitive Computations, abliterated mradermacher, Muse-Glimmer 0bserverx) · OpenRouter · OpenAI · Google Gemini · Claude · ElevenLabs · Hugging Face · fal.ai · Stability AI · Replicate · Together AI · Pollinations · Ollama · LM Studio. Model dan layanan pihak ketiga milik pemiliknya masing-masing dan tunduk pada lisensi/ketentuan mereka; API key dan saldo milik pengguna.</p>
      <p class="muted">Lisensi MIT · com.mz.agent</p>`);
    document.querySelectorAll('[data-url]').forEach(a => a.onclick = () => window.mz.openExternal(a.dataset.url));
  }
}

// ---------- mode menu, lampiran, event ----------
// Chip mode = pemilih model kategori composer aktif: Cloud | Local.
function renderModeMenu() {
  const m = $('modeMenu');
  m.innerHTML = `<div class="menuHead">${catName(composerMode)}</div>` + srcPickHtml(composerMode, false);
  wireSrcPick(m, () => { m.classList.add('hidden'); focusInput(); });
}
$('modeChip').onclick = () => {
  const m = $('modeMenu');
  if (!m.classList.contains('hidden')) { m.classList.add('hidden'); focusInput(); return; }
  $('catMenu').classList.add('hidden'); $('attachMenu').classList.add('hidden');
  renderModeMenu(); m.classList.remove('hidden');
};
document.addEventListener('click', e => { if (!e.target.closest('#modeMenu,#modeChip')) $('modeMenu').classList.add('hidden');
  if (!e.target.closest('#attachMenu,#attachBtn')) $('attachMenu').classList.add('hidden');
  if (!e.target.closest('#catMenu,#catBtn')) $('catMenu').classList.add('hidden'); });
$('catBtn').onclick = () => {
  const m = $('catMenu');
  if (!m.classList.contains('hidden')) { m.classList.add('hidden'); $('catBtn').setAttribute('aria-expanded', 'false'); focusInput(); return; }
  $('attachMenu').classList.add('hidden'); $('modeMenu').classList.add('hidden');
  renderCatMenu(); m.classList.remove('hidden'); positionCatMenu();
  $('catBtn').setAttribute('aria-expanded', 'true');
};
window.addEventListener('resize', () => { if (!$('catMenu').classList.contains('hidden')) positionCatMenu(); });
$('attachBtn').onclick = () => {
  const m = $('attachMenu'), idn = lang === 'id';
  if (!m.classList.contains('hidden')) { m.classList.add('hidden'); focusInput(); return; }
  $('catMenu').classList.add('hidden');
  const item = (k, label) => `<button class="menuItem" data-att="${k}">${label}</button>`;
  let items = '';
  if (composerMode === 'chat') items = item('photo', t('photo')) + item('file', t('file')) + item('video', idn ? 'Video (jelaskan dari frame)' : 'Video (explain from frames)');
  else if (composerMode === 'i2i' || composerMode === 't2v') items = item('photo', idn ? 'Pilih gambar sumber' : 'Choose source image')
    + (attach?.kind === 'photo' ? item('clear', idn ? 'Hapus sumber' : 'Remove source') : '')
    + item('gallery', t('gallery'));
  else if (composerMode === 'i2t') items = item('photo', idn ? 'Pilih gambar' : 'Choose image');
  else if (composerMode === 'v2t') items = item('video', idn ? 'Pilih file video' : 'Choose video file');
  else if (composerMode === 't2i') items = item('gallery', t('gallery')) + item('settings', idn ? 'Pengaturan kategori' : 'Category settings');
  else if (composerMode === 'tts') items = item('settings', idn ? 'Pengaturan suara' : 'Voice settings')
    + item('testvoice', idn ? 'Tes suara' : 'Test voice');
  m.innerHTML = items;
  m.classList.remove('hidden');
  m.querySelectorAll('[data-att]').forEach(b => b.onclick = () => {
    m.classList.add('hidden');
    if (b.dataset.att === 'photo') pickPhotoAttach();
    if (b.dataset.att === 'file') pickFileAttach();
    if (b.dataset.att === 'video') pickVideoAttach();
    if (b.dataset.att === 'clear') { clearAttach(); focusInput(); }
    if (b.dataset.att === 'gallery') openPanel('gallery');
    if (b.dataset.att === 'settings') openModelsCat(composerMode);
    if (b.dataset.att === 'testvoice') { speakText(idn ? 'Halo, ini suara Text to Speech Mz Local Agent.' : 'Hello, this is the Mz Local Agent text to speech voice.'); focusInput(); }
  });
};
function clearAttach() { attach = null; renderAttach(); }
$('sendBtn').onclick = send;
$('composer').addEventListener('click', e => { if (!e.target.closest('button')) $('input').focus(); });
document.addEventListener('keydown', e => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'b' && S &&
      $('panel').classList.contains('hidden') && $('dlg').classList.contains('hidden')) {
    e.preventDefault(); setSidebarCollapsed(!sidebarCollapsed()); focusInput(); return;
  }
  if (e.key === 'Escape') {
    if (!$('dlg').classList.contains('hidden')) { $('dlgCancel').click(); return; }
    if (!$('panel').classList.contains('hidden')) { closePanel(); return; }
    $('ctxMenu').classList.add('hidden'); $('modeMenu').classList.add('hidden'); $('attachMenu').classList.add('hidden'); $('catMenu').classList.add('hidden'); focusInput(); return;
  }
  // Ketikan saat fokus hilang (mis. setelah dialog/menu) diarahkan ke composer.
  const tag = (document.activeElement || {}).tagName;
  if (e.key.length === 1 && !e.ctrlKey && !e.metaKey && !e.altKey &&
      $('panel').classList.contains('hidden') && $('dlg').classList.contains('hidden') &&
      !['INPUT','TEXTAREA','SELECT'].includes(tag)) $('input').focus();
});
window.addEventListener('focus', () => focusInput());
$('input').addEventListener('keydown', e => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); send(); } });
$('input').addEventListener('input', () => { const el = $('input'); el.style.height = 'auto'; el.style.height = Math.min(160, el.scrollHeight) + 'px'; });
$('newChat').onclick = newChat;
$('search').oninput = renderSidebar;
window.mz.on('chat-token', p => { streamText += p.token; const el = $('typing'); if (el) { el.textContent = streamText; $('messages').scrollTop = $('messages').scrollHeight; } });
window.mz.on('download-progress', p => {
  dlState[p.id] = { done: p.done, size: p.size, paused: p.paused };
  const bar = $('dlbar-' + p.id), stat = $('dlstat-' + p.id);
  const pct = Math.round(p.done / p.size * 100);
  if (bar) bar.style.width = pct + '%';
  const fileInfo = p.fileCount > 1 ? ` · ${p.okCount || 0}/${p.fileCount} file` : '';
  if (stat) stat.textContent = p.paused ? `${lang==='id'?'Dijeda':'Paused'} ${pct}% (${fmtSize(p.done)} / ${fmtSize(p.size)})${fileInfo}` : `${lang==='id'?'Mendownload':'Downloading'} ${pct}% (${fmtSize(p.done)} / ${fmtSize(p.size)})${fileInfo} · ${fmtSize(p.speed)}/s${p.eta ? ' · ETA ' + fmtEta(p.eta) : ''}`;
});
window.mz.on('download-done', async p => { delete dlState[p.id]; S = await window.mz.getState(); renderAll(); redirectEngineDeadLocals(); ensureCatFit(composerMode); renderComposerMode(); if (!$('panel').classList.contains('hidden')) openPanel('models'); });
window.mz.on('download-error', p => { delete dlState[p.id]; $('status').textContent = p.error; if (!$('panel').classList.contains('hidden')) openPanel('models'); });
window.mz.on('media-progress', p => {
  if (generatingKind !== 'media') return;
  streamText = (lang === 'id' ? 'Generate media… ' : 'Generating media… ') + p.status;
  const el = $('typing'); if (el) el.textContent = streamText;
  $('status').textContent = streamText;
});
window.mz.on('open-conv', id => { if (id) { activeId = id; renderAll(); } });
function applyLang() {
  const pref = S.settings.strings.ui_language || 'auto';
  lang = pref === 'auto' ? ((S.locale || '').toLowerCase().startsWith('id') ? 'id' : 'en') : pref;
  $('newChat').innerHTML = `<span class="navIcon">${NAV_ICONS.newChat}</span><span class="navLabel">${esc(t('newChat'))}</span>`;
  $('search').placeholder = t('search'); if (S) { renderComposerMode(); applySidebar(); }
}
(async () => {
  try { S = await window.mz.getState(); }
  catch (e) { document.body.innerHTML = '<div style="padding:32px"><h2>Mz Local Agent gagal memuat data</h2><p>' + esc(e.message) + '</p><p>Tutup lalu buka lagi aplikasi. Log: startup.log di folder data aplikasi.</p></div>'; return; }
  $('ver').textContent = 'v' + S.version + ' · Desktop';
  applyLang();
  dlState = S.partials || {};
  activeId = S.convs.active_id || S.convs.conversations[0]?.id || '';
  redirectEngineDeadLocals(); // model belum-jalan tersimpan aktif: alihkan + beri tahu
  ensureCatFit(composerMode); // model aktif tidak cocok Chat: ganti/tawarkan terlihat
  renderComposerMode(); renderAttach();
  if (!activeId) newChat(); else { renderAll(); focusInput(); }
})();
