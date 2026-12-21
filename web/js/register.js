import { h } from '../vendor/preact.module.js';
import { useState, useRef, useEffect } from '../vendor/hooks.module.js';
import htm from '../vendor/htm.module.js';
import { STATUS, fmtDate } from './model.js';
import { draftChanges, statListSheets } from './stats.js';
import { drafts, dropDraft, saveDraft, uploadDraft, newDraft } from './drafts.js';
import { StatusSelect, FileInput } from './importview.js';
import { seatingToGrid, autoArrange, swapSeats, rotateSeating, resizeSeating, parseSeatingText, seatingFromBoxes } from './seating.js';
import { setStatus, editAssignment } from './ops.js';
import { saveFile, safeName } from './documents.js';
import { xlsx } from './xlsx.js';
import { recognizeLines as localOCR } from './ocr.js';
import { scanCodes, canvasOf, photoCanvas, recognizePhoto, scanPrefs, matchLines, detectSeams } from './scan.js';

const html = htm.bind(h);
const dt = (ms) => new Date(ms - new Date(ms).getTimezoneOffset() * 60000).toISOString().slice(0,16);

export function DraftList({ kit: { Page, Group, Cell }, c, ed, open, back, data }) {
  const list = drafts(c);
  return html`<${Page} title="草稿箱" onBack=${back}>
    <div class="meta">草稿仅保存在当前浏览器。关闭网页后，到期草稿会在下次打开并登录此账号时补传。</div>
    <div class="doc-tools"><button class="chip on" onClick=${() => newDraft(c, ed, open, null, { title: '新作业' })}>新建草稿</button>
    <button class="chip" onClick=${() => open({ view: 'table-import' })}>统计表识别</button></div>
    <${Group} title=${`${c.name} · ${list.length} 份`}>${list.map((d) => html`<${Cell} title=${d.title || '未命名'} sub=${[d.subject, d.isNew ? '新作业' : '已有作业', `改动 ${draftChanges(d).length} 人`, d.scheduledAt && `定时上传 ${new Date(d.scheduledAt).toLocaleString()}`].filter(Boolean).join(' · ')} onClick=${() => open({ view: 'draft', id: d.id })} />`)}</${Group}>
  </${Page}>`;
}

