import { useEffect } from '../vendor/hooks.module.js';
import { session } from './cloud.js';
import { applyDraft, loadDrafts, saveDrafts, makeDraft } from './stats.js';

export const drafts = (c) => loadDrafts(session()?.userId).filter((d) => d.classId === c.id);
function changeDrafts(ed, fn) {
  const owner = session()?.userId;
  if (!ed || !owner) return false;
  try { saveDrafts(fn(loadDrafts(owner)), owner); return true; }
  catch { ed.say('本机无法保存草稿，请检查浏览器存储空间'); return false; }
}
export function newDraft(c, ed, open, a, fields) {
  const d = makeDraft(c, a, fields);
  if (changeDrafts(ed, (list) => [d, ...list])) open({ view: 'draft', id: d.id });
}
export const saveDraft = (ed, draft) => changeDrafts(ed, (list) => [draft, ...list.filter((d) => d.id !== draft.id)]);
export const dropDraft = (ed, id) => changeDrafts(ed, (list) => list.filter((d) => d.id !== id));
export function uploadDraft(ed, d) {
  try {
    const ok = ed.update((data) => applyDraft(data, d), { msg: '已写入作业，正在同步' });
    if (!ok) return false;
    dropDraft(ed, d.id); ed.runSync();
    return true;
  } catch (err) { ed.say(err.message); return false; }
}
// 浏览器关闭时不依赖后台计时。回到工作台后按当前账号补传到期草稿。
export function useDraftScheduler(store) {
  const { editable, update, runSync, say, data, sync } = store;
  useEffect(() => {
    const owner = session()?.userId;
    if (!owner || !editable || !data || sync.busy || sync.conflict) return;
    const check = () => {
      if (session()?.userId !== owner || document.hidden) return;
      const due = loadDrafts(owner).filter((d) => d.scheduledAt && d.scheduledAt <= Date.now()
        && data.classes.some((c) => c.id === d.classId && (d.isNew || c.assignments.some((a) => a.id === d.assignmentId))));
      if (!due.length) return;
      if (update((d) => due.reduce(applyDraft, d), { msg: '已写入到期草稿，正在同步' })) {
        changeDrafts({ say }, (all) => all.filter((x) => !due.some((d) => d.id === x.id)));
        runSync();
      }
    };
    check();
    const timer = setInterval(check, 15000);
    document.addEventListener('visibilitychange', check);
    return () => { clearInterval(timer); document.removeEventListener('visibilitychange', check); };
  }, [editable, data, sync.busy, sync.conflict]);
}
