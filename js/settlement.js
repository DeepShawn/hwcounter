// 对应 Android data/Settlement.kt。自动结算沿用相同的月份与流水 ID，跨设备合并不会重复计分。
import { newId, rechargeScores, removeRecharge, rechargeStart, rechargeCounts, signed, analysisExams, applyAutoResets } from './model.js';
import { insight, classResets } from './analytics.js';

export const settlementDefaults = {
  perfect: 5, r95: 3, r90: 1, r80: 0, r70: -2, below: -5, manyMissing: 5, manyMissingDelta: -3,
  streakMissing: 3, streakMissingDelta: -2, progressPts: .1, progressDelta: 2, groupDelta: 2, repDelta: 2,
  minExpected: 3, withMonthlyReset: true, autoSince: 0, spreadEnabled: true, spreadK: 4, spreadCap: 10,
  prior: 3, wHand: .30, wOnTime: .15, wExcellent: .10, wMissing: .15, wExam: .20, wProgress: .10,
};
const sum = (v) => v.reduce((a,b) => a+b,0);
const mean = (v) => sum(v) / v.length;
const cap = (v, max) => Math.max(-max, Math.min(max, v));
const sd = (v, avg) => Math.sqrt(mean(v.map((x) => (x-avg)**2)));
const pct = (p) => Math.round(p * 100) + '%';

function measure(s, list) {
  const { expected, unregistered, handedIn, late, missing, longestMissing, onTime, excellent } = insight(s, list);
  const n = expected - unregistered;
  return { studentId: s.id, expected: n, rate: n ? handedIn / n : 1, late, missing, longestMissing, onTime, excellent, delta: 0, z: {}, spread: 0, skipped: false };
}
function spread(lines, exams, previous, sr) {
  if (!sr.spreadEnabled || lines.length < 2) return;
  const weights = { 交齐: sr.wHand, 按时: sr.wOnTime, 优秀: sr.wExcellent, 缺交: sr.wMissing, 考试: sr.wExam, 进步: sr.wProgress };
  const all = Math.max(1, sum(lines.map((r) => r.expected)));
  const avg = (key) => sum(lines.map((r) => key === 'handed' ? r.rate * r.expected : r[key])) / all;
  const hand = avg('handed'); const onTime = avg('onTime'); const excellent = avg('excellent');
  const zExams = new Map(lines.map((r) => [r.studentId, []]));
  for (const e of exams) {
    const sample = lines.filter((r) => Number.isFinite(e.scores?.[r.studentId]) && e.fullScore > 0);
    if (sample.length < 2) continue;
    const v = sample.map((r) => e.scores[r.studentId] / e.fullScore);
    const m = mean(v); const dev = sd(v, m);
    if (dev > 1e-9) sample.forEach((r, i) => zExams.get(r.studentId).push((v[i] - m) / dev));
  }
  const raw = lines.map((r) => {
    const n = r.expected; const k = sr.prior; const prior = previous.get(r.studentId);
    const exam = zExams.get(r.studentId);
    const adjusted = (v, base) => (v + k * base) / (n + k || 1);
    return { 交齐: adjusted(r.rate * n, hand), 按时: adjusted(r.onTime, onTime), 优秀: adjusted(r.excellent, excellent),
      缺交: -(r.missing + .5 * r.longestMissing) / (n || 1), 考试: exam.length ? mean(exam) : null, 进步: prior == null ? 0 : r.rate - prior };
  });
  for (const key of Object.keys(weights)) {
    const values = raw.map((r) => r[key]).filter((v) => v != null);
    if (!values.length) continue;
    const avg = mean(values); const dev = sd(values, avg);
    lines.forEach((r, i) => {
      const v = raw[i][key];
      if (v != null) r.z[key] = cap(key === '考试' ? v : dev <= 1e-12 ? 0 : (v - avg) / dev, 2.5);
    });
  }
  for (const r of lines) {
    const keys = Object.keys(r.z);
    const total = sum(keys.map((k) => weights[k]));
    r.index = total > 0 ? sum(keys.map((k) => r.z[k] * weights[k])) / total : 0;
  }
  const center = mean(lines.map((r) => r.index));
  const rank = [...lines].sort((a,b) => b.index - a.index);
  rank.forEach((r,i) => {
    r.index -= center;
    r.rank = i && Math.abs(r.index - rank[i-1].index) < 1e-9 ? rank[i-1].rank : i+1;
    const d = sr.spreadK * r.index;
    r.spread = cap(Math.sign(d) * Math.floor(Math.abs(d) + .5 + 1e-9), sr.spreadCap);
  });
}

