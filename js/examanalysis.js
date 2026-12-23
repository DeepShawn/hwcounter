// 考试分析：与安卓、Windows（data/ExamAnalysis.kt）及 iOS 同一口径、同一组结论文字。
// 百分比一律为 0–100；满分无效时得分率相关字段为 null。
import { compareStudentNumbers, examDelta, analysisExams } from './model.js';
import { examStat, examRanks, quantile, fmtDay, difficultyText, discriminationText, pearson } from './analytics.js';

export const EPS = 1e-9;
export const STEADY = 3;
export const LEVELS = ['优秀', '良好', '及格', '不及格'];
export const levelOf = (p) => (p >= 85 - EPS ? 0 : p >= 75 - EPS ? 1 : p >= 60 - EPS ? 2 : 3);
export const BAND_LABELS = ['优秀', '良好', '及格', '不及格', '低分'];
export const bandOf = (p) => (p >= 85 - EPS ? 0 : p >= 75 - EPS ? 1 : p >= 60 - EPS ? 2 : p >= 40 - EPS ? 3 : 4);
export const LINES = [100, 90, 85, 80, 75, 70, 60, 50, 40];
export const SHIFTS = ['↓15 以上', '↓8–15', '↓3–8', '±3 以内', '↑3–8', '↑8–15', '↑15 以上'];
export const shiftOf = (d) => (d <= -15 + EPS ? 0 : d <= -8 + EPS ? 1 : d <= -STEADY + EPS ? 2 : d < STEADY - EPS ? 3 : d < 8 - EPS ? 4 : d < 15 - EPS ? 5 : 6);
const DAY = 86400000;
const HANDED = new Set(['SUBMITTED', 'EXCELLENT', 'LATE']);
const mean = (v) => (v.length ? v.reduce((s, x) => s + x, 0) / v.length : null);
const rate = (n, total) => (total > 0 ? n / total * 100 : null);
const count = (list, f) => list.filter(f).length;
const nf = new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2, useGrouping: false });

export const num = (x) => (x == null || !Number.isFinite(x) ? '—' : nf.format(x + 0));
export const pct = (x) => (x == null || !Number.isFinite(x) ? '—' : `${Math.round(x)}%`);
export const pts = (x) => { if (x == null || !Number.isFinite(x)) return '—'; const r = Math.round(x); return r > 0 ? `+${r}` : `${r}`; };
export const coef = (x) => (x == null || !Number.isFinite(x) ? '—' : x.toFixed(2));
export const names = (list, limit = 6) => list.slice(0, limit).map((s) => s.name).join('、') + (list.length > limit ? ` 等 ${list.length} 人` : '');

export const WATCH = {
  LOW: ['低分（<40%）', '单独核对基础题失分，安排分步练习'],
  FAIL: ['不及格（40–55%）', '归类错题，复测基础题'],
  NEAR_PASS: ['临界及格（55–60%）', '选几道可追回分数的题订正后复测'],
  NEAR_EXCELLENT: ['临界优秀（80–85%）', '查漏补缺，冲击优秀'],
  DROP: ['较上次退步 ≥10 个百分点', '了解原因，对比两次失分点'],
  BELOW_SELF: ['低于自身水平 ≥8 个百分点', '关注状态，个别谈话'],
  ABSENT: ['缺考', '确认缺考原因与补考安排'],
  MISSING: ['未录入', '补录成绩'],
  INVALID: ['成绩异常', '对照原卷核对登记'],
};

/** 一场考试按当前名单清洗：缺考优先，没有成绩为未录入，负数或非数值为成绩异常 */
export function examSample(c, e) {
  const full = Number.isFinite(e.fullScore) && e.fullScore > 0 ? e.fullScore : null;
  const absent = new Set(e.absent || []);
  const records = [...c.students].sort((a, b) => compareStudentNumbers(a.no, b.no)).map((s) => {
    const value = e.scores?.[s.id];
    const mark = absent.has(s.id) ? '缺考' : value == null ? '未录入' : Number.isFinite(value) && value >= 0 ? '已录入' : '成绩异常';
    return { s, group: s.group?.trim() || '未分组', mark, score: mark === '已录入' ? value : null };
  });
  const scores = Object.fromEntries(records.filter((x) => x.score != null).map(({ s, score }) => [s.id, score]));
  const clean = { ...e, scores, absent: records.filter((x) => x.mark === '缺考').map(({ s }) => s.id) };
  const stats = examStat(c, clean); const ranks = examRanks(clean);
  const ordered = [...records].sort((a, b) => (ranks[a.s.id] ?? Infinity) - (ranks[b.s.id] ?? Infinity) || compareStudentNumbers(a.s.no, b.s.no));
  const pctOf = (score) => (score == null || !full ? null : score / full * 100);
  const values = Object.values(scores).sort((a, b) => a - b);
  const avg = mean(values);
  return { exam: e, full, records, ordered, clean, stats, ranks, pct: pctOf, values, scores, avg, avgPct: pctOf(avg) };
}

