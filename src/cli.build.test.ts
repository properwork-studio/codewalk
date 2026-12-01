import * as esbuild from 'esbuild';
import { describe, expect, it } from 'vitest';

/**
 * Guards design.md decision 12 (`add-walk-selfcheck`): the CLI ships without
 * `node_modules`, so it must never pull in `vscode` — a module that only
 * exists inside the extension host. `esbuild.js` already omits `external:
 * ['vscode']` for this entry so such an import fails the real build; this
 * test is the fast, always-on signal that the current dependency graph is
 * still clean, independent of whether `pnpm build` has run.
 */
describe('CLI bundle', () => {
  it('does not pull in the vscode module', async () => {
    const result = await esbuild.build({
      entryPoints: ['src/cliMain.ts'],
      bundle: true,
      write: false,
      platform: 'node',
      format: 'cjs',
      target: 'node18',
    });

    const output = result.outputFiles[0].text;
    expect(output).not.toContain('require("vscode")');
    expect(output).not.toContain("require('vscode')");
  });
});
