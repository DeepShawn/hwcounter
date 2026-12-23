// 考试分析页面：总览 → 主要发现 → 分布 → 试卷质量 → 同科对比 → 走势 → 小组 → 作业 → 个人发挥 → 关注名单 → 明细
import { h } from '../vendor/preact.module.js';
import { useMemo, useState } from '../vendor/hooks.module.js';
import htm from '../vendor/htm.module.js';
import { examAnalysis, analysisTables, analysisHtml, watchOf, WATCH, LEVELS, STEADY, BAND_LABELS, SHIFTS, bandOf, shiftOf, num, pct, pts, coef } from './examanalysis.js';
import { workbook, saveFile, printHtml, safeName } from './documents.js';
import { fmtDay } from './analytics.js';

const html = htm.bind(h);

const GOOD = '#169b68'; const BLUE = '#3482ff'; const TEAL = '#14a3b8'; const WARN = '#e8792c'; const BAD = '#e5384d'; const GRAY = '#9aa4b2';
const BAND = [GOOD, BLUE, TEAL, WARN, BAD];
const forPct = (p) => (p >= 85 ? GOOD : p >= 75 ? BLUE : p >= 60 ? TEAL : p >= 40 ? WARN : BAD);
const deltaColor = (x) => (x == null ? GRAY : x >= 0.5 ? GOOD : x <= -0.5 ? BAD : GRAY);
const TONE = { GOOD, WARN, INFO: 'var(--accent)' };

const Legend = ({ items }) => html`<div class="ea-legend">${items.filter(Boolean).map(([c, t]) => html`<span key=${t}><i style=${{ background: c }}></i>${t}</span>`)}</div>`;
const Note = ({ children }) => html`<p class="ea-note">${children}</p>`;
const Readout = ({ children }) => html`<div class="ea-readout" role="status">${children}</div>`;

function Kpi({ label, value, note, color }) {
  return html`<div class="ea-kpi"><b style=${color ? { color } : null}>${value}</b><span>${label}</span>${note && html`<small>${note}</small>`}</div>`;
}

function Overview({ a }) {
  const s = a.summary; const p = a.participation; const c = a.compare;
  const d = s.pct != null && c?.prevPct != null ? s.pct - c.prevPct : null;
  const parts = [[p.scored, BLUE, '有效成绩'], [p.absent, WARN, '缺考'], [p.missing, GRAY, '未录入'], [p.invalid, BAD, '成绩异常']].filter((x) => x[0] > 0);
  const total = parts.reduce((t, x) => t + x[0], 0) || 1;
  return html`<div class="ea-pad">
    <div class="ea-kpis">
      <${Kpi} label="平均分" value=${num(s.avg)} note=${`得分率 ${pct(s.pct)}`} />
      <${Kpi} label="中位数" value=${num(s.median)} note=${`Q1 ${num(s.q1)} · Q3 ${num(s.q3)}`} />
      <${Kpi} label="最高" value=${num(s.max)} color=${GOOD} note=${s.fullMarks ? `满分 ${s.fullMarks} 人` : ''} />
      <${Kpi} label="最低" value=${num(s.min)} color=${BAD} note=${`极差 ${num(s.range)}`} />
      <${Kpi} label="及格率" value=${pct(s.passRate)} note=${`良好率 ${pct(s.goodRate)}`} />
      <${Kpi} label="优秀率" value=${pct(s.excellentRate)} note=${`低分率 ${pct(s.lowRate)}`} />
      <${Kpi} label="标准差" value=${num(s.std)} note=${s.cv != null ? `变异系数 ${pct(s.cv)}` : ''} />
      <${Kpi} label="较上次" value=${d == null ? '—' : pts(d)} color=${d == null ? null : deltaColor(d)} note=${d == null ? '' : '全班平均得分率'} />
    </div>
    <div class="ea-stack thin" role="img" aria-label=${parts.map((x) => `${x[2]} ${x[0]}`).join('，')}>${parts.map(([n, col]) => html`<i style=${{ flex: n / total, background: col }}></i>`)}</div>
    <${Legend} items=${parts.map(([n, col, t]) => [col, `${t} ${n}`])} />
    <${Note}>名单 ${p.roster} 人${p.outside ? ` · 名单外记录 ${p.outside} 条未计入` : ''}${p.conflicts ? ` · ${p.conflicts} 人同时有成绩和缺考，按缺考统计` : ''}</${Note}>
  </div>`;
}

const Findings = ({ items }) => html`<div class="an-ins">${items.map((f, i) => html`<div key=${i}><i style=${{ background: TONE[f.tone] }}></i><span>${f.text}</span></div>`)}</div>`;