export function DraftView({ kit, c, ed, id, back }) {
  const { Page, Group } = kit;
  const [d, set] = useState(() => drafts(c).find((x) => x.id === id));
  const [at, setAt] = useState(() => dt(d?.scheduledAt || Date.now() + 45 * 60000));
  const [tab, setTab] = useState('list');
  const [value, setValue] = useState('SUBMITTED');
  if (!d || !drafts(c).some((x) => x.id === id)) return html`<${Page} title="草稿" onBack=${back}><div class="meta">此草稿已上传或删除</div></${Page}>`;
  const changes = new Set(draftChanges(d));
  const save = (patch) => {
    const next = { ...d, ...patch, updatedAt: Date.now() };
    if (saveDraft(ed, next)) set(next);
  };
  const mark = (ids, v = value) => {
    const statuses = { ...d.statuses };
    for (const sid of ids) { if (v === 'NONE') delete statuses[sid]; else statuses[sid] = v; }
    save({ statuses });
  };
  const missing = !d.isNew && !c.assignments.some((a) => a.id === d.assignmentId);
  return html`<${Page} title="草稿登记" onBack=${back}>
    <${Group} title=${`本机自动保存 · 改动 ${changes.size} 人`}><div class="tool-form">
      <label>作业名称<input value=${d.title} onInput=${(ev) => save({ title: ev.target.value })} /></label>
      <label>科目<input value=${d.subject} onInput=${(ev) => save({ subject: ev.target.value })} /></label>
      ${missing && html`<small>原作业已删除。手动上传会重新创建作业。</small>`}
      <div class="doc-tools">
        <button class="chip on" disabled=${!d.title.trim()} onClick=${() => { if ((!missing || confirm('重新创建这次作业？')) && uploadDraft(ed, d)) back(); }}>立即上传</button>
        <button class="chip" onClick=${() => saveFile(xlsx(statListSheets({ ...d, students: c.students, className: c.name, date: fmtDate(d.createdAt) })), safeName(d.title) + '_草稿.xlsx')}>导出 Excel</button>
        <button class="chip" onClick=${() => { if (confirm('删除这份本机草稿？') && dropDraft(ed, id)) back(); }}>删除草稿</button>
      </div>
      ${d.scheduledAt ? html`<button class="btn2" onClick=${() => save({ scheduledAt: null })}>取消定时上传 · ${new Date(d.scheduledAt).toLocaleString()}</button>` : html`
        <label>定时上传<input type="datetime-local" value=${at} onInput=${(ev) => setAt(ev.target.value)} /></label>
        <button class="btn2" disabled=${missing || !d.title.trim() || !(Date.parse(at) > Date.now())} onClick=${() => save({ scheduledAt: Date.parse(at) })}>设置上传时间</button>`}
    </div></${Group}>
    <div class="doc-tools"><${StatusSelect} value=${value} onChange=${setValue} />
      ${[['list','名单'],['voice','首字母 / 语音'],['seats','座位']].map(([k, label]) => html`<button class=${'chip' + (tab === k ? ' on' : '')} onClick=${() => setTab(k)}>${label}</button>`)}
    </div>
    ${tab === 'voice' ? html`<${Voice} c=${c} apply=${mark} />` : tab === 'seats' ? html`<${SeatGrid} c=${c} seating=${c.seating || autoArrange(c.students, 6)} mark=${mark} statuses=${d.statuses} />` :
      html`<${Group}>${c.students.map((s) => html`<div class="tool-row draft-line" key=${s.id}>
        <button onClick=${() => mark([s.id], d.statuses[s.id] === value ? 'NONE' : value)}>${changes.has(s.id) ? '✎ ' : ''}${s.no} ${s.name}</button>
        <input aria-label=${s.name + ' 备注'} value=${d.comments[s.id] || ''} placeholder="备注" onInput=${(ev) => save({ comments: { ...d.comments, [s.id]: ev.target.value } })} />
        <${StatusSelect} label=${s.name} value=${d.statuses[s.id]} onChange=${(v) => mark([s.id], v)} />
      </div>`)}</${Group}>`}
  </${Page}>`;
}

function SeatGrid({ c, seating, swap, selected, mark, statuses }) {
  const grid = seatingToGrid(seating, c.students);
  const names = new Map(c.students.map((s) => [s.id, s.name]));
  const front = html`<div class="seat-front">讲台</div>`;
  return html`<section class="grp doc-scroll"><div class="seat-grid" style=${{ gridTemplateColumns: `repeat(${seating.cols + (mark ? 1 : 0)}, minmax(66px,1fr))` }}>
    ${seating.frontAtTop && front}
    ${mark && html`<span></span>`}
    ${mark && grid[0]?.map((_, i) => html`<button class="chip" onClick=${() => mark(grid.map((r) => r[i]).filter(Boolean))}>第 ${i+1} 列</button>`)}
    ${grid.map((row, i) => html`${mark && html`<button class="chip" onClick=${() => mark(row.filter(Boolean))}>第 ${i+1} 排</button>`}
      ${row.map((id, j) => {
        const k = i * seating.cols + j; const status = STATUS[statuses?.[id] || 'NONE'];
        return html`<button class="seat" aria-pressed=${k === selected} disabled=${!swap && (!mark || !id)} onClick=${() => swap ? swap(k) : mark([id])}>
          ${names.get(id) || '空'}${id && statuses && html`<small style=${{color:status.color}}>${status.label}</small>`}
        </button>`;
      })}`)}
    ${!seating.frontAtTop && front}
  </div></section>`;
}

