// Run npm ci && npm run build in this directory to regenerate the checked-in browser assets.
// package-lock.json pins the source archive to a DeepShawn/LiquidUI commit and its integrity hash.
import { readFile, writeFile } from 'node:fs/promises';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { build } from 'esbuild';

const dir = dirname(fileURLToPath(import.meta.url));
const modules = join(dir, 'node_modules');
const upstream = join(modules, 'glisse/src');
const outdir = resolve(dir, '../../web/vendor/liquidui');
const banner = '/*! DeepShawn/LiquidUI (Glisse), React, React DOM and Scheduler. See LICENSE.txt. */';

await build({
  absWorkingDir: dir,
  entryPoints: { controls: 'controls.jsx', style: join(upstream, 'styles.css') },
  alias: { liquidui: upstream },
  bundle: true,
  define: { 'process.env.NODE_ENV': '"production"' },
  format: 'esm',
  jsx: 'automatic',
  platform: 'browser',
  target: ['chrome111', 'safari16', 'firefox113'],
  minify: true,
  legalComments: 'eof',
  banner: { js: banner, css: banner },
  outdir,
});
const licenses = [];
for (const name of ['glisse', 'react', 'react-dom', 'scheduler']) {
  const pkg = JSON.parse(await readFile(join(modules, name, 'package.json'), 'utf8'));
  const license = await readFile(join(modules, name, 'LICENSE'), 'utf8');
  licenses.push(`${name} ${pkg.version}\n\n${license.trim()}\n`);
}
await writeFile(join(outdir, 'LICENSE.txt'), licenses.join('\n'));