function Histogram({ a }) {
  const [sel, setSel] = useState(null);
  const bins = a.bins; const n = a.summary.count;
  const max = Math.max(1, ...bins.map((b) => b.count));
  const W = 320; const H = 140; const top = 16; const gap = 4; const bw = (W - gap * 9) / 10;
  const x = (p) => Math.max(0, Math.min(100, p)) / 100 * W;
  const med = a.summary.median != null && a.full ? a.summary.median / a.full * 100 : null;
  const b = sel == null ? null : bins[sel];
  return html`<div>
    <${Readout}>${b ? `${b.label}（${num(b.rawLo)}–${num(b.rawHi)} 分）：${b.count} 人，占 ${pct(n ? b.count / n * 100 : null)}` : `点按柱子查看人数。虚线为平均 ${pct(a.summary.pct)}，点线为中位数 ${pct(med)}`}</${Readout}>
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H + 14}`} role="img" aria-label="分数段直方图">
      ${bins.map((bin, i) => {
        const h = bin.count ? Math.max(3, (H - top) * bin.count / max) : 1; const bx = i * (bw + gap);
        return html`<g key=${i} class="tap" onClick=${() => setSel(sel === i ? null : i)}>
          <rect x=${bx} y=${0} width=${bw} height=${H} fill="transparent" />
          <rect x=${bx} y=${H - h} width=${bw} height=${h} rx="3" fill=${bin.count ? forPct(bin.lo + 5) : 'var(--track)'} opacity=${sel == null || sel === i ? 1 : 0.35}><title>${bin.label}：${bin.count} 人</title></rect>
          ${bin.count > 0 && html`<text x=${bx + bw / 2} y=${H - h - 4} text-anchor="middle" class="ea-t">${bin.count}</text>`}
          <text x=${bx} y=${H + 12} class="ea-t">${bin.lo}</text></g>`;
      })}
      ${a.summary.pct != null && html`<line x1=${x(a.summary.pct)} x2=${x(a.summary.pct)} y1="0" y2=${H} stroke="var(--fg)" stroke-width="1.5" stroke-dasharray="5 4" />`}
      ${med != null && html`<line x1=${x(med)} x2=${x(med)} y1="0" y2=${H} stroke="var(--fg)" stroke-opacity="0.6" stroke-width="1.5" stroke-dasharray="1.5 4" />`}
    </svg>
    ${a.bonus > 0 && html`<${Note}>另有 ${a.bonus} 人超过满分（含加分）。</${Note}>`}
  </div>`;
}

function Bands({ a }) {
  const total = a.bands.reduce((t, b) => t + b.count, 0) || 1;
  return html`<div class="ea-block">
    <div class="ea-stack" role="img" aria-label=${a.bands.map((b) => `${b.label} ${b.count} 人`).join('，')}>${a.bands.map((b, i) => b.count > 0 && html`<i style=${{ flex: b.count / total, background: BAND[i] }}>${b.count * 8 >= total ? b.count : ''}</i>`)}</div>
    <${Legend} items=${a.bands.map((b, i) => [BAND[i], `${b.label} ${b.count} 人 · ${pct(b.rate)}`])} />
  </div>`;
}

function BoxPlot({ a }) {
  const s = a.summary; if (!s.count) return null;
  const topV = Math.max(a.full ?? s.max, s.max) || 1; const W = 320; const H = 48; const cy = H / 2;
  const x = (v) => v / topV * W;
  return html`<div class="ea-block">
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H}`} role="img" aria-label=${`箱线图：最低 ${num(s.min)}，Q1 ${num(s.q1)}，中位 ${num(s.median)}，Q3 ${num(s.q3)}，最高 ${num(s.max)}`}>
      <line x1="0" x2=${W} y1=${cy} y2=${cy} stroke="var(--line)" />
      ${a.full && html`<line x1=${x(a.full * 0.6)} x2=${x(a.full * 0.6)} y1="0" y2=${H} stroke=${WARN} stroke-dasharray="4 3" />`}
      <line x1=${x(s.min)} x2=${x(s.max)} y1=${cy} y2=${cy} stroke="var(--fg)" stroke-width="1.5" />
      ${[s.min, s.max].map((v) => html`<line x1=${x(v)} x2=${x(v)} y1=${cy - 8} y2=${cy + 8} stroke="var(--fg)" stroke-width="1.5" />`)}
      <rect x=${x(s.q1)} y=${cy - 13} width=${Math.max(2, x(s.q3) - x(s.q1))} height="26" rx="4" fill="var(--accent)" fill-opacity="0.22" stroke="var(--accent)" stroke-width="1.5" />
      <line x1=${x(s.median)} x2=${x(s.median)} y1=${cy - 13} y2=${cy + 13} stroke="var(--accent)" stroke-width="3" stroke-linecap="round" />
      <circle cx=${x(s.avg)} cy=${cy} r="5" fill=${WARN} />
    </svg>
    <div class="ea-five">${[['最低', s.min], ['Q1', s.q1], ['中位', s.median], ['Q3', s.q3], ['最高', s.max]].map(([k, v]) => html`<div><b>${num(v)}</b><span>${k}</span></div>`)}</div>
    <${Legend} items=${[['var(--accent)', `中间一半同学：${num(s.q1)}–${num(s.q3)} 分`], [WARN, `平均 ${num(s.avg)} 分 · 虚线为及格线`]]} />
    ${s.shapeText && html`<${Note}>分布形态：${s.shapeText}（偏度 ${coef(s.skew)}）</${Note}>`}
  </div>`;
}

function Meter({ label, value, max, zones, valueText, verdict }) {
  let last = 0;
  return html`<div class="ea-meter">
    <div class="ea-meter-h"><span>${label}</span><b>${valueText}</b>${verdict && html`<small>${verdict}</small>`}</div>
    <div class="ea-meter-bar">${zones.map(([end, c]) => { const w = (end - last) / max * 100; last = end; return html`<i style=${{ width: w + '%', background: c }}></i>`; })}
      ${value != null && html`<em style=${{ left: Math.max(0, Math.min(100, value / max * 100)) + '%' }}></em>`}</div>
  </div>`;
}

