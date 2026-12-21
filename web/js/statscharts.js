// 统计页（考试栏目、作业评分）的图表：与安卓、Windows 的 StatsCharts.kt 一一对应。数值一律为 0–100 的百分数。
import { h } from '../vendor/preact.module.js';
import { useState } from '../vendor/hooks.module.js';
import htm from '../vendor/htm.module.js';
import { difficultyText, discriminationText } from './analytics.js';

const html = htm.bind(h);
const GOOD = '#169b68'; const BLUE = '#3482ff'; const TEAL = '#14a3b8'; const WARN = '#e8792c'; const BAD = '#e5384d'; const GRAY = '#9aa4b2';
const forPct = (p) => (p >= 85 ? GOOD : p >= 75 ? BLUE : p >= 60 ? TEAL : p >= 40 ? WARN : BAD);
const p0 = (v) => (v == null || !Number.isFinite(v) ? '—' : `${Math.round(v)}%`);
const md = (t) => { const d = new Date(t); return `${d.getMonth() + 1}/${d.getDate()}`; };
const clamp = (v) => Math.max(0, Math.min(100, v));

const Legend = ({ items }) => html`<div class="ea-legend">${items.map(([c, t]) => html`<span key=${t}><i style=${{ background: c }}></i>${t}</span>`)}</div>`;
const Readout = ({ children }) => html`<div class="ea-readout" role="status">${children}</div>`;
const Title = ({ children }) => html`<div class="ea-sub">${children}</div>`;

// ———————————————————— 通用图表 ————————————————————

/** 多条折线；series: [{ name, color, values, dashed }]，values 可含 null */
export function MultiLine({ labels, series, readout, guide = 60, onOpen, label = '走势' }) {
  const n = labels.length;
  const [sel, setSel] = useState(n - 1);
  if (n < 2) return null;
  const s = Math.min(sel, n - 1);
  const W = 320; const H = 150; const P = 6;
  const x = (i) => P + (W - 2 * P) * i / (n - 1); const y = (v) => H - clamp(v) / 100 * H;
  const path = (vals) => { let d = ''; let open = false; vals.forEach((v, i) => { if (v == null) { open = false; return; } d += `${open ? 'L' : 'M'}${x(i).toFixed(1)},${y(v).toFixed(1)}`; open = true; }); return d; };
  return html`<div>
    <${Readout}>${readout(s)}${onOpen && html`<button class="link" onClick=${() => onOpen(s)}>打开</button>`}</${Readout}>
    <div class="ea-scatter"><div class="ea-yax"><span>100%</span><span>50%</span><span>0</span></div>
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H}`} role="img" aria-label=${label}>
      ${[0, 50, 100].map((g) => html`<line key=${g} x1="0" x2=${W} y1=${y(g)} y2=${y(g)} stroke="var(--line)" />`)}
      ${guide != null && html`<line x1="0" x2=${W} y1=${y(guide)} y2=${y(guide)} stroke=${WARN} stroke-opacity="0.5" stroke-dasharray="3 4" />`}
      <line x1=${x(s)} x2=${x(s)} y1="0" y2=${H} stroke="var(--fg)" stroke-opacity="0.25" />
      ${series.map((se) => html`<path key=${se.name} d=${path(se.values)} fill="none" stroke=${se.color} stroke-width="2" stroke-linejoin="round" stroke-dasharray=${se.dashed ? '6 4' : null} />`)}
      ${labels.map((l, i) => html`<g key=${i} class="tap" onClick=${() => setSel(i)}><rect x=${x(i) - W / n / 2} y="0" width=${W / n} height=${H} fill="transparent" />
        ${series.map((se) => se.values[i] != null && html`<circle key=${se.name} cx=${x(i)} cy=${y(se.values[i])} r=${i === s ? 5 : 3} fill=${se.color} stroke="var(--card)" stroke-width="1.5" />`)}</g>`)}
    </svg></div>
    <div class="ea-xax"><span>${labels[0]}</span><span>${labels[n - 1]}</span></div>
    <${Legend} items=${[...series.map((se) => [se.color, se.name + (se.dashed ? '（虚线）' : '')]), ...(guide != null ? [[WARN, `${guide}% 线`]] : [])]} />
  </div>`;
}

/** 百分比堆叠柱：cols: [{ label, parts(从上到下，0–100), detail, id }] */
export function StackColumns({ cols, colors, legend, hint, onOpen, label = '构成' }) {
  const [sel, setSel] = useState(null);
  if (!cols.length) return null;
  const n = cols.length; const W = 320; const H = 120; const gap = n > 10 ? 3 : 6; const bw = (W - gap * (n - 1)) / n;
  const cur = sel != null && sel < n ? cols[sel] : null;
  return html`<div>
    <${Readout}>${cur ? cur.detail : hint}${cur && cur.id && onOpen && html`<button class="link" onClick=${() => onOpen(cur.id)}>打开</button>`}</${Readout}>
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H}`} role="img" aria-label=${label}>
      ${cols.map((c, i) => { const bx = i * (bw + gap); let y0 = 0; const op = sel == null || sel === i ? 1 : 0.45;
        return html`<g key=${i} class="tap" onClick=${() => setSel(i)}><title>${c.detail}</title>
          <rect x=${bx} y="0" width=${bw} height=${H} rx="3" fill="var(--track)" />
          ${c.parts.map((v, k) => { if (v <= 0.05) return null; const hh = v / 100 * H; const el = html`<rect key=${k} x=${bx} y=${y0} width=${bw} height=${hh} fill=${colors[k]} fill-opacity=${op} />`; y0 += hh; return el; })}</g>`; })}
    </svg>
    <div class="ea-xlabels">${cols.map((c, i) => html`<span key=${i} class=${i === sel ? 'on' : ''}>${c.label}</span>`)}</div>
    <${Legend} items=${legend.map((t, i) => [colors[i], t])} />
  </div>`;
}

