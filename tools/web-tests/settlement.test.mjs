import test from 'node:test';
import assert from 'node:assert/strict';
import { normalizeData, studentStats, rechargeScores } from '../../web/js/model.js';
import { merge } from '../../web/js/cloud.js';
import { applyScheduled, confirmSettlement, undoSettlement, previewSettlement } from '../../web/js/settlement.js';

const data = (rows, groups = {}) => normalizeData({
  settings: { rules: { settlement: { spreadEnabled: false } } },
  classes: [{
    id: 'class', name: '一班',
    students: Object.keys(rows).map((id) => ({ id, name:id, no:id, group: groups[id] || '' })),
    assignments: Array.from({ length: Math.max(...Object.values(rows).map((a) => a.length)) }, (_, i) => ({
      id: 'a' + i, title: '作业' + i, createdAt: (i + 1) * 1000,
      statuses: Object.fromEntries(Object.entries(rows).filter(([,v]) => v[i]).map(([id,v]) =>
        [id, ({ S:'SUBMITTED', T:'LATE', L:'LEAVE', M:'MISSING' })[v[i]]])),
    })),
  }],
});
const scores = (c, rules) => studentStats(c,rules).map((r) => r.score);
const s = (n) => 'S'.repeat(n);
const m = (n) => 'M'.repeat(n);

test('Android 档位样本，迟交、连续缺交、请假及未登记', () => {
  const d = data({ full:s(20), late:s(19)+'T', r90:s(18)+'MS', r85:s(17)+m(3), r75:s(15)+m(5), low:s(10)+m(10), few:'SLL' });
  const r = previewSettlement(d.classes[0],d.settings.rules,1e6);
  assert.deepEqual(r.lines.map((l) => l.delta), [5,3,3,-2,-7,-10,0]);
  assert.equal(r.lines.at(-1).skipped,true);
  assert.equal(r.lines.at(-1).expected,1);
});
test('按作业重置后只计算本轮，保留上一轮作进步对比并核算小组奖', () => {
  const d = data({ a:m(8)+s(8), b:s(16), c:s(12)+'MSSS', d:s(13)+'MSS' }, {a:'一',b:'一',c:'二',d:'二'});
  const c = d.classes[0]; const rules = d.settings.rules;
  const next = rechargeScores(c,rules,['a','b','c','d'],100,'',50000,{assignmentId:c.assignments[8].id, effectiveAt:9000});
  const preview = previewSettlement(next,rules,1e6);
  assert.equal(preview.lines[0].expected,8);
  assert.deepEqual(preview.lines.map((l) => l.delta), [9,7,0,0]);
});
test('结算接新一轮，撤销结算时还原关联重置及全部流水', () => {
  const d = data({ x:s(6),y:m(6) });
  const c = d.classes[0]; const rules = d.settings.rules;
  const preview = previewSettlement(c,rules,1e6);
  const out = confirmSettlement(c,rules,preview,100);
  assert.deepEqual(scores(out,rules), [105,90]);
  const restored = undoSettlement(out,preview.id);
  assert.deepEqual(scores(restored,rules),scores(c,rules));
  assert.deepEqual(restored.recharges,[]); assert.deepEqual(restored.scores,[]);
});
test('按月自动结算，跨设备合并不重复计分，撤销后不会补回', () => {
  const d = data({ x:s(6),y:m(6) }); const rules = d.settings.rules;
  const c = rechargeScores(d.classes[0],rules,['x','y'],100,'',10000,{effectiveAt:10000});
  c.recharges[0].id = 'auto-202612';
  d.classes = [c]; rules.settlement.autoSince = 20000;
  assert.equal(applyScheduled(d),d);
  rules.settlement.autoSince = 1;
  const done = applyScheduled(d);
  assert.equal(applyScheduled(done),done);
  assert.deepEqual(scores(done.classes[0],rules),[105,90]);
  const merged = merge(done,applyScheduled(d)); const id = 'auto-settle-202612';
  assert.deepEqual(merged.classes[0].scores.map((e) => e.id),[id+'-x',id+'-y']);
  const undo = { ...done,classes:[undoSettlement(done.classes[0],id)] };
  for (const v of [undo,merge(undo,done),merge(done,undo)]) {
    assert.equal(applyScheduled(v),v);
    assert.deepEqual(v.classes[0].settlements,[]);
    assert.deepEqual(scores(v.classes[0],rules),[100,100]);
  }
});
test('区分度同分并列，跳过的考试不参与', () => {
  const d = data({ a:s(6),b:s(6),c:m(6) }); const rules = d.settings.rules;
  rules.settlement.spreadEnabled = true;
  const c = d.classes[0];
  c.exams = [{ date: 1300, scores: { a:1,b:99,c:100 },fullScore:100,skipAnalysis:true }];
  const r = previewSettlement(c,rules,1e6);
  assert.deepEqual(r.lines.map((l) => l.rank),[1,1,3]);
  assert.ok(r.lines[0].spread > 0 && r.lines[2].spread < 0);
});
