import { session } from './cloud.js';
import { recognizeLines } from './ocr.js';
import { seatMatcher } from './seating.js';

// 识别服务地址、密钥及启用状态均由当前浏览器和当前老师单独保管，不接受云端地址覆盖。
const prefKey = () => 'hw.recognition.' + session()?.userId;
export function scanPrefs() {
  try { return JSON.parse(localStorage.getItem(prefKey())) || {}; } catch { return {}; }
}
export const saveScanPrefs = (settings) => localStorage.setItem(prefKey(), JSON.stringify(settings));
export async function aiRequest(settings, path, body) {
  const url = new URL(settings.baseUrl.trim().replace(/\/+$/, '') + '/' + path);
  if (url.protocol !== 'https:' && !['localhost', '127.0.0.1'].includes(url.hostname)) throw Error('请使用 HTTPS 地址或本机服务');
  const anthropic = settings.protocol === 'anthropic';
  const auth = anthropic ? { 'x-api-key': settings.key, 'anthropic-version': '2023-06-01', 'anthropic-dangerous-direct-browser-access': 'true' }
    : settings.key ? { Authorization: 'Bearer ' + settings.key } : {};
  const response = await fetch(url, { headers: { 'Content-Type': 'application/json', ...auth }, method: body ? 'POST' : 'GET',
    body: body && JSON.stringify(body), redirect: 'error', signal: AbortSignal.timeout(90000) });
  if (!response.ok) throw Error(`识别服务返回 ${response.status}，请检查地址、模型和密钥`);
  return response.json();
}
export function canvasOf(source, max = 2048) {
  const w = source.videoWidth || source.width; const h = source.videoHeight || source.height;
  if (!w || !h) throw Error('无法读取图像');
  const scale = Math.min(1, max / Math.max(w, h));
  const cv = document.createElement('canvas'); cv.width = Math.round(w * scale); cv.height = Math.round(h * scale);
  cv.getContext('2d').drawImage(source, 0, 0, cv.width, cv.height);
  return cv;
}
export async function photoCanvas(file, max) {
  const bmp = await createImageBitmap(file);
  try { return canvasOf(bmp, max); } finally { bmp.close(); }
}
export async function recognizePhoto(file, mode, progress = () => {}) {
  const settings = scanPrefs();
  if (!settings.enabled || mode === 'seats') return recognizeLines(file, progress);
  const instructions = {
    exam: '转录成绩表。第一行列名，每位学生一行，用制表符分隔。保留姓名、学号、各科成绩和缺考标记。',
    statuses: '转录作业登记表。每位学生一行，姓名后按原列顺序写已交、优秀、迟交、未交、请假、未登记。',
    count: '只输出图中沿侧面堆叠的作业本或试卷数量，阿拉伯数字。',
  };
  const prompt = (instructions[mode] || '仅按顺序提取封面或侧面的姓名、学号，每本一行。') + '只输出原文或结果，不要解释或使用 Markdown。';
  const anthropic = settings.protocol === 'anthropic';
  let content;
  if (settings.textOnly) {
    const local = await recognizeLines(file, progress);
    content = prompt + '\n以下是本地 OCR 结果，纠正明显错字。\n' + local.map((l) => l.text).join('\n');
  } else {
    const url = (await photoCanvas(file)).toDataURL('image/jpeg', 0.9);
    content = [{ type: 'text', text: prompt }, anthropic
      ? { type: 'image', source: { type: 'base64', media_type: 'image/jpeg', data: url.split(',')[1] } }
      : { type: 'image_url', image_url: { url } }];
  }
  progress(0.5, '正在使用已配置的识别服务');
  const res = await aiRequest(settings, anthropic ? 'messages' : 'chat/completions', {
    model: settings.model, messages: [{ role: 'user', content }], max_tokens: 4096,
  });
  const text = anthropic ? res.content?.[0]?.text : res.choices?.[0]?.message?.content;
  if (typeof text !== 'string') throw Error('未收到有效结果');
  return text.split(/\r?\n/).filter(Boolean).map((t, y) => ({ text: t, x: 0, y: y * 20, h: 16, w: 0 }));
}
export async function scanCodes(cv) {
  if (globalThis.BarcodeDetector) {
    try {
      const found = await new BarcodeDetector({ formats: ['qr_code'] }).detect(cv);
      if (found.length) return found.map((r) => ({ text: r.rawValue, x: r.boundingBox.x, y: r.boundingBox.y, w: r.boundingBox.width, h: r.boundingBox.height }));
    } catch { /* Safari 等使用随应用缓存的 jsQR */ }
  }
  const { default: decode } = await import('../vendor/jsqr.js');
  const { width, height } = cv; const { data } = cv.getContext('2d').getImageData(0, 0, width, height);
  const out = [];
  for (let i = 0; i < 20; i++) {
    const code = decode(data, width, height);
    if (!code) break;
    const pts = Object.entries(code.location).filter(([key]) => key.endsWith('Corner')).map(([, p]) => p);
    const xs = pts.map((p) => p.x); const ys = pts.map((p) => p.y);
    const x = Math.max(0, Math.floor(Math.min(...xs))); const y = Math.max(0, Math.floor(Math.min(...ys)));
    const right = Math.min(width, Math.ceil(Math.max(...xs))); const bottom = Math.min(height, Math.ceil(Math.max(...ys)));
    out.push({ text: code.data, x, y, w: right - x, h: bottom - y });
    for (let j = y; j < bottom; j++) data.fill(255, (j * width + x) * 4, (j * width + right) * 4);
  }
  return out;
}
export function matchLines(lines, students, settings = {}) {
  const names = new Map();
  for (const s of students) names.set(s.name, (names.get(s.name) || 0) + 1);
  const m = seatMatcher(students); const out = [];
  for (const line of lines) {
    const code = line.text.match(/^HW:(.+)$/);
    if (code) {
      const student = students.find((s) => s.no === code[1]);
      if (student) out.push({ ...line, student });
      continue;
    }
    const text = line.text.replace(/(?<=\d)[oO](?=\d)/g, '0').replace(/(?<=\d)[lI](?=\d)/g, '1');
    const hits = m.all(text).filter(({ s,at,len }) => /^\d+$/.test(text.slice(at,at+len))
      ? len >= (settings.minLength || 4)
      : settings.names !== false && names.get(s.name) === 1).map((h) => h.s);
    for (const num of text.match(/\d+/g) || []) {
      const candidates = students.filter((s) => s.no?.length >= (settings.minLength || 4) && num.includes(s.no));
      if (candidates.length === 1) hits.push(candidates[0]);
      else if (settings.fuzzy && !hits.length && num.length >= (settings.minLength || 4)) {
        const near = students.filter((s) => s.no?.length === num.length && [...num].filter((n, i) => s.no[i] !== n).length === 1);
        if (near.length === 1) hits.push(near[0]);
      }
    }
    for (const student of new Set(hits)) out.push({ ...line, student });
  }
  return out;
}

