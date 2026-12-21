// 单场报告与 Android、Windows、iOS 采用相同的人群、分档及百分位。只分析已记录的总分。
import { compareStudentNumbers, examDelta } from './model.js';
import { examStat, examRanks, previousExam, quantile, fmtDay, difficultyText, discriminationText } from './analytics.js';

const mean = (v) => v.length ? v.reduce((s, x) => s + x, 0) / v.length : null;
const rate = (n, total) => total ? n / total * 100 : null;
const diff = (x, y) => x == null || y == null ? null : x - y;
const count = (list, f) => list.filter(f).length;
const fmt = (x) => +x.toFixed(2);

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
  const ordered = [...records].sort((a, b) => (ranks[a.s.id] ?? Infinity) - (ranks[b.s.id] ?? Infinity));
  const pct = (score) => score == null || !full ? null : score / full * 100;
  return { full, records, ordered, clean, stats, ranks, pct, values: Object.values(scores).sort((a, b) => a - b) };
}

export function singleExamReport(c, e, rules = {}) {
  const { full, records, ordered, clean, stats, ranks, pct, values: v } = examSample(c, e);
  const n = v.length; const avg = mean(v);
  const prior = e.subject?.trim() && previousExam(c, e);
  const prev = prior ? examSample(c, prior) : null;
  const tables = [];
  const add = (title, columns, rows, note = '', barColumn) => tables.push({ title, columns, rows, note, barColumn });
  const ids = new Set(records.map(({ s }) => s.id));
  const outside = count([...new Set([...Object.keys(e.scores || {}), ...(e.absent || [])])], (id) => !ids.has(id));
  const conflicts = count(clean.absent, (id) => e.scores?.[id] != null);
  const overview = [['班级', c.name], ['考试', e.title], ['科目', e.subject?.trim() || '未设置'], ['考试日期', fmtDay(e.date)],
    ['满分', full, full ? '' : '满分无效，请先更正'], ['汇总统计', e.skipAnalysis ? '不计入分析' : '计入分析']];
  if (e.note) overview.push(['考试备注', e.note]);
  overview.push(['名单人数', records.length, '按当前班级名单']);
  for (const mark of ['已录入', '缺考', '未录入', '成绩异常']) overview.push([mark, count(records, (r) => r.mark === mark)]);
  overview.push(['登记覆盖率（%）', rate(n + stats.absent, records.length), '有效成绩与缺考登记之和 ÷ 名单人数']);
  if (outside) overview.push(['名单外记录', outside, '按学生 ID 去重，排除于报告统计']);
  if (conflicts) overview.push(['同时有成绩和缺考标记', conflicts, '这类记录按缺考统计']);
  add('概览', ['项目', '结果', '口径'], overview);
  const q1 = n ? quantile(v, 0.25) : null; const q3 = n ? quantile(v, 0.75) : null;
  const k = Math.max(1, Math.round(n * 0.27));
  const top = n >= 4 ? pct(mean(v.slice(-k))) : null; const bottom = n >= 4 ? pct(mean(v.slice(0, k))) : null;
  add('成绩指标', ['指标', '数值', '说明'], [
    ['平均分', avg, `以 ${n} 份有效总分为分母`], ['平均得分率（%）', pct(avg), '平均分 ÷ 满分'],
    ['最低分', v[0] ?? null], ['最高分', v.at(-1) ?? null], ['极差', n ? stats.max - stats.min : null, '最高分减最低分'],
    ['第 25 百分位（Q1）', q1], ['中位数（Q2）', n ? stats.median : null], ['第 75 百分位（Q3）', q3],
    ['四分位距', diff(q3, q1), '中间 50% 的分数跨度'], ['标准差', n ? stats.std : null, '总体标准差'],
    ['最高约 27% 平均得分率（%）', top], ['最低约 27% 平均得分率（%）', bottom],
    ['高低分组得分率差（百分点）', diff(top, bottom), '至少 4 份有效成绩时计算'],
    ['难度参考', pct(avg) == null ? null : difficultyText((pct(avg) + 1e-9) / 100), '根据本班平均得分率估计，受学生构成影响'],
    ['区分度参考', top == null ? null : discriminationText((top - bottom + 1e-9) / 100), '依据高低分组得分率差，小样本仅供参考'],
  ], '四分位数使用线性插值。有效成绩可包含超满分的加分成绩。');
  const levels = [['低分（<40%）', 40], ['及格（≥60%）', 60], ['良好（≥75%）', 75], ['优秀（≥85%）', 85], ['满分及以上（≥100%）', 100]];
  add('达标情况', ['指标', '分数线', '人数', '有效成绩占比（%）'], levels.map(([label, cut], i) => {
    if (!full) return [label, null, null, null];
    const line = full * cut / 100; const num = count(v, (x) => i ? x >= line : x < line);
    return [label, line, num, rate(num, n)];
  }), '及格、良好、优秀和满分率为累计比例。缺考、未录入及异常成绩不进入分母。');
  const bands = [];
  if (full) {
    for (let i = 0; i < 10; i++) {
      const lo = full * i / 10; const hi = full * (i + 1) / 10;
      const num = count(v, (x) => x >= lo && (x < hi || (i === 9 && x === hi)));
      bands.push([`${i * 10}%–${(i + 1) * 10}%`, `${fmt(lo)}–${fmt(hi)}`, num, rate(num, n)]);
    }
    const bonus = count(v, (x) => x > full);
    bands.push(['>100%', `>${full}`, bonus, rate(bonus, n)]);
  }
  add('分数分布', ['得分率区间', '原始分区间', '人数', '有效成绩占比（%）'], bands, '每档含下限，末档也含 100%。超满分单列。', 2);
  const groups = new Map();
  for (const row of records) {
    if (!groups.has(row.group)) groups.set(row.group, []);
    groups.get(row.group).push(row);
  }
  const groupRows = [...groups].map(([name, rows]) => {
    const a = rows.map((r) => r.score).filter((s) => s != null).sort((a, b) => a - b);
    const m = mean(a); const p = pct(m);
    const over = (cut) => full && rate(count(a, (x) => x >= full * cut / 100), a.length);
    const marks = (label) => count(rows, (x) => x.mark === label);
    return { p, row: [name, rows.length, a.length, marks('缺考'), marks('未录入'), marks('成绩异常'), m,
      a.length ? quantile(a, 0.5) : null, p, diff(p, pct(avg)), over(60), over(85)] };
  }).sort((a, b) => (b.p ?? -1) - (a.p ?? -1)).map((x) => x.row);
  add('小组对比', ['小组', '名单人数', '有效成绩', '缺考', '未录入', '异常', '平均分', '中位数', '平均得分率（%）', '距全班平均（百分点）', '及格率（%）', '优秀率（%）'], groupRows, '各组采用当前分组，并以本组有效成绩为分母。');
  const follow = []; const details = []; const now = []; const before = []; const changes = [];
  for (const { s, group, mark, score } of ordered) {
    const priorScore = prev?.clean.scores[s.id] ?? null;
    const p = pct(score); const old = prev?.pct(priorScore) ?? null;
    if (p != null && old != null) { now.push(p); before.push(old); changes.push(p - old); }
    let reason = ''; let gap = null;
    if (score == null) reason = mark;
    else if (p != null && p < 60) {
      reason = p < 40 ? '低于满分的 40%' : p < 55 ? '低于及格线' : '接近及格线';
      gap = full * 60 / 100 - score;
    } else if (p >= 80 && p < 85) { reason = '接近优秀线'; gap = full * 85 / 100 - score; }
    if (reason) {
      const action = ({ '缺考': '确认缺考原因与补考安排', '未录入': '对照原卷核对登记', '成绩异常': '对照原卷核对登记',
        '低于满分的 40%': '单独核对基础题失分，安排分步练习', '低于及格线': '归类错题，复测基础题' })[reason]
        || '按差距选取可追回分数的题目，订正后复测';
      follow.push([s.name, s.no, group, reason, score, gap, action]);
    }
    details.push([s.name, s.no, group, mark, ranks[s.id] ?? null, score, p, diff(score, avg), prev?.ranks[s.id] ?? null, priorScore, old, diff(p, old), diff(prev?.ranks[s.id], ranks[s.id]), examDelta(rules, clean, s.id)]);
  }
  const pass = (v) => rate(count(v, (x) => x >= 60 - 1e-9), v.length);
  const compare = prev ? [
    ['对比考试', prior.title], ['对比日期', fmtDay(prior.date)], ['满分', full, prev.full], ['各场有效成绩', n, prev.values.length],
    ['两场都有可比成绩', now.length], ['同一批学生平均得分率（%）', mean(now), mean(before), mean(changes)],
    ['同一批学生及格率（%）', pass(now), pass(before)],
    ['由不及格转为及格', count(now, (x, i) => before[i] < 60 - 1e-9 && x >= 60 - 1e-9)],
    ['由及格转为不及格', count(now, (x, i) => before[i] >= 60 - 1e-9 && x < 60 - 1e-9)],
    ['得分率上升人数', count(changes, (x) => x > 1e-9)], ['得分率持平人数', count(changes, (x) => Math.abs(x) <= 1e-9)],
    ['得分率下降人数', count(changes, (x) => x < -1e-9)],
  ] : [['可比情况', e.subject?.trim() ? '无更早且计入分析的同科考试' : '本场未设置科目']];
  add('同科对比', ['项目', '本场／结果', '前一场', '变化（百分点）'], compare, '比较两场都有有效成绩的学生，按各场满分折算得分率。各场名次以该场全部有效成绩计算。');
  add('关注与核对', ['姓名', '学号', '小组', '项目', '原始分', '距对应分数线', '跟进建议'], follow, '接近分数线按低于该线 5 个百分点以内筛选。该表也列出需要核对的录入状态。');
  add('学生明细', ['姓名', '学号', '小组', '状态', '名次', '原始分', '得分率（%）', '距平均分', '前场名次', '前场原始分', '前场得分率（%）', '较前场变化（百分点）', '名次进退（正数上升）', '考试积分'], details, '同分并列并跳过后续名次。考试积分按当前考试计分规则列示。');
  const above = (p) => full && rate(count(v, (x) => x >= full * p / 100), n);
  const highlights = [['有效成绩', n + ' / ' + records.length], ['平均分', avg],
    ['及格率', above(60), '%'], ['优秀率', above(85), '%']];
  return { highlights, title: '单场分析报告', subtitle: [c.name, e.title, e.subject, fmtDay(e.date)].filter(Boolean).join(' · '),
    fileStem: `${c.name}_${e.title}_单场考试分析_${fmtDay(e.date)}`, tables };
}