/** 按 10 个百分点分档的直方图；values: [[姓名, 0–100]] */
export function PctHistogram({ values, hint, marker }) {
  const [sel, setSel] = useState(null);
  if (!values.length) return null;
  const bin = (v) => Math.max(0, Math.min(9, Math.floor(v / 10)));
  const counts = Array(10).fill(0); values.forEach(([, v]) => { counts[bin(v)]++; });
  const max = Math.max(1, ...counts); const W = 320; const H = 110; const gap = 4; const bw = (W - gap * 9) / 10;
  const names = sel == null ? [] : values.filter(([, v]) => bin(v) === sel).sort((a, b) => b[1] - a[1]).map(([nm]) => nm);
  return html`<div>
    <${Readout}>${sel == null ? hint : `${sel * 10}–${sel * 10 + 10}%：${counts[sel]} 人${names.length ? `（${names.slice(0, 10).join('、')}${names.length > 10 ? ' 等' : ''}）` : ''}`}</${Readout}>
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H + 14}`} role="img" aria-label=${'分布：' + counts.map((c, i) => `${i * 10}–${i * 10 + 10}% ${c} 人`).join('，')}>
      ${counts.map((c, i) => { const hh = c ? Math.max(3, (H - 16) * c / max) : 1; const bx = i * (bw + gap);
        return html`<g key=${i} class="tap" onClick=${() => setSel(sel === i ? null : i)}><rect x=${bx} y="0" width=${bw} height=${H} fill="transparent" />
          <rect x=${bx} y=${H - hh} width=${bw} height=${hh} rx="3" fill=${c ? forPct(i * 10 + 5) : 'var(--track)'} opacity=${sel == null || sel === i ? 1 : 0.35} />
          ${c > 0 && html`<text x=${bx + bw / 2} y=${H - hh - 4} text-anchor="middle" class="ea-t">${c}</text>`}
          <text x=${bx} y=${H + 12} class="ea-t">${i * 10}</text></g>`; })}
      ${marker != null && html`<line x1=${clamp(marker) / 100 * W} x2=${clamp(marker) / 100 * W} y1="0" y2=${H} stroke="var(--fg)" stroke-width="1.5" stroke-dasharray="5 4" />`}
    </svg>
  </div>`;
}

/** 按人数分段的横条；parts: [[标签, 人数, 颜色]] */
export function ShareBar({ parts }) {
  const total = parts.reduce((t, p) => t + p[1], 0);
  if (!total) return null;
  return html`<div>
    <div class="ea-stack" role="img" aria-label=${parts.map(([l, n]) => `${l} ${n} 人`).join('，')}>${parts.map(([l, n, c]) => n > 0 && html`<i key=${l} style=${{ flex: n / total, background: c }}>${n * 8 >= total ? n : ''}</i>`)}</div>
    <${Legend} items=${parts.map(([l, n, c]) => [c, `${l} ${n} 人 · ${p0(n / total * 100)}`])} />
  </div>`;
}

/** 左右发散条：正数向右（绿），负数向左（红）；items: [{ label, value, id }] */
export function Diverging({ items, unit = '', onOpen }) {
  if (!items.length) return null;
  const max = Math.max(1, ...items.map((x) => Math.abs(x.value)));
  return html`<div class="st-div">${items.map((x) => html`<div key=${x.id || x.label} class=${'st-div-row' + (onOpen && x.id ? ' tap' : '')} onClick=${onOpen && x.id ? () => onOpen(x.id) : null}>
    <span title=${x.label}>${x.label}</span>
    <i><em class="neg">${x.value < 0 && html`<u style=${{ width: `${-x.value / max * 100}%` }}></u>`}</em><em class="pos">${x.value > 0 && html`<u style=${{ width: `${x.value / max * 100}%` }}></u>`}</em></i>
    <b style=${{ color: x.value > 0 ? GOOD : x.value < 0 ? BAD : null }}>${x.value > 0 ? '↑' : x.value < 0 ? '↓' : ''}${Math.abs(x.value)}${unit}</b></div>`)}</div>`;
}

const qColor = (d) => (d >= 0.4 ? GOOD : d >= 0.3 ? BLUE : d >= 0.2 ? GRAY : WARN);
/** 试卷质量地图：横轴平均得分率（0–100），纵轴区分度；points: [{ label, difficulty, discrimination, id }] */
export function QualityMap({ points, onOpen }) {
  const [sel, setSel] = useState(points.length - 1);
  if (!points.length) return null;
  const s = points[Math.min(sel, points.length - 1)];
  const top = Math.max(0.6, ...points.map((p) => p.discrimination + 0.05)); const bottom = Math.min(0, ...points.map((p) => p.discrimination - 0.05));
  const W = 320; const H = 170;
  const x = (v) => clamp(v) / 100 * W; const y = (v) => (top - v) / (top - bottom) * H;
  const zones = [[top, 0.4, GOOD], [0.4, 0.3, BLUE], [0.3, 0.2, GRAY], [0.2, bottom, WARN]];
  return html`<div>
    <${Readout}>${s.label}：平均得分率 ${p0(s.difficulty)}（${difficultyText(s.difficulty / 100)}），区分度 ${s.discrimination.toFixed(2)}（${discriminationText(s.discrimination)}）${s.id && onOpen && html`<button class="link" onClick=${() => onOpen(s.id)}>打开</button>`}</${Readout}>
    <div class="ea-scatter"><div class="ea-yax"><span>${top.toFixed(1)}</span><span>${((top + bottom) / 2).toFixed(1)}</span><span>${bottom.toFixed(1)}</span></div>
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H}`} role="img" aria-label="各场考试的难度与区分度">
      ${zones.map(([hi, lo, c]) => hi > lo && html`<rect key=${c} x="0" y=${y(hi)} width=${W} height=${y(lo) - y(hi)} fill=${c} fill-opacity="0.08" />`)}
      ${[40, 60, 80].map((g) => html`<line key=${g} x1=${x(g)} x2=${x(g)} y1="0" y2=${H} stroke="var(--line)" stroke-dasharray="3 4" />`)}
      ${points.length > 1 && html`<path d=${points.map((p, i) => `${i ? 'L' : 'M'}${x(p.difficulty).toFixed(1)},${y(p.discrimination).toFixed(1)}`).join(' ')} fill="none" stroke="var(--accent)" stroke-opacity="0.25" />`}
      ${points.map((p, i) => html`<circle key=${i} class="tap" cx=${x(p.difficulty)} cy=${y(p.discrimination)} r=${p === s ? 6 : 4.5} fill=${qColor(p.discrimination)} stroke=${p === s ? 'var(--fg)' : 'none'} stroke-width="1.5" onClick=${() => setSel(i)}><title>${p.label}</title></circle>`)}
    </svg></div>
    <div class="ea-xax"><span>0</span><span>平均得分率（越靠右越容易）</span><span>100%</span></div>
    <${Legend} items=${[[GOOD, '区分度很好 ≥0.4'], [BLUE, '良好 0.3–0.4'], [GRAY, '一般 0.2–0.3'], [WARN, '偏低 <0.2']]} />
  </div>`;
}