// 取扫描线附近多条灰度剖面，去掉缓慢变化的背景，只保留有局部对比度的暗缝。
export function seamPeaks(profile, gap = 3) {
  const n = profile.length; const sums = [0];
  for (const x of profile) sums.push(sums.at(-1) + x);
  const peaks = [];
  for (let i = 1; i < n - 1; i++) {
    const lo = Math.max(i - gap * 2, 0); const hi = Math.min(i + gap * 2 + 1, n);
    const contrast = (sums[hi] - sums[lo]) / (hi - lo) - profile[i];
    if (contrast < 9 || profile[i] >= profile[i - 1] || profile[i] > profile[i + 1]) continue;
    if (peaks.length && i - peaks.at(-1) < gap) {
      if (profile[i] < profile[peaks.at(-1)]) peaks[peaks.length - 1] = i;
    } else peaks.push(i);
  }
  return peaks;
}
export function detectSeams(canvas, a, b, gap) {
  const w = canvas.width; const h = canvas.height; const pixels = canvas.getContext('2d').getImageData(0, 0, w, h).data;
  const dx = (b.x - a.x) * w; const dy = (b.y - a.y) * h; const n = Math.max(1, Math.round(Math.hypot(dx, dy)));
  const votes = new Int16Array(n);
  for (let offset = -4; offset <= 4; offset++) {
    const profile = Array.from({ length: n }, (_, i) => {
      const x = Math.min(w - 1, Math.max(0, Math.floor(a.x * w + (dx * i - offset * dy) / n)));
      const y = Math.min(h - 1, Math.max(0, Math.floor(a.y * h + (dy * i + offset * dx) / n)));
      return pixels[(y * w + x) * 4 + 1];
    });
    for (const i of seamPeaks(profile, gap)) votes[i]++;
  }
  const results = [];
  for (let i = 0; i < n; i++) {
    if (votes[i] < 4) continue;
    if (i - (results.at(-1) ?? -gap) >= gap) results.push(i);
    else if (votes[i] > votes[results.at(-1)]) results[results.length - 1] = i;
  }
  return results.map((i) => i / n);
}