export function examAnalysis(c, exam, rules = {}) {
  const cur = examSample(c, exam);
  const { full, values: v, avg, avgPct } = cur;
  const n = v.length;
  const roster = cur.records.map((r) => r.s);
  const ids = new Set(roster.map((s) => s.id));
  const marks = Object.fromEntries(cur.records.map((r) => [r.s.id, r.mark]));
  const participation = {
    roster: roster.length, scored: n, absent: count(cur.records, (r) => r.mark === '缺考'), missing: count(cur.records, (r) => r.mark === '未录入'),
    invalid: count(cur.records, (r) => r.mark === '成绩异常'),
    outside: count([...new Set([...Object.keys(exam.scores || {}), ...(exam.absent || [])])], (id) => !ids.has(id)),
    conflicts: count(cur.clean.absent, (id) => exam.scores?.[id] != null),
  };

  // —— 整体与形态 ——
  const std = avg == null ? null : Math.sqrt(v.reduce((s, x) => s + (x - avg) ** 2, 0) / n);
  const skew = n >= 3 && std != null && std > EPS ? v.reduce((s, x) => s + ((x - avg) / std) ** 3, 0) / n : null;
  const tail = Math.max(1, Math.round(n * 0.27));
  const above = (p) => (full ? rate(count(v, (x) => x >= full * p / 100 - EPS), n) : null);
  const summary = {
    count: n, avg, pct: avgPct, median: n ? quantile(v, 0.5) : null, q1: n ? quantile(v, 0.25) : null, q3: n ? quantile(v, 0.75) : null,
    min: n ? v[0] : null, max: n ? v[n - 1] : null, std, cv: std != null && avg > EPS ? std / avg * 100 : null, skew,
    top27: n >= 4 ? cur.pct(mean(v.slice(-tail))) : null, bottom27: n >= 4 ? cur.pct(mean(v.slice(0, tail))) : null,
    passRate: above(60), goodRate: above(75), excellentRate: above(85),
    lowRate: full ? rate(count(v, (x) => x < full * 0.4 - EPS), n) : null, fullMarks: full ? count(v, (x) => x >= full - EPS) : null,
  };
  summary.range = n ? summary.max - summary.min : null;
  summary.iqr = n ? summary.q3 - summary.q1 : null;
  summary.difficulty = avgPct == null ? null : avgPct / 100;
  summary.discrimination = summary.top27 == null ? null : (summary.top27 - summary.bottom27) / 100;
  summary.difficultyText = summary.difficulty == null ? null : difficultyText(summary.difficulty + EPS);
  summary.discriminationText = summary.discrimination == null ? null : discriminationText(summary.discrimination + EPS);
  summary.shapeText = skew == null ? null : skew <= -0.5 ? '高分扎堆，少数低分拖尾' : skew >= 0.5 ? '低分扎堆，少数高分拉开' : '大致对称';

  const pcts = v.map((x) => cur.pct(x)).filter((x) => x != null);
  const bands = !full ? [] : [['优秀', 85, null], ['良好', 75, 85], ['及格', 60, 75], ['不及格', 40, 60], ['低分', 0, 40]].map(([label, lo, hi]) => {
    const k = count(pcts, (p) => (lo === 0 || p >= lo - EPS) && (hi == null || p < hi - EPS));
    return { label, lo, hi, count: k, rate: rate(k, n) };
  });
  const bins = !full ? [] : Array.from({ length: 10 }, (_, i) => {
    const lo = full * i / 10; const hi = full * (i + 1) / 10;
    return { lo: i * 10, hi: (i + 1) * 10, rawLo: lo, rawHi: hi, label: `${i * 10}–${(i + 1) * 10}%`,
      count: count(v, (x) => x >= lo - EPS && (x < hi - EPS || (i === 9 && x <= hi + EPS))) };
  });
  const bonus = full ? count(v, (x) => x > full + EPS) : 0;
  const lines = !full || !n ? [] : LINES.map((l) => { const k = count(pcts, (p) => p >= l - EPS); return { pct: l, count: k, rate: rate(k, n) }; });
  let tiers = [];
  if (n >= 3) {
    const byRank = cur.ordered.filter((r) => r.score != null).map((r) => cur.pct(r.score));
    const k = Math.round(n / 3);
    tiers = [['前 1/3', byRank.slice(0, k)], ['中间 1/3', byRank.slice(k, n - k)], ['后 1/3', byRank.slice(n - k)]].map(([label, list]) => {
      const ps = list.filter((x) => x != null);
      return { label, count: list.length, avgPct: mean(ps), minPct: ps.length ? Math.min(...ps) : null, maxPct: ps.length ? Math.max(...ps) : null };
    });
  }

  // —— 小组与性别 ——
  const stat = (name, members) => {
    const got = members.filter((s) => cur.scores[s.id] != null);
    const ps = got.map((s) => cur.pct(cur.scores[s.id])).filter((x) => x != null);
    const m = mean(got.map((s) => cur.scores[s.id])); const p = cur.pct(m);
    const best = got.reduce((b, s) => (b == null || cur.scores[s.id] > cur.scores[b.id] ? s : b), null);
    return { name, members: members.length, scored: got.length, avg: m, pct: p, diff: p != null && avgPct != null ? p - avgPct : null,
      passRate: full ? rate(count(ps, (x) => x >= 60 - EPS), ps.length) : null, excellentRate: full ? rate(count(ps, (x) => x >= 85 - EPS), ps.length) : null,
      minPct: ps.length ? Math.min(...ps) : null, maxPct: ps.length ? Math.max(...ps) : null, best,
      bands: full ? ps.reduce((b, x) => { b[bandOf(x)]++; return b; }, [0, 0, 0, 0, 0]) : [] };
  };
  const byKey = (f) => { const m = new Map(); for (const s of roster) { const k = f(s); if (!m.has(k)) m.set(k, []); m.get(k).push(s); } return m; };
  const groups = [...byKey((s) => s.group?.trim() || '未分组')].map(([g, m]) => stat(g, m))
    .sort((a, b) => (b.pct ?? -Infinity) - (a.pct ?? -Infinity) || (a.name < b.name ? -1 : a.name > b.name ? 1 : 0));
  let genders = [...byKey((s) => (s.gender || '').trim().slice(0, 1))].filter(([g]) => g === '男' || g === '女')
    .map(([g, m]) => stat(`${g}生`, m)).filter((x) => x.scored > 0).sort((a, b) => (a.name < b.name ? -1 : 1));
  if (genders.length !== 2) genders = [];

  // —— 同科对比 ——
  const subject = (exam.subject || '').trim();
  const same = subject ? analysisExams(c).filter((x) => x.id !== exam.id && (x.subject || '').trim() === subject) : [];
  const prior = same.filter((x) => x.date < exam.date).sort((a, b) => b.date - a.date)[0] || null;
  const prev = prior ? examSample(c, prior) : null;
  const ordered = cur.ordered.map((r) => r.s);
  let compare = null;
  if (prev) {
    const moves = [];
    for (const s of ordered) {
      const b = prev.pct(prev.scores[s.id] ?? null); const a = cur.pct(cur.scores[s.id] ?? null);
      if (a == null || b == null) continue;
      const oldRank = prev.ranks[s.id] ?? null; const newRank = cur.ranks[s.id] ?? null;
      moves.push({ student: s, before: b, now: a, change: a - b, oldRank, newRank, rankMove: oldRank != null && newRank != null ? oldRank - newRank : null });
    }
    const matrix = LEVELS.map(() => LEVELS.map(() => 0));
    for (const m of moves) matrix[levelOf(m.before)][levelOf(m.now)]++;
    const k = moves.length;
    compare = {
      exam: prior, moves, prevPct: prev.avgPct,
      nowAvg: mean(moves.map((m) => m.now)), beforeAvg: mean(moves.map((m) => m.before)), change: mean(moves.map((m) => m.change)),
      passNow: rate(count(moves, (m) => m.now >= 60 - EPS), k), passBefore: rate(count(moves, (m) => m.before >= 60 - EPS), k),
      up: count(moves, (m) => m.change >= STEADY - EPS), flat: count(moves, (m) => Math.abs(m.change) < STEADY - EPS), down: count(moves, (m) => m.change <= -STEADY + EPS),
      risers: moves.filter((m) => m.change >= STEADY - EPS).sort((a, b) => b.change - a.change).slice(0, 5),
      fallers: moves.filter((m) => m.change <= -STEADY + EPS).sort((a, b) => a.change - b.change).slice(0, 5),
      matrix,
      levelUp: count(moves, (m) => levelOf(m.now) < levelOf(m.before)), levelDown: count(moves, (m) => levelOf(m.now) > levelOf(m.before)),
      levelSame: count(moves, (m) => levelOf(m.now) === levelOf(m.before)),
      toPass: moves.filter((m) => m.before < 60 - EPS && m.now >= 60 - EPS).map((m) => m.student),
      toFail: moves.filter((m) => m.before >= 60 - EPS && m.now < 60 - EPS).map((m) => m.student),
      stability: pearson(moves.map((m) => m.before), moves.map((m) => m.now)),
      shifts: moves.reduce((b, m) => { b[shiftOf(m.change)]++; return b; }, [0, 0, 0, 0, 0, 0, 0]),
    };
  }
  const compareNote = !subject ? '本场未设置科目，无法与其他考试对比' : !prev ? '没有更早且计入分析的同科考试' : compare.moves.length ? '' : '两场都有有效成绩的同学为 0 人';

  // —— 历次走势 ——
  let trend = [...same.filter((x) => x.date <= exam.date), exam].map((x, i) => ({ x, i }))
    .sort((a, b) => a.x.date - b.x.date || (a.x.id === exam.id) - (b.x.id === exam.id) || a.i - b.i).map((o) => o.x)
    .slice(-12).map((x) => {
      const s = x.id === exam.id ? cur : examSample(c, x);
      if (s.avgPct == null) return null;
      return { exam: x, pct: s.avgPct, passRate: rate(count(s.values, (y) => s.pct(y) >= 60 - EPS), s.values.length) ?? 0,
        excellentRate: rate(count(s.values, (y) => s.pct(y) >= 85 - EPS), s.values.length) ?? 0, count: s.values.length, current: x.id === exam.id };
    }).filter(Boolean);
  if (!subject || trend.length < 2) trend = [];

  // —— 个人发挥 ——
  const history = same.filter((x) => x.date < exam.date).sort((a, b) => a.date - b.date).map((x) => examSample(c, x)).filter((h) => h.avgPct != null);
  const selfDelta = {};
  if (avgPct != null) for (const s of roster) {
    const now = cur.pct(cur.scores[s.id] ?? null); if (now == null) continue;
    const past = history.map((h) => { const p = h.pct(h.scores[s.id] ?? null); return p == null ? null : p - h.avgPct; }).filter((x) => x != null).slice(-5);
    if (past.length >= 2) selfDelta[s.id] = [now - avgPct - mean(past), past.length];
  }
  let form = null;
  const formItems = ordered.filter((s) => selfDelta[s.id]).map((s) => ({ student: s, delta: selfDelta[s.id][0], history: selfDelta[s.id][1] }));
  if (formItems.length) form = { counted: formItems.length,
    above: formItems.filter((x) => x.delta >= 8 - EPS).sort((a, b) => b.delta - a.delta).slice(0, 6),
    below: formItems.filter((x) => x.delta <= -8 + EPS).sort((a, b) => a.delta - b.delta).slice(0, 6) };

  // —— 作业关联 ——
  const win = (c.assignments || []).filter((a) => a.createdAt >= exam.date - 30 * DAY && a.createdAt < exam.date + DAY);
  const hwRate = {};
  for (const s of roster) {
    const st = win.map((a) => a.statuses?.[s.id]).filter((k) => k && k !== 'NONE' && k !== 'LEAVE');
    hwRate[s.id] = st.length >= 3 ? count(st, (k) => HANDED.has(k)) / st.length * 100 : null;
  }
  let homework = null;
  const hp = ordered.map((s) => ({ student: s, rate: hwRate[s.id], pct: cur.pct(cur.scores[s.id] ?? null) })).filter((p) => p.rate != null && p.pct != null);
  if (hp.length >= 3) {
    const bucket = (label, f) => { const l = hp.filter((p) => f(p.rate)); return { label, count: l.length, avgPct: mean(l.map((p) => p.pct)) }; };
    const mx = mean(hp.map((p) => p.rate)); const my = mean(hp.map((p) => p.pct));
    const sxx = hp.reduce((t, p) => t + (p.rate - mx) ** 2, 0);
    const slope = sxx > EPS ? hp.reduce((t, p) => t + (p.rate - mx) * (p.pct - my), 0) / sxx : null;
    homework = { assignments: win.length, points: hp, r: pearson(hp.map((p) => p.rate), hp.map((p) => p.pct)),
      buckets: [bucket('≥90%', (r) => r >= 90 - EPS), bucket('70–90%', (r) => r >= 70 - EPS && r < 90 - EPS), bucket('<70%', (r) => r < 70 - EPS)],
      slope, intercept: slope == null ? null : my - slope * mx };
  }

  // —— 明细与关注 ——
  const moveOf = Object.fromEntries((compare?.moves || []).map((m) => [m.student.id, m]));
  const students = ordered.map((s) => {
    const score = cur.scores[s.id] ?? null; const p = cur.pct(score); const mv = moveOf[s.id];
    const oldRank = prev?.ranks[s.id]; const newRank = cur.ranks[s.id];
    return {
      student: s, group: s.group?.trim() || '未分组', mark: marks[s.id], rank: newRank ?? null, score, pct: p,
      z: score != null && std != null && std > EPS ? (score - avg) / std : null,
      beat: score != null && n > 1 ? count(v, (x) => x < score - EPS) / (n - 1) * 100 : null,
      vsAvg: score != null && avg != null ? score - avg : null,
      prevPct: prev ? prev.pct(prev.scores[s.id] ?? null) : null, change: mv ? mv.change : null,
      rankMove: mv ? mv.rankMove : oldRank != null && newRank != null ? oldRank - newRank : null,
      self: selfDelta[s.id]?.[0] ?? null, hwRate: hwRate[s.id], points: examDelta(rules, cur.clean, s.id),
    };
  });
  const watch = [];
  const w = (student, kind, note) => watch.push({ student, kind, label: WATCH[kind][0], advice: WATCH[kind][1], note });
  for (const r of students) {
    if (r.mark === '缺考') w(r.student, 'ABSENT', '缺考');
    else if (r.mark === '未录入') w(r.student, 'MISSING', '未录入');
    else if (r.mark === '成绩异常') w(r.student, 'INVALID', `原始记录 ${num(exam.scores?.[r.student.id])}`);
    else if (r.pct != null && full) {
      const p = r.pct; const sc = r.score;
      if (p < 40 - EPS) w(r.student, 'LOW', `${num(sc)} 分 · ${pct(p)}`);
      else if (p < 55 - EPS) w(r.student, 'FAIL', `${num(sc)} 分 · 差 ${num(full * 0.6 - sc)} 分及格`);
      else if (p < 60 - EPS) w(r.student, 'NEAR_PASS', `${num(sc)} 分 · 差 ${num(full * 0.6 - sc)} 分及格`);
      else if (p >= 80 - EPS && p < 85 - EPS) w(r.student, 'NEAR_EXCELLENT', `${num(sc)} 分 · 差 ${num(full * 0.85 - sc)} 分优秀`);
    }
  }
  students.filter((r) => (r.change ?? 0) <= -10 + EPS).sort((a, b) => a.change - b.change).forEach((r) => w(r.student, 'DROP', `${pct(r.prevPct)} → ${pct(r.pct)}`));
  students.filter((r) => (r.self ?? 0) <= -8 + EPS).sort((a, b) => a.self - b.self).forEach((r) => w(r.student, 'BELOW_SELF', `${pts(r.self)} 个百分点`));

  const a = {
    className: c.name, exam, full, participation, summary, bands, bins, bonus, lines, tiers, groups, genders, compare, compareNote, trend, homework, form, students, watch,
    subtitle: [c.name, exam.title, exam.subject, fmtDay(exam.date)].filter(Boolean).join(' · '),
    fileStem: `${(c.name || '').slice(0, 16)}_${(exam.title || '').slice(0, 28)}_考试分析_${fmtDay(exam.date)}`,
  };
  a.findings = examFindings(a);
  return a;
}