// ———————————————————— 统计页的考试图表 ————————————————————

const EXAM_COLORS = [GOOD, BLUE, TEAL, WARN, BAD];
const EXAM_LEGEND = ['优秀 ≥85%', '良好 75–85%', '及格 60–75%', '不及格 40–60%', '低分 <40%'];
const examName = (e) => `${e.subject || ''} ${e.title}`.trim();

export function ExamRatesTrend({ r, open }) {
  const ex = r.exams.slice(-16);
  if (ex.length < 2) return null;
  const st = ex.map((e) => r.stats[e.id]);
  const avg = ex.map((e, i) => (e.fullScore > 0 ? st[i].avg / e.fullScore * 100 : null));
  return html`<${MultiLine} labels=${ex.map((e) => md(e.date))} label="各场平均得分率、及格率与优秀率走势"
    series=${[{ name: '平均得分率', color: 'var(--accent)', values: avg }, { name: '及格率', color: GOOD, values: st.map((s) => s.passRate * 100), dashed: true }, { name: '优秀率', color: TEAL, values: st.map((s) => s.excellentRate * 100), dashed: true }]}
    readout=${(i) => `${md(ex[i].date)} ${examName(ex[i])}：平均 ${p0(avg[i])}，及格 ${p0(st[i].passRate * 100)}，优秀 ${p0(st[i].excellentRate * 100)}，${st[i].count} 人`}
    onOpen=${(i) => open({ view: 'exam', id: ex[i].id })} />`;
}