export function previewSettlement(c, rules, end = Date.now()) {
  const sr = { ...settlementDefaults, ...rules.settlement };
  const resets = classResets(c).filter((r) => rechargeStart(r) < end);
  const cur = resets.at(-1); const prev = resets.at(-2);
  const included = (t) => (!cur || rechargeCounts(cur, t)) && t < end;
  const sorted = [...c.assignments].sort((a,b) => a.createdAt - b.createdAt);
  const list = sorted.filter((a) => included(a.createdAt));
  const before = cur ? sorted.filter((a) => (!prev || rechargeCounts(prev, a.createdAt)) && !rechargeCounts(cur, a.createdAt)) : [];
  const previous = new Map(before.length ? c.students.map((s) => measure(s, before)).filter((r) => r.expected >= sr.minExpected).map((r) => [r.studentId, r.rate]) : []);
  const groups = new Map(); const students = new Map(c.students.map((s) => [s.id,s]));
  const lines = c.students.map((s) => measure(s, list));
  const eligible = lines.filter((r) => r.expected >= sr.minExpected);
  for (const r of eligible) {
    const g = students.get(r.studentId).group;
    if (!g) continue;
    if (!groups.has(g)) groups.set(g, []);
    groups.get(g).push(r.rate);
  }
  const avgs = [...groups].filter(([,v]) => v.length >= 2).map(([g,v]) => [g, mean(v)]);
  const best = Math.max(...avgs.map(([,v]) => v));
  const winners = new Set(avgs.filter(([,v]) => avgs.length >= 2 && Math.abs(v-best) < 1e-9).map(([g]) => g));
  spread(eligible, analysisExams(c).filter((e) => included(e.date)), previous, sr);
  for (const r of lines) {
    if (r.expected < sr.minExpected) {
      r.skipped = true; r.reasons = [`应交 ${r.expected} 次，少于 ${sr.minExpected} 次，不结算`]; continue;
    }
    const points = r.rate >= .9999 && !r.late ? sr.perfect : r.rate >= .95 ? sr.r95 : r.rate >= .90 ? sr.r90 : r.rate >= .80 ? sr.r80 : r.rate >= .70 ? sr.r70 : sr.below;
    const parts = [[`交齐度 ${pct(r.rate)}`, points]];
    if (sr.manyMissing > 0 && r.missing >= sr.manyMissing) parts.push([`缺交 ${r.missing} 次`,sr.manyMissingDelta]);
    if (sr.streakMissing > 0 && r.longestMissing >= sr.streakMissing) parts.push([`最长连续缺交 ${r.longestMissing} 次`,sr.streakMissingDelta]);
    if (r.rate - previous.get(r.studentId) >= sr.progressPts - 1e-9) parts.push(['进步奖', sr.progressDelta]);
    if (winners.has(students.get(r.studentId).group)) parts.push(['小组奖', sr.groupDelta]);
    if (r.index != null) parts.push([`区分度第 ${r.rank} 名`, r.spread]);
    if (c.reps?.includes(r.studentId)) parts.push(['课代表', sr.repDelta]);
    r.delta = sum(parts.map(([,d]) => d));
    r.reasons = parts.filter(([,d]) => d || parts.length === 1).map(([t,d]) => t + ' ' + signed(d));
  }
  return { id: newId(), time: end, title: `第 ${(c.settlements || []).length + 1} 次结算`, roundStart: cur ? rechargeStart(cur) : null, roundEnd: end, lines };
}
export function applySettlement(c, settlement, prefix = '', time = settlement.time) {
  if (c.settlements?.some((s) => s.id === settlement.id)) return c;
  const entries = settlement.lines.filter((l) => !l.skipped && l.delta !== 0).map((l) => ({
    id: prefix ? prefix + l.studentId : newId(), studentId: l.studentId, delta: l.delta, time,
    reason: settlement.title + ' · ' + l.reasons.join('，'), settlementId: settlement.id,
  }));
  return { ...c, settlements: [...(c.settlements || []), settlement], scores: [...c.scores, ...entries] };
}
export function confirmSettlement(c, rules, s, resetTo = null) {
  if (resetTo == null) return applySettlement(c, s);
  const reset = rechargeScores(c, rules, c.students.map((x) => x.id), resetTo, s.title + '后开始新一轮', s.time);
  return applySettlement(reset, { ...s, resetId: reset.recharges.at(-1).id }, '', s.time + 1);
}
export function undoSettlement(c, id) {
  const reset = c.settlements.find((s) => s.id === id)?.resetId;
  const out = { ...c, settlements: c.settlements.filter((s) => s.id !== id), scores: c.scores.filter((s) => s.settlementId !== id) };
  if (id.startsWith('auto-settle-')) out.autoReset = { ...(c.autoReset || { enabled: false }), skipped: [...new Set([...(c.autoReset?.skipped || []), 'S' + id.slice(12)])] };
  return reset && !id.startsWith('auto-settle-') ? removeRecharge(out, reset) : out;
}
export function applyScheduled(data, now = Date.now()) {
  const d = applyAutoResets(data, now);
  const rules = d.settings.rules; const sr = rules.settlement;
  if (!sr?.autoSince || sr.withMonthlyReset === false) return d;
  const classes = d.classes.map((c) => {
    let out = c;
    for (const r of [...(c.recharges || [])].filter((r) => r.id.startsWith('auto-')).sort((a,b) => rechargeStart(a)-rechargeStart(b))) {
      const start = rechargeStart(r); const month = r.id.slice(5); const id = 'auto-settle-' + month;
      if (start < sr.autoSince || start > now || out.settlements?.some((s) => s.id === id) || c.autoReset?.skipped?.includes('S' + month)) continue;
      const preview = previewSettlement({ ...out, recharges: out.recharges.filter((x) => rechargeStart(x) < start) }, rules, start);
      out = applySettlement(out, { ...preview, id, resetId: r.id, title: `${month.slice(0,4)}年${Number(month.slice(4))}月 定期结算` }, id + '-');
    }
    return out;
  });
  return classes.some((c,i) => c !== d.classes[i]) ? { ...d, classes } : d;
}
