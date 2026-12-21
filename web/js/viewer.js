// 作业通 · 网页版：班级工作台与本机界面偏好。
// 设置里是本机的个性化显示选项。
import { h, render } from '../vendor/preact.module.js';
import { useState, useEffect, useMemo, useRef, useLayoutEffect } from '../vendor/hooks.module.js';
import htm from '../vendor/htm.module.js';
import {
  STATUS, normalizeData, summary, gradeStat, gradeOf, gradeText, studentStats, compareStudentNumbers, autoPoints, leaderPenaltyPoints, leaderPenaltySources, leaderPenaltyNote, madeUp, ruleOf, fmtNum, signed, fmtDate,
  latestRecharges, entryCounts, assignmentCounts, rechargeCounts, examDelta, failedReview, plagiarized, copiedFrom, copiedBy, defaultPlagiarism, plagiarismFactor, defaultReview, plagiarismDesc, leaderPeriods, leaderOf, groupRankPoints, creditPoints, creditLevel,
} from './model.js';
import { seatingToGrid, autoArrange } from './seating.js';
import { newDraft, useDraftScheduler } from './drafts.js';
import { DraftList, DraftView, SeatPage, RegisterPage, CountPage } from './register.js';
import { ImportPage, ExamBatch } from './importview.js';
import { BatchPage, SettlementPage, LedgerPage, PersonalPage, IntensityPage } from './scorebook.js';
import { OutputPage, DrawPage } from './outputs.js';
import { PreferencesPage } from './preferences.js';
import { api, session, strip } from './cloud.js';
import { useStore } from './store.js';
import * as O from './ops.js';
import { setKit, useLongPress, Sheet, Confirm, Toast, AssignDialog, StudentSheet, SelectBar, StudentEdit, RosterImport, ScoreDialog, RechargeDialog, ExamDialog, ExamScores, GradeScores, SkipExamsDialog, ClassDialog, CloudCard, HistorySheet, ConflictSheet, RulesEditor } from './editui.js';
import { AccountSection, AccountsPage, TradePanel, refreshMe, useAccount, isMember, setLoginUnlocked } from './trade.js';
import { installGestureGuard } from './gestures.js';
import { StatsPage, PlagGraph, Histogram } from './statspage.js';
import { Icon as LIcon } from './icons.js';
import { StockDetail, GroupStockDetail } from './stockpage.js';
import { DocumentView } from './reportview.js';
import { singleExamReport, examSample } from './examreport.js';
import { plagiarismReport, previousExam } from './analytics.js';
import { NativeMaterial, NativeAction, NativeControl, useNativeControls } from './native.js';

const html = htm.bind(h);

// ---------------- 本机偏好（只存这台设备） ----------------
const PREF_KEY = 'hw.view';
const LAYOUTS = [['grid', '网格'], ['list', '列表'], ['group', '小组'], ['seats', '座位']];
const DESIGNS = [
  { id: 'liquid', label: 'LiquidUI', short: 'LiquidUI' },
  { id: 'mt3', label: 'Material 3（MT3）', short: 'MT3' },
  { id: 'native', label: '原生 LiquidUI', short: '原生 LiquidUI' },
];
const DEF_PREFS = { shape: 1, compact: false, haptic: true, sound: false, confetti: true, design: 'liquid', theme: 'indigo', dark: 0, animations: false, glass: true, layout: 'grid', classId: null };
function loadPrefs() {
  try {
    const saved = JSON.parse(localStorage.getItem(PREF_KEY) || '{}');
    const design = DESIGNS.find((item) => item.id === saved?.design)?.id || DEF_PREFS.design;
    return { ...DEF_PREFS, ...saved, design };
  } catch {
    return { ...DEF_PREFS };
  }
}
const PALETTES = {
  indigo: ['#475ad6', '#758cdf', '靛青蓝'],
  hyper: ['#3482ff', '#6e5bff', '澎湃蓝'], mint: ['#12c2a0', '#2f8fea', '薄荷清新'], academy: ['#3a6bff', '#6a3df0', '学院蓝'], sakura: ['#ff7ea5', '#b57bff', '樱花粉'],
  sunset: ['#ffa62b', '#ff5e62', '暖阳橙'], neon: ['#7f5cff', '#00d4ff', '赛博霓虹'], forest: ['#4c8c3f', '#1f5e54', '森林物语'],
  paper: ['#c79a63', '#8b5e34', '纸本手账'], grape: ['#9b59b6', '#3498db', '葡萄汽水'], ink: ['#37474f', '#90a4ae', '水墨极简'],
};

/** 状态显示：在原有状态上加“复审不合格”“补交”“抄袭” */
const REVIEW = { label: '复审不合格', short: '不合格', emoji: '⛔', color: '#b0306f' };
const MAKEUP = { label: '补交', short: '补', emoji: '🕘', color: '#1f8a8a' };
const PLAG = { label: '抄袭', short: '抄', emoji: '🕵️', color: '#d9480f' };
const view = (a, sid) => (plagiarized(a, sid) ? 'PLAG' : failedReview(a, sid) ? 'REVIEW' : madeUp(a, sid) ? 'MAKEUP' : a.statuses[sid] || 'NONE');
const SV = (k) => (k === 'PLAG' ? PLAG : k === 'REVIEW' ? REVIEW : k === 'MAKEUP' ? MAKEUP : STATUS[k] || STATUS.NONE);
const HANDED = new Set(['SUBMITTED', 'EXCELLENT', 'LATE']);
const pct = (x) => (x == null || !Number.isFinite(x) ? '—' : `${Math.round(x * 100)}%`);
const md = (t) => { const d = new Date(t); return `${d.getMonth() + 1}/${d.getDate()}`; };
const fmtTime = (t) => { const d = new Date(t); return `${d.getMonth() + 1}月${d.getDate()}日`; }; // 记录只显示日期
const rateColor = (r) => (r == null ? 'var(--sub)' : r >= 0.95 ? '#16a34a' : r >= 0.8 ? 'var(--accent)' : r >= 0.6 ? '#e8792c' : '#e5384d');

// ---------------- 图标 ----------------
const I = {
  home: 'M3 10.5 12 3l9 7.5M5 9v11h5v-6h4v6h5V9',
  people: 'M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM2 21v-1a6 6 0 0 1 6-6h2a6 6 0 0 1 6 6v1M16 3.5a4 4 0 0 1 0 7.5M22 21v-1a6 6 0 0 0-4-5.6',
  trophy: 'M8 21h8M12 17v4M7 4h10v5a5 5 0 0 1-10 0zM7 6H4a3 3 0 0 0 3 4M17 6h3a3 3 0 0 1-3 4',
  chart: 'M3 3v18h18M7 15l4-4 3 3 6-7',
  gear: 'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 1 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06A1.65 1.65 0 0 0 4.68 15a1.65 1.65 0 0 0-1.51-1H3a2 2 0 1 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06A1.65 1.65 0 0 0 9 4.68a1.65 1.65 0 0 0 1-1.51V3a2 2 0 1 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06A1.65 1.65 0 0 0 19.4 9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 1 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z',
  back: 'M15 18l-6-6 6-6',
  chevron: 'M9 18l6-6-6-6',
  refresh: 'M21 12a9 9 0 1 1-2.64-6.36M21 3v6h-6',
  plus: 'M12 5v14M5 12h14',
  edit: 'M12 20h9M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z',
};
const Icon = ({ d, size = 24 }) => html`<svg width=${size} height=${size} viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d=${d} /></svg>`;

const AV = ['#5b8def', '#12b886', '#f76707', '#ae3ec9', '#e64980', '#1098ad', '#7950f2', '#37b24d', '#f59f00', '#4263eb'];
const avatarColor = (name) => { let x = 0; for (const ch of name) x = (x * 31 + ch.charCodeAt(0)) >>> 0; return AV[x % AV.length]; };
const Avatar = ({ name = '?', size = 40 }) => html`<div class="av" style=${{ width: size + 'px', height: size + 'px', background: avatarColor(name), fontSize: size * 0.36 + 'px' }}>${name.slice(name.length >= 3 ? -2 : -1)}</div>`;

// ---------------- 通用组件 ----------------
function Page({ title, large = title, onBack, actions, children }) {
  const [scrolled, setScrolled] = useState(false);
  useEffect(() => {
    const f = () => setScrolled(window.scrollY > 44);
    f(); window.addEventListener('scroll', f, { passive: true });
    return () => window.removeEventListener('scroll', f);
  }, []);
  return html`<div class="pg">
    <header class=${'topbar' + (scrolled ? ' on lg-glass' : '')} data-variant="regular">
      ${onBack && html`<button class="ib" onClick=${onBack} aria-label="返回"><${Icon} d=${I.back} /></button>`}
      <h1 class="lt">${scrolled ? title : large}</h1>
      ${actions && html`<div class="tb-act">${actions}</div>`}
    </header>
    ${children}
  </div>`;
}
const Title = ({ children }) => html`<div class="st">${children}</div>`;
const Group = ({ title, children, cls = '' }) => html`${title && html`<${Title}>${title}</${Title}>`}<section class=${'grp ' + cls}>${children}</section>`;
function Cell({ title, sub, right, left, onClick, cls = '' }) {
  const T = onClick ? 'button' : 'div';
  return html`<${T} class=${'cell ' + cls + (onClick ? ' tap' : '')} onClick=${onClick}>
    ${left}
    <div class="cell-main"><div class="cell-title">${title}</div>${sub != null && sub !== '' && html`<div class="cell-sub">${sub}</div>`}</div>
    ${right != null && html`<div class="cell-right">${right}</div>`}
    ${onClick && html`<span class="arrow"><${Icon} d=${I.chevron} size=${18} /></span>`}
  </${T}>`;
}
function Seg({ items, value, onChange }) {
  const library = useNativeControls();
  const i = Math.max(0, items.findIndex((x) => x[0] === value));
  if (library) return html`<${NativeControl} library=${library} kind="segments" hostClass="native-segments"
    items=${items.map(([, label], index) => ({ value: String(index), label }))} value=${String(i)}
    onValueChange=${(index) => onChange(items[Number(index)][0])} />`;
  return html`<div class="seg ts-segmented" role="tablist" style=${{ '--n': items.length, '--i': i }}><i class="seg-thumb ts-segmented-indicator"></i>
    ${items.map(([k, l]) => html`<button role="tab" aria-selected=${k === value} class=${k === value ? 'on' : ''} onClick=${() => onChange(k)}>${l}</button>`)}</div>`;
}
function Switch({ on, onChange, label }) {
  const library = useNativeControls();
  if (library) return html`<${NativeControl} library=${library} kind="switch" hostClass="native-switch"
    aria-label=${label} checked=${!!on} onCheckedChange=${onChange} />`;
  return html`<label class="sw" aria-label=${label}><input type="checkbox" class="ts-switch" aria-label=${label} checked=${on} onChange=${(e) => onChange(e.target.checked)} /><i></i></label>`;
}
function Ring({ value, size = 84, stroke = 8, color = 'var(--accent)', children }) {
  const r = (size - stroke) / 2; const len = 2 * Math.PI * r; const v = Math.max(0, Math.min(1, value || 0));
  return html`<div class="ring" style=${{ width: size + 'px', height: size + 'px' }}>
    <svg width=${size} height=${size}><circle cx=${size / 2} cy=${size / 2} r=${r} stroke="var(--track)" stroke-width=${stroke} fill="none" />
      <circle class="ring-v" cx=${size / 2} cy=${size / 2} r=${r} stroke=${color} stroke-width=${stroke} fill="none" stroke-linecap="round"
        stroke-dasharray=${len} stroke-dashoffset=${len * (1 - v)} transform=${`rotate(-90 ${size / 2} ${size / 2})`} /></svg>
    <div class="ring-in">${children}</div></div>`;
}
const Tile = ({ label, value, color, onClick }) => html`<div class=${'tile' + (onClick ? ' tap' : '')} onClick=${onClick}><b style=${color ? { color } : null}>${value}</b><span>${label}</span></div>`;
const Pill = ({ k }) => { const s = SV(k); return html`<span class="pill" style=${{ color: s.color, background: s.color + '1f' }}>${s.label}</span>`; };
const Empty = ({ emoji = '📭', text }) => html`<div class="empty"><div class="empty-i"><${LIcon} name=${emoji} size=${44} stroke=${1.5} /></div>${text}</div>`;
/** 这次作业里这位同学的抄袭关系（“抄袭 甲” / “抄袭（提供者不明）” / “提供给 乙 抄”） */
const plagLine = (c, a, sid) => plagiarismDesc(c, a, sid);
const sortStudents = (list) => [...list].sort((a, b) => compareStudentNumbers(a.no, b.no) || a.name.localeCompare(b.name, 'zh'));