export function ExamMix({ r, open }) {
  const ex = r.exams.slice(-16);
  const cols = ex.map((e) => {
    const s = r.stats[e.id];
    const parts = [s.excellentRate, s.goodRate - s.excellentRate, s.passRate - s.goodRate, 1 - s.passRate - s.lowRate, s.lowRate].map((v) => Math.max(0, v * 100));
    return { label: md(e.date), parts, id: e.id, detail: `${examName(e)}（${s.count} 人）：` + EXAM_LEGEND.map((l, k) => `${l.split(' ')[0]} ${p0(parts[k])}`).join('，') };
  });
  return html`<${StackColumns} cols=${cols} colors=${EXAM_COLORS} legend=${EXAM_LEGEND} label="各场成绩构成" hint="每根柱是一场考试，从上到下为优秀到低分的占比，点按查看" onOpen=${(id) => open({ view: 'exam', id })} />`;
}

export function ExamQuality({ r, open }) {
  return html`<${QualityMap} points=${r.quality.slice(-16).map((q) => ({ label: `${md(q.exam.date)} ${examName(q.exam)}`, difficulty: q.difficulty * 100, discrimination: q.discrimination, id: q.exam.id }))} onOpen=${(id) => open({ view: 'exam', id })} />`;
}

export function ExamSpread({ r }) {
  const v = r.students.filter((s) => s.avgPct != null).map((s) => [s.student.name, s.avgPct * 100]);
  if (!v.length) return null;
  const mean = v.reduce((t, x) => t + x[1], 0) / v.length;
  const std = r.students.map((s) => s.stdPct).filter((x) => x != null);
  return html`<div class="ea-pad">
    <${PctHistogram} values=${v} marker=${mean} hint=${`每位同学各场平均得分率的分布（虚线为全班平均 ${p0(mean)}），点按查看名单`} />
    ${std.length > 0 && html`<${Title}>成绩稳定性（各场得分率的波动）</${Title}><${ShareBar} parts=${[['稳定 <6', std.filter((x) => x < 0.06).length, GOOD], ['一般 6–12', std.filter((x) => x >= 0.06 && x < 0.12).length, BLUE], ['波动大 ≥12', std.filter((x) => x >= 0.12).length, WARN]]} />`}
  </div>`;
}

