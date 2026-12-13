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
    target: ['chrome66'],
    minify: true,
    outfile: `${out}/viewer.js`,
    legalComments: 'none',
    logLevel: 'info',
  });
  for (const f of ['viewer.html', 'viewer.css']) copyFileSync(`static/${f}`, `${out}/${f}`);
  // المعادلات والمخططات: تُحمَّل في الصفحة حين يحتاجها مستند فقط (ملفات محلية، لا شبكة)
  copyFileSync('node_modules/katex/dist/katex.min.js', `${out}/katex.min.js`);
  copyFileSync('node_modules/katex/dist/katex.min.css', `${out}/katex.min.css`);
  mkdirSync(`${out}/fonts`, { recursive: true });
  for (const f of readdirSync('node_modules/katex/dist/fonts').filter((f) => f.endsWith('.woff2'))) {
    copyFileSync(`node_modules/katex/dist/fonts/${f}`, `${out}/fonts/${f}`);
  }
  copyFileSync('node_modules/@mermaid-js/tiny/dist/mermaid.tiny.js', `${out}/mermaid.tiny.js`);
  // رخصتا المكتبتين (MIT) ترافقان نسختيهما في التطبيق
  copyFileSync('node_modules/katex/LICENSE', `${out}/katex.LICENSE.txt`);
  copyFileSync('node_modules/@mermaid-js/tiny/LICENSE', `${out}/mermaid.LICENSE.txt`);
  copyFileSync('node_modules/@mermaid-js/tiny/THIRD_PARTY_NOTICES', `${out}/mermaid.THIRD_PARTY_NOTICES.txt`);
}
