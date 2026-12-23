// 离线缓存：静态资源网络优先；云端接口不缓存
const CACHE = 'hwcounter-0c84f40';
const ASSETS = ['./', './index.html', './style.css', './themes.css', './shell.css', './home.css', './vendor/tessera/liquid.css', './manifest.webmanifest', './js/viewer.js', './js/gestures.js', './js/trade.js', './js/store.js', './js/ops.js', './js/editui.js', './js/statspage.js', './js/analytics.js', './js/stockworker.js', './js/stockpage.js', './js/icons.js', './js/reportexport.js', './js/xlsx.js', './js/model.js', './js/cloud.js',
  './js/backups.js', './js/documents.js', './js/drafts.js', './js/examanalysis.js', './js/examanalysisview.js', './js/statscharts.js', './js/imports.js', './js/importview.js', './js/ocr.js', './js/outputs.js', './js/preferences.js', './js/register.js', './js/reportview.js', './js/scan.js', './js/scorebook.js', './js/seating.js', './js/settlement.js', './js/stats.js', './js/voice.js', './vendor/jsqr.js', './vendor/qrcode.js', './vendor/pinyin-pro.mjs',
  './native.css', './js/native.js', './vendor/liquidui/controls.js', './vendor/liquidui/style.css',
  './vendor/preact.module.js', './vendor/hooks.module.js', './vendor/htm.module.js', './icons/icon.svg', './icons/icon-180.png', './icons/icon-192.png'];
self.addEventListener('install', (e) => { e.waitUntil(caches.open(CACHE).then((c) => c.addAll(ASSETS)).then(() => self.skipWaiting())); });
self.addEventListener('activate', (e) => { e.waitUntil(caches.keys().then((ks) => Promise.all(ks.filter((k) => k.startsWith('hwcounter-') && k !== CACHE).map((k) => caches.delete(k)))).then(() => self.clients.claim())); });
self.addEventListener('fetch', (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET' || url.origin !== location.origin) return;
  // 先用网络（拿到新版本），失败再用缓存
  e.respondWith(fetch(e.request).then((r) => { const copy = r.clone(); caches.open(CACHE).then((c) => c.put(e.request, copy)); return r; }).catch(() => caches.match(e.request).then((r) => r || caches.match('./index.html'))));
});