export function SeatPage({ kit: { Page, Group }, c, ed, id, back }) {
  const a = c.assignments.find((a) => a.id === id);
  const [seats, setSeats] = useState(() => c.seating || autoArrange(c.students, 6));
  const [first, pick] = useState(null); const [value, set] = useState('SUBMITTED'); const [text, input] = useState('');
  const [msg, say] = useState('');
  const change = (s) => { pick(null); setSeats(s); };
  const parsed = (result) => {
    if (!Object.keys(result.seating.seats).length) return say('未匹配到同学，请核对姓名或学号');
    change(result.seating); say(`还有 ${result.unseated.length} 人未入座，${result.unmatched.length} 项未匹配`);
  };
  const swap = (k) => {
    if (first == null) return pick(k);
    change(swapSeats(seats, first, k));
  };
  const mark = (ids) => { if (ids.length) ed.cls((x) => setStatus(x, id, ids, value), `${ids.length} 人已登记为${STATUS[value].label}`); };
  return html`<${Page} title=${a ? '按座位登记' : '座位表'} onBack=${back}>
    <div class="meta">${a ? a.title + ' · 点座位、排号或列号登记' : '依次点两个座位可互换。保存后同步到其他设备。'}</div>
    ${a ? html`<div class="doc-tools"><${StatusSelect} value=${value} onChange=${set} /></div>` : html`<div class="doc-tools">
      <button class="chip on" onClick=${() => ed.cls((x) => ({ ...x, seating: seats }), '已保存座位表')}>保存座位表</button>
      <button class="chip" onClick=${() => change(autoArrange(c.students, seats.cols))}>按学号排列</button>
      <button class="chip" onClick=${() => change(rotateSeating(seats))}>旋转讲台</button>
      ${['rows','cols'].map((key, i) => html`<label>${i ? '列' : '排'}<input class="tool-select" type="number" min="1" max="100" value=${seats[key]} onChange=${(ev) => {
        const x = Math.max(1, Math.min(100, Math.floor(+ev.target.value)));
        change(resizeSeating(seats, i ? seats.rows : x, i ? x : seats.cols));
      }} /></label>`)}
    </div>`}
    <${SeatGrid} c=${c} seating=${seats} selected=${first} statuses=${a?.statuses} swap=${!a && swap} mark=${a && mark} />
    ${!a && html`<${Group} title="未入座 · 先点座位再选同学">
      <div class="doc-tools">${c.students.filter((s) => seats.seats[s.id] == null).map((s) => html`<button class="chip" disabled=${first == null} onClick=${() => change({ ...seats, seats: { ...Object.fromEntries(Object.entries(seats.seats).filter(([, n]) => n !== first)), [s.id]: first } })}>${s.name}</button>`)}</div>
      <div class="tool-form"><${FileInput} label="从照片、Excel 或文本导入" mode="seats" onText=${input} onLines=${(l) => parsed(seatingFromBoxes(l, c.students))} />
        <textarea rows="4" value=${text} onInput=${(ev) => input(ev.target.value)} placeholder="每行一排，填姓名或学号，空位写“空”"></textarea>
        <button class="btn2" onClick=${() => { try { parsed(parseSeatingText(text, c.students)); } catch (e) { say(e.message); } }}>解析座位表</button>
        ${msg}
      </div></${Group}>`}
  </${Page}>`;
}

function Voice({ c, apply }) {
  const [text, setText] = useState(''); const [matches, setMatches] = useState([]); const [msg, say] = useState('');
  const [listening, setListening] = useState(false); const recognition = useRef(null);
  const names = new Map(c.students.map((s) => [s.id, s.name]));
  const engine = window.SpeechRecognition || window.webkitSpeechRecognition;
  useEffect(() => () => recognition.current?.abort(), []);
  const start = () => {
    if (listening) return recognition.current.stop();
    setMatches([]); say('');
    const r = new engine(); r.lang = 'zh-CN'; r.continuous = true;
    r.onresult = (ev) => { for (let i = ev.resultIndex; i < ev.results.length; i++) if (ev.results[i].isFinal) setText((v) => v + ' ' + ev.results[i][0].transcript); };
    r.onerror = () => say('语音不可用，请用键盘或输入法语音输入');
    r.onend = () => setListening(false);
    try { recognition.current = r; r.start(); setListening(true); } catch { r.onerror(); }
  };
  const parse = async () => {
    const { createVoiceParser } = await import('./voice.js');
    const res = createVoiceParser(c.students, { tolerance: scanPrefs().tolerance ?? 1 })(text);
    setMatches(res.matches.map((m) => ({ ...m, selected: m.ids.length === 1 ? m.ids[0] : '' })));
    say(res.leftover ? '未匹配内容 ' + res.leftover : res.matches.length ? '' : '未匹配到同学');
  };
  const ids = [...new Set(matches.map((m) => m.selected).filter(Boolean))];
  return html`<section class="grp tool-form">
    <textarea rows="4" value=${text} onInput=${(e) => { setText(e.target.value); setMatches([]); }} placeholder="连续输入姓名、学号或首字母，如 zjy 02"></textarea>
    <div class="doc-tools">${engine && html`<button class="chip" onClick=${start}>${listening ? '停止听写' : '开始听写'}</button>`}
      <button class="chip on" disabled=${!text.trim() || listening} onClick=${parse}>匹配名单</button></div>
    <small>${engine ? '听写使用浏览器语音服务。' : '当前浏览器不支持听写，可用输入法语音输入。'}核对后再登记，重复同学只计一次。</small>
    ${msg}
    ${matches.map((m, i) => html`<label>${m.heard}<select value=${m.selected} onChange=${(ev) => setMatches(matches.map((x,j) => i === j ? { ...x, selected: ev.target.value } : x))}>
      <option value="">${m.ids.length > 1 ? '请选择同学' : '忽略'}</option>${m.ids.map((id) => html`<option value=${id}>${names.get(id)} · ${c.students.find((s) => s.id === id).no}</option>`)}
    </select></label>`)}
    <button class="btn1" disabled=${!ids.length} onClick=${() => { apply(ids); setText(''); setMatches([]); }}>登记 ${ids.length} 人</button>
  </section>`;
}

