import * as esbuild from 'esbuild';
import { copyFileSync, mkdirSync, readdirSync } from 'node:fs';

const test = process.argv.includes('--test');
const out = '../app/src/main/assets/web';

if (test) {
  const entryPoints = readdirSync('test').filter((f) => f.endsWith('.test.ts')).map((f) => `test/${f}`);
  await esbuild.build({ entryPoints, bundle: true, platform: 'node', format: 'esm', target: 'node20', outdir: 'dist-test', logLevel: 'warning' });
} else {
  mkdirSync(out, { recursive: true });
  await esbuild.build({
    entryPoints: ['src/viewer/main.ts'],
    bundle: true,
    platform: 'browser',
    format: 'iife',
    target: ['chrome100'],
    minify: true,
    outfile: `${out}/viewer.js`,
    legalComments: 'none',
    logLevel: 'info',
  });
  for (const f of ['viewer.html', 'viewer.css']) copyFileSync(`static/${f}`, `${out}/${f}`);
}
