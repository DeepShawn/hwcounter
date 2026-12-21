// 与 app/src/test/.../ExamAnalysisModelTest.kt、ios/Tests/main.swift 使用同一组数据和期望值
import test from 'node:test';
import assert from 'node:assert/strict';
import { examAnalysis, analysisTables, analysisHtml, watchOf, shiftOf } from '../../web/js/examanalysis.js';
import { workbook } from '../../web/js/documents.js';

const day = 86400000;
const students = [...'ABCDEFGH'].map((id, i) => ({ id, no: '0' + (i + 1), name: id, group: '', gender: '' }));
const exam = { id: 'now', title: '<单测>', subject: '数学', date: 3 * day, fullScore: 50,
  scores: { A: 55, B: 50, C: 50, D: 30, E: 0, F: 9, G: -1, X: 50 }, absent: ['F', 'F'] };
const prev0 = { id: 'p0', title: '更早', subject: '数学', date: 0, fullScore: 100, scores: { A: 80, D: 70, B: 50, E: 20 } };
const prev1 = { id: 'p1', title: '上次', subject: '数学', date: day, fullScore: 100, scores: { A: 90, D: 60, F: 70, B: 40 } };
const skipped = { ...prev1, id: 'skip', date: 2 * day, skipAnalysis: true, scores: { A: 0 } };
const hw = (id, t, statuses) => ({ id, title: id, createdAt: t, statuses });
const c = { name: '班', students, exams: [prev0, prev1, skipped, exam], assignments: [
  hw('h1', day, { A: 'SUBMITTED', E: 'MISSING', B: 'SUBMITTED', D: 'SUBMITTED' }),
  hw('h2', 2 * day, { A: 'SUBMITTED', E: 'MISSING', B: 'LATE', D: 'MISSING' }),
  hw('h3', 3 * day, { A: 'SUBMITTED', E: 'MISSING', B: 'LEAVE', D: 'EXCELLENT' }),
  hw('old', -40 * day, { E: 'SUBMITTED' }),
] };
const a = examAnalysis(c, exam, { exam: { absent: -3 } });
const close = (x, y) => assert.ok(Math.abs(x - y) < 1e-9, `${x} ≈ ${y}`);

test('登记情况与整体指标', () => {
  assert.deepEqual(a.participation, { roster: 8, scored: 5, absent: 1, missing: 1, invalid: 1, outside: 1, conflicts: 1 });
  const s = a.summary;
  close(s.avg, 37); close(s.pct, 74); close(s.median, 50); close(s.q1, 30); close(s.q3, 50); close(s.std, Math.sqrt(416));
  close(s.passRate, 80); close(s.excellentRate, 60); assert.equal(s.fullMarks, 3);
  assert.deepEqual(a.bands.map((b) => b.count), [3, 0, 1, 0, 1]);
  assert.deepEqual([a.bins[0].count, a.bins[6].count, a.bins[9].count, a.bonus], [1, 1, 2, 1]);
});

test('名次、标准分与关注名单', () => {
  assert.deepEqual(a.students.map((r) => r.student.id), [...'ABCDEFGH']);
  assert.deepEqual(a.students.map((r) => r.rank), [1, 2, 2, 4, 5, null, null, null]);
  close(a.students[0].z, 18 / Math.sqrt(416));
  assert.deepEqual(a.students.slice(0, 5).map((r) => r.beat), [100, 50, 50, 25, 0]);
  assert.equal(a.students[5].points, -3);
  assert.equal(a.students[6].mark, '成绩异常');
  assert.deepEqual(watchOf(a, 'LOW').map((x) => x.student.id), ['E']);
  assert.deepEqual(watchOf(a, 'BELOW_SELF').map((x) => x.student.id), ['D']);
  assert.deepEqual(['ABSENT', 'MISSING', 'INVALID'].flatMap((k) => watchOf(a, k).map((x) => x.student.id)), ['F', 'H', 'G']);
});

