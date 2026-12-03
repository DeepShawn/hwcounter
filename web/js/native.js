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
  useLayoutEffect(() => {
    root.current = library.createNativeRoot(host.current);
    return () => { root.current.unmount(); root.current = null; };
  }, [library]);
  useLayoutEffect(() => { root.current.render(kind, props); });
  return html`<div ref=${host} class=${'native-control' + (hostClass ? ' ' + hostClass : '')}></div>`;
}

export function NativeAction({ label, ariaLabel, onClick }) {
  const library = useNativeControls();
  if (library) return html`<${NativeControl} library=${library} kind="button" hostClass="native-action"
    label=${label} aria-label=${ariaLabel} title=${ariaLabel} onClick=${onClick} />`;
  return html`<button class="skin-button" aria-label=${ariaLabel} title=${ariaLabel} onClick=${onClick}>${label}</button>`;
}
