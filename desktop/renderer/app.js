// Mz Local Agent Desktop — renderer.
const $ = id => document.getElementById(id);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const fmtSize = b => b >= 1073741824 ? (b/1073741824).toFixed(2)+' GB' : b >= 1048576 ? (b/1048576).toFixed(0)+' MB' : Math.round(b/1024)+' KB';
let S = null, lang = 'id', activeId = '', generating = false, attach = null, dlState = {};
const T = {
  id: { newChat:'+ Chat baru', search:'Cari percakapan…', input:'Tulis pesan…', settings:'Pengaturan Provider', models:'Kelola Model', media:'Media', backup:'Backup', credit:'Credit',
    typing:'Agent mengetik…', cloud:'Cloud / LAN', local:'Local Offline', noLocal:'Belum ada model local — download di Kelola Model', download:'Download', use:'Pakai', active:'Aktif', del:'Hapus',
    pause:'Pause', resume:'Lanjut download', cancelDl:'Batal download', notDl:'Belum didownload', downloaded:'Sudah ada', ram:'RAM perangkat',
    empty:'Mau mulai dari mana?', emptySub:'Tulis pesan di bawah, atau lampirkan file dan foto lewat tombol +.',
    photo:'Foto', file:'File', editFile:'Edit file ini', askFile:'Tanya isi file', save:'Simpan', close:'Tutup' },
  en: { newChat:'+ New chat', search:'Search conversations…', input:'Write a message…', settings:'Provider Settings', models:'Manage Models', media:'Media', backup:'Backup', credit:'Credit',
    typing:'Agent is typing…', cloud:'Cloud / LAN', local:'Local Offline', noLocal:'No local model yet — download one in Manage Models', download:'Download', use:'Use', active:'Active', del:'Delete',
    pause:'Pause', resume:'Resume download', cancelDl:'Cancel download', notDl:'Not downloaded', downloaded:'Downloaded', ram:'Device RAM',
    empty:'Where do you want to start?', emptySub:'Write a message below, or attach a file or photo with the + button.',
    photo:'Photo', file:'File', editFile:'Edit this file', askFile:'Ask about file', save:'Save', close:'Close' },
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
function mode() { return S.settings.ints.mode === 1 ? 'local' : 'cloud'; }
function modeLabel() {
  if (mode() === 'local') { const d = S.downloaded.find(x => x.file === S.settings.strings.local_model); return 'Local · ' + (d ? d.name.replace(/ Q4_K_M| TQ2_0/g,'') : '—'); }
  const i = S.settings.ints.preset; return S.presets[i].name + ' · ' + (S.settings.strings['model_'+i] || S.presets[i].model || '—');
}
function renderSidebar() {
  const q = $('search').value.toLowerCase();
  $('convList').innerHTML = [...S.convs.conversations].sort((a,b)=>b.updated-a.updated)
    .filter(c => !q || String(c.title||'').toLowerCase().includes(q) || (c.messages||[]).some(m=>String(m.content||'').toLowerCase().includes(q)))
    .map(c => `<div class="conv ${c.id===activeId?'active':''}" data-id="${c.id}"><b>${c.id===activeId?'<span class="dot">●</span> ':''}${esc(c.title)}</b><small>${esc(c.messages?.[c.messages.length-1]?.content || '')}</small><button class="convMenuBtn" data-convmenu="${c.id}" title="⋯">⋯</button></div>`).join('');
  document.querySelectorAll('.conv').forEach(el => el.onclick = e => { if (e.target.closest('[data-convmenu]')) return; activeId = el.dataset.id; persistConvs(); renderAll(); });
  document.querySelectorAll('[data-convmenu]').forEach(b => b.onclick = e => { e.stopPropagation(); convMenu(b.dataset.convmenu, b); });
  $('sideNav').innerHTML = [['models',t('models') + (S.downloaded.length ? ' · ' + S.downloaded.length : ''),'navMain'],['settings',t('settings'),''],['media',t('media'),''],['backup',t('backup'),''],['credit',t('credit'),'']]
    .map(([k,v,c])=>`<button data-panel="${k}" class="${c}">${v}</button>`).join('');
  document.querySelectorAll('#sideNav button').forEach(b => b.onclick = () => openPanel(b.dataset.panel));
}
function renderMessages() {
  const c = conv();
  $('modeChip').textContent = modeLabel();
  if (!c || !c.messages.length) { $('messages').innerHTML = `<h2>${t('empty')}</h2><p class="muted">${t('emptySub')}</p>`; return; }
  $('messages').innerHTML = c.messages.map((m, idx) => `<div class="msgWrap"><div class="msg ${m.role}">${esc(m.content)}</div><button class="msgMenuBtn" data-msgmenu="${idx}" title="⋯">⋯</button></div>`).join('')
    + (generating ? `<div class="msg assistant typing" id="typing"></div>` : '');
  $('messages').scrollTop = $('messages').scrollHeight;
  document.querySelectorAll('[data-msgmenu]').forEach(b => b.onclick = () => msgMenu(+b.dataset.msgmenu, b));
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
async function send() {
  if (generating) { window.mz.chatStop(); return; }
  const text = $('input').value.trim(); if (!text && !attach) return;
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
  attach = null; $('attachBar').innerHTML = ''; $('input').value = '';
  c.messages.push({ role: 'user', content, ts: Date.now() });
  if (c.messages.length === 1) c.title = (text || content).slice(0, 47);
  c.updated = Date.now(); persistConvs();
  setGenerating(true); renderAll();
  const history = c.messages.map((m, i) => i === c.messages.length - 1 && augmented ? { role: m.role, content: augmented } : m);
  const r = await window.mz.chatSend({ convId: c.id, mode: mode(), presetIdx: S.settings.ints.preset, messages: history, imageDataUrl });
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
function openPanelHtml(title, html) { $('panelTitle').textContent = title; $('panelBody').innerHTML = html; $('panel').classList.remove('hidden'); }
function closePanel() { $('panel').classList.add('hidden'); $('ctxMenu').classList.add('hidden'); $('modeMenu').classList.add('hidden'); $('attachMenu').classList.add('hidden'); focusInput(); }
$('panelClose').onclick = closePanel;
$('panel').onclick = e => { if (e.target === $('panel')) closePanel(); };
const imgProv = () => (S.imageProviders || []).find(p => p.id === S.settings.strings.media_image_provider) || (S.imageProviders || [])[0];
const imgModelVal = p => S.settings.strings['media_img_model_' + p.id] || (p.id === 'openrouter' ? S.settings.strings.media_image_model : '') || p.model;
const field = (label, inner) => `<div class="field"><label>${label}</label>${inner}</div>`;

function openPanel(kind) {
  if (kind === 'settings') {
    const i = S.settings.ints.preset;
    const id = lang === 'id';
    const langBtn = (v, n) => `<button data-uilang="${v}" class="${(S.settings.strings.ui_language||'auto')===v?'on':''}">${n}</button>`;
    openPanelHtml(t('settings'), `
      <p class="muted" style="margin-top:0">Cloud / LAN — OpenRouter, ${id?'provider lain, atau Ollama/LM Studio di PC':'other providers, or Ollama/LM Studio on your PC'}.</p>
      <div class="section"><h3>${id?'Bahasa':'Language'}</h3>
        <p class="sub">${id?'Bahasa UI mengikuti region perangkat secara otomatis, atau pilih manual.':'UI language follows your device region automatically, or choose manually.'}</p>
        <div class="seg wide">${langBtn('auto', id?'Otomatis (region)':'Automatic (region)')}${langBtn('id','Indonesia')}${langBtn('en','English')}</div>
      </div>
      <div class="section"><h3>Provider</h3>
        ${field('Provider', `<select id="preset">${S.presets.map((p,idx)=>`<option value="${idx}" ${idx===i?'selected':''}>${p.name}</option>`).join('')}</select>`)}
        ${field('Base URL', `<div class="row"><input id="base" style="flex:1" value="${esc(S.settings.strings['base_'+i] ?? S.presets[i].base)}"><button id="resetBase">${id?'Default':'Reset'}</button></div>`)}
        ${field(`API key ${id?'(kosongkan untuk Ollama/LM Studio LAN)':'(leave empty for Ollama/LM Studio LAN)'}${S.hasKeys['apikey_'+i] ? ' · '+(id?'tersimpan':'saved') : ''}`,
          `<input id="apikey" type="password" placeholder="${S.hasKeys['apikey_'+i]?'••••••••':'sk-… / key dari provider'}">
           <label class="checkRow"><input type="checkbox" id="showKey"> ${id?'Tampilkan API key':'Show API key'}</label>
           ${S.hasKeys['apikey_'+i] ? `<button id="delKey">${id?'Hapus API key tersimpan':'Delete saved API key'}</button>` : ''}`)}
        <p class="muted">${id?'API key disimpan terenkripsi di perangkat ini (keychain OS bila tersedia), tidak ditanam di aplikasi dan tidak dikirim ke mana pun selain provider pilihanmu. Tidak ikut backup.':'API keys are stored encrypted on this device (OS keychain when available), never embedded in the app, and only sent to your chosen provider. Not included in backups.'}</p>
        <div class="row"><button id="testConn">${id?'Tes koneksi':'Test connection'}</button><span class="muted" id="testStat"></span></div>
      </div>
      <div class="section"><h3>${id?'Nama model':'Model name'}</h3>
        ${field(id?'Model (ketik manual atau pilih dari daftar)':'Model (type manually or pick from list)', `<input id="model" value="${esc(S.settings.strings['model_'+i] ?? S.presets[i].model)}">`)}
        <button id="fetchModels" style="width:100%">${id?'Ambil daftar model':'Fetch model list'}</button>
        <div id="modelList"></div>
      </div>
      <div class="section"><h3>Local server PC (LAN)</h3>
        <p class="sub">${id?'Ollama/LM Studio di PC pada jaringan yang sama. Ganti 192.168.1.10 dengan IP PC-mu. Hanya pakai WiFi rumah sendiri, jangan di WiFi publik.':'Ollama/LM Studio on a PC on the same network. Replace 192.168.1.10 with your PC IP. Home Wi-Fi only, never public Wi-Fi.'}</p>
        ${field('Ollama — Base URL', `<input id="lanOllamaBase" value="${esc(S.settings.strings.base_5 ?? S.presets[5].base)}">`)}
        ${field('Ollama — Model', `<div class="row"><input id="lanOllamaModel" style="flex:1" value="${esc(S.settings.strings.model_5 ?? S.presets[5].model)}"><button id="testOllama">${id?'Tes':'Test'}</button><button id="useOllama">${id?'Pakai':'Use'}</button></div>`)}
        ${field('LM Studio — Base URL', `<input id="lanLmBase" value="${esc(S.settings.strings.base_6 ?? S.presets[6].base)}">`)}
        ${field('LM Studio — Model', `<div class="row"><input id="lanLmModel" style="flex:1" value="${esc(S.settings.strings.model_6 ?? S.presets[6].model)}"><button id="testLm">${id?'Tes':'Test'}</button><button id="useLm">${id?'Pakai':'Use'}</button></div>`)}
        <span class="muted" id="lanStat"></span>
      </div>
      <div class="section"><h3>${id?'Perilaku':'Behavior'}</h3>
        ${field('System prompt', `<textarea id="system" rows="3">${esc(S.settings.strings.system || '')}</textarea>`)}
        ${field('Temperature (0–2, default 0.7)', `<div class="row"><input type="range" id="tempRange" min="0" max="2" step="0.05" style="flex:1" value="${esc(S.settings.strings.temperature || '0.7')}"><input id="temp" style="width:90px" value="${esc(S.settings.strings.temperature || '0.7')}"></div>`)}
        ${field(id?'Max tokens jawaban cloud (0 = bawaan provider)':'Cloud reply max tokens (0 = provider default)', `<input id="maxTokens" type="number" min="0" value="${esc(S.settings.strings.max_tokens || '0')}">`)}
      </div>
      <div class="section"><h3>Media — ${id?'Gambar':'Image'}</h3>
        ${field(id?'Provider gambar':'Image provider', `<select id="mediaImgProvider">${(S.imageProviders||[]).map(p=>`<option value="${p.id}" ${p.id===(S.settings.strings.media_image_provider||'openrouter')?'selected':''}>${p.name}</option>`).join('')}</select>`)}
        <p class="muted">${esc(imgProv()?.note || '')} ${id?'Generate gambar berbayar mengikuti provider; API key milikmu sendiri.':'Image generation is paid per provider; use your own API key.'}</p>
        ${field(id?'Model gambar':'Image model', `<input id="mediaImgModel" value="${esc(imgModelVal(imgProv()))}">`)}
        <div id="mediaImgBaseRow" class="${imgProv()?.id==='custom'?'':'hidden'}">${field('Base URL (Custom)', `<input id="mediaImgBase" placeholder="https://…/v1" value="${esc(S.settings.strings.media_img_base_custom || '')}">`)}</div>
        ${field(`API key ${esc(imgProv()?.name || '')}${S.hasKeys[imgProv()?.secret] ? ' · '+(id?'tersimpan':'saved') : ''}`, `<input id="mediaImgKey" type="password" placeholder="${S.hasKeys[imgProv()?.secret]?'••••••••':'API key provider gambar'}">
          <label class="checkRow"><input type="checkbox" id="showImgKey"> ${id?'Tampilkan API key':'Show API key'}</label>
          ${S.hasKeys[imgProv()?.secret] ? `<button id="delImgKey">${id?'Hapus API key gambar':'Delete image key'}</button>` : ''}`)}
        ${field('Endpoint video fal.ai', `<input id="mediaFalEndpoint" value="${esc(S.settings.strings.media_fal_endpoint || 'fal-ai/kling-video/v2.5-turbo/pro/text-to-video')}">`)}
        ${field(`API key fal.ai (video)${S.hasKeys.fal_apikey ? ' · '+(id?'tersimpan':'saved') : ''}`, `<input id="falkey" type="password" placeholder="${S.hasKeys.fal_apikey?'••••••••':''}">
          <label class="checkRow"><input type="checkbox" id="showFal"> ${id?'Tampilkan API key':'Show API key'}</label>
          ${S.hasKeys.fal_apikey ? `<button id="delFal">${id?'Hapus API key fal.ai':'Delete fal.ai key'}</button>` : ''}`)}
      </div>
      <button class="primary bigSave" id="saveSet">${id?'Simpan pengaturan':'Save settings'}</button>
      <p class="muted" id="saveStat"></p>
      <div class="section"><h3>Backup</h3>
        <p class="sub">${id?'Ekspor atau impor percakapan, pengaturan, model local, dan galeri untuk pindah ke device lain atau install ulang. API key tidak ikut backup.':'Export or import conversations, settings, local models, and gallery to move devices or reinstall. API keys are not included.'}</p>
        <button id="goBackup" style="width:100%">${id?'Buka Backup':'Open Backup'}</button>
      </div>
      <div class="section"><h3>Credit</h3>
        <p class="sub">${id?'Pembuat aplikasi, teknologi, dan sumber model yang dipakai.':'App creators, technology, and model sources.'}</p>
        <button id="goCredit" style="width:100%">${id?'Lihat Credit':'View Credit'}</button>
      </div>`);
    const collect = () => {
      const idx = S.settings.ints.preset;
      S.settings.strings['base_'+idx] = $('base').value.trim();
      S.settings.strings['model_'+idx] = $('model').value.trim();
      S.settings.strings.base_5 = $('lanOllamaBase').value.trim(); S.settings.strings.model_5 = $('lanOllamaModel').value.trim();
      S.settings.strings.base_6 = $('lanLmBase').value.trim(); S.settings.strings.model_6 = $('lanLmModel').value.trim();
      S.settings.strings.system = $('system').value;
      S.settings.strings.temperature = $('temp').value.trim() || '0.7';
      S.settings.strings.max_tokens = String(Math.max(0, parseInt($('maxTokens').value, 10) || 0));
      S.settings.strings.media_image_provider = $('mediaImgProvider').value;
      S.settings.strings['media_img_model_' + $('mediaImgProvider').value] = $('mediaImgModel').value.trim();
      if ($('mediaImgProvider').value === 'openrouter') S.settings.strings.media_image_model = $('mediaImgModel').value.trim();
      S.settings.strings.media_img_base_custom = $('mediaImgBase').value.trim();
      S.settings.strings.media_fal_endpoint = $('mediaFalEndpoint').value.trim();
    };
    document.querySelectorAll('[data-uilang]').forEach(b => b.onclick = () => {
      collect(); S.settings.strings.ui_language = b.dataset.uilang; persistSettings(); applyLang(); renderAll(); openPanel('settings');
    });
    $('preset').onchange = () => { collect(); S.settings.ints.preset = +$('preset').value; persistSettings(); openPanel('settings'); };
    $('resetBase').onclick = () => { $('base').value = S.presets[S.settings.ints.preset].base; };
    $('showKey').onchange = () => { $('apikey').type = $('showKey').checked ? 'text' : 'password'; };
    $('showFal').onchange = () => { $('falkey').type = $('showFal').checked ? 'text' : 'password'; };
    $('mediaImgProvider').onchange = () => { collect(); S.settings.strings.media_image_provider = $('mediaImgProvider').value; persistSettings(); openPanel('settings'); };
    $('showImgKey').onchange = () => { $('mediaImgKey').type = $('showImgKey').checked ? 'text' : 'password'; };
    const delImgKey = $('delImgKey'); if (delImgKey) delImgKey.onclick = async () => {
      await window.mz.setSecret(imgProv().secret, ''); S.hasKeys[imgProv().secret] = false; openPanel('settings'); };
    const delKey = $('delKey'); if (delKey) delKey.onclick = async () => {
      await window.mz.setSecret('apikey_' + S.settings.ints.preset, ''); S.hasKeys['apikey_' + S.settings.ints.preset] = false; openPanel('settings');
    };
    const delFal = $('delFal'); if (delFal) delFal.onclick = async () => {
      await window.mz.setSecret('fal_apikey', ''); S.hasKeys.fal_apikey = false; openPanel('settings');
    };
    $('tempRange').oninput = () => { $('temp').value = $('tempRange').value; };
    $('temp').oninput = () => { const v = parseFloat($('temp').value); if (Number.isFinite(v)) $('tempRange').value = Math.min(2, Math.max(0, v)); };
    const runTest = async (presetIdx, base, apiKey, statEl) => {
      statEl.className = 'muted'; statEl.textContent = id ? 'Menghubungi provider…' : 'Contacting provider…';
      try { const r = await window.mz.testProvider({ presetIdx, base, apiKey });
        statEl.className = 'statusOk';
        statEl.textContent = (id ? 'Terhubung' : 'Connected') + ' · ' + r.count + ' model · ' + r.ms + ' ms' + (r.sample.length ? ' · ' + r.sample.join(', ') : '');
        return r;
      } catch (e) { statEl.className = 'statusErr'; statEl.textContent = e.message; return null; }
    };
    $('testConn').onclick = () => runTest(S.settings.ints.preset, $('base').value, $('apikey').value, $('testStat'));
    $('testOllama').onclick = async () => { const r = await runTest(5, $('lanOllamaBase').value, '', $('lanStat'));
      if (r && r.sample.length && !$('lanOllamaModel').value) $('lanOllamaModel').value = r.sample[0]; };
    $('testLm').onclick = async () => { const r = await runTest(6, $('lanLmBase').value, '', $('lanStat'));
      if (r && r.sample.length && !$('lanLmModel').value) $('lanLmModel').value = r.sample[0]; };
    $('useOllama').onclick = () => { collect(); S.settings.ints.mode = 0; S.settings.ints.preset = 5; persistSettings(); renderAll(); openPanel('settings'); };
    $('useLm').onclick = () => { collect(); S.settings.ints.mode = 0; S.settings.ints.preset = 6; persistSettings(); renderAll(); openPanel('settings'); };
    $('fetchModels').onclick = async () => {
      $('modelList').innerHTML = '<p class="muted">' + (id ? 'Mengambil daftar…' : 'Fetching…') + '</p>';
      try { const ms = await window.mz.listModels({ presetIdx: S.settings.ints.preset, base: $('base').value, apiKey: $('apikey').value });
        $('modelList').innerHTML = `<input id="modelFilter" placeholder="${id?'Saring model…':'Filter models…'}">` +
          '<div id="modelItems">' + ms.map(m=>`<button class="menuItem" data-m="${esc(m)}">${esc(m)}</button>`).join('') + '</div>' +
          `<p class="muted">${ms.length} model</p>`;
        const wire = () => document.querySelectorAll('#modelItems button').forEach(b=>b.onclick=()=>{$('model').value=b.dataset.m;});
        wire();
        $('modelFilter').oninput = () => { const q = $('modelFilter').value.toLowerCase();
          $('modelItems').innerHTML = ms.filter(m=>m.toLowerCase().includes(q)).map(m=>`<button class="menuItem" data-m="${esc(m)}">${esc(m)}</button>`).join(''); wire(); };
      } catch(e) { $('modelList').innerHTML = '<p class="statusErr">'+esc(e.message)+'</p>'; }
    };
    $('goBackup').onclick = () => openPanel('backup');
    $('goCredit').onclick = () => openPanel('credit');
    $('saveSet').onclick = async () => {
      collect();
      const idx = S.settings.ints.preset;
      if ($('apikey').value) { await window.mz.setSecret('apikey_'+idx, $('apikey').value); S.hasKeys['apikey_'+idx] = true; }
      if ($('falkey').value) { await window.mz.setSecret('fal_apikey', $('falkey').value); S.hasKeys.fal_apikey = true; }
      if ($('mediaImgKey').value) { await window.mz.setSecret(imgProv().secret, $('mediaImgKey').value); S.hasKeys[imgProv().secret] = true; }
      persistSettings(); applyLang(); renderAll();
      $('saveStat').className = 'statusOk'; $('saveStat').textContent = id ? 'Pengaturan tersimpan.' : 'Settings saved.';
      setTimeout(closePanel, 600);
    };
  }
  if (kind === 'models') {
    const id = lang === 'id';
    const st = S.storage || {};
    const nonCatalog = S.downloaded.filter(d => !d.catalogId);
    let html = `
      <div class="section"><h3>${id?'Model di perangkat ini':'Models on this device'}</h3>
        <p class="sub">${t('ram')}: ${S.totalRamGb} GB · ${S.downloaded.length} model ${id?'terdownload':'downloaded'} · ${id?'terpakai':'used'} ${fmtSize(st.totalSize||0)}${st.freeSize ? ' · '+(id?'ruang bebas':'free')+' '+fmtSize(st.freeSize) : ''}</p>
        <p class="muted">${id?'Folder model':'Models folder'}:</p><p class="mono">${esc(st.dir||'')}</p>
        <div class="row"><button id="openFolder">${id?'Buka folder model':'Open models folder'}</button>
        <button id="importGguf">${id?'Impor file GGUF dari disk':'Import GGUF from disk'}</button></div>
        <p class="muted" id="modelStat"></p>
        <p class="muted" style="margin-bottom:4px">${id?'Jawaban local':'Local answer length'}</p>
        <div class="seg">${[id?'Singkat':'Short','Normal',id?'Panjang':'Long'].map((n,idx)=>`<button data-len="${idx}" class="${S.settings.ints.local_answer_length===idx?'on':''}">${n} (${[256,512,1024][idx]} token)</button>`).join('')}</div>
      </div>
      <input id="catalogSearch" placeholder="${id?'Cari model… (mis. qwen, dolphin, uncensored)':'Search models…'}">
      <div style="height:10px"></div><div id="catalogList">`;
    let lastTier = '';
    for (const m of S.catalog) {
      if (m.tier !== lastTier) { html += `<div class="tier">${m.tier}</div>`; lastTier = m.tier; }
      const dl = S.downloaded.find(d => d.file === m.file);
      const dst = dlState[m.id];
      const isActive = S.settings.strings.local_model === m.file && mode() === 'local';
      const pct = dst ? Math.round(dst.done / m.size * 100) : 0;
      const status = dst ? (dst.paused ? `${id?'Dijeda':'Paused'} ${pct}% (${fmtSize(dst.done)} / ${fmtSize(m.size)})`
                                       : `${id?'Mendownload':'Downloading'} ${pct}% (${fmtSize(dst.done)} / ${fmtSize(m.size)})`)
        : dl ? (isActive ? t('active') : t('downloaded')) : t('notDl');
      html += `<div class="card" data-search="${esc((m.name+' '+m.tier+' '+m.badge).toLowerCase())}"><b>${esc(m.name)}</b> <span class="muted">${esc(m.badge)}</span>
        <div class="muted">${fmtSize(m.size)} · RAM min ${m.minRamGb} GB — ${esc(m.note)}</div>
        <div class="muted" id="dlstat-${m.id}">${status}</div>
        ${dst ? `<div class="bar"><i id="dlbar-${m.id}" style="width:${pct}%"></i></div>` : ''}
        <div class="row">
        ${dst ? (dst.paused ? `<button class="primary" data-act="start" data-id="${m.id}">${t('resume')}</button>` : `<button data-act="pause" data-id="${m.id}">${t('pause')}</button>`)
              + `<button data-act="cancel" data-id="${m.id}">${t('cancelDl')}</button>`
             : dl ? `<button class="primary" data-act="use" data-id="${m.id}" ${isActive?'disabled':''}>${isActive?t('active'):t('use')}</button><button data-act="del" data-id="${m.id}">${t('del')}</button>`
                  : `<button class="primary" data-act="start" data-id="${m.id}">${t('download')}</button>`}
        </div></div>`;
    }
    html += '</div>';
    if (nonCatalog.length) {
      html += `<div class="tier">${id?'Model lain di folder (impor/backup)':'Other models in folder (imported/backup)'}</div>`;
      for (const d of nonCatalog) {
        const isActive = S.settings.strings.local_model === d.file && mode() === 'local';
        html += `<div class="card"><b>${esc(d.name)}</b>
          <div class="muted">${fmtSize(d.size)} · ${isActive ? t('active') : t('downloaded')}</div>
          <div class="row"><button class="primary" data-act="usefile" data-file="${esc(d.file)}" ${isActive?'disabled':''}>${isActive?t('active'):t('use')}</button>
          <button data-act="delfile" data-file="${esc(d.file)}">${t('del')}</button></div></div>`;
      }
    }
    openPanelHtml(t('models'), html);
    $('openFolder').onclick = () => window.mz.openModelsFolder();
    $('importGguf').onclick = async () => {
      try { const r = await window.mz.importGguf();
        if (r.ok) { S = await window.mz.getState(); renderAll(); openPanel('models');
          $('modelStat').textContent = (id?'Terimpor: ':'Imported: ') + r.imported.join(', '); }
      } catch (e) { $('modelStat').className = 'statusErr'; $('modelStat').textContent = e.message; }
    };
    $('catalogSearch').oninput = () => { const q = $('catalogSearch').value.toLowerCase();
      document.querySelectorAll('#catalogList .card').forEach(c => { c.style.display = c.dataset.search.includes(q) ? '' : 'none'; }); };
    document.querySelectorAll('[data-len]').forEach(b => b.onclick = () => { S.settings.ints.local_answer_length = +b.dataset.len; persistSettings(); openPanel('models'); });
    const refresh = async () => { S = await window.mz.getState(); dlState = S.partials || {}; renderAll(); openPanel('models'); };
    document.querySelectorAll('[data-act]').forEach(b => b.onclick = async () => {
      const m = S.catalog.find(x => x.id === b.dataset.id);
      if (b.dataset.act === 'start') { dlState[m.id] = { done: dlState[m.id]?.done || 0, paused: false }; window.mz.downloadStart(m.id); openPanel('models'); }
      if (b.dataset.act === 'pause') { if (dlState[m.id]) dlState[m.id].paused = true; window.mz.downloadPause(m.id); openPanel('models'); }
      if (b.dataset.act === 'cancel') { if (!await askConfirm((id?'Batalkan download dan hapus file sebagian ':'Cancel download and delete partial file ') + m.name + '?')) return;
        window.mz.downloadCancel(m.id); delete dlState[m.id]; setTimeout(refresh, 400); }
      if (b.dataset.act === 'use') { S.settings.strings.local_model = m.file; S.settings.ints.mode = 1; persistSettings(); renderAll(); openPanel('models'); }
      if (b.dataset.act === 'del') { if (!await askConfirm((id?'Hapus model ':'Delete model ') + m.name + '?')) return;
        await window.mz.modelDelete(m.file);
        if (S.settings.strings.local_model === m.file) { S.settings.strings.local_model = ''; if (mode()==='local') S.settings.ints.mode = 0; persistSettings(); }
        refresh(); }
      if (b.dataset.act === 'usefile') { S.settings.strings.local_model = b.dataset.file; S.settings.ints.mode = 1; persistSettings(); renderAll(); openPanel('models'); }
      if (b.dataset.act === 'delfile') { if (!await askConfirm((id?'Hapus model ':'Delete model ') + b.dataset.file + '?')) return;
        await window.mz.modelDelete(b.dataset.file);
        if (S.settings.strings.local_model === b.dataset.file) { S.settings.strings.local_model = ''; if (mode()==='local') S.settings.ints.mode = 0; persistSettings(); }
        refresh(); }
    });
  }
  if (kind === 'media') {
    const id = lang === 'id';
    let tab = 'img', src = null, lastFile = null;
    const ratios = ['1:1','16:9','9:16','4:3','3:4','3:2','2:3','21:9'];
    const sel = (idAttr, opts, cur) => `<select id="${idAttr}">${opts.map(o=>`<option ${o===cur?'selected':''}>${o}</option>`).join('')}</select>`;
    openPanelHtml(t('media'), `
      <p class="muted" id="mediaDesc" style="margin-top:0"></p>
      <div class="seg wide" id="mediaTabs">${[['img',id?'Gambar':'Image'],['edit','Edit'],['vid','Video']].map(([k,n],i)=>`<button data-tab="${k}" class="${i===0?'on':''}">${n}</button>`).join('')}</div>
      <div style="height:12px"></div>
      <div class="section">
        ${field('Prompt', `<textarea id="mediaPrompt" rows="3" placeholder="mis. kucing oren memakai jaket kulit, gaya foto sinematik…"></textarea>`)}
        <div id="srcRow" class="hidden">
          <div class="row"><button id="pickSrc" style="flex:1">${id?'Pilih gambar sumber':'Choose source image'}</button>
          <button id="clearSrc" style="flex:1">${id?'Hapus sumber':'Remove source'}</button></div>
          <p class="muted" id="srcName"></p>
          <img id="srcPreview" class="preview hidden" style="max-height:220px">
        </div>
      </div>
      <div id="imgCfg">
        <h3>${id?'Gambar':'Image'}</h3>
        <div class="section">
          ${field(id?'Provider gambar':'Image provider', `<select id="mediaImgProvider">${(S.imageProviders||[]).map(p=>`<option value="${p.id}" ${p.id===(S.settings.strings.media_image_provider||'openrouter')?'selected':''}>${p.name}</option>`).join('')}</select>`)}
          <p class="muted" id="mediaProvNote">${esc(imgProv()?.note || '')}</p>
          ${field(id?'Model gambar':'Image model', `<input id="mediaImgModel" value="${esc(imgModelVal(imgProv()))}">`)}
          <div id="mediaImgBaseRow" class="${imgProv()?.id==='custom'?'':'hidden'}">${field('Base URL (Custom)', `<input id="mediaImgBase" placeholder="https://…/v1" value="${esc(S.settings.strings.media_img_base_custom || '')}">`)}</div>
          ${field(`API key ${esc(imgProv()?.name || '')}${S.hasKeys[imgProv()?.secret] ? ' · '+(id?'tersimpan':'saved') : ''}`, `<input id="mediaImgKey" type="password" placeholder="${S.hasKeys[imgProv()?.secret]?'••••••••':'API key provider gambar'}">
            <label class="checkRow"><input type="checkbox" id="showImgKey"> ${id?'Tampilkan API key':'Show API key'}</label>`)}
          ${field(id?'Rasio gambar':'Image ratio', sel('mediaRatio', ratios, S.settings.strings.media_ratio || '1:1'))}
        </div>
      </div>
      <div id="vidCfg" class="hidden">
        <h3>Video — fal.ai</h3>
        <div class="section">
          ${field(`API key fal.ai (${id?'disimpan terenkripsi':'stored encrypted'})${S.hasKeys.fal_apikey ? ' · '+(id?'tersimpan':'saved') : ''}`,
            `<input id="mediaFalKey" type="password" placeholder="${S.hasKeys.fal_apikey?'••••••••':'key_id:key_secret dari fal.ai/dashboard/keys'}">
             <label class="checkRow"><input type="checkbox" id="showMediaFal"> ${id?'Tampilkan API key':'Show API key'}</label>`)}
          <p class="muted">${id?'Belum punya key fal? Daftar di fal.ai, buat API key di menu dashboard/keys, isi saldo, lalu tempel key-nya di sini. Tanpa key, generate video tidak bisa jalan.':'No fal key yet? Sign up at fal.ai, create an API key in dashboard/keys, add balance, then paste it here. Without a key, video generation cannot run.'}</p>
          ${field(id?'Endpoint model video fal':'fal video model endpoint', `<input id="mediaFalEndpoint" value="${esc(S.settings.strings.media_fal_endpoint || 'fal-ai/kling-video/v2.5-turbo/pro/text-to-video')}">`)}
          <div class="row">
            <div style="flex:1">${field(id?'Durasi (detik)':'Duration (seconds)', sel('mediaDuration', ['5','10'], S.settings.strings.media_video_duration || '5'))}</div>
            <div style="flex:1">${field(id?'Rasio video':'Video ratio', sel('mediaVidRatio', ratios, S.settings.strings.media_video_ratio || '16:9'))}</div>
          </div>
          ${field(id?'JSON tambahan fal (opsional, untuk yang mahir)':'Extra fal JSON (optional, advanced)', `<input id="mediaFalExtra" placeholder='mis. {"negative_prompt":"blur"}' value="${esc(S.settings.strings.media_fal_extra || '')}">`)}
          <p class="muted">${id?'Image-to-video: pilih gambar sumber lalu ganti endpoint ke varian image-to-video modelmu (eksperimental, tergantung skema endpoint).':'Image-to-video: choose a source image, then switch the endpoint to your model image-to-video variant (experimental, depends on endpoint schema).'}</p>
        </div>
      </div>
      <label class="checkRow"><input type="checkbox" id="costConfirm" ${S.settings.bools.media_cost_confirm !== false ? 'checked' : ''}> ${id?'Konfirmasi biaya sebelum generate':'Confirm cost before generating'}</label>
      <button class="bigSave" id="mediaGo" style="background:#fff;color:#111;border-color:#fff"></button>
      <p class="muted" id="mediaStat"></p>
      <div id="mediaOut"></div>
      <div class="row">
        <button id="saveGallery" style="flex:1" disabled>${id?'Simpan ke Galeri':'Save to Gallery'}</button>
        <button id="shareMedia" style="flex:1" disabled>${id?'Bagikan':'Share'}</button>
        <button id="playVideo" style="flex:1" disabled>${id?'Putar video':'Play video'}</button>
      </div>
      <h3>${id?'Galeri hasil media':'Media gallery'}</h3>
      <div id="gallery"></div>`);
    const desc = () => $('mediaDesc').textContent = tab === 'img'
      ? (id ? 'Buat gambar baru dari prompt lewat provider gambar pilihanmu.' : 'Create a new image from a prompt via your chosen image provider.')
      : tab === 'edit' ? (id ? 'Ubah gambar yang sudah ada: pilih gambar sumber, lalu tulis perintah editnya.' : 'Edit an existing image: choose a source, then write the edit instruction.')
      : (id ? 'Buat video dari prompt (atau gambar sumber) lewat fal.ai.' : 'Create a video from a prompt (or source image) via fal.ai.');
    const srcHint = () => { $('srcName').textContent = src ? src.name
      : tab === 'edit' ? (id ? 'Belum ada gambar sumber — wajib dipilih untuk Edit.' : 'No source image yet — required for Edit.')
      : (id ? 'Belum ada gambar sumber — opsional, kosongkan untuk text-to-video.' : 'No source image — optional, leave empty for text-to-video.'); };
    const goLabel = () => $('mediaGo').textContent = tab === 'img' ? (id?'Generate gambar':'Generate image')
      : tab === 'edit' ? (id?'Edit gambar':'Edit image') : 'Generate video';
    const renderGallery = () => {
      const items = S.media || [];
      $('gallery').innerHTML = items.length ? items.map(m => `<div class="card"><b>${esc(m.file)}</b>
        <div class="muted">${m.kind} · ${fmtSize(m.size)} · ${new Date(m.mtime).toLocaleString()}</div>
        <div class="row"><button data-g="open" data-f="${esc(m.file)}">${m.kind==='video'?(id?'Putar':'Play'):(id?'Buka':'Open')}</button>
        <button data-g="save" data-f="${esc(m.file)}">${id?'Simpan ke Galeri':'Save to Gallery'}</button>
        <button data-g="share" data-f="${esc(m.file)}">${id?'Bagikan':'Share'}</button>
        <button data-g="del" data-f="${esc(m.file)}">${t('del')}</button></div></div>`).join('')
        : `<p class="muted">${id?'Belum ada hasil. Generate gambar/video pertama yuk.':'No results yet. Generate your first image/video.'}</p>`;
      document.querySelectorAll('[data-g]').forEach(b => b.onclick = async () => {
        if (b.dataset.g === 'open') window.mz.playMedia(b.dataset.f);
        if (b.dataset.g === 'save') window.mz.saveMediaAs(b.dataset.f);
        if (b.dataset.g === 'share') { await window.mz.shareMedia(b.dataset.f); $('mediaStat').textContent = id?'Path file disalin, folder dibuka.':'File path copied, folder opened.'; }
        if (b.dataset.g === 'del') { if (await askConfirm((id?'Hapus ':'Delete ') + b.dataset.f + '?')) { S.media = await window.mz.deleteMedia(b.dataset.f); renderGallery(); } }
      });
    };
    const setTab = k => { tab = k;
      document.querySelectorAll('#mediaTabs button').forEach(x=>x.classList.toggle('on', x.dataset.tab===k));
      $('srcRow').classList.toggle('hidden', k === 'img');
      $('imgCfg').classList.toggle('hidden', k === 'vid');
      $('vidCfg').classList.toggle('hidden', k !== 'vid');
      desc(); srcHint(); goLabel();
    };
    document.querySelectorAll('#mediaTabs button').forEach(b => b.onclick = () => setTab(b.dataset.tab));
    $('pickSrc').onclick = async () => { const p = await window.mz.pickImage(); if (p) { src = p; srcHint();
      $('srcPreview').src = p.dataUrl; $('srcPreview').classList.remove('hidden'); } };
    $('clearSrc').onclick = () => { src = null; srcHint(); $('srcPreview').classList.add('hidden'); };
    $('showMediaFal').onchange = () => { $('mediaFalKey').type = $('showMediaFal').checked ? 'text' : 'password'; };
    $('showImgKey').onchange = () => { $('mediaImgKey').type = $('showImgKey').checked ? 'text' : 'password'; };
    $('mediaImgProvider').onchange = () => {
      S.settings.strings.media_image_provider = $('mediaImgProvider').value;
      S.settings.strings['media_img_model_' + $('mediaImgProvider').value] = $('mediaImgModel').value.trim();
      persistSettings(); openPanel('media');
    };
    $('saveGallery').onclick = () => { if (lastFile) window.mz.saveMediaAs(lastFile); };
    $('shareMedia').onclick = async () => { if (lastFile) { await window.mz.shareMedia(lastFile);
      $('mediaStat').textContent = id?'Path file disalin, folder dibuka.':'File path copied, folder opened.'; } };
    $('playVideo').onclick = () => { if (lastFile) window.mz.playMedia(lastFile); };
    $('mediaGo').onclick = async () => {
      const prompt = $('mediaPrompt').value.trim();
      if (!prompt) { $('mediaStat').textContent = id?'Prompt masih kosong.':'Prompt is empty.'; return; }
      if (tab === 'edit' && !src) { $('mediaStat').textContent = id?'Pilih gambar sumber dulu, wajib untuk Edit.':'Choose a source image first, required for Edit.'; return; }
      S.settings.bools.media_cost_confirm = $('costConfirm').checked;
      S.settings.strings.media_image_provider = $('mediaImgProvider').value;
      S.settings.strings['media_img_model_' + $('mediaImgProvider').value] = $('mediaImgModel').value.trim();
      if ($('mediaImgProvider').value === 'openrouter') S.settings.strings.media_image_model = $('mediaImgModel').value.trim();
      S.settings.strings.media_img_base_custom = $('mediaImgBase').value.trim();
      S.settings.strings.media_ratio = $('mediaRatio').value;
      S.settings.strings.media_fal_endpoint = $('mediaFalEndpoint').value.trim();
      S.settings.strings.media_video_duration = $('mediaDuration').value;
      S.settings.strings.media_video_ratio = $('mediaVidRatio').value;
      S.settings.strings.media_fal_extra = $('mediaFalExtra').value.trim();
      persistSettings();
      if ($('costConfirm').checked && !await askConfirm(id
        ? 'Generate media memakai API key provider pilihanmu (gambar) / fal.ai (video) dan bisa berbayar. Lanjut?'
        : 'Media generation uses your own image provider / fal.ai keys and may cost money. Continue?')) return;
      $('mediaGo').disabled = true; $('mediaStat').className = 'muted';
      $('mediaStat').textContent = tab === 'vid' ? (id?'Mengirim ke fal.ai…':'Submitting to fal.ai…') : t('typing');
      try {
        if (tab === 'vid') {
          if ($('mediaFalKey').value) { await window.mz.setSecret('fal_apikey', $('mediaFalKey').value); S.hasKeys.fal_apikey = true; }
          const r = await window.mz.mediaVideo({ prompt, imageDataUrl: src?.dataUrl,
            endpoint: S.settings.strings.media_fal_endpoint, duration: S.settings.strings.media_video_duration,
            ratio: S.settings.strings.media_video_ratio, extra: S.settings.strings.media_fal_extra });
          lastFile = r.file; S.media = r.media;
          $('mediaOut').innerHTML = `<p>${esc(r.file)}</p>`;
          $('playVideo').disabled = false;
        } else {
          if ($('mediaImgKey').value) { await window.mz.setSecret(imgProv().secret, $('mediaImgKey').value); S.hasKeys[imgProv().secret] = true; }
          const r = await window.mz.mediaImage({ prompt, imageDataUrl: tab === 'edit' ? src.dataUrl : null,
            provider: S.settings.strings.media_image_provider,
            model: $('mediaImgModel').value.trim(), base: $('mediaImgBase').value.trim(), ratio: S.settings.strings.media_ratio });
          lastFile = r.file; S.media = r.media;
          $('mediaOut').innerHTML = `<img class="preview" src="${r.dataUrl}"><p class="muted">${esc(r.file)}${r.text ? ' · ' + esc(r.text) : ''}</p>`;
          $('playVideo').disabled = true;
        }
        $('saveGallery').disabled = false; $('shareMedia').disabled = false;
        $('mediaStat').textContent = id ? 'Selesai, hasil masuk Galeri hasil media.' : 'Done, result added to the media gallery.';
        renderGallery();
      } catch (e) { $('mediaStat').className = 'statusErr'; $('mediaStat').textContent = e.message; }
      $('mediaGo').disabled = false;
    };
    setTab('img'); renderGallery();
  }
  if (kind === 'backup') {
    const b = S.backup;
    openPanelHtml(t('backup'), `
      <p>${lang==='id'?'Backup untuk pindah device (HP ↔ PC) atau install ulang. Berisi percakapan, pengaturan non-rahasia, model terdownload, dan galeri. API key tidak ikut.':'Backup to move between devices (phone ↔ PC) or reinstall. Contains conversations, non-secret settings, downloaded models, and gallery. API keys are not included.'}</p>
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
      <p class="muted">llama.cpp (MIT) · model katalog dari pembuatnya via Hugging Face (Qwen/Alibaba, Llama/Meta, Gemma/Google, Phi/Microsoft, DeepSeek, Dolphin/Cognitive Computations, abliterated mradermacher, Muse-Glimmer 0bserverx) · OpenRouter · OpenAI · fal.ai · Stability AI · Replicate · Together AI · Ollama · LM Studio. Model dan layanan pihak ketiga milik pemiliknya masing-masing dan tunduk pada lisensi/ketentuan mereka; API key dan saldo milik pengguna.</p>
      <p class="muted">Lisensi MIT · com.mz.agent</p>`);
    document.querySelectorAll('[data-url]').forEach(a => a.onclick = () => window.mz.openExternal(a.dataset.url));
  }
}

// ---------- mode menu, lampiran, event ----------
$('topModels').onclick = () => openPanel('models');
$('topSettings').onclick = () => openPanel('settings');
$('modeChip').onclick = () => {
  const m = $('modeMenu');
  if (!m.classList.contains('hidden')) { m.classList.add('hidden'); return; }
  let html = `<div class="menuHead">${t('cloud')}</div>`;
  S.presets.forEach((p, i) => { html += `<button class="menuItem" data-preset="${i}">${mode()==='cloud'&&S.settings.ints.preset===i?'●':'○'} ${p.name} <span class="muted">${esc(S.settings.strings['model_'+i] || p.model)}</span></button>`; });
  html += `<div class="menuHead">${t('local')}</div>`;
  if (!S.downloaded.length) html += `<button class="menuItem" data-gomodels="1">${t('noLocal')}</button>`;
  for (const d of S.downloaded) html += `<button class="menuItem" data-local="${esc(d.file)}">${mode()==='local'&&S.settings.strings.local_model===d.file?'●':'○'} ${esc(d.name)} <span class="muted">${fmtSize(d.size)}</span></button>`;
  m.innerHTML = html; m.classList.remove('hidden');
  m.querySelectorAll('[data-preset]').forEach(b => b.onclick = () => { S.settings.ints.mode = 0; S.settings.ints.preset = +b.dataset.preset; persistSettings(); m.classList.add('hidden'); renderAll(); });
  m.querySelectorAll('[data-local]').forEach(b => b.onclick = () => { S.settings.ints.mode = 1; S.settings.strings.local_model = b.dataset.local; persistSettings(); m.classList.add('hidden'); renderAll(); });
  const g = m.querySelector('[data-gomodels]'); if (g) g.onclick = () => { m.classList.add('hidden'); openPanel('models'); };
};
document.addEventListener('click', e => { if (!e.target.closest('#modeMenu,#modeChip')) $('modeMenu').classList.add('hidden');
  if (!e.target.closest('#attachMenu,#attachBtn')) $('attachMenu').classList.add('hidden'); });
$('attachBtn').onclick = () => {
  const m = $('attachMenu');
  m.innerHTML = `<button class="menuItem" data-att="photo">${t('photo')}</button><button class="menuItem" data-att="file">${t('file')}</button>`;
  m.classList.toggle('hidden');
  m.querySelector('[data-att=photo]').onclick = async () => { m.classList.add('hidden'); const p = await window.mz.pickImage();
    if (p) { attach = { kind: 'photo', ...p }; $('attachBar').innerHTML = `<span class="chip">${esc(p.name)} <a id="rmAtt">✕</a></span>`; $('rmAtt').onclick = clearAttach; } };
  m.querySelector('[data-att=file]').onclick = async () => { m.classList.add('hidden');
    try { const f = await window.mz.pickFile(); if (!f) return;
      attach = { kind: 'file', ...f, edit: true };
      $('attachBar').innerHTML = `<span class="chip">${esc(f.name)}</span>
        <span class="seg"><button id="attEdit" class="on">${t('editFile')}</button><button id="attAsk">${t('askFile')}</button></span>
        <span class="chip"><a id="rmAtt">✕</a></span>`;
      $('attEdit').onclick = () => { attach.edit = true; $('attEdit').classList.add('on'); $('attAsk').classList.remove('on'); };
      $('attAsk').onclick = () => { attach.edit = false; $('attAsk').classList.add('on'); $('attEdit').classList.remove('on'); };
      $('rmAtt').onclick = clearAttach;
    } catch (e) { $('status').textContent = e.message; } };
};
function clearAttach() { attach = null; $('attachBar').innerHTML = ''; }
$('sendBtn').onclick = send;
$('composer').addEventListener('click', e => { if (!e.target.closest('button')) $('input').focus(); });
document.addEventListener('keydown', e => {
  if (e.key === 'Escape') {
    if (!$('dlg').classList.contains('hidden')) { $('dlgCancel').click(); return; }
    if (!$('panel').classList.contains('hidden')) { closePanel(); return; }
    $('ctxMenu').classList.add('hidden'); $('modeMenu').classList.add('hidden'); $('attachMenu').classList.add('hidden'); focusInput(); return;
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
  dlState[p.id] = { done: p.done, paused: p.paused };
  const bar = $('dlbar-' + p.id), stat = $('dlstat-' + p.id);
  const pct = Math.round(p.done / p.size * 100);
  if (bar) bar.style.width = pct + '%';
  if (stat) stat.textContent = p.paused ? `${lang==='id'?'Dijeda':'Paused'} ${pct}% (${fmtSize(p.done)} / ${fmtSize(p.size)})` : `${lang==='id'?'Mendownload':'Downloading'} ${pct}% (${fmtSize(p.done)} / ${fmtSize(p.size)}) · ${fmtSize(p.speed)}/s${p.eta ? ' · ETA ' + fmtEta(p.eta) : ''}`;
});
window.mz.on('download-done', async p => { delete dlState[p.id]; S = await window.mz.getState(); renderAll(); if (!$('panel').classList.contains('hidden')) openPanel('models'); });
window.mz.on('download-error', p => { delete dlState[p.id]; $('status').textContent = p.error; if (!$('panel').classList.contains('hidden')) openPanel('models'); });
window.mz.on('media-progress', p => { const el = $('mediaStat'); if (el) el.textContent = p.status; });
window.mz.on('open-conv', id => { if (id) { activeId = id; renderAll(); } });
function applyLang() {
  const pref = S.settings.strings.ui_language || 'auto';
  lang = pref === 'auto' ? ((S.locale || '').toLowerCase().startsWith('id') ? 'id' : 'en') : pref;
  $('topModels').textContent = t('models'); $('topSettings').textContent = t('settings'); $('newChat').textContent = t('newChat'); $('search').placeholder = t('search'); $('input').placeholder = t('input');
}
(async () => {
  try { S = await window.mz.getState(); }
  catch (e) { document.body.innerHTML = '<div style="padding:32px"><h2>Mz Local Agent gagal memuat data</h2><p>' + esc(e.message) + '</p><p>Tutup lalu buka lagi aplikasi. Log: startup.log di folder data aplikasi.</p></div>'; return; }
  $('ver').textContent = 'v' + S.version + ' · Desktop';
  applyLang();
  dlState = S.partials || {};
  activeId = S.convs.active_id || S.convs.conversations[0]?.id || '';
  if (!activeId) newChat(); else { renderAll(); focusInput(); }
})();
