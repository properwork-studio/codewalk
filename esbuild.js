const esbuild = require('esbuild');
const { mkdirSync, copyFileSync, watchFile } = require('node:fs');

const production = process.argv.includes('--production');
const watch = process.argv.includes('--watch');

function copyThemeCss() {
  mkdirSync('dist', { recursive: true });
  copyFileSync('ui/theme.css', 'dist/webview.css');
}

function copyCodicons() {
  mkdirSync('dist', { recursive: true });
  copyFileSync('node_modules/@vscode/codicons/dist/codicon.css', 'dist/codicon.css');
  copyFileSync('node_modules/@vscode/codicons/dist/codicon.ttf', 'dist/codicon.ttf');
}

async function buildExtension() {
  const ctx = await esbuild.context({
    entryPoints: ['src/extension.ts'],
    bundle: true,
    outfile: 'dist/extension.js',
    platform: 'node',
    format: 'cjs',
    target: 'node18',
    external: ['vscode'],
    sourcemap: !production,
    minify: production,
  });
  return ctx;
}

async function buildWebview() {
  const ctx = await esbuild.context({
    entryPoints: ['ui/main.ts'],
    bundle: true,
    outfile: 'dist/webview.js',
    platform: 'browser',
    format: 'iife',
    target: 'es2022',
    sourcemap: !production,
    minify: production,
  });
  return ctx;
}

// Deliberately no `external: ['vscode']` here: this entry ships standalone via
// `npx` with no extension host around it, so an accidental import of `vscode`
// (directly or transitively) must fail the build, not fail silently for a
// user running the CLI for the first time (design.md decision 12,
// `add-walk-selfcheck`).
async function buildCli() {
  const ctx = await esbuild.context({
    entryPoints: ['src/cliMain.ts'],
    bundle: true,
    outfile: 'cli/dist/index.js',
    platform: 'node',
    format: 'cjs',
    target: 'node18',
    sourcemap: !production,
    minify: production,
  });
  return ctx;
}

async function main() {
  copyThemeCss();
  copyCodicons();
  const [extensionCtx, webviewCtx, cliCtx] = await Promise.all([
    buildExtension(),
    buildWebview(),
    buildCli(),
  ]);

  if (watch) {
    watchFile('ui/theme.css', copyThemeCss);
    await Promise.all([extensionCtx.watch(), webviewCtx.watch(), cliCtx.watch()]);
  } else {
    await Promise.all([extensionCtx.rebuild(), webviewCtx.rebuild(), cliCtx.rebuild()]);
    await Promise.all([extensionCtx.dispose(), webviewCtx.dispose(), cliCtx.dispose()]);
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
