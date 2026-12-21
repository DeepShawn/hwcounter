import { h } from '../vendor/preact.module.js';
import htm from '../vendor/htm.module.js';
import { useMemo, useState } from '../vendor/hooks.module.js';
import { signed, fmtNum, studentStats, compareStudentNumbers, newId, analysisExams, rechargeStart, escalationSample, creditAll } from './model.js';
import { fmtDay, insight, classResets, attention, attentionWeekly, progress } from './analytics.js';
import { examSample } from './examanalysis.js';
import { confirmSettlement, previewSettlement, undoSettlement } from './settlement.js';
import { DocumentView } from './reportview.js';
import { session } from './cloud.js';

const html = htm.bind(h);
const dateTime = (t) => new Date(t).toLocaleString('zh-CN');
const table = (title, columns, rows, note) => ({ title, columns, rows, note });
const doc = (c, title, tables, extra) => ({ title, tables, subtitle: [c.name, extra, fmtDay(Date.now())].filter(Boolean).join(' · '), fileStem: [c.name, extra, title].filter(Boolean).join('_') });
const nameMap = (c) => new Map(c.students.map((s) => [s.id,s]));

export function BatchPage({ kit: { Page, Group, Cell }, c, data, rules, ed, back, id, metric }) {
  const [selected, pick] = useState(() => new Set(c.students.filter((s) => id ? s.id === id : metric && (s.group || '未分组') === metric).map((s) => s.id)));
  const [all, setAll] = useState('1'); const [custom, setCustom] = useState({}); const [reason, setReason] = useState('');
  const stats = useMemo(() => [...studentStats(c,rules)].sort((a,b) => b.score - a.score), [c,rules]);
  const choices = useMemo(() => {
    const ids = (xs) => xs.map((s) => s.student.id);
    const last = [...c.assignments].sort((a,b) => b.createdAt - a.createdAt)[0];
    const ex = [...analysisExams(c)].sort((a,b) => b.date - a.date)[0];
    const pg = progress(c, rules);
    const list = [...c.assignments].sort((a,b) => a.createdAt - b.createdAt);
    const rows = c.students.map((s) => insight(s, list));
    const match = (fn) => c.students.filter(fn).map((s) => s.id);
    const out = [['全班',match(() => true)], ['清空选择',[]]];
    for (const g of new Set(c.students.map((s) => s.group).filter(Boolean))) out.push([g, match((s) => s.group === g)]);
    if (last) for (const [label,keys] of [['优秀',['EXCELLENT']], ['按时',['SUBMITTED','EXCELLENT']], ['未交',['MISSING']], ['迟交',['LATE']]]) out.push(['最近' + label, match((s) => keys.includes(last.statuses[s.id]))]);
    if (pg) out.push(['进步之星',ids(pg.stars)],['退步关注',ids(pg.watch)]);
    out.push(['全勤',ids(rows.filter((r) => r.expected && r.expected === r.onTime))],['连续未交',ids(rows.filter((r) => r.missingStreak >= 2))]);
    if (ex) out.push(['考试 ≥90%',match((s) => ex.scores[s.id] >= .9 * ex.fullScore)],['考试 <60%',match((s) => ex.scores[s.id] != null && ex.scores[s.id] < .6 * ex.fullScore)],['缺考',ex.absent || []]);
    out.push(['积分前五',ids(stats.slice(0,5))],['积分后五',ids(stats.slice(-5))]);
    return out;
  }, [c,rules,stats]);
  const value = (id) => +(custom[id] ?? all);
  const changes = stats.filter((r) => selected.has(r.student.id) && Number.isFinite(value(r.student.id)) && value(r.student.id));
  const time = Date.now();
  const changesById = changes.map(({ student: s }) => ({ time, studentId: s.id, delta: value(s.id) }));
  const after = new Map((changes.length ? studentStats({ ...c, scores: [...c.scores, ...changesById] }, rules) : stats)
    .map((row) => [row.student.id, row.score]));
  const save = () => {
    const rows = changesById.map((change) => ({ ...change, id: newId(), reason: reason.trim() || '批量加减分' }));
    ed.cls((x) => ({ ...x, scores: [...x.scores,...rows] }), `已为 ${rows.length} 人调整积分`); back();
  };
  return html`<${Page} title="批量加减分" onBack=${back}>
    <${Group} title="按条件选择"><div class="doc-tools">${choices.map(([label,ids]) => html`<button class="chip" onClick=${() => pick(new Set(ids))}>${label} ${ids.length}</button>`)}</div>
      <div class="tool-form"><label>统一分值<input type="number" step="any" value=${all} onInput=${(ev) => { setAll(ev.target.value); setCustom({}); }} /></label>
        <label>原因<input placeholder="可填写说明" value=${reason} onInput=${(ev) => setReason(ev.target.value)} /></label>
        <div class="doc-tools">${data.settings.quickReasons.map((r) => html`<button class="chip" onClick=${() => setReason(r)}>${r}</button>`)}</div>
        <button class="btn1" disabled=${!changes.length} onClick=${save}>确认调整 ${changes.length} 人</button>
      </div>
    </${Group}>
    <${Group} title="点同学选择，选中后可逐人调整">${stats.map(({ student:s,score }) => {
      const on = selected.has(s.id);
      return html`<div class="tool-row draft-line"><button aria-pressed=${on} onClick=${() => { const n = new Set(selected); on ? n.delete(s.id) : n.add(s.id); pick(n); }}>${on ? '✓ ' : ''}${s.no} ${s.name}</button>
        <span>${fmtNum(score)}${on && ' → ' + fmtNum(after.get(s.id))}</span>
        ${on && html`<input aria-label=${s.name + ' 分值'} type="number" step="any" value=${custom[s.id] ?? all} onInput=${(ev) => setCustom({ ...custom,[s.id]:ev.target.value })} />`}</div>`;
    })}</${Group}>
  </${Page}>`;
}

