import { h } from '../vendor/preact.module.js';
import { useState } from '../vendor/hooks.module.js';
import htm from '../vendor/htm.module.js';
import { STATUS, STATUS_KEYS, newId } from './model.js';
import { splitTable, recognizeTable, recognizeLines, mergeRows, columnStatuses, makeDraft } from './stats.js';
import { readTextFile, examColumns, photoText } from './imports.js';
import { saveDraft } from './drafts.js';
import * as O from './ops.js';
import { recognizePhoto, scanPrefs } from './scan.js';

const html = htm.bind(h);
export function FileInput({ onText, onLines, mode, label = '读取文件' }) {
  const [msg, setMsg] = useState('');
  const [busy, setBusy] = useState(false);
  const ai = onLines && mode !== 'seats' && scanPrefs();
  const read = async (ev) => {
    const file = ev.target.files[0]; ev.target.value = '';
    if (!file) return;
    setBusy(true); setMsg('正在读取…');
    try {
      if (onLines && file.type.startsWith('image/')) {
        const lines = await recognizePhoto(file, mode, (p, text) => setMsg(`${text} ${Math.round(p * 100)}%`));
        if (!lines.length) throw Error('未识别到文字，请检查照片清晰度');
        onLines(lines);
      } else onText(await readTextFile(file));
      setMsg('');
    } catch (e) { setMsg(e.message); } finally { setBusy(false); }
  };
  return html`<label class="tool-input">${label}<input type="file" disabled=${busy} accept=${'.xlsx,.csv,.tsv,.txt,.json' + (onLines ? ',image/*' : '')} onChange=${read} /></label>
    ${ai?.enabled && html`<div class="doc-note">选择图片会将${ai.textOnly ? '本机识别的文字' : '图片'}发送到你配置的识别服务。表格和文本文件在本机读取。</div>`}
    ${msg && html`<div class="doc-note" role="status">${msg}</div>`}`;
}

