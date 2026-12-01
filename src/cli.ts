/**
 * `codewalk-check` — the argument parsing and orchestration behind the CLI.
 * Kept free of any top-level side effect so it can be imported and driven
 * directly from tests; {@link cliMain.ts} is the thin process entry point
 * that actually calls {@link run} and sets `process.exitCode`.
 *
 * Bundled standalone (no `node_modules` at runtime) so `npx
 * @properworkstudio/codewalk-check` works on the first invocation (design.md
 * decision 2). This file MUST NOT import anything that touches the `vscode`
 * module, directly or transitively — the esbuild config for the CLI entry
 * point deliberately omits `external: ['vscode']` so such an import fails
 * the build instead of failing silently for a user running `npx` (decision 12).
 */

import {
  findRepoRoot,
  checkWalk,
  SelfCheckError,
  type Finding,
  type WalkCheckResult,
} from './selfCheck/index';

interface CliOptions {
  paths: string[];
  json: boolean;
  strict: boolean;
  root: string | null;
}

function parseArgs(argv: string[]): CliOptions {
  const paths: string[] = [];
  let json = false;
  let strict = false;
  let root: string | null = null;

  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--json') {
      json = true;
    } else if (arg === '--strict') {
      strict = true;
    } else if (arg === '--root') {
      root = argv[++i] ?? null;
    } else if (arg === '--help' || arg === '-h') {
      paths.length = 0;
      break;
    } else {
      paths.push(arg);
    }
  }
  return { paths, json, strict, root };
}

function printHelp(): void {
  process.stderr.write(
    [
      'Usage: codewalk-check <walk.codewalk.json> [more...] [options]',
      '',
      'Options:',
      '  --json          Print machine-readable JSON instead of a text report',
      '  --strict        Treat warnings as failures (exit code 1)',
      '  --root <dir>    Repo root to resolve referenced files against',
      '                  (default: nearest .git above each walk file)',
      '',
      'Exit codes: 0 = passed, 1 = walk has problems, 2 = the tool could not run',
    ].join('\n') + '\n',
  );
}

function formatFinding(f: Finding): string {
  const location = [f.path, f.file ? `${f.file}${f.startLine ? `:${f.startLine}-${f.endLine}` : ''}` : null]
    .filter(Boolean)
    .join(' ');
  return `  [${f.severity}] ${f.code}${location ? ` (${location})` : ''}: ${f.message}`;
}

function printReport(result: WalkCheckResult): void {
  process.stdout.write(`${result.walk}\n`);
  if (result.findings.length === 0) {
    process.stdout.write('  OK — no problems found\n');
    return;
  }
  for (const finding of result.findings) {
    process.stdout.write(`${formatFinding(finding)}\n`);
  }
  process.stdout.write(`  ${result.summary.errors} error(s), ${result.summary.warnings} warning(s)\n`);
}

/** Whether this result should count against the run's overall pass/fail, honoring `--strict`. */
function fails(result: WalkCheckResult, strict: boolean): boolean {
  return !result.ok || (strict && result.summary.warnings > 0);
}

export async function run(argv: string[]): Promise<number> {
  const options = parseArgs(argv);
  if (options.paths.length === 0) {
    printHelp();
    return 2;
  }

  const results: WalkCheckResult[] = [];
  for (const walkPath of options.paths) {
    let repoRoot: string;
    try {
      repoRoot = options.root ?? findRepoRoot(walkPath);
    } catch (err) {
      if (err instanceof SelfCheckError) {
        process.stderr.write(`Tool error: ${err.message}\n`);
        return 2;
      }
      throw err;
    }

    try {
      results.push(await checkWalk(walkPath, repoRoot));
    } catch (err) {
      if (err instanceof SelfCheckError) {
        process.stderr.write(`Tool error: ${err.message}\n`);
        return 2;
      }
      throw err;
    }
  }

  if (options.json) {
    process.stdout.write(`${JSON.stringify(results, null, 2)}\n`);
  } else {
    results.forEach((result, i) => {
      if (i > 0) process.stdout.write('\n');
      printReport(result);
    });
  }

  return results.some((r) => fails(r, options.strict)) ? 1 : 0;
}