export function ExamRankShifts({ r, open }) {
  const items = [...r.improvers, ...r.decliners].filter((x) => x.rankChange).sort((a, b) => b.rankChange - a.rankChange)
    .map((x) => ({ label: x.student.name, value: x.rankChange, id: x.student.id }));
  return html`<${Diverging} items=${items} unit=" 名" onOpen=${(id) => open({ view: 'student', id })} />`;
}

// ———————————————————— 作业评分图表 ————————————————————

const GRADE_COLORS = [GOOD, BLUE, WARN, BAD];
const GRADE_LEGEND = ['全部完成', '80–100%', '60–80%', '不足 60%'];
export const gradeMix = (s) => [s.fullRate, s.highRate - s.fullRate, s.passRate - s.highRate, s.lowRate].map((v) => Math.max(0, v * 100));

export function GradeMix({ st }) {
  if (!st.count) return null;
  const counts = [st.fullRate, st.highRate - st.fullRate, st.passRate - st.highRate, st.lowRate].map((v) => Math.max(0, Math.round(v * st.count)));
  return html`<${ShareBar} parts=${GRADE_LEGEND.map((l, i) => [l, counts[i], GRADE_COLORS[i]])} />`;
}

export function GradeCharts({ g, open }) {
  const list = g.assignments.slice(-16);
  if (!list.length) return null;
  const v = g.students.map((x) => [x.student.name, x.avg]);
  return html`<div class="ea-pad">
    ${list.length >= 2 && html`<div class="ea-sub first">完成度走势</div><${MultiLine} labels=${list.map((x) => md(x.a.createdAt))} guide=${null} label="作业完成度走势"
      series=${[{ name: '平均完成度', color: 'var(--accent)', values: list.map((x) => x.stat.avg) }, { name: '全部完成比例', color: GOOD, values: list.map((x) => x.stat.fullRate * 100), dashed: true }, { name: '不足 60% 比例', color: BAD, values: list.map((x) => x.stat.lowRate * 100), dashed: true }]}
      readout=${(i) => { const { a, stat: s } = list[i]; return `${md(a.createdAt)}「${a.title}」：平均 ${p0(s.avg)}，全部完成 ${p0(s.fullRate * 100)}，不足 60% ${p0(s.lowRate * 100)}，${s.count} 人`; }}
      onOpen=${(i) => open({ view: 'grading', id: list[i].a.id })} />`}
    <${Title}>每次完成度构成</${Title}>
    <${StackColumns} cols=${list.map(({ a, stat: s }) => { const m = gradeMix(s); return { label: md(a.createdAt), parts: m, id: a.id, detail: `「${a.title}」（${s.count} 人）：` + GRADE_LEGEND.map((l, k) => `${l} ${p0(m[k])}`).join('，') }; })}
      colors=${GRADE_COLORS} legend=${GRADE_LEGEND} label="每次作业的完成度构成" hint="每根柱是一次作业，点按查看构成" onOpen=${(id) => open({ view: 'grading', id })} />
    ${v.length >= 2 && html`<${Title}>同学平均完成度分布</${Title}><${PctHistogram} values=${v} marker=${g.avg} hint="每位同学所有评分作业的平均完成度，点按查看名单" />`}
  </div>`;
}