function PctBars({ rows, marker, onClick }) {
  return html`<div class="ea-bars">${rows.map(([label, v, color, tail], i) => html`<div key=${label} class=${'ea-bar' + (onClick ? ' tap' : '')} onClick=${onClick && (() => onClick(i))}>
    <span title=${label}>${label}</span><i><em style=${{ width: Math.max(1, Math.min(100, v)) + '%', background: color }}></em>${marker != null && html`<u style=${{ left: Math.max(0, Math.min(100, marker)) + '%' }}></u>`}</i><b>${tail}</b></div>`)}</div>`;
}

function Quality({ a }) {
  const s = a.summary;
  return html`<div class="ea-pad">
    <${Meter} label="难度系数 P（越大越容易）" value=${s.difficulty} max=${1} valueText=${coef(s.difficulty)} verdict=${s.difficultyText}
      zones=${[[0.55, BAD], [0.7, WARN], [0.85, GOOD], [1, BLUE]]} />
    ${s.discrimination != null ? html`<${Meter} label="区分度 D（前 27% 与后 27% 之差）" value=${s.discrimination} max=${0.6} valueText=${coef(s.discrimination)} verdict=${s.discriminationText}
      zones=${[[0.2, BAD], [0.3, WARN], [0.4, TEAL], [0.6, GOOD]]} />` : html`<${Note}>至少 4 份有效成绩才计算区分度。</${Note}>`}
    ${s.top27 != null && html`<${PctBars} rows=${[['高分组', s.top27, GOOD, pct(s.top27)], ['全班', s.pct ?? 0, 'var(--accent)', pct(s.pct)], ['低分组', s.bottom27, BAD, pct(s.bottom27)]]} />`}
    <${Note}>${'难度：≥0.85 偏易，0.7–0.85 适中，0.55–0.7 偏难，<0.55 很难。区分度：≥0.4 很好，0.3–0.4 良好，0.2–0.3 一般，<0.2 偏低。按本班成绩估计，仅供参考。'}</${Note}>
  </div>`;
}