// ---------------- 计算 ----------------
function useStats(c, rules) {
  return useMemo(() => {
    const list = studentStats(c, rules);
    const ranked = [...list].sort((a, b) => b.score - a.score);
    const rank = new Map(); ranked.forEach((s, i) => rank.set(s.student.id, i + 1));
    const by = new Map(list.map((s) => [s.student.id, s]));
    return { list, ranked, rank, by };
  }, [c, rules]);
}
function handRate(c, sid, list = c.assignments) {
  let got = 0; let need = 0;
  for (const a of list) { const k = a.statuses[sid] || 'NONE'; if (k === 'LEAVE' || k === 'NONE') continue; need++; if (HANDED.has(k)) got++; }
  return need ? got / need : null;
}
/** 某位同学的积分流水（新 → 旧），与手机端一致 */
function ledgerContext(c, rules) {
  return { last:latestRecharges(c), penalties:leaderPenaltySources(c,rules), rank:groupRankPoints(c,rules),
    credit:creditPoints(c,rules), leaders:leaderPeriods(c,rules) };
}
function ledger(c, rules, sid, ctx = ledgerContext(c, rules)) {
  const last = ctx.last[sid];
  const rows = [];
  for (const e of c.scores) if (e.studentId === sid) rows.push({ key: 'm' + e.id, t: e.time, d: e.delta, title: e.reason || '加减分', kind: e.settlementId ? '结算' : '加减分', counts: entryCounts(e, last) });
  const pts = autoPoints(c, rules, sid);
  const penalties = ctx.penalties[sid];
  const pg = { ...defaultPlagiarism(), ...(rules.plagiarism || {}) };
  const resets = (c.recharges || []).filter((r) => (r.studentIds || []).includes(sid))
    .sort((x, y) => (x.effectiveAt ?? x.time) - (y.effectiveAt ?? y.time) || x.time - y.time || (x.id < y.id ? -1 : x.id > y.id ? 1 : 0));
  let round; let plag = 0;
  for (const a of [...c.assignments].sort((x, y) => x.createdAt - y.createdAt || (x.id < y.id ? -1 : 1))) {
    let r = null; for (const x of resets) if (rechargeCounts(x, a.createdAt)) r = x;
    if ((r && r.id) !== round) { round = r && r.id; plag = 0; }
    const k = view(a, sid); const d = pts[a.id] ?? ruleOf(rules, a.statuses[sid]);
    let extra = '';
    if (k === 'PLAG' && pg.enabled) { plag++; const f = plagiarismFactor(pg, plag); const rv = { ...defaultReview(), ...(rules.review || {}) }; const both = rv.enabled && failedReview(a, sid);
      extra = `（${plagLine(c, a, sid)}，本轮第 ${plag} 次，扣分 ×${fmtNum(f)}${both ? `，复审不合格再 ×${fmtNum(rv.multiplier)}，合计 ×${fmtNum(f * rv.multiplier)}` : ''}）`; }
    // 补交：写明按未交扣多少、减半后多少（抄袭 / 复审不合格同时补交时也写上）
    const mk = madeUp(a, sid);
    if (mk) { const note = `补交：按未交 ${signed(d * 2)} 减半`; extra = extra ? extra.slice(0, -1) + `，${note}）` : `（${note}）`; }
    const label = mk && k === 'MAKEUP' ? '补交（记未交）' : SV(k).label;
    if (d) rows.push({ key: 'a' + a.id, t: a.createdAt, d, title: `${a.subject ? a.subject : ''}「${a.title}」${label}${extra}`, kind: '作业', counts: assignmentCounts(a, last) });
    const src = penalties?.[a.id];
    if (src?.length) rows.push({ key: 'lp:' + a.id, t: a.createdAt, d: src.reduce((sum, x) => sum + x.points, 0), title: `组长惩罚积分 · 「${a.title}」（${leaderPenaltyNote(c, src)}）`, kind: '组长惩罚', counts: assignmentCounts(a, last) });
  }
  for (const e of c.exams || []) {
    const d = examDelta(rules, e, sid);
    if (d) rows.push({ key: 'e' + e.id, t: e.date, d, title: `考试「${e.title}」${(e.absent || []).includes(sid) ? '缺考' : fmtNum(e.scores?.[sid] ?? 0) + ' 分'}`, kind: '考试', counts: !last || rechargeCounts(last, e.date) });
  }
  for (const x of ctx.rank[sid] || []) rows.push({ key: 'g' + x.period.key, t: x.period.time, d: x.points, title: `小组排名（${x.standing.group}）${x.period.label}第 ${x.standing.rank} 名（综合 ${Math.round(x.standing.score * 100)}）`, kind: '小组排名', counts: !last || rechargeCounts(last, x.period.time) });
  for (const x of ctx.credit[sid] || []) rows.push({ key: (x.group ? 'cg' : 'cp') + x.period.key, t: x.period.time, d: x.points, title: x.group ? `信誉分 ${x.period.label}：小组（${x.group}）信誉 ${fmtNum(x.credit)}（${creditLevel(x.credit)}）` : `信誉分 ${x.period.label}：个人信誉 ${fmtNum(x.credit)}（${creditLevel(x.credit)}）`, kind: '信誉分', counts: !last || rechargeCounts(last, x.period.time) });
  for (const p of ctx.leaders[sid] || []) if (p.points) rows.push({ key: 'l' + p.key, t: p.time, d: p.points, title: `组长（${p.group}）${p.label}：${p.parts.map(([t, v]) => `${t} ${signed(v)}`).join('；')}`, kind: '组长', counts: !last || rechargeCounts(last, p.time) });
  for (const r of c.recharges || []) if ((r.studentIds || []).includes(sid)) rows.push({ key: 'r' + r.id, t: r.effectiveAt ?? r.time, d: null, title: `积分重置为 ${fmtNum(r.target)}${r.note ? ' · ' + r.note : ''}`, kind: '重置', counts: true });
  return rows.sort((x, y) => y.t - x.t);
}
function examStats(c, e) {
  const vals = c.students.map((s) => e.scores?.[s.id]).filter((x) => x != null && Number.isFinite(x));
  const full = e.fullScore || 100;
  const avg = vals.length ? vals.reduce((a, b) => a + b, 0) / vals.length : null;
  return { n: vals.length, avg, max: vals.length ? Math.max(...vals) : null, min: vals.length ? Math.min(...vals) : null, pass: vals.length ? vals.filter((v) => v / full >= 0.6).length / vals.length : null, absent: (e.absent || []).length, full };
}

// ---------------- 首页 ----------------
const IconBtn = ({ d, label, onClick }) => html`<button class="ib" aria-label=${label} title=${label} onClick=${onClick}><${Icon} d=${d} size=${22} /></button>`;

function HomeworkTrend({ rows }) {
  // 横轴按作业次序排列，同一天布置的多次作业各占一个位置。
  const recent = rows.slice(0, 8).reverse();
  const left = 7, right = 294, top = 7, bottom = 87;
  const points = recent.map(({ result }, i) => ({
    x: left + (right - left) * i / (recent.length - 1),
    y: bottom - result.rate * (bottom - top),
  }));
  const line = points.map(({ x, y }, i) => `${i ? 'L' : 'M'}${x},${y}`).join(' ');
  return html`<figure class="grp home-trend">
    <figcaption><h2>交齐率趋势</h2><small>最近 ${recent.length} 次作业</small></figcaption>
    <div class="home-plot" role="img" aria-label=${recent.map(({ assignment, result }) => `${assignment.title}，${pct(result.rate)}`).join('；')}>
      <div class="home-y" aria-hidden="true"><span>100%</span><span>50%</span><span>0%</span></div>
      <svg viewBox="0 0 301 94" preserveAspectRatio="none" aria-hidden="true">
        <defs><linearGradient id="home-trend-fill" x1="0" x2="0" y1="0" y2="1"><stop stop-color="currentColor" stop-opacity=".24"/><stop offset="100%" stop-color="currentColor" stop-opacity="0"/></linearGradient></defs>
        ${[top, (top + bottom) / 2, bottom].map((y) => html`<path class="home-gridline" d=${`M${left},${y} H${right}`} />`)}
        <path d=${`${line} V${bottom} H${left} Z`} fill="url(#home-trend-fill)" />
        <path d=${line} fill="none" stroke="currentColor" stroke-width="2.8" stroke-linejoin="round" vector-effect="non-scaling-stroke"/>
        ${points.map(({ x, y }) => html`<circle cx=${x} cy=${y} r="2.8" fill="currentColor" />`)}
      </svg>
    </div>
    <div class="home-x"><span>${md(recent[0].assignment.createdAt)}</span><span>${md(recent[recent.length - 1].assignment.createdAt)}</span></div>
  </figure>`;
}

function HomeMetric({ icon, label, value, color, onClick }) {
  const Tag = onClick ? 'button' : 'div';
  return html`<${Tag} class="tile home-metric" onClick=${onClick} style=${{ '--metric-color': color }}>
    <span class="home-metric-label"><i><${LIcon} name=${icon} size=${17} /></i>${label}</span>
    <b>${value}</b>
  </${Tag}>`;
}

function ToolLinks({ items, open, id, metric }) {
  return html`<div class="doc-tools">${items.map(([view,label]) => html`<button class="chip" onClick=${() => open({ view,id,metric })}>${label}</button>`)}</div>`;
}

function Home({ c, data, setPrefs, open, ed }) {
  const [query, search] = useState('');
  const [adding, setAdding] = useState(false);
  const [limit, setLimit] = useState(40);
  const rows = useMemo(() => [...c.assignments]
    .sort((a, b) => b.createdAt - a.createdAt)
    .map((assignment) => ({ assignment, result: summary(c, assignment) })), [c]);
  const latest = rows[0]?.assignment;
  const visible = rows.filter(({ assignment:a }) => !query || [a.title,a.subject,fmtDate(a.createdAt)].join(' ').includes(query)).sort((x,y) => Number(!!y.assignment.pinned) - Number(!!x.assignment.pinned));
  const counts = useMemo(() => {
    const counts = new Map();
    if (latest) for (const student of c.students) {
      const key = view(latest, student.id);
      counts.set(key, (counts.get(key) || 0) + 1);
    }
    return counts;
  }, [latest, c.students]);
  const avg = rows.length ? rows.reduce((total, row) => total + row.result.rate, 0) / rows.length : null;
  const missing = rows.reduce((total, row) => total + row.result.counts.MISSING, 0);
  const exams = (c.exams || []).length;
  const classes = data.classes;
  const sel = classes.length > 1 && html`<select class="cls" value=${c.id} aria-label="切换班级" onChange=${(e) => setPrefs({ classId: e.target.value })}>${classes.map((x) => html`<option value=${x.id}>${x.name}</option>`)}</select>`;
  const actions = ed ? html`${sel}<${IconBtn} d=${I.plus} label="新建作业" onClick=${() => setAdding(true)} />` : sel;
  return html`<${Page} title=${c.name} large=${c.name} actions=${actions}>
    <div class="meta home-meta"><${LIcon} name="users" size=${16} />${c.students.length} 名同学</div>
    ${adding && html`<${AssignDialog} subjects=${data.settings.subjects || []} onClose=${() => setAdding(false)}
      onDraft=${(fields) => newDraft(c,ed,open,null,fields)} onSave=${(f) => { let id; ed.cls((x) => { const r = O.createAssignment(x, f.title, f.subject, f.createdAt, f.graded); id = r.id; return r.c; }, `已新建作业「${f.title}」`); if (id) open({ view: 'assign', id }); }} />`}
    <div class="home-dashboard">
      <div class=${'home-overview' + (rows.length > 1 ? ' has-trend' : '')}>
        ${latest ? html`<button class="grp hero home-latest" onClick=${() => open({ view: 'assign', id: latest.id })}>
          <span class="home-hero-body">
            <span class="home-kicker"><${LIcon} name="notebook_pen" size=${18}/>最近一次作业</span>
            <strong class="hero-title">${latest.title}</strong>
            <span class="home-date">${fmtDate(latest.createdAt)}${latest.subject && ` · ${latest.subject}`}</span>
            <span class="hero-counts">${['SUBMITTED', 'EXCELLENT', 'LATE', 'MISSING', 'REVIEW', 'MAKEUP', 'PLAG', 'LEAVE', 'NONE']
              .filter((k) => counts.has(k)).map((k) => html`<span><i style=${{ background: SV(k).color }}></i>${SV(k).label} ${counts.get(k)}</span>`)}</span>
          </span>
          <${Ring} value=${rows[0].result.rate} size=${98} stroke=${7} color="currentColor"><b>${pct(rows[0].result.rate)}</b><span>交齐率</span></${Ring}>
        </button>` : html`<section class="grp home-empty">
          <div class="home-empty-icon"><${LIcon} name="book_open" size=${34} /></div>
          <div><h2>还没有作业</h2><p>${ed ? '创建第一份作业，就可以开始登记全班的提交情况。' : '老师发布第一份作业后，可以在这里查看提交情况。'}</p>
            ${ed && html`<button class="more" onClick=${() => setAdding(true)}>新建第一次作业</button>`}
          </div></section>`}
        ${rows.length > 1 && html`<${HomeworkTrend} rows=${rows} />`}
      </div>
      <div class="tiles home-metrics">
        <${HomeMetric} icon="book_open" label="作业总数" value=${rows.length} color="var(--accent)" />
        <${HomeMetric} icon="circle_check" label="平均交齐率" value=${pct(avg)} color="#198365" />
        <${HomeMetric} icon="clipboard_list" label="未交人次" value=${missing} color="#b65e30" />
        <${HomeMetric} icon="graduation_cap" label="考试" value=${exams} color="#7860b1" onClick=${exams || ed ? () => open({ view: 'exams' }) : null} />
      </div>
      ${ed && html`<section class="grp home-tools"><${ToolLinks} open=${open} items=${[['drafts','草稿箱'],['table-import','统计表识别'],['draw','随机点名'],['batch','批量加减分'],['seats','座位表'],['count','数本数'],['paper','数试卷'],['export','分享与导出']]} /></section>`}
      ${rows.length > 0 && html`<section class="grp home-records">
        <header><h2>作业记录</h2><small>共 ${rows.length} 次</small></header>
        ${ed && html`<div class="tool-form"><input aria-label="搜索作业" placeholder="搜索作业、科目或日期" value=${query} onInput=${(e) => search(e.target.value)} /></div>`}
        ${visible.slice(0, limit).map(({ assignment: a, result: s }) => {
          const rv = (a.reviewFailed || []).filter((id) => failedReview(a, id)).length;
          const mku = (a.makeup || []).filter((id) => madeUp(a, id) && !failedReview(a, id)).length;
          const color = avatarColor(a.subject || a.title);
          return html`<${Cell} key=${a.id}
            left=${html`<span class="subj" style=${{ '--subject': color }}>${(a.subject || a.title || '作').slice(0, 1)}</span>`}
            title=${a.title}
            sub=${[a.pinned && "置顶",md(a.createdAt), a.subject, s.counts.MISSING - rv - mku && `未交 ${s.counts.MISSING - rv - mku}`, rv && `复审不合格 ${rv}`, mku && `补交 ${mku}`, s.counts.NONE && `未登记 ${s.counts.NONE}`].filter(Boolean).join(' · ')}
            right=${html`<span class="rate" aria-label=${`交齐率 ${pct(s.rate)}`}><b>${pct(s.rate)}</b><i><em style=${{ width: pct(s.rate), background: rateColor(s.rate) }}></em></i></span>`}
            onClick=${() => open({ view: 'assign', id: a.id })} />`;
        })}
        ${visible.length > limit && html`<button class="more" onClick=${() => setLimit((n) => n + 40)}>显示更多（还有 ${visible.length - limit} 次）</button>`}
      </section>`}
    </div>
  </${Page}>`;
}