function settlementReport(c, s) {
  const roster = nameMap(c);
  const lines = [...s.lines].sort((a,b) => compareStudentNumbers(roster.get(a.studentId)?.no, roster.get(b.studentId)?.no));
  const rows = lines.map((r) => {
    const student = roster.get(r.studentId);
    return [student?.name || '已移除', student?.no, r.skipped ? null : r.delta, r.expected, r.rate * 100, r.late, r.missing, r.longestMissing, r.index, r.rank, r.spread, r.reasons.join('，')];
  });
  return doc(c, s.title, [table('积分登记表', ['姓名','学号','结算分','应交','交齐率（%）','迟交','未交','最长连续未交','综合指数','名次','区分度加减','原因'], rows, `${s.roundStart ? fmtDay(s.roundStart) : '最早记录'} 至 ${dateTime(s.roundEnd)}`)]);
}
export function SettlementPage({ kit, c, rules, back, ed, open, id }) {
  const { Page, Group, Cell, Switch } = kit;
  const preview = useMemo(() => previewSettlement(c,rules), [c,rules]);
  const [overrides, setOverrides] = useState({}); const [reset, setReset] = useState(false); const [target, setTarget] = useState(String(rules.initial));
  const [title, setTitle] = useState(preview.title);
  const names = nameMap(c);
  const record = c.settlements?.find((s) => s.id === id);
  if (id) {
    const report = record && settlementReport(c, record);
    return html`<${Page} title=${record?.title || '结算记录'} onBack=${back}>
      ${report ? html`<div class="doc-tools">
        <button class="chip" onClick=${async () => {
          try { await navigator.clipboard.writeText(report.tables[0].rows.map((r) => r.slice(0,3).join('\t')).join('\n')); ed?.say('登记表已复制'); } catch { ed?.say('无法复制，请下载 Excel'); }
        }}>复制登记表</button>
        ${ed && html`<button class="chip" onClick=${() => { if (confirm('撤销结算及对应加减分和关联的手动重置？')) { ed.cls((x) => undoSettlement(x,id),'已撤销结算'); back(); } }}>撤销结算</button>`}
      </div><${DocumentView} kit=${kit} report=${report} />` : '记录已移除'}
    </${Page}>`;
  }
  const commit = () => {
    const lines = preview.lines.map((r) => overrides[r.studentId] == null ? r : { ...r, delta: +overrides[r.studentId], reasons: [...r.reasons, '手动调整为 ' + signed(+overrides[r.studentId])] });
    const shot = { ...preview, id: newId(), title: title.trim(), time: Date.now(), lines };
    if (!confirm(`确认结算 ${lines.filter((r) => !r.skipped).length} 人${reset ? '并开始新一轮' : ''}？`)) return;
    ed.cls((x) => confirmSettlement(x,rules,shot,reset ? +target : null),'已结算'); setOverrides({}); open({ view:'settlement', id:shot.id });
  };
  return html`<${Page} title="积分结算" onBack=${back}>
    <${Group} title="结算记录">${[...(c.settlements || [])].reverse().map((s) => html`<${Cell} title=${s.title} sub=${dateTime(s.time)} onClick=${() => open({ view:'settlement',id:s.id })} />`)}</${Group}>
    ${ed && html`<${Group} title="本轮结算预览">
      <div class="tool-form"><label>结算名称<input value=${title} onInput=${(ev) => setTitle(ev.target.value)} /></label>
      <small>请假、未登记不算应交。确认后可按学号导出登记表。再次结算同一轮会再次计分。</small></div>
      <${Cell} title="结算后开始新一轮" sub="结算分计入新一轮" right=${html`<${Switch} label="结算后开始新一轮" on=${reset} onChange=${setReset} />`} />
      <div class="tool-form">
        ${reset && html`<label>重置为<input type="number" value=${target} onInput=${(e) => setTarget(e.target.value)} /></label>`}
        <button class="btn1" disabled=${!title.trim() || !preview.lines.some((r) => !r.skipped) || (reset && !target) || Object.values(overrides).some((v) => !v || !Number.isFinite(+v))} onClick=${commit}>确认结算</button>
      </div>
      ${preview.lines.map((r) => html`<${Cell} title=${names.get(r.studentId).name} sub=${r.reasons.join('，')} right=${!r.skipped && html`<div class="tool-row"><input aria-label=${names.get(r.studentId).name + ' 结算分'} type="number" value=${overrides[r.studentId] ?? r.delta} onInput=${(ev) => setOverrides({ ...overrides,[r.studentId]:ev.target.value })} /></div>`} />`)}
    </${Group}>`}
  </${Page}>`;
}

