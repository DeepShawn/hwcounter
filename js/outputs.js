import { h } from '../vendor/preact.module.js';
import htm from '../vendor/htm.module.js';
import { useState, useEffect, useRef } from '../vendor/hooks.module.js';
import { STATUS, fmtDate, summary, compareStudentNumbers, studentStats, gradeOf, defaultExamRules, escalationText } from './model.js';
import { fmtDay } from './analytics.js';
import { xlsx } from './xlsx.js';
import { statListSheets, classStatRows } from './stats.js';
import { workbook, safeName, saveFile, esc, printHtml } from './documents.js';
import { DocumentView } from './reportview.js';
import { ScoreDialog } from './editui.js';

const html = htm.bind(h);
const byNo = (a,b) => compareStudentNumbers(a.no,b.no);
const csv = (rows) => rows.map((row) => row.map((v) => {
  const s = String(v ?? '').replace(/"/g, '""');
  return '"' + (/^\s*[=+@-]/.test(s) ? "'" : '') + s + '"';
}).join(',')).join('\r\n');

function announcement(c,a,status) {
  const r = summary(c,a);
  const groups = new Map();
  for (const s of c.students) {
    const k = status(a,s.id);
    if (!groups.has(k)) groups.set(k, []);
    groups.get(k).push(s.name);
  }
  return [`${c.name} · ${[a.subject,a.title].filter(Boolean).join(' ')}`, fmtDay(a.createdAt),
    `应交 ${r.expected} 人，已交 ${r.handedIn} 人，交齐率 ${Math.round(r.rate*100)}%`,
    ...[...groups].map(([k,names]) => `${k} ${names.length} 人　${names.join('、')}`)].join('\n');
}

function poster(c,a,status) {
  const cv = document.createElement('canvas'); cv.width = 1080;
  const ctx = cv.getContext('2d'); ctx.font = '36px sans-serif';
  const lines = [];
  for (const paragraph of announcement(c,a,status).split('\n')) {
    let line = '';
    for (const ch of paragraph) {
      if (ctx.measureText(line + ch).width > 900) { lines.push(line); line = ''; }
      line += ch;
    }
    lines.push(line);
  }
  cv.height = 430 + lines.length * 64;
  const gradient = ctx.createLinearGradient(0,0,1080,330);
  gradient.addColorStop(0,'#2847bf'); gradient.addColorStop(1,'#078eaa');
  ctx.fillStyle = '#f6f8fd'; ctx.fillRect(0,0,cv.width,cv.height);
  ctx.fillStyle = gradient; ctx.fillRect(0,0,cv.width,300);
  ctx.fillStyle = 'white'; ctx.font = 'bold 50px sans-serif'; ctx.fillText('作业通   /   作业战报',80,108);
  ctx.font = 'bold 78px sans-serif'; ctx.fillText(`${Math.round(summary(c,a).rate*100)}% 交齐`,80,232);
  ctx.fillStyle = '#152748'; ctx.font = '36px sans-serif';
  lines.forEach((s,i) => ctx.fillText(s,80,390+i*64));
  cv.toBlob((blob) => saveFile(blob, safeName(a.title) + '_战报.png'));
}

export async function qrLabels(c) {
  const { default: qr } = await import('../vendor/qrcode.js');
  qr.stringToBytes = qr.stringToBytesFuncs['UTF-8'];
  const items = [...c.students].filter((s) => s.no).sort(byNo).map((s) => {
    const code = qr(0,'M'); code.addData('HW:' + s.no); code.make();
    return `<section><img src="${code.createDataURL(5,16)}"><div><b>${esc(s.name)}</b><br>${esc(s.no)}<br><small>${esc(c.name)}</small></div></section>`;
  });
  return `<!doctype html><html lang="zh-CN"><meta charset="UTF-8"><title>学号二维码贴纸</title>
    <style>@page{size:A4 portrait;margin:8mm}body{margin:0;font:12pt system-ui}section{display:inline-flex;align-items:center;border:1px dashed #aaa;width:33.3%;height:39mm;box-sizing:border-box;break-inside:avoid;vertical-align:top}
    img{width:30mm;height:30mm}div{overflow-wrap:anywhere}small{font-size:9pt}</style><body>${items.join('')}</body></html>`;
}

function rulesReport(c,rules) {
  const ex = { ...defaultExamRules(),...rules.exam };
  const rows = [['基准分',rules.initial],...Object.entries({ submitted:'已交',excellent:'优秀',late:'迟交',missing:'未交',leave:'请假' }).map(([k,v]) => [v,rules[k]]),
    ['未交递增',rules.escalation.enabled ? escalationText(rules.escalation) : '关闭'],['单次扣分上限',rules.escalation.cap || '不限'],
    ['连续提交奖励',rules.streakBonus.enabled ? `满 ${rules.streakBonus.after} 次后每次加 ${rules.streakBonus.bonus} 分` : '关闭'],
    ['组长惩罚',rules.leaderPenaltyEnabled ? '组员连续第 2 次未交起，组长扣该次实际扣分的一半，不增加组长未交次数' : '关闭'],
    ['复审不合格',rules.review.enabled ? '扣分倍数 ' + rules.review.multiplier : '关闭'],
    ['抄袭处罚',rules.plagiarism.enabled ? '扣分倍数 ' + rules.plagiarism.multiplier : '关闭'],
    ['补交','保留未交次数，扣分减半'],['积分取整',rules.roundPoints ? '仅总分向远离零的方向取整' : '保留原值']];
  return { title:'计分规则通知', subtitle:c.name + ' · ' + fmtDay(Date.now()), fileStem:c.name + '_计分规则通知',tables:[
    { title:'作业积分',columns:['项目','规则'],rows },
    { title:'考试积分',columns:['最低得分率（%）','最高得分率（%）','积分'],rows:ex.bands.map((b) => [b.minPct,b.maxPct,b.delta]),note:ex.enabled ? '缺考积分 ' + ex.absent + '，单场关闭自动计分时不加减分。' : '已关闭考试计分。' },
  ] };
}
export function OutputPage({ kit, c, rules, id, back, ed, view }) {
  const { Page, Group, Cell, status } = kit;
  const a = c.assignments.find((x) => x.id === id);
  const [msg,say] = useState('');
  const base = safeName(c.name + '_' + (a?.title || '全部作业'));
  const roster = [...c.students].sort(byNo);
  const rows = a && [['学号','姓名','小组','状态','备注','完成度（%）'], ...roster.map((s) => [s.no,s.name,s.group,status(a,s.id),a.comments?.[s.id],a.graded ? gradeOf(a,s.id) : null])];
  const text = a && announcement(c,a,status);
  const all = () => {
    const stats = studentStats(c, rules); const names = new Map(roster.map((s) => [s.id,s]));
    const overview = classStatRows(c,fmtDate).map((row) => row.map((v) => v?.v ?? v));
    const tables = [
      { title:'作业总表',columns:['学号','姓名',...c.assignments.map((x) => x.title)],rows:roster.map((s) => [s.no,s.name,...c.assignments.map((x) => status(x,s.id))]) },
      { title:'各次统计名单',columns:overview[0],rows:overview.slice(1) },
      { title:'积分榜',columns:['学号','姓名','积分','未交'],rows:[...stats].sort((a,b) => b.score-a.score).map((x) => [x.student.no,x.student.name,x.score,x.missing]) },
      { title:'手动加减分',columns:['姓名','日期','变动','原因'],rows:c.scores.map((x) => [names.get(x.studentId)?.name,fmtDate(x.time),x.delta,x.reason]) },
      { title:'积分重置记录',columns:['时间','人数','重置为','备注'],rows:(c.recharges || []).map((r) => [fmtDate(r.time),r.studentIds.length,r.target,r.note]) },
      ...rulesReport(c,rules).tables,
    ];
    saveFile(workbook({ tables }),base + '_总表.xlsx');
  };
  const copy = async () => { try { await navigator.clipboard.writeText(text); say('已复制通报'); } catch { say('请长按通报文字复制'); } };
  useEffect(() => () => window.speechSynthesis?.cancel(),[]);
  if (view === 'notice') return html`<${Page} title="计分规则通知" onBack=${back}><${DocumentView} kit=${kit} report=${rulesReport(c,rules)} /></${Page}>`;
  return html`<${Page} title="分享与导出" onBack=${back}>
    <div class="meta">${c.name} · 请妥善保管含学生信息的文件</div>
    ${a && html`<${Group} title=${a.title}>
      <${Cell} title="统计名单 Excel" sub="汇总、分类名单和明细" onClick=${() => saveFile(xlsx(statListSheets({ ...a, students:roster,className:c.name,date:fmtDate(a.createdAt) })),base + '_统计名单.xlsx')} />
      <${Cell} title="本次 Excel" onClick=${() => saveFile(workbook({ tables:[{ title:'本次作业',columns:rows[0],rows:rows.slice(1) }] }),base + '.xlsx')} />
      <${Cell} title="本次 CSV" onClick=${() => saveFile(new Blob(['\ufeff' + csv(rows)],{ type:'text/csv;charset=utf-8' }),base + '.csv')} />
      <${Cell} title="生成战报海报" onClick=${() => poster(c,a,status)} />
      <${Cell} title="朗读未交名单" onClick=${() => {
        if (!window.speechSynthesis) return say('此浏览器暂不支持语音播报');
        const names = roster.filter((s) => a.statuses[s.id] === 'MISSING').map((s) => s.name);
        const voice = new SpeechSynthesisUtterance(names.length ? '未交作业，' + names.join('，') : '没有未交记录');
        voice.lang = 'zh-CN'; speechSynthesis.cancel(); speechSynthesis.speak(voice);
      }} />
      <${Cell} title="复制家长群通报" onClick=${copy} /><pre class="doc-note tool-pre">${text}</pre>
      ${navigator.share && html`<${Cell} title="分享文字通报" onClick=${() => navigator.share({ text }).catch(() => {})} />`}
    </${Group}>`}
    <${Group} title="全班">
      <${Cell} title="导出全班总表 Excel" onClick=${all} />
      <${Cell} title="各次统计名单 Excel" onClick=${() => saveFile(xlsx([{ name:'各次统计名单',rows:classStatRows(c,fmtDate) }]),base + '_各次名单.xlsx')} />
      ${ed && html`<${Cell} title="学号二维码贴纸" sub="A4 纸每页 3 × 7 张，打印或另存为 PDF" onClick=${async () => {
        try { printHtml(await qrLabels(c),base + '_贴纸.html'); } catch (err) { say(err.message); }
      }} />`}
    </${Group}>
    ${msg && html`<div class="doc-note" role="status">${msg}</div>`}
  </${Page}>`;
}

export function DrawPage({ kit: { Page,Group,Cell }, c, data, ed, id, back }) {
  const a = c.assignments.find((x) => x.id === id);
  const [s, set] = useState(null); const [seen, chosen] = useState([]); const [score, show] = useState(false);
  const [rolling, roll] = useState(false); const [group, filter] = useState('');
  const timer = useRef(null);
  const list = c.students.filter((x) => (!a || a.statuses[x.id] === 'MISSING') && (!group || x.group === group) && !seen.includes(x.id));
  useEffect(() => () => clearInterval(timer.current), []);
  const draw = () => {
    let n = 0; roll(true);
    timer.current = setInterval(() => {
      const next = list[Math.floor(Math.random()*list.length)]; set(next);
      if (++n >= 12) { clearInterval(timer.current); chosen([...seen,next.id]); roll(false); }
    },65);
  };
  return html`<${Page} title=${a ? '从未交中随机抽' : '随机点名'} onBack=${back}>
    <${Group}><div class="tool-form">
      <label>范围<select value=${group} disabled=${rolling} onChange=${(e) => { filter(e.target.value); set(null); }}><option value="">全班</option>${[...new Set(c.students.map((x) => x.group).filter(Boolean))].map((g) => html`<option>${g}</option>`)}</select></label>
      <h2 aria-live="polite">${s ? s.no + ' ' + s.name : '剩余 ' + list.length + ' 人'}</h2>
      <button class="btn1" disabled=${rolling || !list.length} onClick=${draw}>随机抽取 · 还剩 ${list.length} 人</button>
      <button class="btn2" disabled=${rolling} onClick=${() => { chosen([]); set(null); }}>重新开始</button>
      ${s && !rolling && html`<button class="btn2" onClick=${() => show(true)}>给 ${s.name} 加减分</button>`}
    </div></${Group}>
    ${score && html`<${ScoreDialog} title=${s.name} reasons=${data.settings.quickReasons} onClose=${() => show(false)}
      onSave=${(d,r) => ed.cls((x) => ({ ...x, scores:[...x.scores,{id:crypto.randomUUID(),studentId:s.id,delta:d,reason:r || '随机点名',time:Date.now()}] }), '已调整积分')} />`}
  </${Page}>`;
}