// ---------------- 作业详情 ----------------
/** 作业里的一位同学：老师点一下 已交 ↔ 未登记，长按 / 右键打开登记面板；多选时点一下选中 */
function StuTile({ s, k, st, d, a, c, line, ed, picked, onTap, onLong, list }) {
  const lp = useLongPress(onLong, onTap);
  const handlers = ed ? lp : { onClick: onTap };
  if (list) return html`<button class=${'cell tap' + (picked ? ' picked' : '')} ...${handlers}>
    <${Avatar} name=${s.name} size=${38} />
    <div class="cell-main"><div class="cell-title">${s.name}</div><div class="cell-sub">${[s.no, s.group, a.comments?.[s.id] && '评语：' + a.comments[s.id]].filter(Boolean).join(' · ')}</div></div>
    <div class="cell-right"><span class="pts">${d ? html`<b style=${{ color: d > 0 ? '#16a34a' : '#e5384d' }}>${signed(d)}</b>` : ''}<${Pill} k=${k} /></span></div>
  </button>`;
  return html`<button class=${'stu' + (picked ? ' picked' : '')} style=${{ '--c': st.color }} ...${handlers}>
    <${Avatar} name=${s.name} size=${40} />
    <b>${s.name}</b><small>${s.no}</small>
    <span class="stu-st">${k === 'PLAG' ? line || st.label : st.label}${d ? html` <em style=${{ color: d > 0 ? '#16a34a' : '#e5384d' }}>${signed(d)}</em>` : ''}</span>
    ${a.comments?.[s.id] && html`<small class="cm"><${LIcon} name="message_circle" size=${11} /> ${a.comments[s.id]}</small>`}
  </button>`;
}

function AssignView({ c, rules, id, back, open, prefs, setPrefs, ed, data }) {
  const a = c.assignments.find((x) => x.id === id);
  const [filter, setFilter] = useState('ALL');
  const [sheet, setSheet] = useState(null); const [editing, setEditing] = useState(false); const [del, setDel] = useState(false);
  const [batch, setBatch] = useState(false); const [picked, setPicked] = useState(() => new Set()); const [scoreFor, setScoreFor] = useState(null);
  const pts = useMemo(() => {
    if (!a) return {};
    const penalties = leaderPenaltyPoints(c, rules);
    return Object.fromEntries(c.students.map((s) => [s.id, (autoPoints(c, rules, s.id)[a.id] ?? 0) + (penalties[s.id]?.[a.id] ?? 0)]));
  }, [c, rules, id]);
  // 这次作业自己的抄袭关系图（每次作业各自一张图）
  const plag = useMemo(() => (a && Object.keys(a.plagiarism || {}).length ? plagiarismReport(c, rules, a.id) : null), [c, rules, id]);
  if (!a) return html`<${Page} title="作业" onBack=${back}><${Empty} text="这次作业已被删除" /></${Page}>`;
  const sm = summary(c, a);
  const keys = c.students.map((s) => view(a, s.id));
  const count = (k) => keys.filter((x) => x === k).length;
  const chips = [['ALL', `全部 ${c.students.length}`], ...['SUBMITTED', 'EXCELLENT', 'LATE', 'MISSING', 'REVIEW', 'MAKEUP', 'PLAG', 'LEAVE', 'NONE'].filter((k) => count(k)).map((k) => [k, `${SV(k).label} ${count(k)}`])];
  const shown = sortStudents(c.students).filter((s) => filter === 'ALL' || view(a, s.id) === filter);
  const act = (fn, msg) => ed.cls(fn, msg);
  const tap = (s) => {
    if (!ed) return open({ view: 'student', id: s.id });
    if (batch) { const n = new Set(picked); if (n.has(s.id)) n.delete(s.id); else n.add(s.id); setPicked(n); return; }
    const cur = a.statuses[s.id] || 'NONE';
    const next = cur === 'NONE' || cur === 'MISSING' ? 'SUBMITTED' : 'NONE';
    act((x) => O.setStatus(x, a.id, [s.id], next), `${s.name}：${STATUS[next].label}`);
  };
  const onSheet = (s) => (kind, arg) => {
    if (kind === 'status') act((x) => O.setStatus(x, a.id, [s.id], arg), `${s.name}：${STATUS[arg].label}`);
    else if (kind === 'review') act((x) => O.markReviewFailed(x, a.id, [s.id]), `${s.name}：复审不合格`);
    else if (kind === 'makeup') act((x) => O.markMakeup(x, a.id, [s.id]), `${s.name}：补交（仍记未交，扣分减半）`);
    else if (kind === 'unmakeup') act((x) => O.clearMakeup(x, a.id, [s.id]), `已取消 ${s.name} 的补交（仍为未交）`);
    else if (kind === 'plag') act((x) => O.markPlagiarism(x, a.id, [s.id], arg), `${s.name}：抄袭${arg.length ? '' : '（提供者不明）'}`);
    else if (kind === 'unplag') act((x) => O.clearPlagiarism(x, a.id, [s.id]), `已取消 ${s.name} 的抄袭标记`);
    else if (kind === 'comment') act((x) => O.setComment(x, a.id, s.id, arg), arg.trim() ? '已保存评语' : '已删除评语');
  };
  const ids = [...picked];
  const actions = ed && html`<${IconBtn} d=${I.edit} label="编辑作业" onClick=${() => setEditing(true)} />`;
  return html`<${Page} title=${a.title} onBack=${back} actions=${actions}>
    ${editing && html`<${AssignDialog} initial=${a} subjects=${data.settings.subjects || []} onClose=${() => setEditing(false)} onDelete=${() => { setEditing(false); setDel(true); }}
      onSave=${(f) => act((x) => O.editAssignment(x, a.id, (y) => ({ ...y, ...f })), '已保存')} />`}
    ${del && html`<${Confirm} title="删除这次作业？" text=${`「${a.title}」的登记记录会一起删除，积分随之重算。删除后可以撤销。`} ok="删除" danger onClose=${() => setDel(false)}
      onOk=${() => { act((x) => O.deleteAssignment(x, a.id), `已删除「${a.title}」`); back(); }} />`}
    ${sheet && (() => { const s = c.students.find((x) => x.id === sheet); return s && html`<${StudentSheet} c=${c} a=${a} s=${s} cur=${SV(view(a, s.id)).label} line=${plagLine(c, a, s.id)}
      onAct=${onSheet(s)} onProfile=${() => open({ view: 'student', id: s.id })} onClose=${() => setSheet(null)} />`; })()}
    ${scoreFor && html`<${ScoreDialog} title=${`给 ${scoreFor.length} 人加减分`} reasons=${data.settings.quickReasons || []} onClose=${() => setScoreFor(null)}
      onSave=${(d, r) => act((x) => O.addScore(x, scoreFor, d, r || `「${a.title}」${d > 0 ? '加分' : '扣分'}`), `已给 ${scoreFor.length} 人 ${signed(d)}`)} />`}
    <div class="meta">${fmtDate(a.createdAt)}${a.subject ? ' · ' + a.subject : ''}</div>
    <section class="grp hero">
      <${Ring} value=${sm.rate} color=${rateColor(sm.rate)}><b>${pct(sm.rate)}</b><span>交齐率</span></${Ring}>
      <div class="hero-main">
        <div class="hero-title">已交 ${sm.handedIn} / 应交 ${sm.expected}</div>
        <div class="hero-counts">${['SUBMITTED', 'EXCELLENT', 'LATE', 'MISSING', 'REVIEW', 'MAKEUP', 'PLAG', 'LEAVE', 'NONE'].filter((k) => count(k)).map((k) => html`<span style=${{ color: SV(k).color }}>${SV(k).label} ${count(k)}</span>`)}</div>
        ${a.countedBooks != null && html`<div class="cell-sub">数本数：${a.countedBooks} 本</div>`}
      </div>
    </section>
    ${ed && html`<div class="chips ed-tools">
      <button class="chip" onClick=${() => open({ view: 'voice', id })}>语音与首字母</button>
      <button class="chip" onClick=${() => open({ view: 'photo', id })}>拍照识别</button>
      <button class="chip" onClick=${() => open({ view: 'seats', id })}>按座位登记</button>
      <button class="chip" onClick=${() => open({ view: 'export', id })}>分享与导出</button>
    </div>
    <details class="tool-extra"><summary>更多工具与登记选项</summary><div class="doc-tools">
      <button class="chip" onClick=${() => newDraft(c,ed,open,a)}>草稿登记</button>
      <button class="chip" onClick=${() => act((x) => O.editAssignment(x,id,(a) => ({ ...a,pinned:!a.pinned })),a.pinned ? '已取消置顶' : '已置顶')}>${a.pinned ? '取消置顶' : '置顶'}</button>
      <button class="chip" onClick=${() => { if (confirm('清空本次登记、补交、复审和抄袭标记？')) act((x) => O.setStatus(x,id,c.students.map((s) => s.id),'NONE'),'已清空本次登记'); }}>清空登记</button>
    </div>
    <${ToolLinks} id=${id} open=${open} items=${[['spine','侧面学号'],['table-import','统计表识别'],['count','数本数'],['paper','数试卷'],['draw','从未交中抽'],['intensity','惩戒强度']]} /></details>`}
    ${a.graded && (() => { const g = gradeStat(c.students, a); return html`<section class="grp"><${Cell} title="作业评分" sub=${g.count ? `平均完成度 ${gradeText(g.avg)} · 已评 ${g.count} 人${g.ungraded ? ` · 未评 ${g.ungraded} 人` : ''}` : (ed ? '还没有评分，点这里给同学打完成度' : '还没有评分')} onClick=${() => open({ view: 'grading', id: a.id })} /></section>`; })()}
    ${plag && plag.cases.length > 0 && html`<${Title}>本次抄袭关系图 · ${plag.copiers} 人抄袭、${plag.providers} 人提供</${Title}>
      <section class="grp an-pad"><${PlagGraph} r=${plag} open=${open} />
        <div class="cell-sub" style=${{ paddingTop: '6px' }}>${[...plag.cases.filter((k) => k.unknown).map((k) => `提供者不明 → ${k.receiver.name}`), ...plag.edges.map((e) => `${e.provider.name} → ${e.receiver.name}`)].join('　')}</div></section>`}
    ${ed && html`<div class="chips ed-tools">
      <button class=${'chip' + (batch ? ' on' : '')} onClick=${() => { setBatch(!batch); setPicked(new Set()); }}>${batch ? '退出多选' : '多选'}</button>
      ${count('NONE') > 0 && html`<button class="chip" onClick=${() => act((x) => O.fillRemaining(x, a.id, 'MISSING'), `剩余 ${count('NONE')} 人标为未交`)}>剩余标为未交</button>
        <button class="chip" onClick=${() => act((x) => O.fillRemaining(x, a.id, 'SUBMITTED'), `剩余 ${count('NONE')} 人标为已交`)}>剩余标为已交</button>`}
    </div>
    <div class="muted ed-hint">${batch ? '点同学选中，再在下方统一登记' : '点一下同学：已交 ↔ 未登记；长按（电脑上右键）：优秀、迟交、未交、请假、复审不合格、补交、抄袭、评语'}</div>`}
    <div class="chips">${chips.map(([k, l]) => html`<button class=${'chip' + (filter === k ? ' on' : '')} onClick=${() => setFilter(k)}>${l}</button>`)}</div>
    <div class="row-between roster-layout"><${Title}>同学 · ${shown.length} 人</${Title}><${Seg} items=${LAYOUTS} value=${prefs.layout} onChange=${(v) => setPrefs({ layout: v })} /></div>
    ${(() => {
      const tile = (s) => { const k = view(a, s.id); return h(StuTile, { key: s.id, s, k, st: SV(k), d: pts[s.id], a, c, line: plagLine(c, a, s.id), ed: !!ed, picked: batch && picked.has(s.id), list: prefs.layout === 'list', onTap: () => tap(s), onLong: () => { if (!batch) setSheet(s.id); } }); };
      if (prefs.layout === 'group') {
        const groups = new Map();
        for (const s of shown) {
          const g = s.group || '未分组';
          if (!groups.has(g)) groups.set(g, []);
          groups.get(g).push(s);
        }
        return [...groups].map(([name, members]) => html`<div class="row-between">
          <${Title}>${name} · 已交 ${members.filter((m) => HANDED.has(a.statuses[m.id])).length}/${members.length}</${Title}>
          ${batch && html`<button class="chip" onClick=${() => setPicked(new Set([...picked,...members.map((m) => m.id)]))}>选中本组</button>`}
        </div><div class="grid">${members.map(tile)}</div>`);
      }
      if (prefs.layout === 'seats') {
        const plan = c.seating || autoArrange(c.students,6);
        const grid = seatingToGrid(plan, c.students);
        const remaining = new Map(shown.map((s) => [s.id,s]));
        const front = html`<div class="seat-front">讲台</div>`;
        const rows = grid.flat().map((id) => {
          const student = remaining.get(id);
          if (!student) return html`<span />`;
          remaining.delete(id);
          return tile(student);
        });
        return html`${!c.seating && html`<div class="meta">尚未排座，暂按学号排列</div>`}
          <section class="grp doc-scroll"><div class="seat-grid" style=${{ gridTemplateColumns: `repeat(${plan.cols}, minmax(90px,1fr))` }}>
            ${plan.frontAtTop !== false && front}${rows}${plan.frontAtTop === false && front}
          </div></section>
          ${remaining.size > 0 && html`<${Title}>未入座 · ${remaining.size} 人</${Title}><div class="grid">${[...remaining.values()].map(tile)}</div>`}`;
      }
      const tiles = shown.map(tile);
      return prefs.layout === 'list' ? html`<section class="grp">${tiles}</section>` : html`<div class="grid">${tiles}</div>`;
    })()}
    ${batch && html`<${SelectBar} n=${ids.length} total=${shown.length} onAll=${() => setPicked(new Set(shown.map((s) => s.id)))} onClear=${() => setPicked(new Set())} onDone=${() => { setBatch(false); setPicked(new Set()); }}
      onStatus=${(k) => act((x) => O.setStatus(x, a.id, ids, k), `${ids.length} 人：${STATUS[k].label}`)}
      onReview=${() => act((x) => O.markReviewFailed(x, a.id, ids), `${ids.length} 人：复审不合格`)}
      onMakeup=${() => act((x) => O.markMakeup(x, a.id, ids), `${ids.length} 人：补交（仍记未交，扣分减半）`)}
      onScore=${() => setScoreFor(ids)} />`}
  </${Page}>`;
}