function Scatter({ points, xLabel, yLabel, diagonal, hint, open, fit }) {
  const [sel, setSel] = useState(null);
  if (!points.length) return null;
  const lo = Math.min(90, Math.max(0, Math.floor(Math.min(...points.map((p) => Math.min(p.x, p.y))) / 10) * 10));
  const hi = Math.max(100, ...points.map((p) => Math.max(p.x, p.y)));
  const W = 300; const H = 220; const P = 6;
  const sx = (v) => P + (v - lo) / (hi - lo) * (W - 2 * P); const sy = (v) => H - P - (v - lo) / (hi - lo) * (H - 2 * P);
  const color = (p) => { if (!diagonal) return 'var(--accent)'; const d = p.y - p.x; return Math.abs(d) < STEADY ? GRAY : deltaColor(d); };
  const mid = (lo + hi) / 2;
  return html`<div class="ea-block">
    <${Readout}>${sel == null ? hint : points[sel].label}${sel != null && open && html` <button class="link" onClick=${() => open(points[sel].id)}>打开</button>`}</${Readout}>
    <div class="ea-scatter"><div class="ea-yax"><span>${num(hi)}</span><span>${num(mid)}</span><span>${num(lo)}</span></div>
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H}`} role="img" aria-label=${`${yLabel}与${xLabel}散点图，${points.length} 人`}>
      ${[lo, mid, hi].map((g) => html`<line x1=${P} x2=${W - P} y1=${sy(g)} y2=${sy(g)} stroke="var(--line)" /><line x1=${sx(g)} x2=${sx(g)} y1=${P} y2=${H - P} stroke="var(--line)" />`)}
      ${diagonal && html`<line x1=${sx(lo)} y1=${sy(lo)} x2=${sx(hi)} y2=${sy(hi)} stroke="var(--sub)" stroke-dasharray="5 4" />`}
      ${lo < 60 && html`<line x1=${P} x2=${W - P} y1=${sy(60)} y2=${sy(60)} stroke=${WARN} stroke-opacity="0.5" stroke-dasharray="3 4" />`}
      ${fit && (() => { const xs = points.map((p) => p.x); const x0 = Math.min(...xs); const x1 = Math.max(...xs); const f = (x) => Math.max(lo, Math.min(hi, fit[0] + fit[1] * x));
        return x1 > x0 ? html`<line class="ea-fit" x1=${sx(x0)} y1=${sy(f(x0))} x2=${sx(x1)} y2=${sy(f(x1))} stroke=${WARN} stroke-width="2" stroke-linecap="round" />` : null; })()}
      ${points.map((p, i) => html`<circle key=${p.id} class="tap" cx=${sx(p.x)} cy=${sy(p.y)} r=${sel === i ? 6 : 4.5} fill=${color(p)} fill-opacity=${sel == null || sel === i ? 0.85 : 0.35}
        stroke=${sel === i ? 'var(--fg)' : 'none'} stroke-width="1.5" onClick=${() => setSel(sel === i ? null : i)}><title>${p.label}</title></circle>`)}
    </svg></div>
    <div class="ea-xax"><span>${num(lo)}</span><span>${xLabel}</span><span>${num(hi)}</span></div>
    <${Note}>纵轴：${yLabel}</${Note}>
  </div>`;
}

function Matrix({ c }) {
  const max = Math.max(1, ...c.matrix.flat());
  return html`<div class="ea-block"><table class="ea-matrix"><thead><tr><th>前一场＼本场</th>${LEVELS.map((l) => html`<th>${l}</th>`)}</tr></thead>
    <tbody>${c.matrix.map((row, i) => html`<tr><th>${LEVELS[i]}</th>${row.map((n, j) => {
      const base = j < i ? GOOD : j > i ? BAD : BLUE;
      const op = n ? 0.15 + 0.6 * n / max : 0;
      return html`<td style=${n ? { background: `color-mix(in srgb, ${base} ${Math.round(op * 100)}%, transparent)`, color: op > 0.6 ? '#fff' : null } : null}>${n || '·'}</td>`;
    })}</tr>`)}</tbody></table>
    <${Note}>对角线为档位不变；左下为升档，右上为降档。档位：优秀 ≥85%，良好 ≥75%，及格 ≥60%。</${Note}></div>`;
}

const Tags = ({ title, items, color, open }) => items.length ? html`<div class="ea-tags"><div class="ea-tags-h">${title}</div><div>${items.map(([s, tag]) =>
  html`<button key=${s.id + tag} class="ea-tag" style=${{ background: `color-mix(in srgb, ${color} 13%, transparent)` }} onClick=${() => open(s.id)}>${s.name} · ${tag}</button>`)}</div></div>` : null;

function Compare({ a, open }) {
  const c = a.compare;
  if (!c || !c.moves.length) return html`<div class="ea-pad"><${Note}>${a.compareNote}</${Note}></div>`;
  const dp = c.passNow != null && c.passBefore != null ? c.passNow - c.passBefore : null;
  const total = c.up + c.flat + c.down || 1;
  const tag = (m) => pts(m.change) + (m.rankMove ? ` · 第${m.oldRank}→${m.newRank}名` : '');
  return html`<div class="ea-pad">
    <${Note}>对比「${c.exam.title}」（${fmtDay(c.exam.date)}），两场都有成绩 ${c.moves.length} 人</${Note}>
    <div class="ea-kpis">
      <${Kpi} label="平均得分率" value=${`${pct(c.beforeAvg)}→${pct(c.nowAvg)}`} color=${deltaColor(c.change)} note=${`${pts(c.change)} 个百分点`} />
      <${Kpi} label="及格率" value=${`${pct(c.passBefore)}→${pct(c.passNow)}`} color=${deltaColor(dp)} note=${`${pts(dp)} 个百分点`} />
      <${Kpi} label="升档 / 降档" value=${`${c.levelUp} / ${c.levelDown}`} note=${`不变 ${c.levelSame}`} />
      <${Kpi} label="名次稳定度" value=${coef(c.stability)} note="两场相关系数" />
    </div>
    <div class="ea-stack thin">${[[c.up, GOOD], [c.flat, GRAY], [c.down, BAD]].map(([n, col]) => n > 0 && html`<i style=${{ flex: n / total, background: col }}></i>`)}</div>
    <${Legend} items=${[[GOOD, `进步 ${c.up}`], [GRAY, `持平 ${c.flat}`], [BAD, `退步 ${c.down}`]]} />
    <${Note}>变化在 ±3 个百分点以内算持平。</${Note}>
    <div class="ea-sub">变化分布</div><${Shifts} c=${c} />
    <div class="ea-sub">两场得分率对照</div>
    <${Scatter} points=${c.moves.map((m) => ({ id: m.student.id, x: m.before, y: m.now, label: `${m.student.name}：${pct(m.before)} → ${pct(m.now)}（${pts(m.change)} 个百分点）` }))}
      xLabel="上一场得分率" yLabel="本场得分率" diagonal hint="每个点是一位同学：虚线上方为提高，下方为下降" open=${open} />
    <${Matrix} c=${c} />
    <${Tags} title="进步最多" items=${c.risers.map((m) => [m.student, tag(m)])} color=${GOOD} open=${open} />
    <${Tags} title="退步最多" items=${c.fallers.map((m) => [m.student, tag(m)])} color=${BAD} open=${open} />
    <${Tags} title="由不及格转为及格" items=${c.toPass.map((s) => [s, '过线'])} color=${GOOD} open=${open} />
    <${Tags} title="跌破及格线" items=${c.toFail.map((s) => [s, '掉线'])} color=${BAD} open=${open} />
  </div>`;
}

function Trend({ trend }) {
  const [sel, setSel] = useState(Math.max(0, trend.findIndex((t) => t.current)));
  const W = 320; const H = 160; const P = 8; const n = trend.length;
  const x = (i) => P + (W - 2 * P) * i / (n - 1); const y = (v) => H - Math.max(0, Math.min(100, v)) / 100 * H;
  const path = (k) => trend.map((t, i) => `${i ? 'L' : 'M'}${x(i).toFixed(1)},${y(t[k]).toFixed(1)}`).join(' ');
  const t = trend[sel];
  return html`<div class="ea-pad">
    <${Readout}>${t.exam.title}（${fmtDay(t.exam.date)}）：平均得分率 ${pct(t.pct)}，及格率 ${pct(t.passRate)}，${t.count} 人${t.current ? ' · 本场' : ''}</${Readout}>
    <div class="ea-scatter"><div class="ea-yax"><span>100%</span><span>50%</span><span>0</span></div>
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H}`} role="img" aria-label=${`近 ${n} 场同科考试的平均得分率走势`}>
      ${[0, 50, 100].map((g) => html`<line x1="0" x2=${W} y1=${y(g)} y2=${y(g)} stroke="var(--line)" />`)}
      <line x1="0" x2=${W} y1=${y(60)} y2=${y(60)} stroke=${WARN} stroke-opacity="0.5" stroke-dasharray="3 4" />
      <path d=${path('passRate')} fill="none" stroke=${GOOD} stroke-width="2" stroke-dasharray="6 4" />
      <path d=${path('pct')} fill="none" stroke="var(--accent)" stroke-width="2.2" stroke-linejoin="round" />
      <line x1=${x(sel)} x2=${x(sel)} y1="0" y2=${H} stroke="var(--accent)" stroke-opacity="0.3" />
      ${trend.map((p, i) => html`<g key=${p.exam.id} class="tap" onClick=${() => setSel(i)}>
        <rect x=${x(i) - 10} y="0" width="20" height=${H} fill="transparent" />
        <circle cx=${x(i)} cy=${y(p.passRate)} r=${p.current ? 5 : 3} fill=${GOOD} />
        <circle cx=${x(i)} cy=${y(p.pct)} r=${p.current ? 6 : 3.5} fill="var(--accent)" stroke="var(--bg)" stroke-width="2"><title>${p.exam.title}：${pct(p.pct)}</title></circle></g>`)}
    </svg></div>
    <div class="ea-xax"><span>${trend[0].exam.title}</span><span>${trend[n - 1].exam.title}</span></div>
    <${Legend} items=${[['var(--accent)', '平均得分率'], [GOOD, '及格率（虚线）'], [WARN, '60% 线']]} />
  </div>`;
}