test('同科对比、走势、个人发挥与作业关联', () => {
  const cmp = a.compare;
  assert.equal(cmp.exam.title, '上次');
  assert.deepEqual(cmp.moves.map((m) => m.student.id), ['A', 'B', 'D']);
  close(cmp.change, 80 / 3);
  assert.deepEqual(cmp.risers.map((m) => m.student.id), ['B', 'A']);
  assert.deepEqual([cmp.up, cmp.flat, cmp.down], [2, 1, 0]);
  assert.deepEqual(cmp.matrix, [[1, 0, 0, 0], [0, 0, 0, 0], [0, 0, 1, 0], [1, 0, 0, 0]]);
  assert.deepEqual(cmp.toPass.map((s) => s.id), ['B']); assert.equal(cmp.levelUp, 1);
  assert.deepEqual(a.trend.map((t) => t.exam.title), ['更早', '上次', '<单测>']);
  [55, 65, 74].forEach((x, i) => close(a.trend[i].pct, x));
  assert.equal(a.form.counted, 3);
  assert.deepEqual(a.form.above.map((x) => x.student.id), ['B', 'A']); close(a.form.above[0].delta, 41);
  assert.deepEqual(a.form.below.map((x) => x.student.id), ['D']);
  const h = a.homework;
  assert.equal(h.assignments, 3);
  assert.deepEqual(h.points.map((p) => p.student.id), ['A', 'D', 'E']);
  close(h.points[1].rate, 200 / 3);
  assert.equal(a.students[1].hwRate, null);
  assert.deepEqual(h.buckets.map((b) => b.count), [1, 0, 2]);
});

test('达线、分层、变化分布与趋势线', () => {
  assert.deepEqual(a.lines.map((l) => l.pct), [100, 90, 85, 80, 75, 70, 60, 50, 40]);
  assert.deepEqual(a.lines.map((l) => l.count), [3, 3, 3, 3, 3, 3, 4, 4, 4]);
  close(a.lines.at(-1).rate, 80);
  assert.deepEqual(a.tiers.map((t) => t.count), [2, 1, 2]);
  close(a.tiers[0].avgPct, 105); close(a.tiers[1].avgPct, 100); close(a.tiers[2].avgPct, 30);
  close(a.tiers[2].minPct, 0); close(a.tiers[0].maxPct, 110);
  assert.equal(a.groups.length, 1); assert.deepEqual(a.groups[0].bands, [3, 0, 1, 0, 1]);
  assert.deepEqual(a.compare.shifts, [0, 0, 0, 1, 0, 0, 2]);
  [0, 25, 60].forEach((x, i) => close(a.trend[i].excellentRate, x));
  close(a.homework.slope, 15 / 14); close(a.homework.intercept, -20 / 7);
  assert.deepEqual([-15, -14.9, -8, -3, -2.9, 2.9, 3, 7.9, 8, 14.9, 15].map(shiftOf), [0, 1, 1, 2, 3, 3, 4, 4, 5, 5, 6]);
});

test('主要发现', () => {
  const t = a.findings.map((f) => f.text);
  assert.ok(t.includes('与「上次」相比，两场都有成绩的 3 人平均得分率提高 27 个百分点（63% → 90%）。'));
  assert.ok(t.includes('1 人由不及格转为及格，0 人跌破及格线；共 1 人升档、0 人降档。'));
  assert.ok(t.includes('本场是近 3 场数学考试中平均得分率最高的一次。'));
  assert.ok(t.includes('低于自身以往水平：D，建议了解原因。'));
  assert.ok(t.includes('成绩最集中在 90–100%（2 人，占 40%）。'));
  assert.ok(t.includes('2 人提高 8 个百分点以上，0 人下降 8 个百分点以上。'));
  assert.equal(t.at(-1), '1 人未录入、1 份成绩异常，统计还不完整。');
  assert.equal(examAnalysis(c, { ...exam, fullScore: 0 }).findings[0].text, '满分设置无效，得分率、分数线和分布都无法计算，请先修改考试满分。');
  const empty = examAnalysis(c, { id: 'x', title: '空', subject: '', date: 0, fullScore: 100, scores: {}, absent: [] });
  assert.equal(empty.findings[0].text, '还没有有效成绩，录入成绩后即可查看分析。');
  assert.equal(empty.compare, null); assert.equal(empty.compareNote, '本场未设置科目，无法与其他考试对比');
});

test('导出', async () => {
  assert.ok(analysisHtml(a).includes('&lt;单测&gt;'));
  assert.ok(!analysisHtml(a).includes('<单测>'));
  const titles = analysisTables(a).map((t) => t.title);
  assert.deepEqual(titles, ['概览', '分档', '分数段', '达线情况', '三段分层', '小组与性别', '同科对比', '档位流向', '变化分布', '进退明细', '历次走势', '作业关联', '关注名单', '学生明细']);
  const blob = workbook({ tables: analysisTables(a) });
  assert.ok(blob.size > 1000);
});