// ---------------- 名单 ----------------
/** 保存同学（含课代表、组长） */
const saveStudent = (ed, s, { rep, leader }) => ed.cls((x) => {
  let y = O.upsertStudent(x, s);
  const id = s.id || y.students[y.students.length - 1].id;
  y = O.setRep(y, id, rep);
  const oldGroup = Object.entries(x.groupLeaders || {}).find(([, v]) => v === id)?.[0];
  if (oldGroup && (!leader || oldGroup !== s.group)) y = O.setGroupLeader(y, oldGroup, null);
  if (leader && s.group) y = O.setGroupLeader(y, s.group, id);
  return y;
}, s.id ? `已保存 ${s.name}` : `已添加 ${s.name}`);

function Roster({ c, rules, open, ed, setPrefs }) {
  const [mode, setMode] = useState('stu');
  const [adding, setAdding] = useState(false); const [importing, setImporting] = useState(false);
  const [q, setQ] = useState('');
  const st = useStats(c, rules);
  const list = sortStudents(c.students).filter((s) => !q || s.name.includes(q) || s.no.includes(q) || (s.group || '').includes(q));
  const groups = useMemo(() => {
    const m = new Map();
    for (const s of sortStudents(c.students)) { const g = s.group || '未分组'; if (!m.has(g)) m.set(g, []); m.get(g).push(s); }
    return [...m.entries()].sort((a, b) => a[0].localeCompare(b[0], 'zh', { numeric: true }));
  }, [c]);
  return html`<${Page} title="名单" actions=${ed && html`<${IconBtn} d=${I.plus} label="添加同学" onClick=${() => setAdding(true)} />`}>
    <div class="meta">${c.students.length} 名同学 · ${groups.filter(([g]) => g !== '未分组').length} 个小组</div>
    ${adding && html`<${StudentEdit} c=${c} onClose=${() => setAdding(false)} onSave=${(st, x) => saveStudent(ed, st, x)} />`}
    ${importing && html`<${RosterImport} onClose=${() => setImporting(false)} onSave=${(list, replace, name) => {
      if (!name) return ed.cls((x) => O.importRoster(x,list,replace), `已导入 ${list.length} 人`);
      let classId;
      const ok = ed.update((d) => {
        const result = O.addClass(d,name,'🎒');
        classId = result.id;
        return O.onClass(result.d,classId,(x) => O.importRoster(x,list,false));
      },{ msg: `已在${name}导入 ${list.length} 人` });
      if (ok) setPrefs({ classId });
    }} />`}
    ${ed && html`<div class="chips ed-tools"><button class="chip" onClick=${() => setAdding(true)}>添加同学</button><button class="chip" onClick=${() => setImporting(true)}>导入名单</button><button class="chip" onClick=${() => open({view:'seats'})}>座位表</button><button class="chip" onClick=${() => open({view:'export'})}>学号贴纸与导出</button></div>`}
    <div class="pad"><${Seg} items=${[['stu', '学生'], ['grp', '小组']]} value=${mode} onChange=${setMode} /></div>
    ${mode === 'stu' ? html`
      <div class="pad"><input class="search" type="search" placeholder="搜索姓名、学号、小组" value=${q} onInput=${(e) => setQ(e.target.value)} /></div>
      ${list.length ? html`<${Group}>${list.map((s) => html`<${Cell} key=${s.id} left=${html`<${Avatar} name=${s.name} size=${40} />`} title=${s.name}
        sub=${[s.no, s.group, s.longLeave && '长期请假'].filter(Boolean).join(' · ')}
        right=${html`<b class="score">${fmtNum(st.by.get(s.id)?.score ?? 0)}</b>`} onClick=${() => open({ view: 'student', id: s.id })} />`)}</${Group}>` : html`<${Empty} emoji="🔍" text="没有找到" />`}`
    : html`<${Group}>${groups.map(([g, ms]) => {
        const avgScore = ms.reduce((n, s) => n + (st.by.get(s.id)?.score ?? 0), 0) / ms.length;
        const rates = ms.map((s) => handRate(c, s.id)).filter((x) => x != null);
        const r = rates.length ? rates.reduce((a, b) => a + b, 0) / rates.length : null;
        const leader = c.groupLeaders?.[g]; const lname = leader && c.students.find((s) => s.id === leader)?.name;
        return html`<${Cell} key=${g} left=${html`<div class="subj" style=${{ background: avatarColor(g) }}>${g.slice(0, 1)}</div>`} title=${g}
          sub=${`${ms.length} 人${lname ? ' · 组长 ' + lname : ''} · 平均积分 ${fmtNum(avgScore)}`} right=${html`<b style=${{ color: rateColor(r) }}>${pct(r)}</b>`} onClick=${() => open({ view: 'group', id: g })} />`;
      })}</${Group}>`}
  </${Page}>`;
}
// ---------------- 股票模式：个股详情 / 小组个股详情（与安卓一致） ----------------
function StockView({ c, rules, id, metric, back, open, prefs, setPrefs }) {
  const s = c.students.find((x) => x.id === id);
  const t = s ? (s.no ? `No.${s.no}` : s.name) : '个股';
  return html`<${Page} title=${t} large=${s ? `${t} ${s.name}` : t} onBack=${back}><${StockDetail} c=${c} rules=${rules} id=${id} metric=${metric || 0} open=${open} us=${prefs.usColors !== false} setUs=${(v) => setPrefs({ usColors: v })} /></${Page}>`;
}
function GroupStockView({ c, rules, id, metric, back, open, prefs, setPrefs }) {
  return html`<${Page} title=${id} large=${`${id} · 行情`} onBack=${back}><${GroupStockDetail} c=${c} rules=${rules} id=${id} metric=${metric ?? 2} open=${open} us=${prefs.usColors !== false} setUs=${(v) => setPrefs({ usColors: v })} /></${Page}>`;
}

function GroupView({ c, rules, id, back, open, ed }) {
  const st = useStats(c, rules);
  const ms = sortStudents(c.students.filter((s) => (s.group || '未分组') === id));
  return html`<${Page} title=${id} onBack=${back}>
    <div class="meta">${ms.length} 人</div>
    ${ed && html`<${ToolLinks} open=${open} metric=${id} items=${[['batch','小组加减分']]} />`}
    <div class="tiles three"><${Tile} label="平均积分" value=${ms.length ? fmtNum(ms.reduce((z,s) => z + st.by.get(s.id).score,0)/ms.length) : '—'} /><${Tile} label="未交人次" value=${ms.reduce((z,s) => z + st.by.get(s.id).missing,0)} /><${Tile} label="组长" value=${ms.find((s) => c.groupLeaders?.[id] === s.id)?.name || '—'} /></div>
    <${Group}>${ms.map((s) => html`<${Cell} key=${s.id} left=${html`<${Avatar} name=${s.name} size=${38} />`} title=${s.name}
      sub=${`${s.no} · 交齐率 ${pct(handRate(c, s.id))}${c.groupLeaders?.[id] === s.id ? ' · 组长' : ''}`} right=${html`<b class="score">${fmtNum(st.by.get(s.id)?.score ?? 0)}</b>`} onClick=${() => open({ view: 'student', id: s.id })} />`)}</${Group}>
  </${Page}>`;
}

