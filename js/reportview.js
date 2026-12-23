import { h } from '../vendor/preact.module.js';
import htm from '../vendor/htm.module.js';
import { useRef, useState } from '../vendor/hooks.module.js';
import { display, printHtml, reportHtml, safeName, saveFile, workbook } from './documents.js';
const html = htm.bind(h);

export function DocumentButtons({ report }) {
  const [msg, setMsg] = useState('');
  const run = (type) => {
    try {
      const name = safeName(report.fileStem);
      if (type === 'xlsx') saveFile(workbook(report), name + '.xlsx');
      else if (type === 'html') saveFile(new Blob([reportHtml(report)], { type: 'text/html;charset=utf-8' }), name + '.html');
      else printHtml(reportHtml(report), name + '.html');
      setMsg(type === 'pdf' ? '在打印窗口选择“存储为 PDF”即可保存。' : '已生成报告，文件中含学生信息，请妥善保管。');
    } catch (err) { setMsg('生成报告失败，' + err.message); }
  };
  return html`<div class="doc-tools">
    <button class="chip on" onClick=${() => run('xlsx')}>导出 Excel</button>
    <button class="chip" onClick=${() => run('pdf')}>打印 / 存为 PDF</button>
    <button class="chip" onClick=${() => run('html')}>下载 HTML</button>
    ${msg && html`<div class="cell-sub" role="status">${msg}</div>`}
  </div>`;
}

export function DocumentView({ report, kit }) {
  const { Group } = kit;
  const container = useRef(null);
  const jump = (index) => {
    const title = container.current.querySelectorAll('.doc-section')[index]?.previousElementSibling;
    if (!title) return;
    title.scrollIntoView({ block:'start' });
    title.setAttribute('tabindex','-1'); title.focus({ preventScroll:true });
  };
  return html`<div class="report-view" ref=${container}>
    <div class="meta">${report.subtitle}</div>
    ${report.highlights && html`<section class="grp report-facts">
      ${report.highlights.map(([label,value,unit]) => html`<div><span>${label}</span><b>${display(value)}${value != null && unit}</b></div>`)}
    </section>`}
    <${DocumentButtons} report=${report} />
    ${report.tables.length > 3 && html`<nav class="report-toc" aria-label="报告目录">${report.tables.map((t,i) =>
      html`<button onClick=${() => jump(i)}>${t.title}</button>`)}</nav>`}
    ${report.tables.map((t) => {
      const max = t.barColumn == null ? 0 : Math.max(1, ...t.rows.map((r) => r[t.barColumn]));
      return html`<${Group} key=${t.title} title=${t.title} cls="doc-section">
        ${t.note && html`<div class="doc-note">${t.note}</div>`}
        ${t.rows.length ? html`<div class="doc-scroll" role="region" aria-label=${t.title} tabindex="0"><table>
          <thead><tr>${t.columns.map((c) => html`<th scope="col">${c}</th>`)}</tr></thead>
          <tbody>${t.rows.map((row) => html`<tr>${t.columns.map((_, i) => html`<td>${i in row ? display(row[i]) : ''}${i === t.barColumn && html`<meter min="0" max=${max} value=${row[i]} aria-label=${row[0]} />`}</td>`)}</tr>`)}</tbody>
        </table></div>` : html`<div class="doc-note">暂无符合条件的记录</div>`}
      </${Group}>`;
    })}</div>`;
}
