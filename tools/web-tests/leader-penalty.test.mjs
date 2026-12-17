import test from 'node:test';
import assert from 'node:assert/strict';
import { autoPoints, defaultRules, leaderPenaltyPoints, normalizeData, rechargeScores, studentStats } from '../../web/js/model.js';

const rules = { ...defaultRules(), roundPoints: false, leaderPenaltyEnabled: true, leader: { enabled: false }, groupRank: { enabled: false }, escalation: { mode: 1 } };
const classroom = (...marks) => ({
  id: 'c', groupLeaders: { 一组: 'leader' }, scores: [], recharges: [], exams: [],
  students: [{ id: 'leader', no: '01', name: '组长', group: '一组' }, { id: 'member', no: '02', name: '组员', group: '一组' }],
  assignments: marks.map((mark, i) => ({ id: `a${i}`, title: `作业${i + 1}`, createdAt: (i + 1) * 1000, statuses: { leader: i === 2 ? 'MISSING' : 'SUBMITTED', member: mark } })),
});

test('the leader absorbs half from the second miss and keeps their own absence count', () => {
  const c = classroom('MISSING', 'MISSING', 'MISSING');
  assert.deepEqual({ ...leaderPenaltyPoints(c, rules).leader }, { a1: -2, a2: -4 });
  const [leader, member] = studentStats(c, rules);
  assert.equal(leader.score, 92);
  assert.equal(leader.missing, 1);
  assert.equal(member.score, 86);
});

test('an intermittent miss may cost more without becoming a consecutive miss', () => {
  const c = classroom('MISSING', 'SUBMITTED', 'MISSING');
  assert.equal(autoPoints(c, rules, 'member').a2, -4);
  assert.deepEqual(Object.keys(leaderPenaltyPoints(c, rules)), []);
  for (const status of ['LEAVE', 'NONE']) {
    const interrupted = classroom('MISSING', status, 'MISSING');
    assert.equal(autoPoints(interrupted, rules, 'member').a2, -4);
    assert.deepEqual(Object.keys(leaderPenaltyPoints(interrupted, rules)), []);
  }
  assert.deepEqual(Object.keys(leaderPenaltyPoints({ ...c, groupLeaders: { 一组: 'not-enrolled' } }, rules)), []);
});

test('resets restart the member streak and separately exclude older charges from leader totals', () => {
  const c = classroom('MISSING', 'MISSING', 'MISSING');
  const member = rechargeScores(c, rules, ['member'], 100, '', 4000, { assignmentId: 'a2' });
  assert.deepEqual({ ...leaderPenaltyPoints(member, rules).leader }, { a1: -2 });
  const leader = rechargeScores(c, rules, ['leader'], 80, '', 4000, { assignmentId: 'a2' });
  assert.equal(studentStats(leader, rules)[0].score, 74);
});

test('several members add their actual halves and old settings default to off', () => {
  const c = classroom('MISSING', 'MISSING');
  c.students.push({ id: 'extra', no: '03', name: '乙', group: '一组' });
  for (const a of c.assignments) a.statuses.extra = 'MISSING';
  const fixed = { ...rules, missing: -3.5, escalation: { enabled: false } };
  assert.deepEqual({ ...leaderPenaltyPoints(c, fixed).leader }, { a1: -3.5 });
  assert.equal(normalizeData({}).settings.rules.leaderPenaltyEnabled, false);
  assert.equal(normalizeData({ settings: { rules: { leaderPenaltyEnabled: true } } }).settings.rules.leaderPenaltyEnabled, true);
});

test('a makeup halves the member deduction, still counts as missing and still charges the leader', async () => {
  const { leaderPenaltySources, leaderPenaltyNote } = await import('../../web/js/model.js');
  const c = classroom('MISSING', 'MISSING', 'MISSING');
  c.assignments[2].makeup = ['member'];
  assert.equal(autoPoints(c, rules, 'member').a2, -4);
  const member = studentStats(c, rules).find((s) => s.student.id === 'member');
  assert.equal(member.missing, 3);
  assert.equal(member.score, 90);
  assert.deepEqual({ ...leaderPenaltyPoints(c, rules).leader }, { a1: -2, a2: -4 });
  const src = leaderPenaltySources(c, rules).leader.a2;
  assert.equal(leaderPenaltyNote(c, src), '组员补交（连续第 3 次未交，按未交 -8 算）的一半 -4');
  c.assignments[2].statuses.member = 'SUBMITTED';
  assert.equal(autoPoints({ ...c, assignments: [...c.assignments] }, rules, 'member').a2, 0);
});

test('makeup marks survive a conflict merge and are dropped when a status is filled in again', async () => {
  const { merge } = await import('../../web/js/cloud.js');
  const O = await import('../../web/js/ops.js');
  const base = classroom('MISSING');
  const a0 = base.assignments[0];
  // 远端：A 补交；本机：只改了 B 的状态 → 合并后 A 的补交还在
  const remote = { version: 1, settings: {}, classes: [{ ...base, assignments: [{ ...a0, statuses: { ...a0.statuses, member: 'MISSING' }, makeup: ['member'] }] }] };
  const local = { version: 1, settings: {}, classes: [{ ...base, assignments: [{ ...a0, statuses: { leader: 'LATE' }, makeup: [] }] }] };
  const m = merge(local, remote).classes[0].assignments[0];
  assert.deepEqual(m.makeup, ['member']);
  assert.equal(m.statuses.leader, 'LATE');
  // 本机自己登记了 A（本机优先）→ 用本机的补交标记
  const local2 = { version: 1, settings: {}, classes: [{ ...base, assignments: [{ ...a0, statuses: { member: 'MISSING' }, makeup: [] }] }] };
  assert.deepEqual(merge(local2, remote).classes[0].assignments[0].makeup, []);
  // 清空后再「剩余标为未交」不应恢复旧的补交
  let c = { ...base, assignments: [{ ...a0, statuses: {}, makeup: ['member'] }] };
  c = O.fillRemaining(c, 'a0', 'MISSING');
  assert.deepEqual(c.assignments[0].makeup, []);
});