// ---------------- 学生档案 ----------------
function StudentView({ c, rules, id, back, open, ed, data }) {
  const s = c.students.find((x) => x.id === id);
  const st = useStats(c, rules);
  const [more, setMore] = useState(false);
  const [editing, setEditing] = useState(false); const [del, setDel] = useState(false); const [scoring, setScoring] = useState(false); const [drop, setDrop] = useState(null);
  const rows = useMemo(() => (s ? ledger(c, rules, id) : []), [c, rules, id]);
  if (!s) return html`<${Page} title="学生" onBack=${back}><${Empty} text="找不到这位同学" /></${Page}>`;
  const me = st.by.get(id);
  const hist = [...c.assignments].sort((a, b) => a.createdAt - b.createdAt);
  const keys = hist.map((a) => view(a, id));
  const cnt = (k) => keys.filter((x) => x === k).length;
  const r = handRate(c, id);
  const exams = [...(c.exams || [])].sort((a, b) => b.date - a.date);
  return html`<${Page} title=${s.name} onBack=${back} actions=${ed && html`<${IconBtn} d=${I.edit} label="修改同学" onClick=${() => setEditing(true)} />`}>
    <${ToolLinks} open=${open} id=${id} items=${[['personal','个人分析报告'],['ledger','积分流水']]} />
    ${editing && html`<${StudentEdit} c=${c} s=${s} onClose=${() => setEditing(false)} onSave=${(x, o) => saveStudent(ed, x, o)} onDelete=${() => { setEditing(false); setDel(true); }} />`}
    ${del && html`<${Confirm} title=${`删除 ${s.name}？`} text="这位同学的作业登记、加减分、考试成绩会一起删除。删除后可以撤销。" ok="删除" danger onClose=${() => setDel(false)}
      onOk=${() => { ed.cls((x) => O.deleteStudent(x, s.id), `已删除 ${s.name}`); back(); }} />`}
    ${scoring && html`<${ScoreDialog} title=${`给 ${s.name} 加减分`} reasons=${data.settings.quickReasons || []} onClose=${() => setScoring(false)} onSave=${(d, r) => ed.cls((x) => O.addScore(x, [s.id], d, r), `${s.name} ${signed(d)}`)} />`}
    ${drop && html`<${Confirm} title="删除这条加减分？" text=${`${drop.title}（${signed(drop.d)}）`} ok="删除" danger onClose=${() => setDrop(null)} onOk=${() => ed.cls((x) => O.removeScore(x, drop.key.slice(1)), '已删除这条加减分')} />`}
    <section class="grp hero">
      <${Avatar} name=${s.name} size=${64} />
      <div class="hero-main">
        <div class="hero-title">${s.name}</div>
        <div class="cell-sub">${[s.no, s.group, s.gender, s.longLeave && '长期请假'].filter(Boolean).join(' · ')}</div>
        ${(() => { const roles = [(c.reps || []).includes(s.id) && '课代表', s.group && leaderOf(c, s.group)?.id === s.id && `${s.group}组长`].filter(Boolean); return roles.length ? html`<div class="cell-sub" style=${{ color: 'var(--accent)', fontWeight: 600 }}>${roles.join(' · ')}</div>` : ''; })()}
        ${s.note && html`<div class="cell-sub"><${LIcon} name="notebook_pen" size=${12} /> ${s.note}</div>`}
      </div>
      <div class="big-score"><b>${fmtNum(me?.score ?? 0)}</b><span>积分 · 第 ${st.rank.get(id)} / ${c.students.length} 名</span></div>
    </section>
    ${ed && html`<div class="ed-btns"><button class="btn1" onClick=${() => setScoring(true)}>加减分</button><button class="btn2" onClick=${() => setEditing(true)}>修改信息</button></div>`}
    <div class="tiles">
      <${Tile} label="交齐率" value=${pct(r)} color=${rateColor(r)} />
      <${Tile} label="已交" value=${cnt('SUBMITTED')} color=${STATUS.SUBMITTED.color} />
      <${Tile} label="优秀" value=${cnt('EXCELLENT')} color=${STATUS.EXCELLENT.color} />
      <${Tile} label="迟交" value=${cnt('LATE')} color=${STATUS.LATE.color} />
      <${Tile} label="未交" value=${cnt('MISSING') + cnt('REVIEW') + cnt('MAKEUP') + cnt('PLAG')} color=${STATUS.MISSING.color} />
      ${cnt('PLAG') > 0 && html`<${Tile} label="抄袭" value=${cnt('PLAG')} color=${PLAG.color} />`}
      <${Tile} label="复审不合格" value=${cnt('REVIEW')} color=${REVIEW.color} />
      ${hist.some((a) => madeUp(a, id)) && html`<${Tile} label="补交" value=${hist.filter((a) => madeUp(a, id)).length} color=${MAKEUP.color} />`}
      <${Tile} label="请假" value=${cnt('LEAVE')} color=${STATUS.LEAVE.color} />
      <${Tile} label="考试" value=${exams.filter((e) => e.scores?.[id] != null).length} />
    </div>
    ${hist.length > 0 && html`<${Title}>作业足迹 · 最近 ${Math.min(60, hist.length)} 次</${Title}>
      <section class="grp foot">${hist.slice(-60).map((a) => { const k = view(a, id); return html`<button class="dot" title=${`${md(a.createdAt)} ${a.title}：${SV(k).label}`} style=${{ background: SV(k).color, opacity: k === 'NONE' ? 0.3 : 1 }} onClick=${() => open({ view: 'assign', id: a.id })}></button>`; })}</section>`}
    ${exams.length > 0 && html`<${Group} title="考试">${exams.map((e) => {
      const sc = e.scores?.[id]; const ab = (e.absent || []).includes(id);
      const ranked = c.students.map((x) => e.scores?.[x.id]).filter((x) => x != null).sort((a, b) => b - a);
      const rank = sc != null ? ranked.indexOf(sc) + 1 : null;
      return html`<${Cell} key=${e.id} title=${e.title} sub=${`${md(e.date)}${e.subject ? ' · ' + e.subject : ''}${rank ? ` · 第 ${rank} / ${ranked.length} 名` : ''}`}
        right=${ab ? html`<span class="pill" style=${{ color: '#8e8e93', background: '#8e8e931f' }}>缺考</span>` : sc != null ? html`<b>${fmtNum(sc)}<small class="muted"> / ${fmtNum(e.fullScore || 100)}</small></b>` : '—'}
        onClick=${() => open({ view: 'exam', id: e.id })} />`;
    })}</${Group}>`}
    <${Group} title=${`积分流水 · ${rows.length} 条`}>
      ${rows.length ? (more ? rows : rows.slice(0, 30)).map((x) => html`<${Cell} key=${x.key} cls=${x.counts ? '' : 'dim'} title=${x.title}
        onClick=${ed && x.kind === '加减分' ? () => setDrop(x) : null}
        sub=${`${fmtTime(x.t)} · ${x.kind}${x.counts ? '' : ' · 重置前，不计入'}${ed && x.kind === '加减分' ? ' · 点按可删除' : ''}`}
        right=${x.d == null ? html`<span class="muted">重置</span>` : html`<b style=${{ color: x.d > 0 ? '#16a34a' : '#e5384d' }}>${signed(x.d)}</b>`} />`) : html`<div class="cell"><span class="muted">还没有积分记录</span></div>`}
    </${Group}>
    ${rows.length > 30 && !more && html`<button class="more" onClick=${() => setMore(true)}>显示全部 ${rows.length} 条</button>`}
  </${Page}>`;
}

// ---------------- 积分 ----------------
function GroupScores({ list, open, ed, score }) {
  const byGroup = new Map();
  for (const row of list) {
    const group = row.student.group || '未分组';
    if (!byGroup.has(group)) byGroup.set(group, []);
    byGroup.get(group).push(row);
  }
  const groups = [...byGroup].map(([name,rows]) => ({ name, rows, avg: rows.reduce((sum,r) => sum + r.score,0) / rows.length }))
    .sort((a,b) => b.avg - a.avg);
  return html`<${Group} title=${'按小组平均分排名' + (ed ? ' · 点小组给全组加减分' : '')}>
    ${groups.map(({ name, rows, avg },i) => html`<${Cell} title=${`${i+1}　${name}`}
      sub=${`${rows.length} 人 · 缺交 ${rows.reduce((sum,r) => sum + r.missing,0)} 次`}
      right=${html`<b class="score">${fmtNum(avg)}</b>`}
      onClick=${() => ed ? score(rows.map((r) => r.student.id)) : open({ view:'group',id:name })} />`)}
  </${Group}>`;
}
function ReminderBoard({ c, list, open }) {
  const [round, setRound] = useState(true);
  const rows = list.map((r) => {
    let missing = 0; let late = 0;
    for (const a of c.assignments) {
      if (!assignmentCounts(a, r.recharge)) continue;
      const status = a.statuses[r.student.id];
      if (status === 'MISSING') missing++;
      if (status === 'LATE') late++;
    }
    return { ...r, miss: round ? missing : r.missing, delays: round ? late : r.late, current: missing };
  }).filter((r) => r.miss + r.delays).sort((a,b) => b.miss - a.miss || b.delays - a.delays || b.missing - a.missing);
  return html`<div class="pad"><${Seg} items=${[[true, '本轮'], [false, '全部']]} value=${round} onChange=${setRound} /></div>
    ${!rows.length ? html`<${Empty} text="没有需要催交的同学" />` : html`<${Group} title="本轮从每位同学最近一次积分重置开始">
      ${rows.map((r) => html`<${Cell} title=${r.student.name} sub=${`缺交 ${r.miss} · 迟交 ${r.delays} · ${round ? '全部缺交 ' + r.missing : '本轮缺交 ' + r.current}`}
        right=${fmtNum(r.score)} onClick=${() => open({ view:'student',id:r.student.id })} />`)}
    </${Group}>`}`;
}
function Scores({ c, rules, open, ed, data, prefs, setPrefs }) {
  const [mode, setMode] = useState('rank');
  const [batch, setBatch] = useState(false); const [picked, setPicked] = useState(() => new Set());
  const [scoreFor, setScoreFor] = useState(null); const [resetFor, setResetFor] = useState(null); const [drop, setDrop] = useState(null);
  const st = useStats(c, rules);
  const vals = st.list.map((x) => x.score);
  const avg = vals.length ? vals.reduce((a, b) => a + b, 0) / vals.length : 0;
  const flow = useMemo(() => {
    const name = new Map(c.students.map((s) => [s.id, s.name]));
    const rows = c.scores.map((e) => ({ key: e.id, id: e.id, t: e.time, d: e.delta, who: name.get(e.studentId) || '已删除的同学', title: e.reason || '加减分', kind: e.settlementId ? '结算' : '加减分' }));
    for (const r of c.recharges || []) rows.push({ key: 'r' + r.id, id: r.id, t: r.time, d: null, who: `${(r.studentIds || []).length} 人`, title: `积分重置为 ${fmtNum(r.target)}${r.note ? ' · ' + r.note : ''}`, kind: '重置' });
    return rows.sort((a, b) => b.t - a.t);
  }, [c]);
  const [limit, setLimit] = useState(60);
  const MEDAL = ['#e8a400', '#9aa4b2', '#c07a3a'];
const medal = (i) => (i < 3 ? html`<${LIcon} name="medal" size=${20} style=${{ color: MEDAL[i] }} />` : i + 1);
  const ids = [...picked];
  const pick = (sid) => { const n = new Set(picked); if (n.has(sid)) n.delete(sid); else n.add(sid); setPicked(n); };
  return html`<${Page} title="积分">
    ${scoreFor && html`<${ScoreDialog} title=${`给 ${scoreFor.length} 人加减分`} reasons=${data.settings.quickReasons || []} onClose=${() => setScoreFor(null)} onSave=${(d, r) => ed.cls((x) => O.addScore(x, scoreFor, d, r), `已给 ${scoreFor.length} 人 ${signed(d)}`)} />`}
    ${resetFor && html`<${RechargeDialog} assignments=${c.assignments} count=${resetFor.length} initial=${rules.initial} onClose=${() => setResetFor(null)}
      onSave=${(t, note, at, assignmentId) => ed.cls((x) => O.recharge(x, rules, resetFor, t, note, { effectiveAt: at, assignmentId }), `已把 ${resetFor.length} 人的积分重置为 ${fmtNum(t)}`)} />`}
    ${drop && html`<${Confirm} title=${drop.kind === '重置' ? '撤销这次积分重置？' : '删除这条加减分？'} text=${`${drop.who} · ${drop.title}${drop.d != null ? `（${signed(drop.d)}）` : ''}${drop.kind === '重置' ? '。撤销后按全部历史重新计分。' : ''}`} ok=${drop.kind === '重置' ? '撤销重置' : '删除'} danger onClose=${() => setDrop(null)}
      onOk=${() => ed.cls((x) => (drop.kind === '重置' ? O.undoRecharge(x, drop.id) : O.removeScore(x, drop.id)), drop.kind === '重置' ? '已撤销积分重置' : '已删除这条加减分')} />`}
    ${ed && html`<div class="chips ed-tools">
      <button class=${'chip' + (batch ? ' on' : '')} onClick=${() => { setBatch(!batch); setPicked(new Set()); setMode('rank'); }}>${batch ? '退出多选' : '多选'}</button>
      <button class="chip" onClick=${() => setScoreFor(c.students.map((x) => x.id))}>全班加减分</button>
      <button class="chip" onClick=${() => setResetFor(c.students.map((x) => x.id))}>全班积分重置</button>
    </div>`}
    <${ToolLinks} open=${open} items=${[...(ed ? [['batch','批量加减分'],['monthly','每月定期重置']] : []),['ledger','积分流水'],['settlement','积分结算'],['notice','计分规则通知']]} />
    <div class="tiles three">
      <${Tile} label="平均分" value=${fmtNum(avg)} />
      <${Tile} label="最高" value=${vals.length ? fmtNum(Math.max(...vals)) : '—'} color="#16a34a" />
      <${Tile} label="最低" value=${vals.length ? fmtNum(Math.min(...vals)) : '—'} color="#e5384d" />
    </div>
    <div class="pad score-modes"><${Seg} items=${[['rank', '排行榜'], ['group', '小组榜'], ['remind', '催交榜'], ['flow', '加减分记录']]} value=${mode} onChange=${(v) => { setMode(v); setBatch(false); setPicked(new Set()); }} /></div>
    ${mode === 'rank' && html`<div class="doc-tools"><button class="chip" onClick=${() => setPrefs({scoreByNo:!prefs.scoreByNo})}>${prefs.scoreByNo ? '按积分查看' : '按学号查看'}</button></div>`}
    ${mode === 'group' ? html`<${GroupScores} list=${st.list} open=${open} ed=${ed} score=${setScoreFor} />`
      : mode === 'remind' ? html`<${ReminderBoard} c=${c} list=${st.list} open=${open} />`
      : mode === 'rank'
      ? html`<${Group}>${(prefs.scoreByNo ? [...st.ranked].sort((a,b) => compareStudentNumbers(a.student.no,b.student.no)) : st.ranked).map((x) => { const i = st.rank.get(x.student.id)-1; return html`<${Cell} key=${x.student.id} cls=${batch && picked.has(x.student.id) ? 'picked' : ''}
          left=${html`<span class=${'rank' + (i < 3 ? ' top' : '')}>${medal(i)}</span><${Avatar} name=${x.student.name} size=${38} />`}
          title=${x.student.name} sub=${`${x.student.no}${x.student.group ? ' · ' + x.student.group : ''} · 未交 ${x.missing} 次`}
          right=${html`<b class="score">${fmtNum(x.score)}</b>`} onClick=${() => (batch ? pick(x.student.id) : open({ view: 'student', id: x.student.id }))} />`; })}</${Group}>
        ${batch && html`<${SelectBar} n=${ids.length} total=${c.students.length} onAll=${() => setPicked(new Set(c.students.map((x) => x.id)))} onClear=${() => setPicked(new Set())} onDone=${() => { setBatch(false); setPicked(new Set()); }}
          onScore=${() => setScoreFor(ids)} extra=${html`<button disabled=${!ids.length} style=${{ '--c': '#e8792c' }} onClick=${() => setResetFor(ids)}>积分重置</button>`} />`}`
      : flow.length ? html`<${Group}>${flow.slice(0, limit).map((x) => html`<${Cell} key=${x.key} title=${`${x.who} · ${x.title}`} sub=${`${fmtTime(x.t)} · ${x.kind}${ed && x.kind !== '结算' ? (x.kind === '重置' ? ' · 点按可撤销' : ' · 点按可删除') : ''}`}
          onClick=${ed && x.kind !== '结算' ? () => setDrop(x) : null}
          right=${x.d == null ? html`<span class="muted">重置</span>` : html`<b style=${{ color: x.d > 0 ? '#16a34a' : '#e5384d' }}>${signed(x.d)}</b>`} />`)}</${Group}>
          ${flow.length > limit && html`<button class="more" onClick=${() => setLimit((n) => n + 60)}>显示更多</button>`}` : html`<${Empty} text="还没有加减分记录" />`}
  </${Page}>`;
}