function Groups({ a, open }) {
  const list = a.groups.filter((g) => g.pct != null);
  if (!list.length) return null;
  return html`<div class="ea-pad">
    <${PctBars} rows=${list.map((g) => [g.name, g.pct, forPct(g.pct), `${pct(g.pct)} · ${pts(g.diff)}`])} marker=${a.summary.pct} onClick=${(i) => open({ view: 'group', id: list[i].name })} />
    <${Note}>竖线为全班平均 ${pct(a.summary.pct)}；右侧为平均得分率与距全班的百分点。</${Note}>
    <div class="doc-scroll"><table class="ea-table"><thead><tr><th>小组</th><th>有效/人数</th><th>及格率</th><th>优秀率</th><th>最低–最高</th><th>组内最高</th></tr></thead>
      <tbody>${a.groups.map((g) => html`<tr><td>${g.name}</td><td>${g.scored}/${g.members}</td><td>${pct(g.passRate)}</td><td>${pct(g.excellentRate)}</td>
        <td>${g.minPct == null ? '—' : `${pct(g.minPct)}–${pct(g.maxPct)}`}</td><td>${g.best?.name ?? '—'}</td></tr>`)}</tbody></table></div>
    <${GroupBands} a=${a} open=${open} />
    ${a.genders.length === 2 && html`<div class="ea-sub">男女生</div><${PctBars} rows=${a.genders.map((g) => [g.name, g.pct ?? 0, g.name.startsWith('男') ? BLUE : '#e0569b', `${pct(g.pct)} · 及格 ${pct(g.passRate)}`])} marker=${a.summary.pct} />`}
  </div>`;
}

function Homework({ h, open }) {
  const r = h.r; const bs = h.buckets.filter((b) => b.count > 0);
  const word = r == null ? '' : r >= 0.5 ? '明显正相关' : r >= 0.3 ? '正相关' : r > -0.3 ? '关系不明显' : '负相关';
  return html`<div class="ea-pad">
    <${Note}>考前 30 天共 ${h.assignments} 次作业，${h.points.length} 人可比。${r != null ? `相关系数 r = ${coef(r)}（${word}）` : ''}</${Note}>
    <div class="ea-sub">按作业完成率分组</div>
    <${PctBars} rows=${bs.map((b) => [b.label, b.avgPct ?? 0, forPct(b.avgPct ?? 0), `${pct(b.avgPct)} · ${b.count}人`])} />
    <${Note}>条长为该组同学本场平均得分率。</${Note}>
    <${Scatter} points=${h.points.map((p) => ({ id: p.student.id, x: p.rate, y: p.pct, label: `${p.student.name}：作业完成率 ${pct(p.rate)}，本场得分率 ${pct(p.pct)}` }))}
      xLabel="作业完成率" yLabel="本场得分率" hint="每个点是一位同学，点按查看" open=${open} fit=${h.slope != null ? [h.intercept, h.slope] : null} />
    ${h.slope != null && html`<${Note}>橙线为趋势线：完成率每高 10 个百分点，得分率平均${h.slope >= 0 ? '高' : '低'} ${num(Math.abs(h.slope) * 10)} 个百分点。</${Note}>`}
  </div>`;
}

function Form({ f, open }) {
  return html`<div class="ea-pad">
    <${Note}>把本场相对全班平均的位置，与本人此前最多 5 场同科考试比较；${f.counted} 人有足够历史。</${Note}>
    <${Tags} title="超出自身水平（≥8 个百分点）" items=${f.above.map((x) => [x.student, pts(x.delta)])} color=${GOOD} open=${open} />
    <${Tags} title="低于自身水平（≥8 个百分点）" items=${f.below.map((x) => [x.student, pts(x.delta)])} color=${BAD} open=${open} />
    ${!f.above.length && !f.below.length && html`<${Note}>大家发挥都在各自的正常范围内。</${Note}>`}
  </div>`;
}