export const watchOf = (a, kind) => a.watch.filter((x) => x.kind === kind);

/** 主要发现：整体 → 试卷 → 形态 → 纵向 → 横向 → 作业 → 个人 → 临界 → 数据 */
export function examFindings(a) {
  const out = []; const add = (tone, text) => out.push({ tone, text });
  const s = a.summary; const ab = (x) => Math.round(Math.abs(x));
  if (!a.full) add('WARN', '满分设置无效，得分率、分数线和分布都无法计算，请先修改考试满分。');
  if (s.count === 0) add('WARN', '还没有有效成绩，录入成绩后即可查看分析。');
  else {
    add('INFO', s.pct != null ? `平均 ${num(s.avg)} 分（得分率 ${pct(s.pct)}），中位数 ${num(s.median)} 分；及格率 ${pct(s.passRate)}，优秀率 ${pct(s.excellentRate)}。`
      : `平均 ${num(s.avg)} 分，中位数 ${num(s.median)} 分。`);
    if (s.count >= 4 && s.difficulty != null && s.discrimination != null)
      add('INFO', `试卷难度${s.difficultyText}（难度系数 ${coef(s.difficulty)}），区分度${s.discriminationText}（${coef(s.discrimination)}）。`);
    if (s.count >= 5 && s.skew != null) {
      if (s.skew <= -0.5) add('INFO', '多数同学集中在高分段，少数低分拉低了平均分（平均分低于中位数）。');
      else if (s.skew >= 0.5) add('WARN', '多数同学集中在低分段，少数高分拉高了平均分（平均分高于中位数）。');
    }
    if (s.count >= 4 && a.full && s.std != null) {
      const spread = s.std / a.full;
      if (spread >= 0.18) add('WARN', `分数很分散（标准差 ${num(s.std)} 分），两极分化明显，适合分层讲评。`);
      else if (spread < 0.08) add('INFO', `分数比较集中（标准差 ${num(s.std)} 分）。`);
    }
    if (s.count >= 5) {
      const b = [...a.bins].reverse().reduce((m, x) => (m == null || x.count > m.count ? x : m), null);
      if (b && b.count > 0) add('INFO', `成绩最集中在 ${b.label}（${b.count} 人，占 ${pct(b.count * 100 / s.count)}）。`);
    }
    if (s.count >= 6 && a.tiers.length === 3 && a.tiers[0].avgPct != null && a.tiers[2].avgPct != null) {
      const gap = a.tiers[0].avgPct - a.tiers[2].avgPct;
      add(gap >= 40 ? 'WARN' : 'INFO', `前 1/3 同学平均得分率 ${pct(a.tiers[0].avgPct)}，后 1/3 为 ${pct(a.tiers[2].avgPct)}，相差 ${ab(gap)} 个百分点。`);
    }
  }
  const c = a.compare;
  if (c && c.moves.length) {
    const ch = c.change ?? 0;
    const head = `与「${c.exam.title}」相比，两场都有成绩的 ${c.moves.length} 人平均得分率`;
    const tail = `（${pct(c.beforeAvg)} → ${pct(c.nowAvg)}）`;
    if (ch >= 2) add('GOOD', `${head}提高 ${ab(ch)} 个百分点${tail}。`);
    else if (ch <= -2) add('WARN', `${head}下降 ${ab(ch)} 个百分点${tail}。`);
    else add('INFO', `${head}基本持平${tail}。`);
    const x = c.toPass.length; const y = c.toFail.length;
    if (x + y > 0) add(x > y ? 'GOOD' : y > x ? 'WARN' : 'INFO', `${x} 人由不及格转为及格，${y} 人跌破及格线；共 ${c.levelUp} 人升档、${c.levelDown} 人降档。`);
    const big = c.shifts[5] + c.shifts[6]; const drop = c.shifts[0] + c.shifts[1];
    if (big + drop > 0) add(big > drop ? 'GOOD' : drop > big ? 'WARN' : 'INFO', `${big} 人提高 8 个百分点以上，${drop} 人下降 8 个百分点以上。`);
  }
  if (a.trend.length >= 3) {
    const now = a.trend.find((t) => t.current); const subject = (a.exam.subject || '').trim();
    if (a.trend.every((t) => t.current || t.pct < now.pct - EPS)) add('GOOD', `本场是近 ${a.trend.length} 场${subject}考试中平均得分率最高的一次。`);
    else if (a.trend.every((t) => t.current || t.pct > now.pct + EPS)) add('WARN', `本场是近 ${a.trend.length} 场${subject}考试中平均得分率最低的一次。`);
  }
  const scored = a.groups.filter((g) => g.pct != null && g.diff != null);
  if (scored.length >= 2) {
    const hi = scored[0]; const lo = scored[scored.length - 1];
    if (hi.diff >= 5) add('GOOD', `「${hi.name}」平均得分率 ${pct(hi.pct)}，比全班高 ${ab(hi.diff)} 个百分点。`);
    if (lo.diff <= -5) add('WARN', `「${lo.name}」平均得分率 ${pct(lo.pct)}，比全班低 ${ab(lo.diff)} 个百分点。`);
  }
  if (a.genders.length === 2) {
    const [x, y] = [...a.genders].sort((p, q) => (q.pct ?? 0) - (p.pct ?? 0));
    if (x.pct != null && y.pct != null && x.pct - y.pct >= 5) add('INFO', `${x.name}平均得分率 ${pct(x.pct)}，比${y.name}高 ${ab(x.pct - y.pct)} 个百分点。`);
  }
  const h = a.homework;
  if (h && h.points.length >= 8 && h.r != null) {
    const hi = h.buckets[0]; const lo = h.buckets[2];
    const extra = hi.count > 0 && lo.count > 0 ? `：近 30 天作业完成率 ≥90% 的同学平均得分率 ${pct(hi.avgPct)}，低于 70% 的同学 ${pct(lo.avgPct)}` : '';
    const per10 = h.slope != null && h.slope > 0 ? `；完成率每高 10 个百分点，得分率平均约高 ${num(Math.round(h.slope * 100) / 10)} 个百分点` : '';
    if (h.r >= 0.3) add('INFO', `作业完成情况与本次成绩正相关（r = ${coef(h.r)}）${extra}${per10}。`);
    else add('INFO', `作业完成情况与本次成绩关系不明显（r = ${coef(h.r)}）。`);
  }
  if (a.form) {
    if (a.form.above.length) add('GOOD', `发挥超出自身以往水平：${names(a.form.above.map((x) => x.student))}。`);
    if (a.form.below.length) add('WARN', `低于自身以往水平：${names(a.form.below.map((x) => x.student))}，建议了解原因。`);
  }
  const near = watchOf(a, 'NEAR_PASS');
  if (near.length) add('WARN', `差一点及格（55–60%）：${names(near.map((x) => x.student))}。`);
  const low = watchOf(a, 'LOW');
  if (low.length) add('WARN', `${low.length} 人低于满分的 40%，需要单独跟进。`);
  const nearEx = watchOf(a, 'NEAR_EXCELLENT');
  if (nearEx.length) add('INFO', `差一点优秀（80–85%）：${names(nearEx.map((x) => x.student))}。`);
  const p = a.participation;
  const issues = [p.missing > 0 && `${p.missing} 人未录入`, p.invalid > 0 && `${p.invalid} 份成绩异常`].filter(Boolean);
  if (issues.length) add('WARN', issues.join('、') + '，统计还不完整。');
  return out;
}