function Capture({ c, mode, apply }) {
  const [found, setFound] = useState([]); const [selected, select] = useState([]); const [msg, say] = useState('');
  const [busy, setBusy] = useState(false); const [live, setLive] = useState(false); const [preview, setPreview] = useState('');
  const video = useRef(null); const stream = useRef(null); const timer = useRef(0); const mounted = useRef(true);
  const [raw, setRaw] = useState([]);
  const scanned = useRef(new Set());
  const stop = () => {
    clearTimeout(timer.current); stream.current?.getTracks().forEach((t) => t.stop()); stream.current = null;
    if (video.current) video.current.srcObject = null;
    setLive(false);
  };
  useEffect(() => {
    const hidden = () => { if (document.hidden) stop(); };
    document.addEventListener('visibilitychange', hidden);
    return () => { mounted.current = false; stop(); document.removeEventListener('visibilitychange', hidden); };
  }, []);
  const receive = (lines, cv, realtime = false) => {
    const hits = matchLines(lines, c.students, scanPrefs());
    if (!realtime) setRaw((old) => [...old, ...lines.map((l) => l.text.trim()).filter(Boolean)]);
    const ids = [...new Set(hits.map(({ student }) => student.id))].filter((id) => !scanned.current.has(id));
    if (!ids.length) return 0;
    ids.forEach((id) => scanned.current.add(id));
    setFound((l) => [...new Set([...l, ...ids])]); select((l) => [...new Set([...l, ...ids])]);
    const ctx = cv.getContext('2d'); ctx.strokeStyle = '#10ba86'; ctx.lineWidth = Math.max(2, cv.width / 250);
    for (const hit of hits) if (hit.w && hit.h) ctx.strokeRect(hit.x, hit.y, hit.w, hit.h);
    setPreview(cv.toDataURL('image/jpeg', .72));
    return ids.length;
  };
  const files = async (ev) => {
    const list = [...ev.target.files].slice(0, 20); ev.target.value = ''; setBusy(true);
    try {
      for (const [i, file] of list.entries()) {
        if (!mounted.current) break;
        const cv = await photoCanvas(file, 3000);
        const codes = await scanCodes(cv);
        const lines = codes.length ? codes : await recognizePhoto(file, mode, (p, t) => say(`${i+1}/${list.length} · ${t} ${Math.round(p * 100)}%`));
        if (mode === 'spine') lines.sort((a, b) => a.y - b.y || a.x - b.x);
        say(receive(lines, cv) ? '请核对识别结果' : '未匹配到同学，可在下方手动勾选');
      }
    } catch (err) { say(err.message); } finally { setBusy(false); }
  };
  const start = async (withText) => {
    if (busy || live) return;
    setBusy(true); say('');
    try {
      const s = await navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: 'environment' } } });
      if (!mounted.current || document.hidden) { s.getTracks().forEach((t) => t.stop()); return; }
      stream.current = s; video.current.srcObject = s; await video.current.play();
      if (stream.current !== s) return;
      setLive(true);
      const tick = async () => {
        if (stream.current !== s) return;
        try {
          const cv = canvasOf(video.current, withText ? 1440 : 900);
          let lines = await scanCodes(cv);
          if (withText && !lines.length && stream.current === s) {
            // 连续取景只在本机识别，绝不把视频帧发给用户配置的外部服务。
            const frame = await new Promise((resolve) => cv.toBlob(resolve,'image/jpeg',.9));
            if (!frame || stream.current !== s) return;
            lines = await localOCR(frame, (_, info) => { if (stream.current === s) say(info); });
          }
          if (stream.current === s) {
            const n = receive(lines,cv,true);
            if (n) say(`新识别 ${n} 人，请核对下方名单`);
            else if (withText) say('请对准下一个姓名、学号或二维码');
          }
        } catch (err) {
          if (stream.current !== s) return;
          say(err.message || '请对准二维码或拍照识别');
          if (withText) return stop();
        }
        if (stream.current === s) timer.current = setTimeout(tick, withText ? 950 : 500);
      };
      tick();
    } catch { stop(); say('无法使用摄像头，请允许相机权限或选择照片'); } finally { setBusy(false); }
  };
  const torch = async () => {
    const track = stream.current?.getVideoTracks()[0];
    try {
      if (!track?.getCapabilities?.().torch) throw Error();
      await track.applyConstraints({ advanced: [{ torch: !track.getSettings().torch }] });
    } catch { say('此相机不支持网页控制手电筒'); }
  };
  const order = [...new Set([...found, ...c.students.map((s) => s.id)])];
  return html`<section class="grp tool-form">
    <${ScanNotice} />
    <label>照片或相册（最多 20 张）<input type="file" accept="image/*" multiple disabled=${busy || live} onChange=${files} /></label>
    <video playsinline muted hidden=${!live} ref=${video}></video>
    <div class="doc-tools">
      ${live ? html`<button class="chip on" onClick=${stop}>暂停扫描</button><button class="chip" onClick=${torch}>手电筒</button>`
        : html`<button class="chip" disabled=${busy} onClick=${() => start(false)}>实时扫描二维码</button>
          <button class="chip" disabled=${busy} onClick=${() => start(true)}>实时识别姓名和学号</button>`}
    </div>
    <small>实时取景只在本机识别，重复同学只选一次。姓名和学号首次识别需下载文字模型。</small>
    ${raw.length > 0 && html`<details><summary>查看原始识别结果 · ${raw.length} 行</summary>${raw.map((line) => html`<div>${line}</div>`)}</details>`}
    ${preview && html`<img src=${preview} alt="最近一次识别预览" />`}
    <div aria-live="polite">${msg}</div>
    <strong>识别 ${found.length} 人 · 已选 ${selected.length} 人</strong>
    <div class="doc-tools">${order.map((id) => {
      const s = c.students.find((x) => x.id === id);
      return s && html`<button class=${'chip' + (selected.includes(id) ? ' on' : '')} onClick=${() => select(selected.includes(id) ? selected.filter((x) => x !== id) : [...selected,id])}>${s.no} ${s.name}</button>`;
    })}</div>
    <button class="btn1" disabled=${busy || !selected.length} onClick=${() => { stop(); apply(selected); }}>登记 ${selected.length} 人</button>
  </section>`;
}
export function ScanNotice() {
  const prefs = scanPrefs();
  return html`<small>${prefs.enabled ? `使用 ${prefs.model}，${prefs.textOnly ? '仅发送本机识别的文字' : '照片会发送到你配置的服务'}。` : '二维码在本机识别。文字识别首次使用需联网下载模型，照片留在浏览器中。'}</small>`;
}