const flowTable = (items) => table('积分流水', ['姓名','学号','日期','类型','变动','计入当前积分','原因'], items.map((x) => [x.s.name,x.s.no,dateTime(x.t),x.kind,x.d,x.counts ? '是' : '否',x.title]));
export function LedgerPage({ c, rules, id, kit, back }) {
  const { Page, ledger, ledgerContext } = kit;
  const [sid, setId] = useState(id || ''); const [kind, setKind] = useState('');
  const [from, start] = useState(''); const [to, end] = useState('');
  const lines = useMemo(() => {
    const context = ledgerContext(c,rules);
    return c.students.filter((s) => !sid || sid === s.id).flatMap((s) => ledger(c,rules,s.id,context).map((x) => ({ ...x, s }))).sort((a,b) => b.t - a.t);
  },[c,rules,sid]);
  const stop = new Date(to + 'T00:00:00'); stop.setDate(stop.getDate()+1);
  const filtered = lines.filter((x) => (!kind || x.kind === kind) && (!from || x.t >= Date.parse(from + 'T00:00:00')) && (!to || x.t < stop));
  const report = doc(c,'积分流水',[flowTable(filtered)],c.students.find((s) => s.id === sid)?.name);
  return html`<${Page} title="积分流水" onBack=${back}>
    <section class="grp tool-form"><label>学生<select value=${sid} onChange=${(e) => setId(e.target.value)}><option value="">全班</option>${c.students.map((s) => html`<option value=${s.id}>${s.no} ${s.name}</option>`)}</select></label>
      <label>类型<select value=${kind} onChange=${(e) => setKind(e.target.value)}><option value="">全部</option>${[...new Set(lines.map((x) => x.kind))].map((k) => html`<option>${k}</option>`)}</select></label>
      <label>开始日期<input type="date" value=${from} onChange=${(e) => start(e.target.value)} /></label><label>结束日期<input type="date" value=${to} onChange=${(e) => end(e.target.value)} /></label>
      <small>共 ${filtered.length} 笔，当前计入的净变动 ${signed(filtered.filter((x) => x.counts).reduce((n,x) => n + (x.d || 0),0))}</small>
    </section>
    <${DocumentView} kit=${kit} report=${report} />
  </${Page}>`;
}