export function ImportPage({ kit: { Page, Group, Cell, Switch }, c, id, ed, back, open, view }) {
  const exam = view === 'exam-import';
  const current = exam && c.exams.find((e) => e.id === id);
  const [text, setText] = useState(''); const [error, setError] = useState('');
  const [columns, setColumns] = useState([]); const [target, setTarget] = useState(id || '');
  const [allAbsent, setAllAbsent] = useState(false); const [unmatched, setUnmatched] = useState([]);
  const [index, setIndex] = useState(0);
  const today = new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().slice(0,10);
  const choose = (r) => {
    setIndex(0); setUnmatched(r.unmatched); setError(r.columns.length ? '' : '未识别到有效列，请核对学号、姓名和表头');
    setColumns(r.columns.map((col, i) => ({
      ...(exam ? col : { title: col.header, values: columnStatuses(r, i) }),
      date: today, autoScore: true, selected: !current || i === 0, full: current?.fullScore || col.full,
    })));
  };
  const parse = () => choose(exam ? examColumns(text, c.students) : recognizeTable(splitTable(text), c.students));
  const input = (t) => { setText(t); setColumns([]); setError(''); };
  const photo = (lines) => {
    input(photoText(lines));
    if (!exam) choose(recognizeLines(mergeRows(lines), c.students));
  };
  const col = columns[index];
  const update = (patch) => setColumns(columns.map((x, i) => i === index ? { ...x, ...patch } : x));
  const edit = (sid, value) => {
    const values = { ...col.values };
    if (value === '' || value === 'NONE') delete values[sid];
    else values[sid] = !exam || value === '缺考' ? value : Number(value);
    update({ values });
  };
  const picked = current ? [col] : columns.filter((x) => x.selected);
  const valid = picked.length && picked.every((x) => x && x.title.trim() && Object.keys(x.values).length &&
    (!exam || (x.date && +x.full > 0 && Number.isFinite(+x.full) && Object.values(x.values).every((v) => v === '缺考' || (Number.isFinite(v) && v >= 0 && v <= +x.full * 2)))));
  const save = () => {
    if (exam) {
      ed.cls((cls) => picked.reduce((next, x) => {
        const old = current && next.exams.find((item) => item.id === current.id);
        const scores = { ...old?.scores }; const absent = new Set(old?.absent || []);
        for (const { id } of next.students) {
          const val = x.values[id];
          if (val === '缺考' || (allAbsent && val == null)) { delete scores[id]; absent.add(id); }
          else if (Number.isFinite(val)) { scores[id] = val; absent.delete(id); }
        }
        return O.upsertExam(next, { ...(old || { id: newId(), title: x.title.trim(), subject: x.subject.trim(), fullScore: +x.full, autoScore: x.autoScore, date: new Date(x.date + 'T12:00:00').getTime() }), scores, absent: [...absent] });
      }, cls), `已导入 ${picked.length} 场考试`);
      back();
    } else {
      for (const x of picked) {
        const draft = makeDraft(c, null, { title: x.title.trim(), statuses: x.values });
        if (!saveDraft(ed, draft)) return;
      }
      ed.say(`已保存 ${picked.length} 份本机草稿`); open({ view: 'drafts' });
    }
  };
  return html`<${Page} title=${exam ? '导入考试成绩' : '统计表识别'} onBack=${back}>
    <${Group} title=${current ? `导入到「${current.title}」` : '按学号或姓名匹配'}>
      <div class="tool-form">
        <${FileInput} label="选择 Excel、CSV 或照片" mode=${exam ? 'exam' : 'statuses'} onText=${input} onLines=${photo} />
        <textarea rows="5" aria-label="粘贴表格" placeholder=${exam ? '姓名\t数学\t语文\n张三\t92\t缺考' : '姓名\t练习一\t练习二\n张三\t✓\t×'} value=${text} onInput=${(ev) => input(ev.target.value)}></textarea>
        <button class="btn1" disabled=${!text.trim()} onClick=${parse}>识别并预览</button>
        ${error && html`<span class="acct-err">${error}</span>`}
        ${!!unmatched.length && html`<details><summary>未匹配或重复 ${unmatched.length} 行</summary>${unmatched.join(' · ')}</details>`}
      </div>
    </${Group}>
    ${col && html`<${Group} title="核对导入列">
      <div class="doc-tools">${columns.map((x, i) => html`<button class=${'chip' + (index === i ? ' on' : '')} onClick=${() => setIndex(i)}>${x.title || '未命名'}</button>`)}</div>
      ${!current && html`<div class="tool-form">
        <label><input type="checkbox" checked=${col.selected} onChange=${(ev) => update({ selected: ev.target.checked })} /> 导入此列</label>
        <label>${exam ? '考试名称' : '作业名称'}<input value=${col.title} onInput=${(ev) => update({ title: ev.target.value })} /></label>
        ${exam && html`<label>科目<input value=${col.subject} onInput=${(ev) => update({ subject: ev.target.value })} /></label>
          <label>考试日期<input type="date" value=${col.date} onInput=${(ev) => update({ date: ev.target.value })} /></label>
          <label><input type="checkbox" checked=${col.autoScore} onChange=${(ev) => update({ autoScore: ev.target.checked })} /> 按得分率自动计分</label>
          <label>满分<input type="number" min="1" value=${col.full} onInput=${(ev) => update({ full: ev.target.value })} /></label>`}
      </div>`}
      ${exam && html`<${Cell} title="空白或表中没有的学生记为缺考" sub="关闭时保留未匹配者原有成绩" right=${html`<${Switch} label="空白记为缺考" on=${allAbsent} onChange=${setAllAbsent} />`} />`}
      <div class="tool-form">
        ${!exam && html`<label>写入已有作业<select value=${target} onChange=${(ev) => setTarget(ev.target.value)}><option value="">选择作业</option>${c.assignments.map((a) => html`<option value=${a.id}>${a.title}</option>`)}</select></label>
          ${target && html`<button class="btn2" onClick=${() => {
            ed.cls((cls) => Object.entries(col.values).reduce((y, [sid, status]) => O.setStatus(y, target, [sid], status), cls), '已写入当前列的登记'); back();
          }}>将当前列的非空记录写入所选作业</button>`}`}
        <button class="btn1" disabled=${!valid} onClick=${save}>${exam ? `确认导入 ${picked.length} 场考试` : `保存 ${picked.length} 份草稿`}</button>
        ${!valid && html`<small>检查名称、选中列和有效记录。成绩需在 0 到满分的两倍之间。</small>`}
      </div>
    </${Group}>
    <${Group} title=${`已匹配 ${Object.keys(col.values).length} / ${c.students.length} 人`}>
      ${c.students.map((s) => html`<${Cell} key=${s.id} title=${s.name} sub=${s.no} right=${exam
        ? html`<div class="tool-row">${col.values[s.id] !== '缺考' && html`<input type="number" min="0" aria-label=${s.name + ' 成绩'} value=${col.values[s.id] ?? ''} onInput=${(ev) => edit(s.id, ev.target.value)} />`}
          <button class="chip" onClick=${() => edit(s.id, col.values[s.id] === '缺考' ? '' : '缺考')}>${col.values[s.id] === '缺考' ? '取消缺考' : '缺考'}</button></div>`
        : html`<${StatusSelect} label=${s.name} value=${col.values[s.id]} onChange=${(v) => edit(s.id, v)} />`} />`)}
    </${Group}>`}
  </${Page}>`;
}

