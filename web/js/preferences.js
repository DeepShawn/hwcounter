import { h } from '../vendor/preact.module.js';
import { useState,useEffect } from '../vendor/hooks.module.js';
import htm from '../vendor/htm.module.js';
import { session } from './cloud.js';
import { localCopies, parseBackup } from './backups.js';
import { defaultExamRules } from './model.js';
import { settlementDefaults } from './settlement.js';
import { scanPrefs, saveScanPrefs, aiRequest } from './scan.js';
import { NumRow } from './editui.js';

const html = htm.bind(h);
const periods = { assignment:'每次作业',day:'每日',week:'每周',month:'每月' };
const modes = { both:'加分和扣分',plus:'只加分',minus:'只扣分' };
const creditModes = { ...modes,none:'不计入' };
const fields = {
  escalation: ['连续未交', { heavyBase:'累计超限后的底数',heavyAfter:'累计次数上限',gapWindow:'间断未交窗口',gapMax:'间断未交最多按几次',tierBase:'分段基础',tierBy:'分段依据' }],
  streakBonus: ['连续按时交奖励',{ enabled:'启用连续奖励',after:'连续多少次后奖励',bonus:'每次奖励',lateCounts:'迟交计入连续奖励' }],
  plagiarism: ['抄袭累犯',{ escalate:'逐次加重',maxTimes:'最多累计次数' }],
  exam: ['考试计分',{ enabled:'考试按得分率计分',absent:'缺考加减分' }],
  leader: ['组长奖惩',{ enabled:'启用组长奖惩',mode:'加减方式',period:'周期',clean:'全组无扣分',low:'低扣分',below:'低于平均',above:'高于平均',high:'较高扣分',veryHigh:'很高扣分',top:'排名第一',bottom:'排名末尾',progress:'进步',regress:'退步',streakStep:'连续奖惩步长',streakMax:'连续奖惩上限',cap:'周期上限' }],
  groupRank: ['小组对抗',{ enabled:'启用小组对抗',mode:'加减方式',period:'周期',first:'第一名',second:'第二名',third:'第三名',last:'最后一名',wRate:'交齐权重',wDeduct:'扣分权重',wExcellent:'优秀权重',wExam:'考试权重' }],
  credit: ['信誉分',{ personal:'个人计分',group:'小组计分',period:'周期',excellentAt:'优秀线',excellentPts:'优秀加分',goodAt:'良好线',goodPts:'良好加分',poorBelow:'低分线',poorPts:'低分扣分',badBelow:'较低分线',badPts:'较低分扣分' }],
  settlement: ['积分结算',{ perfect:'全勤',r95:'交齐 ≥95%',r90:'交齐 ≥90%',r80:'交齐 ≥80%',r70:'交齐 ≥70%',below:'交齐 <70%',manyMissing:'累计未交次数',manyMissingDelta:'累计未交扣分',streakMissing:'最长连续未交次数',streakMissingDelta:'连续未交扣分',progressPts:'进步门槛（0–1）',progressDelta:'进步奖',groupDelta:'小组奖',repDelta:'课代表',minExpected:'最少应交次数',spreadEnabled:'启用区分度',spreadK:'区分度系数',spreadCap:'区分度上限',prior:'小样本校正次数',wHand:'交齐权重',wOnTime:'按时权重',wExcellent:'优秀权重',wMissing:'缺交权重',wExam:'考试权重',wProgress:'进步权重',withMonthlyReset:'每月定期重置前自动结算' }],
};
const ints = new Set(['heavyAfter','gapWindow','gapMax','after','maxTimes','manyMissing','streakMissing','minExpected','streakMax']);
function SettingsList({ kit, c, rules, ed, data }) {
  const { Group, Cell, Switch } = kit;
  const [tab, setTab] = useState('escalation');
  const [title, labels] = fields[tab];
  const defaults = { exam: defaultExamRules(), settlement: settlementDefaults };
  const values = { ...defaults[tab], ...rules[tab] };
  const change = (patch) => ed.update((d) => {
    const settings = d.settings;
    const prev = { ...defaults[tab], ...settings.rules[tab] };
    if (tab === 'settlement' && patch.withMonthlyReset && !prev.withMonthlyReset) patch.autoSince = Date.now();
    return { ...d,settings:{ ...settings,rules:{ ...settings.rules,[tab]:{ ...prev,...patch } } } };
  }, { msg:'已保存规则' });
  const options = { period:periods,mode:modes,personal:creditModes,group:creditModes,tierBase:{1:'正常加倍',2:'第 2 次起加倍'},tierBy:{streak:'连续次数',total:'本轮累计'} };
  const list = (key, defs, initial) => {
    const rows = values[key] || [];
    return html`<div class="tool-form">${rows.map((r,i) => html`<div class="tool-row">
      ${Object.entries(defs).map(([field,label]) => html`<label>${label}<input type="number" step="any" value=${r[field]} onChange=${(e) => {
        const n = Number(e.target.value);
        if (!Number.isFinite(n) || e.target.value === '' || (field === 'from' && (!Number.isInteger(n) || n < 1)) || (field === 'factor' && n < 0)) { e.target.value = r[field]; return; }
        change({ [key]:rows.map((x,j) => i === j ? { ...x,[field]:n } : x) });
      }} /></label>`)}
      <button class="chip" onClick=${() => change({ [key]:rows.filter((_,j) => i !== j) })}>移除</button>
    </div>`)}<button class="btn2" onClick=${() => change({ [key]:[...rows,initial] })}>增加一档</button></div>`;
  };
  return html`<div class="doc-tools">${Object.keys(fields).map((key) => html`<button class=${'chip' + (tab === key ? ' on' : '')} onClick=${() => setTab(key)}>${fields[key][0]}</button>`)}</div>
    <${Group} title=${title}>
    ${Object.entries(labels).map(([k, label]) => {
      const value = values[k]; const opts = options[k];
      if (opts) return html`<${Cell} title=${label} right=${html`<select class="tool-select" aria-label=${label} value=${value} onChange=${(e) => change({ [k]:k === 'tierBase' ? +e.target.value : e.target.value })}>${Object.entries(opts).map(([v,l]) => html`<option value=${v}>${l}</option>`)}</select>`} />`;
      if (typeof value === 'boolean') return html`<${Cell} title=${label} right=${html`<${Switch} label=${label} on=${value} onChange=${(v) => change({ [k]:v })} />`} />`;
      const min = ['minExpected','gapWindow','gapMax','maxTimes'].includes(k) ? 1 : ints.has(k) || k.startsWith('w') || ['prior','spreadK','spreadCap','heavyBase','progressPts'].includes(k) ? 0 : undefined;
      return html`<${NumRow} key=${k} title=${label} value=${value} min=${min} step=${ints.has(k) ? 1 : .1} onSave=${(v) => change({ [k]:ints.has(k) ? Math.round(v) : v })} />`;
    })}
    ${tab === 'exam' && list('bands',{ minPct:'最低 %',maxPct:'最高 %',delta:'积分' },{ minPct:60,maxPct:80,delta:0 })}
    ${tab === 'escalation' && list('tiers',{from:'从第几次起',factor:'倍率'},{from:(values.tiers?.at(-1)?.from || 0)+1,factor:1})}
    </${Group}>
    <${Group} title="常用内容"><div class="tool-form">
      ${[['subjects','常用科目'],['quickReasons','快捷加减分原因']].map(([key,label]) => html`<label>${label}（每行一项）<textarea rows="4" defaultValue=${data.settings[key].join('\n')} onBlur=${(e) => {
        const items = [...new Set(e.target.value.split('\n').map((x) => x.trim()).filter(Boolean))];
        if (items.join('\n') !== data.settings[key].join('\n')) ed.update((d) => ({ ...d,settings:{...d.settings,[key]:items} }),{msg:'已保存'});
      }}></textarea></label>`)}
    </div></${Group}>`;
}
function ResetSettings({ c, rules, ed, kit:{Group,Cell,Switch} }) {
  const [form, set] = useState(() => ({ enabled:false, day:1,target:rules.initial,note:'每月定期重置',...c.autoReset }));
  const save = () => {
    const now = Date.now();
    ed.update((d) => {
      const sr = { ...settlementDefaults, ...d.settings.rules.settlement };
      if (form.enabled && sr.withMonthlyReset && !sr.autoSince) sr.autoSince = now;
      const ar = { ...form,target:+form.target,day:+form.day,since: c.autoReset?.enabled ? c.autoReset.since : now };
      return { ...d,settings:{ ...d.settings,rules:{ ...d.settings.rules,settlement:sr } },classes:d.classes.map((x) => x.id === c.id ? { ...x,autoReset:ar } : x) };
    },{ msg:'已保存每月定期重置' });
  };
  return html`<${Group} title=${c.name}><${Cell} title="每月定期重置" sub="从启用以后每月指定日期的零点开始，重新打开网页时补算到期记录。" right=${html`<${Switch} label="每月定期重置" on=${form.enabled} onChange=${(enabled) => set({...form,enabled})} />`} />
    <div class="tool-form">
      <label>每月几号<input type="number" min="1" max="28" value=${form.day} onInput=${(e) => set({...form,day:e.target.value})} /></label>
      <label>重置分数<input type="number" value=${form.target} onInput=${(e) => set({...form,target:e.target.value})} /></label>
      <label>备注<input value=${form.note} onInput=${(e) => set({...form,note:e.target.value})} /></label>
      <small>${rules.settlement?.withMonthlyReset === false ? '已关闭定期结算' : '将先结算上一轮，结算分计入新一轮。可在积分结算规则中关闭。'}</small>
      <button class="btn1" disabled=${!(+form.day >= 1 && +form.day <= 28 && Number.isInteger(+form.day)) || form.target === ''} onClick=${save}>保存重置计划</button>
    </div></${Group}>`;
}
function RecognitionSettings({ ed }) {
  const [p, set] = useState(() => ({ enabled:false, names:true, fuzzy:true, minLength:4, tolerance:1, baseUrl:'', model:'', key:'',protocol:'openai', ...scanPrefs() }));
  const [models, setModels] = useState([]); const [msg,say] = useState('');
  const update = (k,v) => set({ ...p,[k]:v });
  const fetchModels = async () => {
    try { const res = await aiRequest(p,'models'); setModels(res.data.map((m) => m.id)); say('点击选择模型'); }
    catch (e) { say(e.message + '。服务需要允许网页跨域访问。'); }
  };
  return html`<section class="grp tool-form">
    <strong>识别与语音</strong>
    ${[['names','匹配姓名'],['fuzzy','允许学号一位误差'],['enabled','启用 AI 辅助识别'],['textOnly','仅发送本地识别的文字']].map(([k,l]) => html`<label><input type="checkbox" checked=${p[k]} onChange=${(e) => update(k,e.target.checked)} /> ${l}</label>`)}
    <label>最短匹配学号<input type="number" min="1" max="30" value=${p.minLength} onChange=${(e) => update('minLength',Math.max(1,+e.target.value))} /></label>
    <label>语音容错<input type="range" min="0" max="2" step="1" value=${p.tolerance} onInput=${(e) => update('tolerance',+e.target.value)} /></label>
    <small>地址、密钥只保存在当前浏览器，使用公共电脑时请勿保存密钥。开启后照片或识别文字会发到下方地址。请先确认有权处理这些数据。</small>
    <select aria-label="服务协议" value=${p.protocol} onChange=${(e) => update('protocol',e.target.value)}><option value="openai">OpenAI 兼容</option><option value="anthropic">Anthropic</option></select>
    ${[['baseUrl','服务地址（含 /v1）'],['key','API Key'],['model','模型名称']].map(([k,l]) => html`<label>${l}<input type=${k === 'key' ? 'password' : 'text'} autocomplete="off" value=${p[k]} onInput=${(e) => update(k,e.target.value)} /></label>`)}
    <button class="btn2" disabled=${!p.baseUrl} onClick=${fetchModels}>获取模型列表</button>
    ${msg}<div class="doc-tools">${models.map((m) => html`<button class="chip" onClick=${() => update('model',m)}>${m}</button>`)}</div>
    <button class="btn1" disabled=${p.enabled && (!p.baseUrl || !p.model)} onClick=${() => { try { saveScanPrefs(p); ed.say('已保存本机识别设置'); } catch { say('无法保存设置'); } }}>保存识别设置</button>
  </section>`;
}
export function BackupPanel({ data, ed, kit:{ Group, Cell } }) {
  const [copies, set] = useState([]); const [msg,say] = useState('');
  const owner = session()?.userId;
  const load = async () => { try { set(await localCopies(owner)); } catch { say('当前浏览器未开放本机备份存储'); } };
  useEffect(() => { load(); },[]);
  const backup = async () => { await localCopies(owner,data,true); await load(); };
  const restore = async (d) => {
    if (!confirm(`确认用备份中的 ${d.classes.length} 个班级替换当前数据并同步？`)) return;
    try {
      await backup();
      ed.update(() => ({ ...d,settings:{...d.settings,ai:data.settings.ai} }),{ msg:'已恢复备份' });
    } catch (err) { say(err.message); }
  };
  return html`<${Group} title="数据与备份"><div class="tool-form">
    <small>本机每隔 10 分钟有改动时备份一次，最多保留 50 份。恢复时先备份当前数据。</small>
    <button class="btn2" onClick=${() => backup().catch((e) => say(e.message))}>立即备份到本机</button>
    <label>从 JSON 恢复<input type="file" accept=".json" onChange=${async (ev) => {
      const f = ev.target.files[0]; if (!f) return; ev.target.value = '';
      try { const { normalizeData } = await import('./model.js'); await restore(normalizeData(parseBackup(await f.text()))); } catch (e) { say(e.message); }
    }} /></label>
    ${msg}
  </div>
  ${copies.map((x) => html`<${Cell} title=${new Date(x.time).toLocaleString()} sub=${`${x.data.classes.length} 个班级 · 点按恢复`} onClick=${() => restore(x.data)} />`)}
  </${Group}>`;
}
export function PreferencesPage(props) {
  const { kit:{ Page },back,view } = props;
  const [title,Panel] = { options:['详细计分规则',SettingsList],monthly:['每月定期重置',ResetSettings],recognition:['识别与语音',RecognitionSettings],backups:['数据与备份',BackupPanel] }[view];
  return html`<${Page} title=${title} onBack=${back}>${h(Panel,props)}</${Page}>`;
}
