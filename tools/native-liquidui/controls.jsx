import { createElement } from 'react';
import { createRoot } from 'react-dom/client';
import { TabBar } from 'liquidui/tab-bar.tsx';
import { SegmentedControl } from 'liquidui/segmented-control.tsx';
import { Switch } from 'liquidui/switch.tsx';
import { Button } from 'liquidui/button.tsx';

function icon(path) {
  return path && (
    <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d={path} />
    </svg>
  );
}

function NativeTabs({ items, ...props }) {
  const tabs = items.map(({ iconPath, ...item }) => ({ ...item, icon: icon(iconPath) }));
  return <TabBar {...props} items={tabs} />;
}

function NativeButton({ label, iconPath, ...props }) {
  return <Button {...props} icon={icon(iconPath)}>{label}</Button>;
}

const controls = { tabs: NativeTabs, segments: SegmentedControl, switch: Switch, button: NativeButton };

// Preact owns the host and application state. React owns only the children of the host.
export function createNativeRoot(host) {
  const root = createRoot(host);
  return {
    render(kind, props) {
      root.render(createElement(controls[kind], props));
    },
    unmount() {
      root.unmount();
    },
  };
}
