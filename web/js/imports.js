import { readXlsx, splitTable, mergeRows } from './stats.js';
import { seatMatcher } from './seating.js';

export async function readTextFile(file) {
  if (!file) return '';
  if (/\.xlsx$/i.test(file.name)) return (await readXlsx(await file.arrayBuffer())).map((row) => row.join('\t')).join('\n');
  return file.text();
}
export function examColumns(text, students) {
  const lines = splitTable(text);
  if (!lines.length) return { columns: [], unmatched: [] };
  const norm = (x) => String(x || '').normalize('NFKC').trim().toUpperCase().replace(/^0+(?=\d+$)/, '');
  const indexBy = (key) => {
    const index = new Map();
    for (const s of students) {
      const value = key(s);
      if (value) index.set(value, [...(index.get(value) || []),s]);
    }
    return index;
  };
  const names = indexBy((s) => s.name); const numbers = indexBy((s) => norm(s.no));
  const indices = Array.from({ length: Math.max(...lines.map((r) => r.length)) }, (_, i) => i);
  const label = /^(姓名|名字|学号|编号|学生|name|id|no)$/i;
  const header = lines[0].some((x) => label.test(x)) ? lines[0] : [];
  let ids = indices.filter((j) => label.test(header[j]));
  if (!header.length) {
    // 无表头时，学号与低分可能都是一位数。优先找姓名，只有与姓名一致的前置列才视作学号。
    const nameCol = indices.find((j) => lines.some((r) => names.has(r[j])));
    const numberCol = indices.find((j) => (nameCol == null || j < nameCol) && lines.some((r) => {
      const matches = numbers.get(norm(r[j]));
      return matches && (nameCol == null || matches.some((s) => s.name === r[nameCol]));
    }));
    ids = [nameCol,numberCol].filter((i) => i != null);
  }
  const matcher = seatMatcher(students);
  const seen = new Set(); const unmatched = []; const matched = [];
  for (const row of lines) {
    if (row === header) continue;
    const cells = ids.filter((j) => row[j]);
    const matches = cells.map((j) => {
      if (/^(学号|编号|id|no)$/i.test(header[j])) return numbers.get(norm(row[j])) || [];
      if (/^(姓名|名字|name)$/i.test(header[j])) return names.get(row[j]) || [];
      return names.get(row[j]) || numbers.get(norm(row[j])) || [];
    });
    const common = matches[0]?.filter((s) => matches.every((list) => list.includes(s)));
    const s = cells.length ? (common.length === 1 ? common[0] : null) :
      row.filter((x) => /[\u4e00-\u9fff]/.test(x)).map(matcher.one).find((x) => x && names.get(x.name)?.length === 1);
    if (!s || seen.has(s.id)) { unmatched.push(row.join(' ')); continue; }
    seen.add(s.id); matched.push({ row, s });
  }
  const parse = (v) => {
    const t = String(v || '').normalize('NFKC').trim().replace(/分$/, '');
    if (/^(缺考|缺|请假|假|病假|免考|缓考|absent|abs|-|\/|—)$/i.test(t)) return '缺考';
    return t && Number(t) >= 0 && Number(t) <= 1000 ? Number(t) : null;
  };
  const columns = [];
  for (const j of indices) {
    if (ids.includes(j) || /^(班级|名次|排名|序号)$/.test(header[j])) continue;
    const filled = matched.filter(({ row }) => row[j]);
    const values = Object.fromEntries(filled.map(({ row, s }) => [s.id, parse(row[j])]).filter(([, n]) => n != null));
    if (!filled.length || Object.keys(values).length < 0.7 * filled.length) continue;
    const max = Math.max(0, ...Object.values(values).filter(Number.isFinite));
    const title = header[j] || `第${columns.length + 1}列`;
    columns.push({ title, subject: title, values, full: max <= 100 ? 100 : max <= 120 ? 120 : max <= 150 ? 150 : Math.ceil(max / 10) * 10 });
  }
  return { columns, unmatched, seen };
}
export const photoText = (lines) => mergeRows(lines).map((l) => l.text.replace(/([\u4e00-\u9fff])(\d)/g, '$1 $2')).join('\n');
