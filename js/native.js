import { createContext, h } from '../vendor/preact.module.js';
import { useContext, useEffect, useLayoutEffect, useRef, useState } from '../vendor/hooks.module.js';
import htm from '../vendor/htm.module.js';

const html = htm.bind(h);
const Controls = createContext(null);
export const useNativeControls = () => useContext(Controls);

export function NativeMaterial({ active, children }) {
  const [library, setLibrary] = useState(null);
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    if (!active || library) return;
    let current = true;
    setFailed(false);
    import('../vendor/liquidui/controls.js').then(
      (module) => { if (current) setLibrary(module); },
      () => { if (current) setFailed(true); },
    );
    return () => { current = false; };
  }, [active, library]);

  return html`<${Controls.Provider} value=${active ? library : null}>
    ${active && html`<div class="native-backdrop" data-glisse-backdrop="" aria-hidden="true"><i></i><i></i><i></i></div>`}
    ${active && failed && html`<div class="native-load-error" role="status">原生控件加载失败，当前使用基础控件。</div>`}
    ${children}
  </${Controls.Provider}>`;
}

// Each upstream React root owns its host's children. Switching tabs or styles
// unmounts it, releasing the component's observers, gesture listeners and lens.
export function NativeControl({ library, kind, hostClass, ...props }) {
  const host = useRef(null);
  const root = useRef(null);
  const touch = useRef(null);
  useLayoutEffect(() => {
    root.current = library.createNativeRoot(host.current);
    return () => { root.current.unmount(); root.current = null; };
  }, [library]);
  useLayoutEffect(() => { root.current.render(kind, props); });

  function startTouch(event) {
    const point = event.touches[0];
    if (event.touches.length !== 1 || kind === 'button') {
      touch.current = null;
      return;
    }
    // The lifted lens can extend past the last tab. Only the actual row of
    // choices, measured without the lens, determines whether it needs to pan.
    const bar = host.current.firstElementChild;
    const overflow = kind === 'segments' && bar && bar.offsetWidth > host.current.clientWidth + 1;
    touch.current = { x: point.clientX, y: point.clientY, overflow, pan: null };
  }

  function moveTouch(event) {
    const start = touch.current;
    if (!start || event.touches.length !== 1) return;
    if (start.pan === null) {
      const dx = Math.abs(event.touches[0].clientX - start.x);
      const dy = Math.abs(event.touches[0].clientY - start.y);
      if (Math.max(dx, dy) > 3) start.pan = start.overflow || dy >= dx;
    }
    // Glisse normally claims any touch held for 150 ms, even a vertical swipe.
    // For page/list scrolling let the browser cancel its pointer gesture.
    if (start.pan !== false) event.stopPropagation();
    else if (kind === 'segments' && event.cancelable) event.preventDefault();
  }

  return html`<div ref=${host} class=${'native-control' + (hostClass ? ' ' + hostClass : '')}
    onTouchStartCapture=${startTouch} onTouchMoveCapture=${moveTouch}></div>`;
}

export function NativeAction({ label, ariaLabel, onClick }) {
  const library = useNativeControls();
  if (library) return html`<${NativeControl} library=${library} kind="button" hostClass="native-action"
    label=${label} aria-label=${ariaLabel} title=${ariaLabel} onClick=${onClick} />`;
  return html`<button class="skin-button" aria-label=${ariaLabel} title=${ariaLabel} onClick=${onClick}>${label}</button>`;
}