// ---------------- 统计（与手机端同样的四个栏目和分析，见 statspage.js） ----------------
const KIT = { ledger, ledgerContext, status: (a,id) => SV(view(a,id)).label, Page, Group, Cell, Seg, Tile, Empty, Avatar, Switch, Title };
setKit(KIT);
function Stats(props) {
  return h(StatsPage, { ...props, kit: KIT, trade: () => h(TradePanel, { kit: KIT, c: props.c, data: props.data, openSettings: props.goSettings, openAccounts: () => props.open({ view: 'accounts' }) }) });
}
function AccountsView({ data, back }) { return h(AccountsPage, { kit: KIT, data, back }); }
function ExamList({ c, back, open, ed, data }) {
  const exams = [...(c.exams || [])].sort((a, b) => b.date - a.date);
  const [adding, setAdding] = useState(false); const [picking, setPicking] = useState(false);
  const skipped = exams.filter((e) => e.skipAnalysis).length;
  return html`<${Page} title="考试" onBack=${back} actions=${ed && html`<${IconBtn} d=${I.plus} label="新建考试" onClick=${() => setAdding(true)} />`}>
    ${ed && html`<${ToolLinks} open=${open} items=${[['exam-import','导入考试成绩']]} />`}
    ${picking && html`<${SkipExamsDialog} exams=${exams} onClose=${() => setPicking(false)} onSave=${(ids) => ed.cls((x) => O.setSkippedExams(x, ids), ids.length ? `${ids.length} 场考试不计入分析` : '全部考试都计入分析')} />`}
    ${exams.length > 0 && (ed || skipped > 0) && html`<div class="chips ed-tools">${ed ? html`<button class="chip" onClick=${() => setPicking(true)}>${skipped ? `不计入分析：${skipped} 场 · 修改` : '选择不计入分析的考试'}</button>` : html`<span class="muted ed-hint">${skipped} 场考试不计入分析</span>`}</div>`}
    ${adding && html`<${ExamDialog} subjects=${data.settings.subjects || []} onClose=${() => setAdding(false)}
      onSave=${(e) => { const full = { ...e, id: O.newExamId() }; ed.cls((x) => O.upsertExam(x, full), `已新建考试「${e.title}」`); open({ view: 'exam', id: full.id }); }} />`}
    ${!exams.length && html`<${Empty} emoji="📝" text=${ed ? '还没有考试，点右上角 ＋ 新建' : '还没有考试'} />`}
    <${Group}>${exams.map((e) => { const x = examStats(c, e); return html`<${Cell} key=${e.id} title=${e.title} sub=${`${e.skipAnalysis ? '不计入分析 · ' : ''}${fmtDate(e.date)}${e.subject ? ' · ' + e.subject : ''} · ${x.n} 人`} right=${html`<b>${x.avg == null ? '—' : fmtNum(x.avg)}</b>`} onClick=${() => open({ view: 'exam', id: e.id })} />`; })}</${Group}>
  </${Page}>`;
}
/** 作业评分：给同学打完成度（0–100%），统计参考考试，但只看完成度（不排名次、不加减积分） */
function GradingView({ c, id, back, open, ed }) {
  const a = c.assignments.find((x) => x.id === id);
  const [tab, setTab] = useState('list');
  if (!a) return html`<${Page} title="作业评分" onBack=${back}><${Empty} text="这次作业已被删除" /></${Page}>`;
  const g = gradeStat(c.students, a);
  const sorted = sortStudents(c.students);
  const rows = sorted.filter((s) => gradeOf(a, s.id) != null).sort((x, y) => gradeOf(a, y.id) - gradeOf(a, x.id));
  const leave = sorted.filter((s) => a.statuses?.[s.id] === 'LEAVE');
  const none = sorted.filter((s) => a.statuses?.[s.id] !== 'LEAVE' && gradeOf(a, s.id) == null);
  const pending = sorted.filter((s) => HANDED.has(a.statuses?.[s.id]) && gradeOf(a, s.id) == null).map((s) => s.id);
  const v = (x) => (g.count ? gradeText(x) : '—');
  const col = (x) => (x >= 85 ? '#16a34a' : x < 60 ? '#e5384d' : null);
  const first = Math.max(0, g.bins.findIndex((b) => b[1] > 0) - 1);
  return html`<${Page} title="作业评分" onBack=${back}>
    <div class="meta">${a.title}${a.subject ? ' · ' + a.subject : ''} · 只看完成度，不加减积分</div>
    ${ed && html`<div class="chips ed-tools">
      ${pending.length > 0 && html`<button class="chip" onClick=${() => ed.cls((x) => O.setGrades(x, a.id, pending, 100), `已把 ${pending.length} 人记为完成 100%`)}>已交未评分的记为 100%（${pending.length} 人）</button>`}
      ${Object.keys(a.grades || {}).length > 0 && html`<button class="chip" onClick=${() => ed.cls((x) => O.setGrades(x, a.id, Object.keys(a.grades || {}), null), '已清除全部评分')}>清除全部评分</button>`}
      <button class="chip" onClick=${() => { ed.cls((x) => O.editAssignment(x, a.id, (y) => ({ ...y, graded: false })), `已关闭「${a.title}」的作业评分`); back(); }}>关闭作业评分</button>
    </div>
    <div class="pad"><${Seg} items=${[['list', '完成度统计'], ['edit', '录入完成度']]} value=${tab} onChange=${setTab} /></div>`}
    ${ed && tab === 'edit' ? html`<${GradeScores} a=${a} sorted=${sorted} onGrade=${(sid, x) => ed.cls((y) => O.setGrades(y, a.id, [sid], x), null)} />` : html`
    <div class="tiles">
      <${Tile} label="平均完成度" value=${v(g.avg)} />
      <${Tile} label="中位数" value=${v(g.median)} />
      <${Tile} label="最高" value=${v(g.max)} color="#16a34a" />
      <${Tile} label="最低" value=${v(g.min)} color="#e5384d" />
    </div>
    <div class="tiles">
      <${Tile} label="全部完成" value=${pct(g.fullRate)} />
      <${Tile} label="完成≥80%" value=${pct(g.highRate)} />
      <${Tile} label="完成≥60%" value=${pct(g.passRate)} />
      <${Tile} label="不足60%" value=${pct(g.lowRate)} color=${g.lowRate > 0 ? '#e5384d' : null} />
    </div>
    <div class="meta">已评 ${g.count} 人${g.ungraded ? ` · 未评 ${g.ungraded} 人` : ''}${g.leave ? ` · 请假 ${g.leave} 人不计` : ''} · 标准差 ${fmtNum(g.std)}</div>
    ${g.count > 0 && html`<${Group} title="完成度分布（每 10% 一档）"><div class="an-pad"><${Histogram} bins=${g.bins.slice(first).map(([l, n]) => [l.split('–')[0], n])} /></div></${Group}>`}
    <${Group} title=${`完成度 · ${rows.length} 人`}>${rows.length ? rows.map((s) => { const x = gradeOf(a, s.id); return html`<${Cell} key=${s.id}
      left=${html`<${Avatar} name=${s.name} size=${34} />`} title=${s.name} sub=${`${s.no} · ${STATUS[a.statuses?.[s.id] || 'NONE'].label}`}
      right=${html`<b style=${col(x) ? { color: col(x) } : null}>${gradeText(x)}</b>`} onClick=${() => open({ view: 'student', id: s.id })} />`; }) : html`<div class="cell"><span class="cell-sub">${ed ? '还没有评分：切到“录入完成度”给同学打分' : '还没有评分'}</span></div>`}</${Group}>
    ${none.length > 0 && html`<${Group} title=${`未评分 · ${none.length} 人`}><div class="cell"><span class="cell-sub">${none.map((s) => s.name).join('、')}</span></div></${Group}>`}
    ${leave.length > 0 && html`<${Group} title=${`请假不计 · ${leave.length} 人`}><div class="cell"><span class="cell-sub">${leave.map((s) => s.name).join('、')}</span></div></${Group}>`}`}
  </${Page}>`;
}

function ExamReportPage({ c, rules, id, back }) {
  const report = useMemo(() => {
    const e = c.exams?.find((x) => x.id === id);
    return e && singleExamReport(c, e, rules);
  }, [c, id, rules]);
  return html`<${Page} title="单场分析报告" onBack=${back}>
    ${report ? html`<${DocumentView} report=${report} kit=${KIT} />` : html`<${Empty} text="这场考试已被删除" />`}
  </${Page}>`;
}

function ExamView({ c, rules, id, back, open, ed, data }) {
  const e = (c.exams || []).find((x) => x.id === id);
  const [tab, setTab] = useState('rank'); const [editing, setEditing] = useState(false); const [del, setDel] = useState(false);
  const [byNo, setByNo] = useState(false);
  if (!e) return html`<${Page} title="考试" onBack=${back}><${Empty} text="这场考试已被删除" /></${Page}>`;
  const sample = examSample(c, e); const stats = sample.stats;
  const x = { full: sample.full, avg: stats.count ? stats.avg : null, max: stats.count ? stats.max : null, min: stats.count ? stats.min : null, pass: stats.count && sample.full ? stats.passRate : null };
  const rows = (byNo ? sample.records : sample.ordered).filter((r) => r.score != null).map(({ s, score }) => ({ s, v: score }));
  const absent = sample.records.filter((r) => r.mark === '缺考').map((r) => r.s);
  const none = sample.records.filter((r) => r.mark === '未录入').map((r) => r.s);
  const prev = previousExam(c, e);
  const priorRanks = prev ? examSample(c, prev).ranks : {};
  return html`<${Page} title=${e.title} onBack=${back} actions=${ed && html`<${IconBtn} d=${I.edit} label="修改考试" onClick=${() => setEditing(true)} />`}>
    ${editing && html`<${ExamDialog} initial=${e} subjects=${data.settings.subjects || []} onClose=${() => setEditing(false)} onDelete=${() => { setEditing(false); setDel(true); }} onSave=${(n) => ed.cls((y) => O.upsertExam(y, n), '已保存')} />`}
    ${del && html`<${Confirm} title="删除这场考试？" text=${`「${e.title}」的成绩会一起删除，积分随之重算。删除后可以撤销。`} ok="删除" danger onClose=${() => setDel(false)} onOk=${() => { ed.cls((y) => O.deleteExam(y, e.id), `已删除「${e.title}」`); back(); }} />`}
    <div class="meta">${fmtDate(e.date)}${e.subject ? ' · ' + e.subject : ''} · 满分 ${fmtNum(x.full)}${e.note ? ' · ' + e.note : ''}${e.skipAnalysis ? ' · 不计入分析' : ''}</div>
    <${Group}><${Cell} title="单场分析报告" sub="成绩分布、达标情况、小组与同科对比、学生明细和导出" onClick=${() => open({ view: 'exam-report', id })} /></${Group}>
    ${ed && html`<div class="chips ed-tools"><button class=${'chip' + (e.skipAnalysis ? ' on' : '')} onClick=${() => ed.cls((y) => O.setSkipAnalysis(y, [e.id], !e.skipAnalysis), e.skipAnalysis ? `「${e.title}」重新计入分析` : `「${e.title}」不计入分析`)}>${e.skipAnalysis ? '不计入分析（点按改回计入）' : '不计入分析'}</button></div>`}
    ${ed && html`<${ExamBatch} c=${c} e=${e} ed=${ed} open=${open} />`}
    ${ed && html`<div class="pad"><${Seg} items=${[['rank', '成绩排名'], ['edit', '录入成绩']]} value=${tab} onChange=${setTab} /></div>`}
    ${ed && tab === 'edit' ? html`<${ExamScores} c=${c} e=${e} sorted=${sortStudents(c.students)} onScore=${(sid, v, ab) => ed.cls((y) => O.setExamScore(y, e.id, sid, v, ab), null)} />` : html`
    <div class="tiles">
      <${Tile} label="平均分" value=${x.avg == null ? '—' : fmtNum(x.avg)} />
      <${Tile} label="最高" value=${x.max == null ? '—' : fmtNum(x.max)} color="#16a34a" />
      <${Tile} label="最低" value=${x.min == null ? '—' : fmtNum(x.min)} color="#e5384d" />
      <${Tile} label="及格率" value=${pct(x.pass)} color=${rateColor(x.pass)} />
    </div>
    <div class="doc-tools"><button class="chip" onClick=${() => setByNo(!byNo)}>${byNo ? '按排名查看' : '按学号查看'}</button></div>
    <${Group} title=${`成绩排名 · ${rows.length} 人`}>${rows.map((r) => { const d = examDelta(rules, e, r.s.id); const rank = sample.ranks[r.s.id]; const move = priorRanks[r.s.id] - rank; return html`<${Cell} key=${r.s.id}
      left=${html`<span class=${'rank' + (rank <= 3 ? ' top' : '')}>${rank}</span><${Avatar} name=${r.s.name} size=${34} />`}
      title=${r.s.name} sub=${`${r.s.no} · 得分率 ${pct(x.full ? r.v / x.full : null)}${Number.isFinite(move) ? ` · 名次 ${signed(move)}` : ''}${d ? ` · 积分 ${signed(d)}` : ''}`} right=${html`<b>${fmtNum(r.v)}</b>`} onClick=${() => open({ view: 'student', id: r.s.id })} />`; })}</${Group}>
    ${absent.length > 0 && html`<${Group} title=${`缺考 · ${absent.length} 人`}>${absent.map((s) => html`<${Cell} key=${s.id} title=${s.name} sub=${s.no} />`)}</${Group}>`}
    ${none.length > 0 && html`<${Group} title=${`未录入 · ${none.length} 人`}><div class="cell"><span class="cell-sub">${none.map((s) => s.name).join('、')}</span></div></${Group}>`}`}
  </${Page}>`;
}