const WATCH_COLOR = { LOW: BAD, FAIL: WARN, NEAR_PASS: WARN, NEAR_EXCELLENT: BLUE, DROP: BAD, BELOW_SELF: BAD };
function Watch({ a, open }) {
  if (!a.watch.length) return html`<div class="ea-pad"><${Note}>没有需要特别关注的同学。</${Note}></div>`;
  return html`<div class="ea-pad">${Object.keys(WATCH).map((k) => {
    const list = watchOf(a, k);
    return list.length ? html`<${Tags} key=${k} title=${`${WATCH[k][0]} · ${list.length} 人 — ${WATCH[k][1]}`} items=${list.map((x) => [x.student, x.note])} color=${WATCH_COLOR[k] || GRAY} open=${open} />` : null;
  })}</div>`;
}

function Table({ a, open }) {
  return html`<div class="doc-scroll" role="region" aria-label="成绩明细" tabindex="0"><table class="ea-table ea-rows">
    <thead><tr><th>名次</th><th>姓名</th><th>分数</th><th>得分率</th><th>标准分</th><th>超过</th><th>较上次</th><th>名次±</th><th>作业</th></tr></thead>
    <tbody>${a.students.map((r) => html`<tr key=${r.student.id} class="tap" onClick=${() => open(r.student.id)}>
      <td>${r.rank ?? '—'}</td><td>${r.student.name}</td>
      ${r.mark !== '已录入' ? html`<td colspan="7" style=${{ color: r.mark === '缺考' ? WARN : 'var(--sub)' }}>${r.mark}</td>` : html`
      <td><b>${num(r.score)}</b></td><td style=${{ color: forPct(r.pct ?? 0) }}>${pct(r.pct)}</td>
      <td>${r.z == null ? '—' : (r.z > 0 ? '+' : '') + coef(r.z)}</td><td>${pct(r.beat)}</td>
      <td style=${{ color: deltaColor(r.change) }}>${r.change == null ? '—' : pts(r.change)}</td>
      <td style=${{ color: deltaColor(r.rankMove) }}>${r.rankMove ? (r.rankMove > 0 ? `↑${r.rankMove}` : `↓${-r.rankMove}`) : '—'}</td>
      <td>${pct(r.hwRate)}</td>`}</tr>`)}</tbody></table></div>
    <${Note}>标准分 = (分数 − 平均分) ÷ 标准差，0 为全班平均；超过：得分高于全班百分之多少的同学；作业：考前 30 天作业完成率。</${Note}>`;
}

