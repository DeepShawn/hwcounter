// 页面使用浏览器原生滚动。根节点的 overscroll-behavior 负责防止下拉刷新和浏览器滑动导航。
const EDGE = 24;
const stop = (e) => { if (e.cancelable) e.preventDefault(); };

function canScrollHorizontally(target, delta) {
  for (let el = target; el && el !== document.body; el = el.parentElement) {
    if (!(el instanceof HTMLElement) || el.scrollWidth <= el.clientWidth + 1) continue;
    if (!/(auto|scroll)/.test(getComputedStyle(el).overflowX)) continue;
    if (delta < 0 ? el.scrollLeft > 0 : el.scrollLeft + el.clientWidth < el.scrollWidth - 1) return true;
  }
  return false;
}

export function installGestureGuard({ onEdgeBack } = {}) {
  const opt = { passive: false };
  let edge = null;

  document.addEventListener('touchstart', (e) => {
    edge = null;
    if (e.touches.length > 1) { stop(e); return; }
    const { clientX: x, clientY: y } = e.touches[0];
    const fromLeft = x < EDGE;
    if (!fromLeft && x <= window.innerWidth - EDGE) return;
    if (e.target.closest?.('[role="tablist"], [role="radiogroup"], [role="switch"], input[type="range"], .an-stock, [role="dialog"]')) return;
    edge = { x, y, fromLeft, tracking: false, done: false };
  }, opt);

  document.addEventListener('touchmove', (e) => {
    if (e.touches.length > 1) { edge = null; stop(e); return; }
    if (!edge) return;
    const dx = e.touches[0].clientX - edge.x;
    const dy = e.touches[0].clientY - edge.y;
    const inward = edge.fromLeft ? dx : -dx;
    if (!edge.tracking) {
      if (Math.max(Math.abs(dx), Math.abs(dy)) < 6) return;
      if (inward <= Math.abs(dy) || canScrollHorizontally(e.target, -dx)) {
        edge = null;
        return;
      }
      edge.tracking = true;
    }
    stop(e);
    if (edge.fromLeft && !edge.done && inward > 70) {
      edge.done = true;
      onEdgeBack?.();
    }
  }, opt);

  const reset = () => { edge = null; };
  document.addEventListener('touchend', reset);
  document.addEventListener('touchcancel', reset);

  // Safari 单独派发捏合缩放事件。
  for (const ev of ['gesturestart', 'gesturechange', 'gestureend']) document.addEventListener(ev, stop, opt);

  window.addEventListener('wheel', (e) => {
    if (e.ctrlKey || e.metaKey) { stop(e); return; }
    if (e.deltaY === 0 && e.deltaX && !canScrollHorizontally(e.target, e.deltaX)) stop(e);
  }, opt);
}