// 图标只启动一次手动引导流程。首次自动引导、普通重看、跳过最后一步均不能解锁。
function About({ onTripleTap }) {
  const taps = useRef({ n: 0, at: 0 });
  const tap = () => {
    const now = Date.now(); const t = taps.current;
    t.n = now - t.at < 600 ? t.n + 1 : 1; t.at = now;
    if (t.n === 3) { t.n = 0; onTripleTap(); }
  };
  return html`<div class="about"><button class="logo" aria-label="作业通图标" onClick=${tap}><${LIcon} name="book_open" size=${28} /></button><b>作业通 · 网页版</b><span>与手机、iPad 数据同步</span></div>`;
}

function GuideEntry({ showGuide }) {
  return html`<${Group} title="帮助"><${Cell} title="新手引导" sub="重新查看网页版的功能介绍" onClick=${showGuide} /></${Group}>`;
}

// ---------------- 设置（只有本机的个性化显示） ----------------
/** 老师：班级管理（新建、改名、删除） */
function ClassesGroup({ data, cur, store, setPrefs }) {
  const [edit, setEdit] = useState(null); const [del, setDel] = useState(null);
  return html`<${Group} title="班级">
    ${edit && html`<${ClassDialog} initial=${edit === 'new' ? null : edit} onClose=${() => setEdit(null)} onDelete=${edit !== 'new' ? () => { setDel(edit); setEdit(null); } : null}
      onSave=${(name, emoji) => { if (edit === 'new') { let id; store.update((d) => { const r = O.addClass(d, name, emoji); id = r.id; return r.d; }, { msg: `已新建班级「${name}」` }); if (id) setPrefs({ classId: id }); } else store.update((d) => O.renameClass(d, edit.id, name, emoji), { msg: '已保存' }); }} />`}
    ${del && html`<${Confirm} title=${`删除「${del.name}」？`} text="这个班级的名单、作业、积分、考试会全部删除。删除后可以撤销。" ok="删除班级" danger onClose=${() => setDel(null)}
      onOk=${() => { store.update((d) => O.deleteClass(d, del.id), { msg: `已删除「${del.name}」` }); setPrefs({ classId: null }); }} />`}
    ${data.classes.map((x) => html`<${Cell} key=${x.id} title=${x.name} sub=${`${x.students.length} 名学生 · ${x.assignments.length} 次作业${x.id === cur?.id ? ' · 当前班级' : ''}`} onClick=${() => setEdit(x)} />`)}
    <${Cell} title="新建班级" onClick=${() => setEdit('new')} />
  </${Group}>`;
}

function DesignPicker({ prefs, setPrefs }) {
  const liquid = prefs.design === 'liquid';
  return html`<section class="grp design-picker" aria-label="界面风格">
    <div class="cell lbl"><div class="cell-title">界面风格</div></div>
    <div class="cell-pad design-options" role="group" aria-label="界面风格">
      ${DESIGNS.map(({ id, label }) => html`
        <button key=${id} type="button" class="design-option" aria-pressed=${prefs.design === id}
          onClick=${() => setPrefs({ design: id })}>${label}</button>`)}
    </div>
    ${liquid ? html`<${Cell} title="毛玻璃效果" sub="让导航、卡片和弹层透出背景"
      right=${html`<${Switch} label="毛玻璃效果" on=${prefs.glass} onChange=${(glass) => setPrefs({ glass })} />`} />`
      : html`<${Cell} title="界面材质" sub=${prefs.design === 'native' ? '原生 LiquidUI 使用液态玻璃控件' : 'Material 3 使用分层的实色表面'} />`}
  </section>`;
}

function Settings({ prefs, setPrefs, status, reload, showGuide, onTripleTap, open, store, data, c }) {
  const a = useAccount();
  const [hist, setHist] = useState(false);
  const ed = store?.editable;
  return html`<${Page} title="设置">
    <${DesignPicker} prefs=${prefs} setPrefs=${setPrefs} />
    <${AccountSection} kit=${KIT} onChanged=${reload} openAccounts=${() => open({ view: 'accounts' })} />
    ${ed && html`<${CloudCard} store=${store} onHistory=${() => setHist(true)} />
      ${hist && html`<${HistorySheet} onClose=${() => setHist(false)} onRestore=${(d, x) => { store.replaceAll(d, `已恢复到 v${x.version}`); setHist(false); }} />`}
      <${ClassesGroup} data=${data} cur=${c} store=${store} setPrefs=${setPrefs} />
      <${ToolLinks} open=${open} items=${[['intensity','惩戒强度'],['options','详细计分规则'],['recognition','识别与语音'],['backups','数据与备份']]} />
      <${RulesEditor} rules=${data.settings.rules} onRules=${(r) => store.update((d) => ({ ...d, settings: { ...d.settings, rules: r } }), { undoable: false })} />`}
    <${Title}>主题配色</${Title}>
    <section class="grp palettes">${Object.entries(PALETTES).map(([k, [a, b, n]]) => html`<button class=${'pal' + (prefs.theme === k ? ' on' : '')} onClick=${() => setPrefs({ theme: k })} aria-pressed=${prefs.theme === k}>
      <i style=${{ background: `linear-gradient(135deg, ${a}, ${b})` }}></i><span>${n}</span></button>`)}</section>
    <${Group} title="显示">
      <div class="cell lbl"><div class="cell-main"><div class="cell-title">深色模式</div></div></div>
      <div class="cell-pad"><${Seg} items=${[[0, '跟随系统'], [1, '浅色'], [2, '深色']]} value=${prefs.dark} onChange=${(v) => setPrefs({ dark: v })} /></div>
      <${Cell} title="界面动效" sub="页面滑入、卡片浮现、选项滑块动画" right=${html`<${Switch} label="界面动效" on=${prefs.animations} onChange=${(v) => setPrefs({ animations: v })} />`} />
      <${Cell} title="美股配色" sub=${prefs.usColors !== false ? '股票模式：绿涨红跌' : '股票模式：红涨绿跌'} right=${html`<${Switch} label="美股配色" on=${prefs.usColors !== false} onChange=${(v) => setPrefs({ usColors: v })} />`} />
      <div class="cell lbl"><div class="cell-main"><div class="cell-title">卡片圆角</div></div></div>
      <div class="cell-pad"><${Seg} items=${[[0,'方正'],[1,'默认'],[2,'超圆']]} value=${prefs.shape} onChange=${(shape) => setPrefs({ shape })} /></div>
      ${[['compact','紧凑布局'],['haptic','登记振动'],['sound','登记提示音'],['confetti','全员交齐时显示彩带']].map(([k,label]) =>
        html`<${Cell} title=${label} right=${html`<${Switch} label=${label} on=${prefs[k]} onChange=${(v) => setPrefs({ [k]:v })} />`} />`)}
      <div class="cell lbl"><div class="cell-main"><div class="cell-title">作业页布局</div></div></div>
      <div class="cell-pad"><${Seg} items=${LAYOUTS} value=${prefs.layout} onChange=${(v) => setPrefs({ layout: v })} /></div>
    </${Group}>
    <${GuideEntry} showGuide=${showGuide} />
    <${Group} title="数据">
      <${Cell} title="检查网页更新" sub="刷新网页前请确认改动已保存" onClick=${async () => {
        try {
          const registration = await navigator.serviceWorker?.getRegistration();
          if (!registration) return store.say('当前浏览器可直接刷新以获取新版');
          await registration.update();
          store.say(registration.installing || registration.waiting ? '已发现更新，完成后请刷新网页' : '已检查网页版本，刷新可获取最新内容');
        } catch { store.say('检查失败，请确认网络可用'); }
      }} />
      ${!ed && html`<${Cell} title="刷新数据" sub=${status === 'loading' ? '正在加载…' : status === 'error' ? '加载失败，请检查网络' : a.session ? (isMember(a.me) ? '重新获取老师的最新数据' : '重新获取你的云端数据') : '重新获取老师公开的最新数据'} onClick=${reload} />`}
      ${ed && html`<${Cell} title="备份全部数据" sub="下载 JSON（与安卓、iPad 通用）" onClick=${() => { const b = new Blob([JSON.stringify(strip(data), null, 2)], { type: 'application/json' }); const u = URL.createObjectURL(b); const el = document.createElement('a'); el.href = u; el.download = `作业通备份_${new Date().toISOString().slice(0, 10)}.json`; document.body.append(el); el.click(); setTimeout(() => { URL.revokeObjectURL(u); el.remove(); }, 1000); }} />`}
    </${Group}>
    <${About} onTripleTap=${onTripleTap} />
  </${Page}>`;
}

// ---------------- 新手提示（只存本机，可跳过） ----------------
const GUIDE_KEY = 'hw.onboarded';
const GUIDE = [
  ['📚', '欢迎使用作业通 · 网页版', '这里可以查看老师登记的作业、积分、考试和统计。', ['用导航切换首页、名单、积分、统计和设置', '数据会自动刷新，也可以在 设置 → 刷新数据'], ['#3482ff', '#6e5bff']],
  ['✅', '作业', '首页列出每次作业的交齐率，点进去可以看每位同学的情况。', ['颜色代表状态：已交、优秀、迟交、未交、请假、复审不合格、补交', '可以按状态筛选，切换网格 / 列表'], ['#12c2a0', '#2f8fea']],
  ['🏆', '名单与积分', '名单里点同学进入档案：积分、名次、作业足迹、考试和每一笔积分流水。', ['积分页有排行榜和加减分记录', '小组里可以看组长、组员和各自积分'], ['#ffa62b', '#ff5e62']],
  ['📈', '统计', '统计页有作业、考试、小组和热力图四个栏目。', ['小组：综合分对抗排名、本期排名、组长奖惩', '热力图：每格一次作业，点格子进入'], ['#9b59b6', '#3498db']],
  ['🎨', '个性化', '在设置中选择 LiquidUI 毛玻璃、Material 3 或原生 LiquidUI，也可以调整配色、深色模式和作业布局。', ['显示偏好保存在本机', '随时可以在 设置 → 新手引导 再看一遍'], ['#37474f', '#90a4ae']],
];
function Guide({ onDone }) {
  const [i, setI] = useState(0);
  const [emoji, title, body, tips, [c1, c2]] = GUIDE[i];
  const last = i === GUIDE.length - 1;
  return html`<div class="guide" role="dialog" aria-modal="true" aria-label="新手提示">
    <div class="guide-card lg-glass" data-variant="regular">
      <div class="guide-top"><span>新手提示 ${i + 1}/${GUIDE.length}</span><button class="guide-skip" onClick=${() => onDone(i + 1, false)}>跳过</button></div>
      <div class="guide-icon" style=${{ background: `linear-gradient(135deg, ${c1}, ${c2})` }}><${LIcon} name=${emoji} size=${38} /></div>
      <h2>${title}</h2>
      <p>${body}</p>
      <ul>${tips.map((t) => html`<li><i style=${{ background: c1 }}></i>${t}</li>`)}</ul>
      <div class="guide-dots">${GUIDE.map((_, k) => html`<b class=${k === i ? 'on' : ''}></b>`)}</div>
      <div class="guide-btns">
        ${i > 0 && html`<button class="btn2" onClick=${() => setI(i - 1)}>上一步</button>`}
        <button class="btn1" onClick=${() => (last ? onDone(i + 1, true) : setI(i + 1))}>${last ? '开始查看' : '下一步'}</button>
      </div>
    </div>
  </div>`;
}

// ---------------- 外壳 ----------------
const TABS = [['home', '首页', I.home], ['roster', '名单', I.people], ['scores', '积分', I.trophy], ['stats', '统计', I.chart], ['settings', '设置', I.gear]];
const NATIVE_TABS = TABS.map(([value, label, iconPath]) => ({ value, label, iconPath }));