export function StatusSelect({ value, onChange, label = '登记状态' }) {
  return html`<select class="tool-select" aria-label=${label} value=${value || 'NONE'} onChange=${(ev) => onChange(ev.target.value)}>
    ${STATUS_KEYS.map((k) => html`<option value=${k}>${STATUS[k].label}</option>`)}
  </select>`;
}

export function ExamBatch({ c, e, ed, open }) {
  const [show, setShow] = useState(false); const [ids, setIds] = useState([]);
  const set = (mode) => {
    ed.cls((cls) => {
      const scores = { ...e.scores }; const absent = new Set(e.absent);
      for (const id of ids) {
        if (mode !== 'present') delete scores[id];
        if (mode === 'absent') absent.add(id); else absent.delete(id);
      }
      return O.upsertExam(cls, { ...e, scores, absent: [...absent] });
    }, `已更新 ${ids.length} 人`);
    setIds([]); setShow(false);
  };
  return html`<div class="doc-tools">
    <button class="chip" onClick=${() => open({ view: 'exam-import', id: e.id })}>导入成绩</button>
    <button class="chip" onClick=${() => setShow(!show)}>${show ? '结束多选' : '多选成绩'}</button>
  </div>
  ${show && html`<section class="grp"><div class="doc-tools">
    <button class="chip" onClick=${() => setIds(c.students.map((s) => s.id))}>全选</button>
    <button class="chip" onClick=${() => setIds([])}>清空选择</button>
    <button class="chip" onClick=${() => setIds(c.students.filter((s) => e.scores[s.id] == null && !e.absent.includes(s.id)).map((s) => s.id))}>选中未录入</button>
    ${[['absent','记为缺考'],['present','取消缺考'],['clear','清除成绩']].map(([mode, label]) => html`<button class="chip" disabled=${!ids.length} onClick=${() => set(mode)}>${label} · ${ids.length}</button>`)}
  </div><div class="doc-tools">${c.students.map((s) => html`<button aria-pressed=${ids.includes(s.id)} class=${'chip' + (ids.includes(s.id) ? ' on' : '')} onClick=${() => setIds(ids.includes(s.id) ? ids.filter((x) => x !== s.id) : [...ids, s.id])}>${s.name} ${e.absent.includes(s.id) ? '缺考' : e.scores[s.id] ?? '—'}</button>`)}</div></section>`}`;
}
