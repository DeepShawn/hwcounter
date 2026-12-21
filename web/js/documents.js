// 多表报告只建一次数据，预览、Excel、浏览器打印和 HTML 下载都从这里读取。
import { xlsx, ST } from './xlsx.js';

const formatter = new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2, useGrouping: false });
export const display = (v) => v == null ? '—' : typeof v === 'number' ? formatter.format(v) : String(v);
export const esc = (s) => String(s).replace(/[&<>"]/g, (ch) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[ch]));
export const safeName = (s) => Array.from(s.replace(/[\\/:*?"<>|\x00-\x1f]/g, '_')).slice(0, 54).join('');
export function saveFile(blob, name) {
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob); a.download = name;
  document.body.appendChild(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 4000);
}
export function workbook({ tables }) {
  return xlsx(tables.map(({ title, columns, rows, note }) => ({
    name: title, widths: columns.map((col, i) => ['说明', '口径', '原因', '备注', '跟进建议'].includes(col) ? 52 : columns.length <= 4 && i < 2 ? 34 : Math.max(15, 2 * col.length + 4)),
    rows: [columns.map((v) => ({ v, s: ST.HEADER })), ...(rows.length ? rows : [['暂无符合条件的记录']]), ...(note ? [[note]] : [])],
  })));
}
export function reportHtml({ title, subtitle, tables }) {
  return `<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
    <title>${esc(title)} · ${esc(subtitle)}</title><style>
    @page{size:A4 landscape;margin:12mm}body{font:14px/1.55 system-ui,sans-serif;margin:2em auto;padding:0 1em;color:#18243b;max-width:1200px}
    h1,h2{color:#164a87;margin-bottom:4px;break-after:avoid}p{color:#506078;margin:4px 0 12px;break-after:avoid}
    table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}
    th,td{padding:6px;border-bottom:1px solid #ccd7e5;text-align:left;overflow-wrap:anywhere;min-width:3em}
    th{background:#e9f1fb}tr{break-inside:avoid}thead{display:table-header-group}div{overflow-x:auto}
    @media print{body{margin:0;padding:0;font-size:9pt}div{overflow:visible}th,td{min-width:0;padding:4px}}
    </style><body><h1>${esc(title)}</h1><p>${esc(subtitle)}</p>
    ${tables.map((t) => `<h2>${esc(t.title)}</h2><p>${esc(t.note || '')}</p>${t.rows.length ? `<div><table><thead><tr>${t.columns.map((v) => `<th>${esc(v)}</th>`).join('')}</tr></thead><tbody>
      ${t.rows.map((row) => `<tr>${t.columns.map((_, i) => `<td>${i in row ? esc(display(row[i])) : ''}</td>`).join('')}</tr>`).join('')}
      </tbody></table></div>` : '<p>暂无符合条件的记录</p>'}`).join('')}</body></html>`;
}
export function printHtml(doc, name) {
  const frame = document.createElement('iframe');
  frame.setAttribute('aria-hidden', 'true');
  frame.style.cssText = 'position:fixed;right:0;bottom:0;width:0;height:0;border:0';
  document.body.appendChild(frame);
  const fallback = () => saveFile(new Blob([doc], { type: 'text/html;charset=utf-8' }), name);
  try {
    const d = frame.contentDocument; d.open(); d.write(doc); d.close();
    setTimeout(() => {
      try { frame.contentWindow.focus(); frame.contentWindow.print(); } catch { fallback(); }
      setTimeout(() => frame.remove(), 60000);
    }, 250);
  } catch { frame.remove(); fallback(); }
}
