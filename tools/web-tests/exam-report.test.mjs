import test from 'node:test';
import assert from 'node:assert/strict';
import { singleExamReport } from '../../web/js/examreport.js';
import { workbook, reportHtml } from '../../web/js/documents.js';

const students = [...'ABCDEFGH'].map((id, i) => ({ id, no: '0' + (i + 1), name: id, group: i < 5 ? '一组' : '' }));
const exam = { id: 'e', title: '<单测>', subject: '数学', date: 3, fullScore: 50,
  scores: { A: 55, B: 50, C: 50, D: 30, E: 0, F: 9, G: -1, X: 50 }, absent: ['F', 'F'], note: '<img src=x onerror="x()">' };
const prev = { id: 'p', title: '上次', subject: '数学', date: 1, fullScore: 100, scores: { A: 90, D: 60, F: 70 } };
const c = { name: '班', students, exams: [prev, { ...prev, id: 'skip', date: 2, skipAnalysis: true }, exam] };
const r = singleExamReport(c, exam, { exam: { absent: -3 } });
const table = (title, report = r) => report.tables.find((t) => t.title === title).rows;
test('排除名单外和异常成绩，零分、加分、缺考优先及同分并列', () => {
  const overview = Object.fromEntries(table('概览'));
  assert.equal(overview['已录入'], 5); assert.equal(overview['缺考'], 1);
  assert.equal(overview['成绩异常'], 1); assert.equal(overview['未录入'], 1);
  assert.equal(overview['登记覆盖率（%）'], 75); assert.equal(overview['名单外记录'], 1);
  assert.deepEqual(table('学生明细').map((row) => row[4]), [1, 2, 2, 4, 5, null, null, null]);
  assert.equal(table('学生明细')[5].at(-1), -3);
  assert.equal(table('小组对比')[1][6], null);
  assert.equal(table('成绩指标')[0][1], 37);
  assert.deepEqual(table('分数分布').map((row) => row[2]), [1,0,0,0,0,0,1,0,0,2,1]);
  assert.equal(table('达标情况')[1][2], 4);
});
test('同科只比较两场都有成绩的人，按不同满分折算', () => {
  const compare = table('同科对比');
  assert.equal(compare[4][1], 2);
  assert.ok(Math.abs(compare[5][3] - 10) < 1e-9);
  assert.deepEqual(compare.slice(-3).map((r) => r[1]), [1,1,0]);
  assert.equal(table('学生明细')[1][11], null);
});
test('空样本、无满分、未设科目和临界分', () => {
  const empty = singleExamReport(c, { ...exam, scores: {}, absent: [] });
  assert.equal(table('成绩指标', empty)[0][1], null);
  assert.equal(table('达标情况', empty)[1][3], null);
  const bad = singleExamReport(c, { ...exam, fullScore: 0, subject: '' });
  assert.equal(table('成绩指标', bad)[1][1], null);
  assert.equal(table('分数分布', bad).length, 0);
  assert.equal(table('同科对比', bad).length, 1);
  const near = singleExamReport(c, { ...exam, scores: { A: 27.5, B: 40, C: 42.5 } });
  assert.deepEqual(table('关注与核对', near).slice(0, 2).map((r) => r[5]), [2.5, 2.5]);
});
test('导出八张工作表，成绩为数值，学号为文本，打印版转义用户输入', async () => {
  const bytes = Buffer.from(await workbook(r).arrayBuffer()).toString();
  assert.equal((bytes.match(/<worksheet /g) || []).length, 8);
  assert.match(bytes, />01<\/t>/); assert.match(bytes, /<v>55<\/v>/);
  const doc = reportHtml(r);
  assert.ok(!doc.includes('<img')); assert.match(doc, /&lt;单测&gt;/);
  for (const { title } of r.tables) assert.ok(doc.includes(title));
});
test('及格线两侧、分段边界和跟进建议', () => {
  const report = singleExamReport(c, { ...exam, fullScore: 90, scores: { A: 49, D: 54, F: 63 }, absent: [] });
  assert.equal(table('分数分布', report)[7][2], 1);
  assert.equal(Object.fromEntries(table('同科对比', report))['由及格转为不及格'], 1);
  assert.equal(table('学生明细', report)[2].at(-2), -2);
  assert.deepEqual(table('关注与核对', report)[0].slice(3), ['低于及格线', 49, 5, '归类错题，复测基础题']);
  assert.equal(Object.fromEntries(table('成绩指标', report))['区分度参考'], null);
});
test('高低组相差正好40个百分点时不因浮点误差降档', () => {
  const report = singleExamReport(c,{...exam,fullScore:120,scores:{A:107,B:96,C:95,D:84,E:72,F:71,G:70,H:68},absent:[]});
  const boundary = singleExamReport(c,{...exam,fullScore:120,scores:{A:100,B:68,C:65,D:52},absent:[]});
  assert.equal(Object.fromEntries(table('成绩指标',boundary))['区分度参考'],'很好');
  assert.equal(report.highlights[0][1],'8 / 8');
});
