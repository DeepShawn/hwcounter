import { strip, session } from './cloud.js';

function database() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open('hwcounter.local', 1);
    req.onupgradeneeded = () => req.result.createObjectStore('backups', { keyPath: 'id', autoIncrement: true }).createIndex('owner', 'owner');
    req.onerror = () => reject(req.error);
    req.onsuccess = () => resolve(req.result);
  });
}
export async function localCopies(owner, data = null, force = false) {
  if (!owner || owner !== session()?.userId) return [];
  const db = await database();
  try {
    return await new Promise((resolve,reject) => {
      const tx = db.transaction('backups',data ? 'readwrite' : 'readonly');
      const store = tx.objectStore('backups');
      const req = store.index('owner').openCursor(IDBKeyRange.only(owner), 'prev');
      const copies = [];
      tx.onabort = () => reject(tx.error); tx.oncomplete = () => resolve(copies);
      req.onsuccess = () => {
        const cursor = req.result;
        if (cursor) {
          if (data && !copies.length && !force && Date.now() - cursor.value.time < 600000) return;
          if (data && copies.length >= 49) cursor.delete();
          copies.push(data ? cursor.key : cursor.value);
          cursor.continue();
        } else if (data) store.add({ owner, time: Date.now(), data: strip(data) });
      };
    });
  } finally { db.close(); }
}
export function parseBackup(text) {
  const data = JSON.parse(text);
  if (!data || !Array.isArray(data.classes) || !data.settings || !data.classes.every((c) => c && typeof c.name === 'string' &&
    ['students','assignments','exams','scores'].every((k) => c[k] == null || Array.isArray(c[k])))) throw Error('文件不是有效的作业通备份');
  return strip(data);
}