// —— 扩展图表 ——
function Strip({ a, open }) {
  const [sel, setSel] = useState(null);
  const rows = a.students.filter((r) => r.pct != null);
  if (!rows.length) return null;
  const top = Math.max(100, ...rows.map((r) => r.pct));
  const W = 320; const R = 4.6; const cols = Math.floor(W / (R * 2 + 0.8)); const step = W / cols;
  const col = rows.map((r) => Math.round(r.pct / top * (cols - 1)));
  const used = {}; const lv = col.map((c) => { const k = used[c] || 0; used[c] = k + 1; return k; });
  const stacks = Math.max(1, ...Object.values(used)); const H = stacks * (R * 2 + 1) + 6;
  const x = (p) => (p / top * (cols - 1) + 0.5) * step;
  const cy = (i) => H - R - 1 - lv[i] * (R * 2 + 1);
  const r = sel == null ? null : rows[sel];
  return html`<div>
    <${Readout}>${r ? html`${r.student.name}：${num(r.score)} 分，得分率 ${pct(r.pct)}，第 ${r.rank} 名 <button class="link" onClick=${() => open(r.student.id)}>打开</button>` : '每个点是一位同学，点按查看；竖线为及格线、优秀线，虚线为平均'}</${Readout}>
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H}`} role="img" aria-label=${`${rows.length} 位同学的得分率分布点图`}>
      <line x1="0" x2=${W} y1=${H} y2=${H} stroke="var(--line)" />
      <line x1=${x(60)} x2=${x(60)} y1="0" y2=${H} stroke=${WARN} stroke-opacity="0.6" />
      <line x1=${x(85)} x2=${x(85)} y1="0" y2=${H} stroke=${GOOD} stroke-opacity="0.6" />
      ${a.summary.pct != null && html`<line x1=${x(a.summary.pct)} x2=${x(a.summary.pct)} y1="0" y2=${H} stroke="var(--fg)" stroke-opacity="0.6" stroke-dasharray="5 4" />`}
      ${rows.map((row, i) => html`<circle key=${row.student.id} class="tap" cx=${(col[i] + 0.5) * step} cy=${cy(i)} r=${R} fill=${BAND[bandOf(row.pct)]}
        fill-opacity=${sel == null || sel === i ? 0.9 : 0.35} stroke=${sel === i ? 'var(--fg)' : 'none'} stroke-width="1.5" onClick=${() => setSel(sel === i ? null : i)}><title>${row.student.name} ${pct(row.pct)}</title></circle>`)}
    </svg>
    <div class="ea-xax" style=${{ paddingLeft: 0 }}><span>0</span><span>50%</span><span>${num(top)}%</span></div>
  </div>`;
}

function LineBars({ a }) {
  return html`<${PctBars} rows=${a.lines.map((l) => [`≥${l.pct}%`, l.rate ?? 0, forPct(l.pct), `${l.count} 人 · ${pct(l.rate)}`])} />
    <${Note}>条长为达到该得分率（含）的人数占比${a.full ? `；及格线 ${num(a.full * 0.6)} 分，优秀线 ${num(a.full * 0.85)} 分` : ''}。</${Note}>`;
}

function RangeRows({ rows, marker, onClick }) {
  const top = Math.max(100, ...rows.map((r) => r.hi));
  const at = (v) => Math.max(0, Math.min(100, v / top * 100));
  return html`<div class="ea-bars">${rows.map((r, i) => html`<div key=${r.label} class=${'ea-bar' + (onClick ? ' tap' : '')} onClick=${onClick && (() => onClick(i))}>
    <span title=${r.label}>${r.label}</span>
    <i class="ea-range"><em style=${{ left: at(r.lo) + '%', width: Math.max(1.5, at(r.hi) - at(r.lo)) + '%', background: r.color }}></em>
      ${marker != null && html`<u style=${{ left: at(marker) + '%' }}></u>`}<s style=${{ left: at(r.avg) + '%', background: r.color }}></s></i>
    <b>${r.tail}</b></div>`)}</div>`;
}

function Tiers({ a }) {
  const list = a.tiers.filter((t) => t.avgPct != null);
  if (!list.length) return html`<${Note}>至少 3 份有效成绩才分层。</${Note}>`;
  const cols = [GOOD, BLUE, WARN];
  return html`<${RangeRows} rows=${list.map((t, i) => ({ label: t.label, lo: t.minPct, avg: t.avgPct, hi: t.maxPct, color: cols[i % 3], tail: `平均 ${pct(t.avgPct)} · ${t.count}人` }))} marker=${a.summary.pct} />
    <${Note}>浅色条为该段最低到最高得分率，圆点为平均，竖线为全班平均。${list.length === 3 ? `前后两段平均相差 ${num(Math.round((list[0].avgPct - list[2].avgPct) * 10) / 10)} 个百分点。` : ''}</${Note}>`;
}

function GroupBands({ a, open }) {
  const list = a.groups.filter((g) => g.bands.reduce((t, x) => t + x, 0) > 0);
  if (!list.length) return null;
  const ranged = a.groups.filter((g) => g.pct != null && g.minPct != null);
  return html`<div class="ea-sub">各组分档构成</div>
    <div class="ea-bars">${list.map((g) => { const total = g.bands.reduce((t, x) => t + x, 0); return html`<div key=${g.name} class="ea-bar tap" onClick=${() => open({ view: 'group', id: g.name })}>
      <span title=${g.name}>${g.name}</span><div class="ea-stack mini" role="img" aria-label=${g.bands.map((n, i) => `${BAND_LABELS[i]} ${n}`).join('，')}>${g.bands.map((n, i) => n > 0 && html`<i style=${{ flex: n / total, background: BAND[i] }}></i>`)}</div><b>${total}人</b></div>`; })}</div>
    <${Legend} items=${BAND_LABELS.map((l, i) => [BAND[i], l])} />
    ${ranged.length > 0 && html`<div class="ea-sub">各组得分率范围</div><${RangeRows} rows=${ranged.map((g) => ({ label: g.name, lo: g.minPct, avg: g.pct, hi: g.maxPct, color: forPct(g.pct), tail: `${pct(g.minPct)}–${pct(g.maxPct)}` }))}
      marker=${a.summary.pct} onClick=${(i) => open({ view: 'group', id: ranged[i].name })} />`}`;
}

const SHIFT_COLOR = [BAD, BAD, BAD, GRAY, GOOD, GOOD, GOOD]; const SHIFT_OP = [1, 0.75, 0.5, 1, 0.5, 0.75, 1];
function Shifts({ c }) {
  const [sel, setSel] = useState(null);
  const max = Math.max(1, ...c.shifts); const W = 320; const H = 110; const gap = 6; const bw = (W - gap * 6) / 7;
  const who = sel == null ? [] : c.moves.filter((m) => shiftOf(m.change) === sel).map((m) => m.student.name);
  return html`<div>
    <${Readout}>${sel == null ? '得分率变化（百分点）的人数分布，点按查看名单' : `${SHIFTS[sel]}：${c.shifts[sel]} 人${who.length ? `（${who.slice(0, 8).join('、')}${who.length > 8 ? ' 等' : ''}）` : ''}`}</${Readout}>
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H + 14}`} role="img" aria-label=${'变化分布：' + SHIFTS.map((l, i) => `${l} ${c.shifts[i]} 人`).join('，')}>
      ${c.shifts.map((n, i) => { const h = n ? Math.max(3, (H - 16) * n / max) : 1; const bx = i * (bw + gap);
        return html`<g key=${i} class="tap" onClick=${() => setSel(sel === i ? null : i)}><rect x=${bx} y="0" width=${bw} height=${H} fill="transparent" />
          <rect x=${bx} y=${H - h} width=${bw} height=${h} rx="3" fill=${n ? SHIFT_COLOR[i] : 'var(--track)'} fill-opacity=${n ? SHIFT_OP[i] * (sel == null || sel === i ? 1 : 0.4) : 1} />
          ${n > 0 && html`<text x=${bx + bw / 2} y=${H - h - 4} text-anchor="middle" class="ea-t">${n}</text>`}
          <text x=${bx + bw / 2} y=${H + 12} text-anchor="middle" class="ea-t">${SHIFTS[i]}</text></g>`; })}
    </svg></div>`;
}