const bandRange = (b) => (b.hi == null ? `≥${b.lo}%` : b.lo === 0 ? `<${b.hi}%` : `${b.lo}–${b.hi}%`);

/** 导出用的表（Excel 每张一页；打印版每张一节）。bar 为画条形的列 */
export function analysisTables(a) {
  const s = a.summary; const p = a.participation; const e = a.exam; const t = [];
  const add = (title, columns, rows, note = '', bar) => t.push({ title, columns, rows, note, bar });
  const ov = [['班级', a.className], ['考试', e.title], ['科目', (e.subject || '').trim() || '未设置'], ['日期', fmtDay(e.date)],
    ['满分', a.full, a.full ? '' : '满分无效，请先更正'], ['名单人数', p.roster], ['有效成绩', p.scored], ['缺考', p.absent], ['未录入', p.missing], ['成绩异常', p.invalid]];
  if (p.outside) ov.push(['名单外记录', p.outside, '不计入统计']);
  if (p.conflicts) ov.push(['同时有成绩和缺考标记', p.conflicts, '按缺考统计']);
  ov.push(['平均分', s.avg], ['平均得分率（%）', s.pct], ['中位数', s.median], ['最高分', s.max], ['最低分', s.min], ['极差', s.range],
    ['下四分位 Q1', s.q1], ['上四分位 Q3', s.q3], ['四分位距', s.iqr, '中间一半同学的分数跨度'], ['标准差', s.std, '总体标准差'],
    ['变异系数（%）', s.cv, '标准差 ÷ 平均分'], ['偏度', s.skew, s.shapeText || ''],
    ['及格率（%）', s.passRate, '≥60%'], ['良好率（%）', s.goodRate, '≥75%'], ['优秀率（%）', s.excellentRate, '≥85%'], ['低分率（%）', s.lowRate, '<40%'],
    ['满分人数', s.fullMarks], ['超满分人数', a.bonus], ['难度系数', s.difficulty, s.difficultyText || ''], ['区分度', s.discrimination, s.discriminationText || ''],
    ['高分组（前 27%）得分率（%）', s.top27], ['低分组（后 27%）得分率（%）', s.bottom27]);
  a.findings.forEach((f, i) => ov.push([i ? '' : '主要发现', f.text]));
  add('概览', ['项目', '数值', '说明'], ov, '百分比按 0–100 表示。难度系数越大越容易；区分度 ≥0.4 很好，0.3–0.4 良好，0.2–0.3 一般。');
  add('分档', ['档位', '得分率范围', '人数', '占有效成绩（%）'], a.bands.map((b) => [b.label, bandRange(b), b.count, b.rate]), '分档不累计。', 2);
  add('分数段', ['得分率', '原始分', '人数'], [...a.bins.map((b) => [b.label, `${num(b.rawLo)}–${num(b.rawHi)}`, b.count]), ...(a.bonus ? [['>100%', `>${num(a.full)}`, a.bonus]] : [])], '每段含下限，末段含满分。', 2);
  add('达线情况', ['得分率线', '对应分数', '达到人数', '占有效成绩（%）'], a.lines.map((l) => [`≥${l.pct}%`, a.full ? a.full * l.pct / 100 : null, l.count, l.rate]), '累计人数：达到该得分率（含）的有效成绩。', 2);
  if (a.tiers.length) add('三段分层', ['分层', '人数', '平均得分率（%）', '最低得分率（%）', '最高得分率（%）'], a.tiers.map((x) => [x.label, x.count, x.avgPct, x.minPct, x.maxPct]), '按名次分成前、中、后三段，前后两段人数相同。', 2);
  add('小组与性别', ['分组', '人数', '有效成绩', '平均分', '平均得分率（%）', '距全班（百分点）', '及格率（%）', '优秀率（%）', '最低得分率（%）', '最高得分率（%）', '组内最高', ...BAND_LABELS],
    [...a.groups, ...a.genders].map((g) => [g.name, g.members, g.scored, g.avg, g.pct, g.diff, g.passRate, g.excellentRate, g.minPct, g.maxPct, g.best?.name ?? null, ...g.bands]), '各组以本组有效成绩为分母。', 4);
  const c = a.compare;
  if (!c) add('同科对比', ['项目', '说明'], [['可比情况', a.compareNote]]);
  else {
    const d = (x, y) => (x != null && y != null ? x - y : null);
    add('同科对比', ['项目', '本场', '前一场', '变化（百分点）'], [
      ['对比考试', e.title, c.exam.title], ['日期', fmtDay(e.date), fmtDay(c.exam.date)], ['全班平均得分率（%）', s.pct, c.prevPct, d(s.pct, c.prevPct)],
      ['两场都有成绩', c.moves.length], ['同一批同学平均得分率（%）', c.nowAvg, c.beforeAvg, c.change],
      ['同一批同学及格率（%）', c.passNow, c.passBefore, d(c.passNow, c.passBefore)],
      ['进步（≥3 个百分点）', c.up], ['持平', c.flat], ['退步（≥3 个百分点）', c.down], ['升档', c.levelUp], ['降档', c.levelDown], ['档位不变', c.levelSame],
      ['由不及格转为及格', c.toPass.length, names(c.toPass, 50)], ['跌破及格线', c.toFail.length, names(c.toFail, 50)], ['两场相关系数', c.stability, '越接近 1，名次越稳定'],
    ], '只比较两场都有有效成绩的同学，按各场满分折算得分率。');
    add('档位流向', ['前一场＼本场', ...LEVELS], c.matrix.map((r, i) => [LEVELS[i], ...r]), '行为前一场档位，列为本场档位。');
    add('变化分布', ['得分率变化（百分点）', '人数'], SHIFTS.map((l, i) => [l, c.shifts[i]]), '变化在 ±3 个百分点以内算持平。', 1);
    add('进退明细', ['姓名', '学号', '前一场得分率（%）', '本场得分率（%）', '变化（百分点）', '前一场名次', '本场名次', '名次进退'],
      [...c.moves].sort((x, y) => y.change - x.change).map((m) => [m.student.name, m.student.no, m.before, m.now, m.change, m.oldRank, m.newRank, m.rankMove]));
  }
  if (a.trend.length) add('历次走势', ['考试', '日期', '有效成绩', '平均得分率（%）', '及格率（%）', '优秀率（%）', '本场'],
    a.trend.map((x) => [x.exam.title, fmtDay(x.exam.date), x.count, x.pct, x.passRate, x.excellentRate, x.current ? '是' : '']), '同科、计入分析的考试，最多 12 场。', 3);
  if (a.homework) {
    const h = a.homework;
    add('作业关联', ['姓名', '学号', '近 30 天作业完成率（%）', '本场得分率（%）'], h.points.map((x) => [x.student.name, x.student.no, x.rate, x.pct]),
      `统计 ${h.assignments} 次作业，至少 3 次登记才计算。相关系数 r = ${coef(h.r)}。` + (h.slope != null ? `回归：得分率 ≈ ${num(h.intercept)} + ${coef(h.slope)} × 完成率。` : '') + ' ' + h.buckets.map((b) => `完成率${b.label} ${b.count} 人，平均得分率 ${pct(b.avgPct)}`).join('；'));
  }
  add('关注名单', ['类别', '姓名', '学号', '情况', '建议'], a.watch.map((x) => [x.label, x.student.name, x.student.no, x.note, x.advice]));
  add('学生明细', ['名次', '姓名', '学号', '小组', '状态', '原始分', '得分率（%）', '标准分', '超过同学（%）', '距平均分', '前一场得分率（%）', '较前一场（百分点）', '名次进退', '相对自身（百分点）', '作业完成率（%）', '考试积分'],
    a.students.map((r) => [r.rank, r.student.name, r.student.no, r.group, r.mark, r.score, r.pct, r.z, r.beat, r.vsAvg, r.prevPct, r.change, r.rankMove, r.self, r.hwRate, r.points]),
    '同分并列。标准分 = (分数 − 平均分) ÷ 标准差。相对自身：本场相对全班的得分率差减去本人以往同科考试的平均相对差。');
  return t;
}