export function PersonalPage({ c, rules, id, kit, back }) {
  const s = c.students.find((x) => x.id === id);
  const r = useMemo(() => {
    if (!s) return null;
    const sorted = [...c.assignments].sort((a,b) => a.createdAt - b.createdAt);
    const stats = [...studentStats(c,rules)].sort((a,b) => b.score - a.score);
    const stat = stats.find((x) => x.student.id === id);
    const att = attention(c,rules).find((x) => x.student.id === id);
    const credit = creditAll(c).find((x) => x.student.id === id);
    const h = insight(s, sorted);
    const parts = (p) => (p || []).map((x) => [x.label, x.weight * 100, x.points, x.detail]);
    const rates = (label, a) => {
      const r = insight(s, a); const n = r.expected - r.unregistered;
      return [label,n,r.onTime,r.late,r.excellent,r.missing,r.leave,r.unregistered,n ? r.handedIn / n * 100 : null,r.longestMissing];
    };
    const group = (key) => [...new Set(sorted.map(key))].map((k) => rates(k, sorted.filter((a) => key(a) === k)));
    const overview = [['学号',s.no],['小组',s.group],['当前积分',stat.score],['积分名次',stats.indexOf(stat)+1],['关注度',att?.index],['信誉分',credit?.hasData ? credit.index : null],['连续未交',h.missingStreak],['连续交齐',h.handStreak]];
    const headers = ['范围','应交','按时','迟交','优秀','未交','请假','未登记','交齐率（%）','最长连续未交'];
    const resets = classResets(c);
    const rounds = sorted.length ? [null,...resets].map((reset,i) => rates(`第 ${i+1} 轮`,sorted.filter((a) => (!reset || a.createdAt >= rechargeStart(reset)) && (!resets[i] || a.createdAt < rechargeStart(resets[i]))))) : [];
    const flows = kit.ledger(c,rules,id).map((x) => ({ ...x,s }));
    const sources = [...new Set(flows.map((x) => x.kind))].map((k) => [k, flows.filter((x) => x.kind === k && x.counts).reduce((n,x) => n + (x.d || 0),0)]);
    const exams = analysisExams(c).map((e) => {
      const sample = examSample(c,e);
      const row = sample.records.find((r) => r.s.id === id);
      return [e.title,e.subject,fmtDay(e.date),row.score ?? row.mark,sample.full,sample.pct(row.score),sample.ranks[id]];
    });
    const compare = (label, list) => {
      const totals = list.map((x) => insight(x.student,sorted));
      const n = totals.reduce((n,r) => n + r.expected - r.unregistered,0);
      const total = (k) => totals.reduce((n,r) => n + r[k],0);
      return [label,list.length, list.reduce((n,x) => n + x.score,0) / list.length,
        n ? total('handedIn') * 100 / n : null,n ? total('onTime') * 100 / n : null,
        n ? total('excellent') * 100 / n : null,total('missing') / list.length];
    };
    const notes = att?.top.slice(0,3).map((p) => p.detail).join('，');
    const suggestion = h.missingStreak ? '优先核对最近未交的作业，约定补交时间。' : h.late ? '建议分科核对迟交记录，安排提交提醒。' : h.unregistered ? '请先核对未登记的作业。' : '继续观察各科完成情况。';
    const trend = attentionWeekly(c,rules)[id] || [];
    return doc(c,'个人分析报告',[
      table('个人概览',['项目','结果'],overview,[notes,suggestion].filter(Boolean).join('。')),
      table('班组对比',['范围','人数','平均积分','交齐率（%）','按时率（%）','优秀率（%）','人均未交'],
        [compare('个人',[stat]),...(s.group ? [compare(s.group,stats.filter((x) => x.student.group === s.group))] : []),compare('全班',stats)],
        '各项比率按已登记应交人次计算，请假、未登记除外。'),
      table('关注度构成',['项目','原始权重（%）','贡献','依据'],parts(att?.parts)),
      table('近八周关注度',['时间','指数'],trend.map((v,i) => [i===7?'本周':`${7-i} 周前`,v])),
      table('信誉分构成',['项目','原始权重（%）','贡献','依据'],parts(credit?.parts)),
      table('作业统计',headers,[rates('全部',sorted),...group((a) => a.subject || '未设科目')], '扣除请假、未登记后计算本人交齐率。'),
      table('按月统计',headers,group((a) => fmtDay(a.createdAt).replace(/\d+日$/,''))),
      table('星期统计',headers,group((a) => '星期' + '日一二三四五六'[new Date(a.createdAt).getDay()])),
      table('各轮统计',headers,rounds), table('积分来源',['类型','计入净变动'],sources),
      table('考试表现',['考试','科目','日期','成绩','满分','得分率（%）','名次'],exams),
      table('作业足迹',['作业','日期','状态','完成度（%）','评语'],sorted.map((a) => [a.title,fmtDay(a.createdAt),kit.status(a,id),a.graded ? a.grades?.[id] : null,a.comments?.[id]])),
      flowTable(flows),
    ],s.name);
  },[s,c,rules,id]);
  return html`<${kit.Page} title="个人分析报告" onBack=${back}>${r && html`<${DocumentView} report=${r} kit=${kit} />`}</${kit.Page}>`;
}

