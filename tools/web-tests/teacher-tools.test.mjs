import test from 'node:test';
import assert from 'node:assert/strict';
import { examColumns } from '../../web/js/imports.js';
import { hashData } from '../../web/js/cloud.js';
import { makeDraft, applyDraft } from '../../web/js/stats.js';
import { deleteStudent, importRoster } from '../../web/js/ops.js';
import { normalizeData } from '../../web/js/model.js';
import { matchLines, seamPeaks, aiRequest, scanPrefs } from '../../web/js/scan.js';

const students = ['甲同学','乙同学','丙同学'].map((name,i) => ({name, no:'0'+(i+1), id:'s'+i}));
test('无表头低分与学号同值，不能误吞成绩列', () => {
  for (const t of ['甲同学 2\n乙同学 1','01 甲同学 2\n02 乙同学 1','01 2\n02 1']) {
    const r = examColumns(t,students);
    assert.deepEqual(r.columns[0].values,{s0:2,s1:1});
  }
});
test('同名学生、姓名与学号冲突、重复行需核对', () => {
  const list = [...students,{id:'same',name:'甲同学',no:'04'}];
  const r = examColumns('姓名,学号,数学,语文\n甲同学,04,0,缺考\n甲同学,,0,1\n乙同学,03,100,80\n甲同学,04,99,80',list);
  assert.equal(r.unmatched.length,3);
  assert.deepEqual(r.columns.map((col) => col.values),[{same:0},{same:'缺考'}]);
});
const base = normalizeData({classes:[{ id:'c',students,assignments:[{ id:'a',title:'作业',statuses:{s0:'MISSING',s1:'MISSING'},makeup:['s0','s1'],reviewFailed:['s1'],graded:true,grades:{s0:75} }],
  reps:['s0'],settlements:[{id:'ss'}],seating:{seats:{s0:0}} }]});
test('草稿按字段合并，保留并发登记和评语，状态改变清理关联标记', () => {
  const remote = structuredClone(base);
  const c = base.classes[0]; const a = c.assignments[0];
  const draft = makeDraft(c,a); draft.statuses.s1 = 'SUBMITTED'; draft.comments.s0 = '本机批注';
  const other = remote.classes[0].assignments[0];
  other.statuses.s0 = 'EXCELLENT'; other.comments.s1 = '平板批注';
  const out = applyDraft(remote,draft).classes[0].assignments[0];
  assert.deepEqual(out.statuses,{s0:'EXCELLENT',s1:'SUBMITTED'});
  assert.deepEqual(out.comments,{s0:'本机批注',s1:'平板批注'});
  assert.deepEqual(out.reviewFailed,[]); assert.deepEqual(out.grades,{s0:75});
  assert.deepEqual(out.makeup,['s0']);
});
test('删除学生或替换名单不留下旧学生的评分、课代表、结算和座位', () => {
  const c = base.classes[0];
  assert.deepEqual(deleteStudent(c,'s0').assignments[0].grades,{});
  const out = importRoster(c,[],true);
  assert.deepEqual(out.reps,[]); assert.deepEqual(out.settlements,[]); assert.equal(out.seating,null);
});
test('二维码和条纹识别，本机默认不用 AI，非安全服务地址提前拒绝', async () => {
  assert.equal(matchLines([{text:'HW:02'}],students)[0].student.id,'s1');
  assert.deepEqual(matchLines([{text:'HW:1234'}],students),[]);
  assert.deepEqual(seamPeaks([250,250,20,250,250,250,10,250,250]),[2,6]);
  assert.ok(!scanPrefs().enabled);
  await assert.rejects(aiRequest({baseUrl:'http://example.invalid'},'models'),/HTTPS/);
});

test('首次上传和重开后的数据比较一致，后续实质改动仍可识别', async () => {
  const draft = makeDraft(base.classes[0],null,{title:'定时草稿',statuses:{s0:'SUBMITTED'}});
  const saved = applyDraft(base,draft);
  const reloaded = normalizeData(JSON.parse(JSON.stringify(saved)));
  assert.equal(await hashData(saved),await hashData(reloaded));
  reloaded.classes[0].assignments.at(-1).statuses.s0 = 'MISSING';
  assert.notEqual(await hashData(saved),await hashData(reloaded));
});