export function RegisterPage({ kit: { Page }, c, id, view, ed, back }) {
  const [value, set] = useState('SUBMITTED');
  const a = c.assignments.find((a) => a.id === id);
  const apply = (ids) => { if (ed.cls((x) => setStatus(x, id, ids, value), `${ids.length} 人已登记为${STATUS[value].label}`)) back(); };
  return html`<${Page} title=${view === 'voice' ? '语音与首字母登记' : view === 'spine' ? '侧面学号' : '拍照与实时扫描'} onBack=${back}>
    ${a && html`<div class="doc-tools">${a.title}<${StatusSelect} value=${value} onChange=${set} /></div>
      ${view === 'voice' ? html`<${Voice} c=${c} apply=${apply} />` : html`<${Capture} c=${c} mode=${view} apply=${apply} />`}`}
  </${Page}>`;
}

export function CountPage({ kit: { Page }, c, id, ed, view, back }) {
  const [source, setSource] = useState(null); const [file, setFile] = useState(null);
  const [points, setPoints] = useState([]); const [peaks, setPeaks] = useState([]);
  const [gap, setGap] = useState(view === 'paper' ? 2 : 9); const [msg, say] = useState('');
  const ref = useRef(null);
  const load = async (ev) => {
    const f = ev.target.files[0]; if (!f) return;
    try { setFile(f); setSource(await photoCanvas(f, 4800)); setPoints([]); setPeaks([]); } catch (e) { say(e.message); }
  };
  useEffect(() => {
    if (!source) return;
    const cv = ref.current; cv.width = source.width; cv.height = source.height;
    const ctx = cv.getContext('2d'); ctx.drawImage(source, 0, 0); ctx.strokeStyle = '#158bff'; ctx.lineWidth = cv.width / 400;
    const dot = (p, color) => { ctx.fillStyle = color; ctx.beginPath(); ctx.arc(p.x * cv.width, p.y * cv.height, cv.width / 150, 0, Math.PI * 2); ctx.fill(); };
    if (points.length === 2) {
      const [a,b] = points;
      ctx.beginPath(); ctx.moveTo(a.x * cv.width, a.y * cv.height); ctx.lineTo(b.x * cv.width, b.y * cv.height); ctx.stroke();
      for (const t of peaks) dot({ x: a.x + (b.x-a.x)*t, y: a.y + (b.y-a.y)*t }, '#ffab22');
    }
    for (const p of points) dot(p, '#158bff');
  }, [source, points, peaks]);
  const tap = (ev) => {
    const box = ref.current.getBoundingClientRect();
    const p = { x: (ev.clientX - box.left) / box.width, y: (ev.clientY - box.top) / box.height };
    if (points.length < 2) {
      setPoints([...points, p]);
      if (points.length) setPeaks(detectSeams(source, points[0], p, gap));
    } else {
      const [a,b] = points; const dx = (b.x-a.x)*box.width; const dy = (b.y-a.y)*box.height;
      const t = ((p.x-a.x)*box.width*dx + (p.y-a.y)*box.height*dy) / (dx*dx+dy*dy);
      if (!(t > 0 && t < 1)) return;
      const near = peaks.find((v) => Math.abs(v-t) * Math.hypot(dx,dy) < 5);
      setPeaks(near == null ? [...peaks,t] : peaks.filter((v) => v !== near));
    }
  };
  const total = points.length === 2 ? peaks.length + 1 : 0;
  return html`<${Page} title=${view === 'paper' ? '数试卷' : '数本数'} onBack=${back}>
    <section class="grp tool-form"><label>选择侧面照片<input type="file" accept="image/*" onChange=${load} /></label>
      <small>依次点最上和最下两张的中间位置。橙点代表间隙，点击可增删。请核对后保存。</small>
      ${source && html`<canvas ref=${ref} onClick=${tap}></canvas>
        <label>最小间距 ${gap} px<input type="range" min="2" max="50" value=${gap} onInput=${(ev) => { const g = +ev.target.value; setGap(g); if (points.length === 2) setPeaks(detectSeams(source, points[0], points[1], g)); }} /></label>
        <button class="btn2" onClick=${() => { setPoints([]); setPeaks([]); }}>重新画线</button>
        ${scanPrefs().enabled && !scanPrefs().textOnly && html`<button class="btn2" onClick=${async () => {
          try { say('正在识别…'); say('AI 估计 ' + (await recognizePhoto(file, 'count'))[0]?.text); } catch (e) { say(e.message); }
        }}>发送到配置的 AI 服务估算</button>`}
        <strong>估计数量 ${total || '—'}</strong>
        ${id && html`<button class="btn1" disabled=${!total} onClick=${() => { ed.cls((x) => editAssignment(x,id,(a) => ({ ...a, countedBooks: total })), '已记录数量'); back(); }}>保存到本次作业</button>`}`}
      ${msg}
    </section>
  </${Page}>`;
}