function MainNav({ tab, onChange }) {
  const library = useNativeControls();
  if (library) return html`<nav class="native-nav" aria-label="主导航">
    <${NativeControl} library=${library} kind="tabs" items=${NATIVE_TABS} value=${tab} onValueChange=${onChange} aria-label="主导航" />
  </nav>`;
  const idx = TABS.findIndex(([k]) => k === tab);
  return html`<nav class="tabbar lg-glass" data-variant="regular" aria-label="主导航" style=${{ '--i': idx }}><i class="tab-pill"></i>
    ${TABS.map(([k, l, d]) => html`<button class=${tab === k ? 'on' : ''} aria-current=${tab === k ? 'page' : null} onClick=${() => onChange(k)}><${Icon} d=${d} /><span>${l}</span></button>`)}
  </nav>`;
}

function Masthead({ prefs, setPrefs, children }) {
  const index = DESIGNS.findIndex((design) => design.id === prefs.design);
  const current = DESIGNS[index];
  const next = DESIGNS[(index + 1) % DESIGNS.length];
  const switchLabel = `切换到 ${next.label}`;
  const switchDesign = () => setPrefs({ design: next.id });
  return html`<div class="masthead"><div class="masthead-inner">
    <div class="brand"><img src="./icons/icon.svg" width="34" height="34" alt="" />作业通</div>
    ${children}
    ${current.id === 'native'
      ? html`<${NativeAction} label=${current.short} ariaLabel=${switchLabel} onClick=${switchDesign} />`
      : html`<button class="skin-button" aria-label=${switchLabel} title=${switchLabel} onClick=${switchDesign}>
          <${LIcon} name="palette" size=${17} /><span>${current.short}</span>
        </button>`}
  </div></div>`;
}

function WorkspaceStatus({ store, prefs, setPrefs, showGuide, onTripleTap }) {
  const { data, status, reload } = store;
  const loading = !data && status === 'loading';
  const state = data ? 'empty' : loading ? 'loading' : status === 'none' ? 'private' : 'error';
  const [title, description] = {
    empty: ['还没有班级', store.editable ? '新建班级后，就可以添加同学和登记作业。' : '班级创建后，名单和作业会显示在这里。'],
    loading: ['正在加载…', '正在读取班级的最新记录。'],
    private: ['老师还没有开放查看', '老师开启公开预览后，就可以在这里查看作业、积分和考试。'],
    error: ['加载失败，请检查网络后刷新', '连接恢复后，可以重新获取班级数据。'],
  }[state];
  return html`<main class="workspace-status"><${Page} title="班级工作台">
    <div class="status-layout">
      <section class="status-panel" aria-live="polite">
        <div class="paper-stack" aria-hidden="true"><div class="paper-back"></div><div class="paper-front">
          <b></b><i></i><i></i><i></i><span><${Icon} d="m5 12 4 4 10-10" size=${25} /></span>
        </div></div>
        <div><h2>${title}</h2><p>${description}</p>
        ${!data && !loading && html`<button class="status-reload btn1" onClick=${reload}><${Icon} d=${I.refresh} size=${17} />重新加载</button>`}
        </div>
      </section>
      <${DesignPicker} prefs=${prefs} setPrefs=${setPrefs} />
    </div>
    ${store.editable && data && html`<${ClassesGroup} data=${data} cur=${null} store=${store} setPrefs=${setPrefs} />`}
    ${!loading && html`<${AccountSection} kit=${KIT} onChanged=${reload} openAccounts=${() => {}} />`}
    ${store.editable && data && html`<${CloudCard} store=${store} onHistory=${() => {}} />`}
    ${!loading && html`<${GuideEntry} showGuide=${showGuide} /><${About} onTripleTap=${onTripleTap} />`}
  </${Page}></main>`;
}

function App() {
  const [prefs, setPrefsState] = useState(loadPrefs);
  const setPrefs = (patch) => setPrefsState((p) => { const n = { ...p, ...patch }; try { localStorage.setItem(PREF_KEY, JSON.stringify(n)); } catch { /* 本机偏好 */ } return n; });
  return html`<${NativeMaterial} active=${prefs.design === 'native'}><${Workspace} prefs=${prefs} setPrefs=${setPrefs} /></${NativeMaterial}>`;
}

function registrationFeedback(prefs, complete) {
  try { if (prefs.haptic) navigator.vibrate?.(complete ? [35,55,35] : 25); } catch { /* 浏览器不支持振动 */ }
  if (prefs.sound && window.AudioContext) {
    try {
      const audio = new AudioContext();
      const osc = audio.createOscillator(), gain = audio.createGain();
      osc.frequency.value = complete ? 1046 : 740;
      gain.gain.setValueAtTime(.055,audio.currentTime);
      gain.gain.exponentialRampToValueAtTime(.001,audio.currentTime + .14);
      osc.connect(gain).connect(audio.destination);
      osc.onended = () => audio.close();
      osc.start(); osc.stop(audio.currentTime + .15);
    } catch { /* 浏览器阻止播放时不影响登记 */ }
  }
  if (!complete) return;
  if (prefs.confetti && !matchMedia('(prefers-reduced-motion: reduce)').matches && Element.prototype.animate) {
    const layer = document.createElement('div');
    layer.className = 'complete-confetti'; layer.ariaHidden = 'true'; document.body.append(layer);
    for (let i=0; i<44; i++) {
      const dot = document.createElement('i');
      dot.style.left = Math.random() * 100 + '%';
      dot.style.backgroundColor = ['#28b6d1','#f9b436','#ff7678','#8876fc','#46c885'][i%5];
      layer.append(dot);
      dot.animate([{ transform:'translateY(-4vh)' },{ transform:`translate(${Math.random()*160-80}px,105vh) rotate(${360+Math.random()*720}deg)` }],
        { duration:1100+Math.random()*850, delay:Math.random()*400, easing:'ease-in' });
    }
    setTimeout(() => layer.remove(),2500);
  }
}

function Workspace({ prefs, setPrefs }) {
  const store = useStore();
  useDraftScheduler(store);
  const { data, status } = store; const reload = store.reload;
  const [tab, setTab] = useState('home');
  const [guide, setGuide] = useState(() => { try { return localStorage.getItem(GUIDE_KEY) !== '1' ? 'auto' : null; } catch { return null; } });
  const phase = useRef('idle');
  const account = useAccount();
  const onTripleTap = () => {
    if (account.session || guide === 'manual') return;
    phase.current = account.unlocked ? 'idle' : 'armed';
    if (account.unlocked) setLoginUnlocked(false);
  };
  const showGuide = () => setGuide('manual');
  const doneGuide = (step, finished) => {
    try { localStorage.setItem(GUIDE_KEY, '1'); } catch { /* 本机 */ }
    setGuide(null);
    const manual = guide === 'manual' && !account.session;
    if (manual && phase.current === 'replay' && finished) {
      setLoginUnlocked(true);
      requestAnimationFrame(() => document.querySelector('.acct')?.scrollIntoView({ block: 'center' }));
    }
    phase.current = manual && phase.current === 'armed' && step === 4 && !finished ? 'replay' : 'idle';
  };
  const [stack, setStack] = useState([]);
  const pos = useRef(new Map());
  const top = stack[stack.length - 1];
  const key = top ? `${top.view}:${top.id || ''}:${stack.length}` : tab;

  useLayoutEffect(() => {
    const root = document.documentElement;
    const [accent, accent2] = PALETTES[prefs.theme] || PALETTES.indigo;
    const liquid = prefs.design === 'liquid';
    const native = prefs.design === 'native';
    const glass = liquid && prefs.glass;
    const nativeSheet = document.getElementById('native-liquidui-style');
    if (nativeSheet) nativeSheet.media = native ? 'all' : 'not all';
    root.dataset.design = prefs.design;
    root.dataset.corners = String(prefs.shape);
    root.classList.toggle('compact', !!prefs.compact);
    root.dataset.palette = prefs.theme;
    root.dataset.material = native ? 'liquid-glass' : glass ? 'glass' : 'solid';
    if (liquid) root.dataset.shape = 'round';
    else delete root.dataset.shape;
    root.classList.toggle('motion', !!prefs.animations);
    root.classList.toggle('glass', !!glass);
    root.style.setProperty('--accent-seed', accent);
    root.style.setProperty('--accent2-seed', accent2);

    const media = window.matchMedia('(prefers-color-scheme: dark)');
    const applyScheme = () => {
      const dark = prefs.dark === 2 || (prefs.dark === 0 && media.matches);
      root.dataset.theme = dark ? 'dark' : 'light';
      document.querySelector('meta[name=theme-color]')?.setAttribute('content', getComputedStyle(root).backgroundColor);
    };
    applyScheme();
    if (prefs.dark === 0) {
      media.addEventListener('change', applyScheme);
      return () => media.removeEventListener('change', applyScheme);
    }
  }, [prefs.design, prefs.theme, prefs.dark, prefs.animations, prefs.glass, prefs.shape, prefs.compact]);

  // 浏览器返回键 = 返回上一页
  useEffect(() => {
    const f = () => setStack((s) => s.slice(0, -1));
    window.addEventListener('popstate', f);
    return () => window.removeEventListener('popstate', f);
  }, []);
  // 浏览器手势已禁用（js/gestures.js）：左边缘右滑由页面自己返回上一页
  const depth = useRef(0); depth.current = stack.length;
  useEffect(() => { installGestureGuard({ onEdgeBack: () => { if (depth.current > 0) history.back(); } }); }, []);
  const open = (r) => { pos.current.set(key, window.scrollY); history.pushState({ d: stack.length + 1 }, ''); setStack((s) => [...s, r]); };
  const back = () => history.back();
  useLayoutEffect(() => { window.scrollTo(0, pos.current.get(key) || 0); }, [key]);

  const overlays = html`<${Toast} toast=${store.toast} onUndo=${store.doUndo} />
    ${store.editable && store.sync.conflict && html`<${ConflictSheet} onPick=${store.resolve} />`}`;
  const c = data && (data.classes.find((x) => x.id === prefs.classId) || data.classes.find((x) => x.id === data.currentClassId) || data.classes[0]);
  if (!c) return html`<div class="app"><${Masthead} prefs=${prefs} setPrefs=${setPrefs} />
    <${WorkspaceStatus} store=${store} prefs=${prefs} setPrefs=${setPrefs} showGuide=${showGuide} onTripleTap=${onTripleTap} />
    ${guide === 'manual' && html`<${Guide} onDone=${doneGuide} />`}${overlays}</div>`;
  const rules = data.settings.rules;
  const changeClass = (f, msg) => {
    let registered = false, complete = false;
    const ok = store.update((d) => O.onClass(d, c.id, (before) => {
      const after = f(before);
      if (before.assignments !== after.assignments) {
        const originals = new Map(before.assignments.map((a) => [a.id,a]));
        for (const a of after.assignments) {
          const prev = originals.get(a.id);
          if (!prev || prev.statuses === a.statuses) continue;
          registered = true;
          const result = summary(after,a);
          if (result.expected > 0 && result.handedIn === result.expected && summary(before,prev).rate < 1) complete = true;
        }
      }
      return after;
    }), { msg });
    if (ok && registered) registrationFeedback(prefs, complete);
    return ok;
  };
  const ed = store.editable ? { cls: changeClass, update: store.update, say: store.say, runSync: store.runSync } : null;
  const props = { kit: KIT, c, data, rules, open, back, prefs, setPrefs, ed };
  let body;
  if (top) {
    const teacherViews = { drafts:DraftList, draft:DraftView, seats:SeatPage, voice:RegisterPage, photo:RegisterPage, spine:RegisterPage,
      count:CountPage, paper:CountPage, 'exam-import':ImportPage, 'table-import':ImportPage, batch:BatchPage, draw:DrawPage,
      intensity:IntensityPage, options:PreferencesPage, monthly:PreferencesPage, recognition:PreferencesPage, backups:PreferencesPage };
    const V = { ...(ed ? teacherViews : {}), export:OutputPage, notice:OutputPage, personal:PersonalPage, ledger:LedgerPage, settlement:SettlementPage, assign: AssignView, student: StudentView, group: GroupView, exam: ExamView, 'exam-report': ExamReportPage, grading: GradingView, exams: ExamList, stock: StockView, gstock: GroupStockView, accounts: AccountsView }[top.view];
    body = V ? h(V, { ...props, view:top.view, id: top.id, metric: top.metric }) : html`<${Page} title="当前无法访问" onBack=${back} />`;
  } else if (tab === 'home') body = h(Home, props);
  else if (tab === 'roster') body = h(Roster, props);
  else if (tab === 'scores') body = h(Scores, props);
  else if (tab === 'stats') body = h(Stats, { ...props, goSettings: () => { pos.current.set(key, window.scrollY); setTab('settings'); } });
  else body = h(Settings, { prefs, setPrefs, status, reload, open, showGuide, onTripleTap, store, data, c });
  return html`<div class="app">
    <${Masthead} prefs=${prefs} setPrefs=${setPrefs}>
    ${!top && html`<${MainNav} tab=${tab} onChange=${(k) => { pos.current.set(key, window.scrollY); setTab(k); }} />`}
    </${Masthead}>
    <main key=${key} class=${top ? 'detail' : 'tabpage'}>${body}</main>
    ${guide && html`<${Guide} onDone=${doneGuide} />`}
    ${overlays}
  </div>`;
}

render(html`<${App} />`, document.getElementById('app'));
if ('serviceWorker' in navigator) navigator.serviceWorker.register('./sw.js').catch(() => {});
