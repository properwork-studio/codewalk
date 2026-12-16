/**
 * The walk-selfcheck core: one function, `checkWalk`, shared verbatim by the
 * CLI, the editor command, and the `codewalk_check_walk` MCP tool (spec
 * requirement "三個入口的判定結果一致"). Every entry point differs only in
 * how it presents this result and what exit code / return shape it wraps
 * around it — none of them re-implement any judgment here.
 */

import { existsSync, readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { validateCodewalk } from '../../shared/schema';
import { checkAnchors, checkFileAndLineRanges, checkRef, gitQueriesFor, type GitQueries } from './checks';
import { SelfCheckError } from './errors';
import { summarize, type Finding, type WalkCheckResult } from './findings';

export type { Finding, FindingCode, Severity, WalkCheckResult } from './findings';
export type { GitQueries } from './checks';
export { SelfCheckError } from './errors';

/**
 * Recovers the JSON path a `validateCodewalk` error was reported against.
 * Every message that function emits is formatted as `<path>[.<field>]? must
 * ...` or `<path> must be an object` — this pattern-matches that shape rather
 * than re-deriving it, so the two stay in sync by construction (a change to
 * the wording there that breaks this regex is a signal, not silent drift).
 *
 * @returns The recovered path, or `''` when the message doesn't start with
 * one (currently only the single "walk file must be a JSON object" message,
 * which self-check never reaches — see {@link checkWalk}).
 */
function extractSchemaErrorPath(message: string): string {
  const match = /^([a-zA-Z][a-zA-Z0-9_]*(?:\[\d+\])?(?:\.[a-zA-Z][a-zA-Z0-9_]*(?:\[\d+\])?)*)\s+must\s/.exec(
    message,
  );
  return match ? match[1] : '';
}

function readWalkFile(walkPath: string): string {
  if (!existsSync(walkPath)) {
    throw new SelfCheckError('file-not-found', `Walk file not found: ${walkPath}`);
  }
  return readFileSync(walkPath, 'utf8');
}

/**
 * Finds the nearest `.git` above `walkPath`, matching how a workspace root is
 * normally implied for a `.codewalk.json` (design.md decision 3). Deliberately
 * does not infer from `.codewalk/`'s usual position relative to the root —
 * that's a convention, not a guarantee, and a wrong guess would read the
 * wrong files under a confusing error.
 */
export function findRepoRoot(walkPath: string): string {
  let dir = resolve(dirname(walkPath));
  for (;;) {
    if (existsSync(join(dir, '.git'))) return dir;
    const parent = dirname(dir);
    if (parent === dir) {
      throw new SelfCheckError(
        'repo-root-not-found',
        `Could not find a repo root above ${walkPath}. Pass --root to specify one.`,
      );
    }
    dir = parent;
  }
}

/**
 * Checks one walk file. Throws {@link SelfCheckError} only for problems with
 * running the check itself (the walk file can't be read) — every problem
 * *in* the walk, including invalid JSON and a broken schema, comes back as a
 * {@link Finding} instead (spec requirement "命令列入口以退出碼區分導讀問題與工具失敗").
 *
 * @remarks
 * Location, anchor, and ref checks only run once the file parses as valid
 * JSON matching the schema — those layers assume a well-typed
 * {@link import('../../shared/schema').CodewalkFile} and would otherwise have
 * to re-guard against the same malformed shapes `validateCodewalk` already
 * rejected.
 *
 * @param git Only the conformance fixtures pass this (fake git state as
 * data); every real entry point uses the default, real `git` subprocesses.
 */
export async function checkWalk(
  walkPath: string,
  repoRoot: string,
  git: GitQueries = gitQueriesFor(repoRoot),
): Promise<WalkCheckResult> {
  const raw = readWalkFile(walkPath);

  let data: unknown;
  try {
    data = JSON.parse(raw);
  } catch (err) {
    const findings: Finding[] = [
      {
        severity: 'error',
        code: 'json-syntax',
        path: '',
        message: err instanceof Error ? err.message : 'Invalid JSON',
      },
    ];
    return { walk: walkPath, ok: false, summary: summarize(findings), findings };
  }

  const validation = validateCodewalk(data);
  if (!validation.valid) {
    const findings: Finding[] = validation.errors.map((message) => ({
      severity: 'error',
      code: 'schema-invalid',
      path: extractSchemaErrorPath(message),
      message,
    }));
    return { walk: walkPath, ok: false, summary: summarize(findings), findings };
  }

  const findings: Finding[] = [
    ...checkFileAndLineRanges(validation.value, repoRoot),
    ...checkAnchors(validation.value, repoRoot),
    ...(await checkRef(validation.value, git)),
  ];
  return { walk: walkPath, ok: summarize(findings).errors === 0, summary: summarize(findings), findings };
}