function TrendMix({ trend }) {
  const [sel, setSel] = useState(Math.max(0, trend.findIndex((t) => t.current)));
  const W = 320; const H = 110; const n = trend.length; const gap = 6; const bw = (W - gap * (n - 1)) / n;
  const t = trend[sel];
  return html`<div>
    <${Readout}>${t.exam.title}：优秀 ${pct(t.excellentRate)}，及格未优秀 ${pct(t.passRate - t.excellentRate)}，不及格 ${pct(100 - t.passRate)}</${Readout}>
    <svg class="ea-svg" viewBox=${`0 0 ${W} ${H}`} role="img" aria-label="历次成绩构成">
      ${trend.map((p, i) => { const bx = i * (bw + gap); const e = p.excellentRate / 100 * H; const ps = (p.passRate - p.excellentRate) / 100 * H; const op = i === sel ? 1 : 0.55;
        return html`<g key=${p.exam.id} class="tap" onClick=${() => setSel(i)}><title>${p.exam.title}</title>
          <rect x=${bx} y="0" width=${bw} height=${H} rx="3" fill=${WARN} fill-opacity=${op} />
          <rect x=${bx} y="0" width=${bw} height=${e + ps} fill=${TEAL} fill-opacity=${op} />
          <rect x=${bx} y="0" width=${bw} height=${e} fill=${GOOD} fill-opacity=${op} /></g>`; })}
    </svg>
    <div class="ea-xlabels">${trend.map((p, i) => html`<span key=${p.exam.id} class=${i === sel ? 'on' : ''}>${p.exam.title}</span>`)}</div>
    <${Legend} items=${[[GOOD, '优秀 ≥85%'], [TEAL, '及格未优秀'], [WARN, '不及格 <60%']]} />
  </div>`;
}

function Exports({ a }) {
  const [msg, setMsg] = useState('');
  const run = (type) => {
    try {
      const name = safeName(a.fileStem);
      if (type === 'xlsx') saveFile(workbook({ tables: analysisTables(a) }), name + '.xlsx');
      else if (type === 'html') saveFile(new Blob([analysisHtml(a)], { type: 'text/html;charset=utf-8' }), name + '.html');
      else printHtml(analysisHtml(a), name + '.html');
      setMsg(type === 'pdf' ? '在打印窗口选择“存储为 PDF”即可保存。' : '已生成报告，文件中含学生信息，请妥善保管。');
    } catch (err) { setMsg('生成报告失败，' + err.message); }
  };
  return html`<div class="doc-tools">
    <button class="chip on" onClick=${() => run('xlsx')}>导出 Excel</button>
    <button class="chip" onClick=${() => run('pdf')}>打印 / 存为 PDF</button>
    <button class="chip" onClick=${() => run('html')}>下载 HTML</button>
    ${msg && html`<div class="cell-sub" role="status">${msg}</div>`}
  </div>`;
}

export function ExamAnalysisPage({ c, rules, id, back, open, kit }) {
  const { Page, Group, Empty } = kit;
  const a = useMemo(() => { const e = c.exams?.find((x) => x.id === id); return e && examAnalysis(c, e, rules); }, [c, id, rules]);
  if (!a) return html`<${Page} title="考试分析" onBack=${back}><${Empty} text="这场考试已被删除" /></${Page}>`;
  const student = (sid) => open({ view: 'student', id: sid });
  const sections = [
    ['总览', html`<${Overview} a=${a} />`],
    ['主要发现', html`<${Findings} items=${a.findings} />`],
    a.summary.count > 0 && ['成绩分布', html`<div class="ea-pad"><${Histogram} a=${a} /><${Bands} a=${a} /><${BoxPlot} a=${a} /><div class="ea-sub">每位同学的位置</div><${Strip} a=${a} open=${student} /></div>`],
    a.lines.length > 0 && ['达线与分层', html`<div class="ea-pad"><div class="ea-sub first">达线人数</div><${LineBars} a=${a} /><div class="ea-sub">前、中、后三段</div><${Tiers} a=${a} /></div>`],
    a.summary.count > 0 && ['试卷质量', html`<${Quality} a=${a} />`],
    ['与上一场同科考试比较', html`<${Compare} a=${a} open=${student} />`],
    a.trend.length >= 2 && ['历次走势', html`<${Trend} trend=${a.trend} /><div class="ea-pad"><div class="ea-sub first">历次成绩构成</div><${TrendMix} trend=${a.trend} /></div>`],
    a.groups.some((g) => g.pct != null) && ['小组对比', html`<${Groups} a=${a} open=${open} />`],
    a.homework && ['作业与成绩', html`<${Homework} h=${a.homework} open=${student} />`],
    a.form && ['个人发挥', html`<${Form} f=${a.form} open=${student} />`],
    ['关注名单', html`<${Watch} a=${a} open=${student} />`],
    ['成绩明细', html`<${Table} a=${a} open=${student} />`],
  ].filter(Boolean);
  const jump = (i) => { const el = document.querySelectorAll('.ea-section')[i]?.previousElementSibling; if (el) { el.scrollIntoView({ block: 'start' }); el.setAttribute('tabindex', '-1'); el.focus({ preventScroll: true }); } };
  return html`<${Page} title="考试分析" onBack=${back}>
    <div class="meta">${a.subtitle}</div>
    <${Exports} a=${a} />
    <nav class="report-toc" aria-label="分析目录">${sections.map(([t], i) => html`<button key=${t} onClick=${() => jump(i)}>${t}</button>`)}</nav>
    ${sections.map(([t, body]) => html`<${Group} key=${t} title=${t} cls="ea-section">${body}</${Group}>`)}
  </${Page}>`;
}