const levels = ['Low','Medium','High','Extra high','Max','Ultra'];
const scoring = (rules) => Object.fromEntries(['submitted','excellent','late','missing','leave','escalation','streakBonus','review','plagiarism'].map((key) => [key,rules[key]]));
export function IntensityPage({ kit: { Page,Group,Cell }, rules, ed, back }) {
  const key = 'hw.intensity.' + session()?.userId;
  const [library, set] = useState(() => { try { return JSON.parse(localStorage.getItem(key)) || {}; } catch { return {}; } });
  const [i, choose] = useState(library.active ?? 1);
  const slots = library.slots || {}; const entry = slots[i];
  const [name, rename] = useState(entry?.name || levels[i]);
  const select = (index) => { choose(index); rename(slots[index]?.name || levels[index]); };
  const save = (next, active = library.active) => {
    try { localStorage.setItem(key, JSON.stringify({ slots: next, active })); set({ slots: next, active }); }
    catch { ed.say('无法保存到浏览器'); }
  };
  const shift = (j) => {
    const next = { ...slots,[i]: slots[j],[j]:entry };
    save(next, library.active === i ? j : library.active === j ? i : library.active);
    choose(j);
  };
  return html`<${Page} title="惩戒强度" onBack=${back}>
    <${Group} title="本机作业计分预设">
      <div class="tool-form">
        <strong>${levels[i]} · ${entry?.name || '未保存'}</strong>
        <input type="range" aria-label="惩戒强度" min="0" max="5" step="1" aria-valuetext=${levels[i]} value=${i} onInput=${(e) => select(+e.target.value)} />
        <div class="intensity-levels">${levels.map((l,j) => html`<button aria-pressed=${j===i} onClick=${() => select(j)}>${l}</button>`)}</div>
        <small>滑动只预览。应用后重新计算历史作业积分，保留考试、组长、结算和基准分设置。</small>
        <label>预设名称<input value=${name} onInput=${(e) => rename(e.target.value)} /></label>
        <button class="btn2" onClick=${() => {
          if (!entry || confirm('覆盖这一档的本机预设？')) save({ ...slots,[i]:{ name:name.trim() || levels[i], rules:scoring(rules) } });
        }}>保存当前规则到此档</button>
        ${entry && html`<small>连续未交扣分 ${entry.rules.escalation.enabled ? escalationSample(entry.rules.escalation) : -entry.rules.missing} · 优秀 ${signed(entry.rules.excellent)} · 迟交 ${signed(entry.rules.late)}</small>
        <div class="doc-tools"><button class="chip" disabled=${!i} onClick=${() => shift(i-1)}>移到左侧</button><button class="chip" disabled=${i===5} onClick=${() => shift(i+1)}>移到右侧</button>
        <button class="chip" onClick=${() => { if (confirm('清除此档预设？')) save({ ...slots,[i]:undefined }); }}>清除此档</button></div>`}
        <button class="btn1" disabled=${!entry} onClick=${() => {
          ed.update((d) => ({ ...d, settings:{ ...d.settings, rules:{ ...d.settings.rules, ...entry.rules } } }), { msg:'已应用 ' + entry.name }); save(slots,i);
        }}>应用规则</button>
      </div>
    </${Group}>
    <${Group} title="排列">${levels.map((l,j) => html`<${Cell} title=${l} sub=${slots[j]?.name || '未保存'} onClick=${() => select(j)} />`)}</${Group}>
  </${Page}>`;
}
