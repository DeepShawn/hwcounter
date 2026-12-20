import test from 'node:test';
import assert from 'node:assert/strict';
import { gradeStat, gradeReport, gradeOf, cleanGrade, normalizeData } from '../../web/js/model.js';
import * as O from '../../web/js/ops.js';

// 与安卓 GradingTest.kt 同一组数据，四端结果一致
const students = ['A', 'B', 'C', 'D', 'E', 'F'].map((id, i) => ({ id, no: String(i + 1), name: id }));
const a = {
  id: 'a', title: '练习', createdAt: 1000, graded: true,
  statuses: { A: 'SUBMITTED', B: 'SUBMITTED', C: 'MISSING', D: 'LEAVE', F: 'SUBMITTED' },
  grades: { A: 100, B: 75, C: 40, D: 90, F: 85 },
};

test('grade statistics look only at completion and leave out students on leave', () => {
  const st = gradeStat(students, a);
  assert.equal(st.count, 4); assert.equal(st.leave, 1); assert.equal(st.ungraded, 1);
  assert.equal(st.avg, 75); assert.equal(st.median, 80); assert.equal(st.max, 100); assert.equal(st.min, 40);
  assert.ok(Math.abs(st.std - 22.0794) < 1e-4);
  assert.deepEqual([st.fullRate, st.highRate, st.passRate, st.lowRate], [0.25, 0.5, 0.75, 0.25]);
  assert.deepEqual(st.bins.map((b) => b[1]), [0, 0, 0, 0, 1, 0, 0, 1, 1, 1]);
  assert.equal(st.bins[9][0], '90–100');
  assert.equal(gradeOf(a, 'D'), null);
});

test('the class report averages graded assignments only', () => {
  const b = { id: 'b', title: '第二次', createdAt: 1001, graded: true, statuses: {}, grades: { A: 90, C: 20 } };
  const off = { id: 'x', title: '没开评分', createdAt: 5, statuses: {}, grades: { A: 0 } };
  const r = gradeReport({ students, assignments: [a, b, off] });
  assert.deepEqual(r.assignments.map((x) => x.a.id), ['a', 'b']);
  assert.ok(Math.abs(r.avg - (100 + 75 + 40 + 85 + 90 + 20) / 6) < 1e-9);
  assert.equal(r.students.find((x) => x.student.id === 'A').avg, 95);
  assert.deepEqual(r.low.map((x) => x.student.id), ['C']);
  assert.deepEqual(r.top.map((x) => x.student.id), ['A']);
  assert.equal(gradeReport({ students, assignments: [off] }), null);
});

test('grades are clamped, cleared and kept through a conflict merge', async () => {
  let c = { id: 'c', students, assignments: [a] };
  c = O.setGrades(c, 'a', ['E'], 123.456);
  c = O.setGrades(c, 'a', ['A'], null);
  assert.equal(c.assignments[0].grades.E, 100);
  assert.equal('A' in c.assignments[0].grades, false);
  assert.equal(cleanGrade(66.66), 66.7); assert.equal(cleanGrade(-5), 0);
  const made = O.createAssignment({ students, assignments: [] }, '新作业', '', 1, true);
  assert.equal(made.c.assignments[0].graded, true);
  assert.deepEqual(made.c.assignments[0].grades, {});

  const { merge } = await import('../../web/js/cloud.js');
  const wrap = (x) => ({ version: 1, settings: {}, classes: [{ id: 'c', name: '班', students, scores: [], recharges: [], exams: [], assignments: [x] }] });
  const remote = wrap({ id: 'a', title: '练习', createdAt: 1, statuses: {}, graded: true, grades: { A: 80, B: 60 } });
  const local = wrap({ id: 'a', title: '练习', createdAt: 1, statuses: {}, grades: { B: 70, C: 50 } });
  const m = merge(local, remote).classes[0].assignments[0];
  assert.equal(m.graded, true);
  assert.deepEqual(m.grades, { A: 80, B: 70, C: 50 });
  // 规范化后字段保留（旧数据没有这两个字段也能读）
  const n = normalizeData(wrap({ id: 'a', title: '练习', createdAt: 1, statuses: {}, graded: true, grades: { A: 80 } })).classes[0].assignments[0];
  assert.equal(n.graded, true); assert.deepEqual(n.grades, { A: 80 });
});