const esc = (x) => String(x).replace(/[&<>"]/g, (ch) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[ch]));
const cellText = (x) => (x == null ? '—' : typeof x === 'number' ? num(x) : String(x));

/** 可打印报告：指标卡、主要发现与各表（带条形） */
export function analysisHtml(a) {
  const s = a.summary;
  const kpi = [['平均分', num(s.avg)], ['平均得分率', pct(s.pct)], ['中位数', num(s.median)], ['最高 / 最低', `${num(s.max)} / ${num(s.min)}`],
    ['及格率', pct(s.passRate)], ['优秀率', pct(s.excellentRate)], ['标准差', num(s.std)], ['难度 / 区分度', `${coef(s.difficulty)} / ${coef(s.discrimination)}`]];
  const body = analysisTables(a).filter((t) => t.title !== '概览').map((t) => {
    const nums = t.bar == null ? [] : t.rows.map((r) => (typeof r[t.bar] === 'number' ? r[t.bar] : 0));
    const max = Math.max(0, ...nums);
    const rows = t.rows.map((r) => `<tr>${t.columns.map((_, i) => `<td>${i < r.length ? esc(cellText(r[i])) : ''}${i === t.bar && max > 0 && typeof r[i] === 'number' ? `<span class="bar" style="width:${Math.max(2, Math.round(r[i] / max * 120))}px"></span>` : ''}</td>`).join('')}</tr>`).join('');
    return `<h2>${esc(t.title)}</h2>${t.note ? `<p class="note">${esc(t.note)}</p>` : ''}${t.rows.length ? `<table><thead><tr>${t.columns.map((x) => `<th>${esc(x)}</th>`).join('')}</tr></thead><tbody>${rows}</tbody></table>` : '<p class="note">暂无记录</p>'}`;
  }).join('');
  return `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>考试分析 · ${esc(a.subtitle)}</title><style>
@page{size:A4;margin:12mm}body{font:14px/1.6 system-ui,sans-serif;margin:2em auto;padding:0 1em;color:#18243b;max-width:1100px}
h1{color:#164a87;margin:0}h2{color:#164a87;margin:28px 0 6px;break-after:avoid}.sub,.note{color:#5a6a82;margin:4px 0 12px}
.kpi{display:grid;grid-template-columns:repeat(4,1fr);gap:8px;margin:16px 0}.kpi div{border:1px solid #d5deea;border-radius:10px;padding:8px 12px}
.kpi b{display:block;font-size:22px}.kpi span{color:#5a6a82;font-size:12px}
ul.f{padding-left:18px}ul.f li{margin:4px 0}li.GOOD::marker{color:#169b68}li.WARN::marker{color:#e8792c}li.INFO::marker{color:#3482ff}
table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}th,td{padding:5px 6px;border-bottom:1px solid #d5deea;text-align:left}
th{background:#eaf1fb}tr{break-inside:avoid}thead{display:table-header-group}.bar{display:inline-block;height:9px;border-radius:5px;background:#3482ff;margin-left:6px;vertical-align:middle}
@media print{body{margin:0;padding:0;font-size:9pt}.kpi b{font-size:16px}}
</style><body><h1>考试分析报告</h1><p class="sub">${esc(a.subtitle)}</p><div class="kpi">${kpi.map(([k, v]) => `<div><b>${esc(v)}</b><span>${esc(k)}</span></div>`).join('')}</div>
<h2>主要发现</h2><ul class="f">${a.findings.map((f) => `<li class="${f.tone}">${esc(f.text)}</li>`).join('')}</ul>${body}</body></html>`;
}
