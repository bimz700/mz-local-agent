// Mz Local Agent Desktop — renderer.
const $ = id => document.getElementById(id);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const fmtSize = b => b >= 1073741824 ? (b/1073741824).toFixed(2)+' GB' : b >= 1048576 ? (b/1048576).toFixed(0)+' MB' : Math.round(b/1024)+' KB';
let S = null, lang = 'id', activeId = '', generating = false, attach = null, dlState = {};
const T = {
  id: { newChat:'+ Chat baru', search:'Cari percakapan…', input:'Tulis pesan…', settings:'Pengaturan Provider', models:'Model Local', media:'Media', backup:'Backup', credit:'Credit',
    typing:'Agent mengetik…', cloud:'Cloud / LAN', local:'Local Offline', noLocal:'Belum ada model local — download di Model Local', download:'Download', use:'Pakai', active:'Aktif', del:'Hapus',
    pause:'Pause', resume:'Lanjut download', cancelDl:'Batal download', notDl:'Belum didownload', downloaded:'Sudah ada', ram:'RAM perangkat',
    empty:'Mau mulai dari mana?', emptySub:'Tulis pesan di bawah, atau lampirkan file dan foto lewat tombol +.',
    photo:'Foto', file:'File', editFile:'Edit file ini', askFile:'Tanya isi file', save:'Simpan', close:'Tutup' },
  en: { newChat:'+ New chat', search:'Search conversations…', input:'Write a message…', settings:'Provider Settings', models:'Local Models', media:'Media', backup:'Backup', credit:'Credit',
    typing:'Agent is typing…', cloud:'Cloud / LAN', local:'Local Offline', noLocal:'No local model yet — download one in Local Models', download:'Download', use:'Use', active:'Active', del:'Delete',
    pause:'Pause', resume:'Resume download', cancelDl:'Cancel download', notDl:'Not downloaded', downloaded:'Downloaded', ram:'Device RAM',
    empty:'Where do you want to start?', emptySub:'Write a message below, or attach a file or photo with the + button.',
    photo:'Photo', file:'File', editFile:'Edit this file', askFile:'Ask about file', save:'Save', close:'Close' },
};
const t = k => T[lang][k] || k;
const conv = () => S.convs.conversations.find(c => c.id === activeId);
function persistConvs() { S.convs.active_id = activeId; window.mz.saveConvs(S.convs); }
function persistSettings() { window.mz.saveSettings(S.settings); }
function mode() { return S.settings.ints.mode === 1 ? 'local' : 'cloud'; }
function modeLabel() {
  if (mode() === 'local') { const d = S.downloaded.find(x => x.file === S.settings.strings.local_model); return 'Local · ' + (d ? d.name.replace(/ Q4_K_M| TQ2_0/g,'') : '—'); }
  const i = S.settings.ints.preset; return S.presets[i].name + ' · ' + (S.settings.strings['model_'+i] || S.presets[i].model || '—');
}
function renderSidebar() {
  const q = $('search').value.toLowerCase();
  $('convList').innerHTML = [...S.convs.conversations].sort((a,b)=>b.updated-a.updated)
    .filter(c => !q || c.title.toLowerCase().includes(q) || c.messages.some(m=>m.content.toLowerCase().includes(q)))
    .map(c => `<div class="conv ${c.id===activeId?'active':''}" data-id="${c.id}"><b>${c.id===activeId?'<span class="dot">●</span> ':''}${esc(c.title)}</b><small>${esc(c.messages[c.messages.length-1]?.content || '')}</small></div>`).join('');
  document.querySelectorAll('.conv').forEach(el => el.onclick = () => { activeId = el.dataset.id; persistConvs(); renderAll(); });
  $('sideNav').innerHTML = [['settings',t('settings')],['models',t('models')],['media',t('media')],['backup',t('backup')],['credit',t('credit')]]
    .map(([k,v])=>`<button data-panel="${k}">${v}</button>`).join('');
  document.querySelectorAll('#sideNav button').forEach(b => b.onclick = () => openPanel(b.dataset.panel));
}
function renderMessages() {
  const c = conv();
  $('modeChip').textContent = modeLabel();
  if (!c || !c.messages.length) { $('messages').innerHTML = `<h2>${t('empty')}</h2><p class="muted">${t('emptySub')}</p>`; return; }
  $('messages').innerHTML = c.messages.map(m => `<div class="msg ${m.role}">${esc(m.content)}</div>`).join('')
    + (generating ? `<div class="msg assistant typing" id="typing"></div>` : '');
  $('messages').scrollTop = $('messages').scrollHeight;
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

// ---------- panel ----------
function openPanelHtml(title, html) { $('panelTitle').textContent = title; $('panelBody').innerHTML = html; $('panel').classList.remove('hidden'); }
function closePanel() { $('panel').classList.add('hidden'); }
$('panelClose').onclick = closePanel;
$('panel').onclick = e => { if (e.target === $('panel')) closePanel(); };
const field = (label, inner) => `<div class="field"><label>${label}</label>${inner}</div>`;

function openPanel(kind) {
  if (kind === 'settings') {
    const i = S.settings.ints.preset;
    openPanelHtml(t('settings'), `
      ${field('Provider', `<select id="preset">${S.presets.map((p,idx)=>`<option value="${idx}" ${idx===i?'selected':''}>${p.name}</option>`).join('')}</select>`)}
      ${field('Base URL', `<input id="base" value="${esc(S.settings.strings['base_'+i] ?? S.presets[i].base)}">`)}
      ${field('Model', `<div class="row"><input id="model" style="flex:1" value="${esc(S.settings.strings['model_'+i] ?? S.presets[i].model)}"><button id="fetchModels">${lang==='id'?'Ambil daftar':'Fetch list'}</button></div><div id="modelList"></div>`)}
      ${field('API key ' + (S.hasKeys['apikey_'+i] ? '(tersimpan)' : ''), `<input id="apikey" type="password" placeholder="${S.hasKeys['apikey_'+i]?'••••••••':''}">`)}
      ${field('API key fal.ai (video) ' + (S.hasKeys.fal_apikey ? '(tersimpan)' : ''), `<input id="falkey" type="password" placeholder="${S.hasKeys.fal_apikey?'••••••••':''}">`)}
      ${field('System prompt', `<textarea id="system" rows="3">${esc(S.settings.strings.system || '')}</textarea>`)}
      ${field('Temperature', `<input id="temp" value="${esc(S.settings.strings.temperature || '0.7')}">`)}
      ${field(lang==='id'?'Bahasa UI':'UI language', `<select id="uilang">${[['auto','Otomatis (region)'],['id','Indonesia'],['en','English']].map(([v,n])=>`<option value="${v}" ${S.settings.strings.ui_language===v?'selected':''}>${n}</option>`).join('')}</select>`)}
      <p class="muted">${lang==='id'?'API key milikmu sendiri, disimpan di keychain OS bila tersedia, tidak pernah ikut backup.':'Your own API key, stored in the OS keychain when available, never included in backups.'}</p>
      <button class="primary" id="saveSet">${t('save')}</button>`);
    $('preset').onchange = () => { S.settings.ints.preset = +$('preset').value; persistSettings(); openPanel('settings'); };
    $('fetchModels').onclick = async () => { try { const ms = await window.mz.listModels(S.settings.ints.preset);
      $('modelList').innerHTML = ms.slice(0,60).map(m=>`<button class="menuItem" data-m="${esc(m)}">${esc(m)}</button>`).join('');
      document.querySelectorAll('#modelList button').forEach(b=>b.onclick=()=>{$('model').value=b.dataset.m;});
    } catch(e) { $('modelList').innerHTML = '<p class="muted">'+esc(e.message)+'</p>'; } };
    $('saveSet').onclick = async () => {
      const idx = S.settings.ints.preset;
      S.settings.strings['base_'+idx] = $('base').value; S.settings.strings['model_'+idx] = $('model').value;
      S.settings.strings.system = $('system').value; S.settings.strings.temperature = $('temp').value;
      S.settings.strings.ui_language = $('uilang').value;
      if ($('apikey').value) { await window.mz.setSecret('apikey_'+idx, $('apikey').value); S.hasKeys['apikey_'+idx] = true; }
      if ($('falkey').value) { await window.mz.setSecret('fal_apikey', $('falkey').value); S.hasKeys.fal_apikey = true; }
      persistSettings(); applyLang(); renderAll(); closePanel();
    };
  }
  if (kind === 'models') {
    let html = `<p class="muted">${t('ram')}: ${S.totalRamGb} GB · ${lang==='id'?'Jawaban local':'Local answer length'}</p>
      <div class="seg">${[lang==='id'?'Singkat':'Short','Normal',lang==='id'?'Panjang':'Long'].map((n,idx)=>`<button data-len="${idx}" class="${S.settings.ints.local_answer_length===idx?'on':''}">${n} (${[256,512,1024][idx]})</button>`).join('')}</div>`;
    let lastTier = '';
    for (const m of S.catalog) {
      if (m.tier !== lastTier) { html += `<div class="tier">${m.tier}</div>`; lastTier = m.tier; }
      const dl = S.downloaded.find(d => d.file === m.file);
      const st = dlState[m.id];
      const isActive = S.settings.strings.local_model === m.file;
      html += `<div class="card"><b>${esc(m.name)}</b> <span class="muted">${esc(m.badge)}</span>
        <div class="muted">${fmtSize(m.size)} · RAM min ${m.minRamGb} GB — ${esc(m.note)}</div>
        <div class="muted" id="dlstat-${m.id}">${st ? '' : dl ? t('downloaded') : t('notDl')}</div>
        ${st ? `<div class="bar"><i id="dlbar-${m.id}" style="width:${Math.round(st.done/m.size*100)}%"></i></div>` : ''}
        <div class="row">
        ${st ? (st.paused ? `<button data-act="start" data-id="${m.id}">${t('resume')}</button>` : `<button data-act="pause" data-id="${m.id}">${t('pause')}</button>`)
              + `<button data-act="cancel" data-id="${m.id}">${t('cancelDl')}</button>`
             : dl ? `<button data-act="use" data-id="${m.id}" ${isActive?'disabled':''}>${isActive?t('active'):t('use')}</button><button data-act="del" data-id="${m.id}">${t('del')}</button>`
                  : `<button data-act="start" data-id="${m.id}">${t('download')}</button>`}
        </div></div>`;
    }
    openPanelHtml(t('models'), html);
    document.querySelectorAll('[data-len]').forEach(b => b.onclick = () => { S.settings.ints.local_answer_length = +b.dataset.len; persistSettings(); openPanel('models'); });
    document.querySelectorAll('[data-act]').forEach(b => b.onclick = async () => {
      const m = S.catalog.find(x => x.id === b.dataset.id);
      if (b.dataset.act === 'start') { dlState[m.id] = { done: 0, paused: false }; window.mz.downloadStart(m.id); openPanel('models'); }
      if (b.dataset.act === 'pause') window.mz.downloadPause(m.id);
      if (b.dataset.act === 'cancel') { window.mz.downloadCancel(m.id); delete dlState[m.id]; setTimeout(()=>openPanel('models'), 300); }
      if (b.dataset.act === 'use') { S.settings.strings.local_model = m.file; S.settings.ints.mode = 1; persistSettings(); renderAll(); openPanel('models'); }
      if (b.dataset.act === 'del') { S.downloaded = await window.mz.modelDelete(m.file); openPanel('models'); }
    });
  }
  if (kind === 'media') {
    openPanelHtml(t('media'), `
      <div class="seg" id="mediaTabs">${[['img',lang==='id'?'Gambar':'Image'],['edit','Edit'],['vid','Video']].map(([k,n],i)=>`<button data-tab="${k}" class="${i===0?'on':''}">${n}</button>`).join('')}</div>
      <div style="height:12px"></div>
      ${field('Prompt', '<textarea id="mediaPrompt" rows="3"></textarea>')}
      <div id="mediaSrc" class="hidden">${field(lang==='id'?'Gambar sumber':'Source image', '<button id="pickSrc">'+(lang==='id'?'Pilih gambar':'Choose image')+'</button> <span class="muted" id="srcName"></span>')}</div>
      <button class="primary" id="mediaGo"></button> <span class="muted" id="mediaStat"></span>
      <div id="mediaOut"></div>
      <p class="muted">${lang==='id'?'Generate media memakai API key OpenRouter/fal.ai milikmu dan bisa berbayar.':'Media generation uses your own OpenRouter/fal.ai keys and may cost money.'}</p>`);
    let tab = 'img', src = null;
    const goLabel = () => $('mediaGo').textContent = tab==='img' ? (lang==='id'?'Generate gambar':'Generate image') : tab==='edit' ? (lang==='id'?'Edit gambar':'Edit image') : 'Generate video';
    goLabel();
    document.querySelectorAll('#mediaTabs button').forEach(b => b.onclick = () => {
      tab = b.dataset.tab;
      document.querySelectorAll('#mediaTabs button').forEach(x=>x.classList.toggle('on', x===b));
      $('mediaSrc').classList.toggle('hidden', tab==='img'); goLabel();
    });
    $('pickSrc').onclick = async () => { src = await window.mz.pickImage(); if (src) $('srcName').textContent = src.name; };
    $('mediaGo').onclick = async () => {
      const prompt = $('mediaPrompt').value.trim(); if (!prompt) return;
      if (tab === 'edit' && !src) { $('mediaStat').textContent = lang==='id'?'Pilih gambar sumber dulu.':'Choose a source image first.'; return; }
      $('mediaGo').disabled = true; $('mediaStat').textContent = t('typing');
      try {
        if (tab === 'vid') { const r = await window.mz.mediaVideo({ prompt, imageDataUrl: src?.dataUrl });
          $('mediaOut').innerHTML = `<p>${esc(r.file)} <a id="reveal">${lang==='id'?'Buka folder':'Open folder'}</a></p>`;
          $('reveal').onclick = () => window.mz.revealMedia(r.file);
        } else { const r = await window.mz.mediaImage({ prompt, imageDataUrl: tab==='edit' ? src.dataUrl : null });
          $('mediaOut').innerHTML = `<img class="preview" src="${r.dataUrl}"><p class="muted">${esc(r.file)}</p>`; }
        $('mediaStat').textContent = '';
      } catch (e) { $('mediaStat').textContent = e.message; }
      $('mediaGo').disabled = false;
    };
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
    $('impB').onclick = async () => { try { const r = await window.mz.backupImport(); if (r.ok) { S = r.state; activeId = S.convs.active_id || S.convs.conversations[0]?.id || ''; renderAll(); openPanel('backup'); } }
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
      <p class="muted">llama.cpp (MIT) · model katalog dari pembuatnya via Hugging Face (Qwen/Alibaba, Llama/Meta, Gemma/Google, Phi/Microsoft, DeepSeek, Dolphin/Cognitive Computations, abliterated mradermacher, Muse-Glimmer 0bserverx) · OpenRouter · fal.ai · Ollama · LM Studio. Model dan layanan pihak ketiga milik pemiliknya masing-masing dan tunduk pada lisensi/ketentuan mereka; API key dan saldo milik pengguna.</p>
      <p class="muted">Lisensi MIT · com.mz.agent</p>`);
    document.querySelectorAll('[data-url]').forEach(a => a.onclick = () => window.mz.openExternal(a.dataset.url));
  }
}

// ---------- mode menu, lampiran, event ----------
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
  if (stat) stat.textContent = p.paused ? `${lang==='id'?'Dijeda':'Paused'} ${pct}%` : `${pct}% (${fmtSize(p.done)} / ${fmtSize(p.size)}) · ${fmtSize(p.speed)}/s`;
});
window.mz.on('download-done', async p => { delete dlState[p.id]; S = await window.mz.getState(); renderAll(); if (!$('panel').classList.contains('hidden')) openPanel('models'); });
window.mz.on('download-error', p => { delete dlState[p.id]; $('status').textContent = p.error; if (!$('panel').classList.contains('hidden')) openPanel('models'); });
window.mz.on('media-progress', p => { const el = $('mediaStat'); if (el) el.textContent = p.status; });
window.mz.on('open-conv', id => { if (id) { activeId = id; renderAll(); } });
function applyLang() {
  const pref = S.settings.strings.ui_language || 'auto';
  lang = pref === 'auto' ? ((S.locale || '').toLowerCase().startsWith('id') ? 'id' : 'en') : pref;
  $('newChat').textContent = t('newChat'); $('search').placeholder = t('search'); $('input').placeholder = t('input');
}
(async () => {
  S = await window.mz.getState();
  $('ver').textContent = 'v' + S.version + ' · Desktop';
  applyLang();
  activeId = S.convs.active_id || S.convs.conversations[0]?.id || '';
  if (!activeId) newChat(); else renderAll();
})();
