/**
 * The three layers `shared/schema.ts` cannot cover because it never touches
 * the filesystem or git: whether referenced code actually exists at the
 * claimed location, whether `anchor` still matches it, and whether `ref` is a
 * real, current commit. Each layer reuses the same judging logic the player
 * itself uses at load/play time (`src/anchorCheck.ts`, `src/refDrift.ts`) —
 * self-check and the player must never disagree about what counts as stale.
 */

import { execFile } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { promisify } from 'node:util';
import { checkAnchorAgainstLines } from '../anchorCheck';
import { resolveInWorkspace } from '../workspacePath';
import type { CodewalkFile, CodewalkItem, CodewalkStep } from '../../shared/schema';
import type { AnchorStatus } from '../../shared/protocol';
import type { Finding } from './findings';

const execFileAsync = promisify(execFile);

interface CodeRef {
  path: string;
  file: string;
  startLine: number;
  endLine: number;
  anchor?: string;
  /** `diff` items never carry `anchor` by schema (they use `diffText` as their own snapshot instead), so the anchor layer must skip them rather than report a permanent, unfixable `anchor-absent`. */
  kind: 'step' | 'snippet' | 'diff';
}

/** Every step and snippet/diff item that names a file location, paired with its JSON path. */
function collectCodeRefs(walk: CodewalkFile): CodeRef[] {
  const refs: CodeRef[] = [];
  walk.steps.forEach((step: CodewalkStep, stepIndex: number) => {
    const stepPath = `steps[${stepIndex}]`;
    refs.push({
      path: stepPath,
      file: step.file,
      startLine: step.startLine,
      endLine: step.endLine,
      anchor: step.anchor,
      kind: 'step',
    });
    (step.items ?? []).forEach((item: CodewalkItem, itemIndex: number) => {
      if (item.kind !== 'snippet' && item.kind !== 'diff') return;
      refs.push({
        path: `${stepPath}.items[${itemIndex}]`,
        file: item.file,
        startLine: item.startLine,
        endLine: item.endLine,
        anchor: item.kind === 'snippet' ? item.anchor : undefined,
        kind: item.kind,
      });
    });
  });
  return refs;
}

function readLinesOrNull(repoRoot: string, file: string): string[] | null {
  const absPath = resolveInWorkspace(repoRoot, file);
  if (absPath === null || !existsSync(absPath)) return null;
  return readFileSync(absPath, 'utf8').split('\n');
}

/**
 * Location layer: does the referenced file exist, and does the line range fit
 * inside it. `shared/schema.ts` only checks that `file` is a well-formed
 * workspace-relative string and that the line numbers are positive integers —
 * it never opens the file, so this is the first layer that can tell a step
 * pointing at a real file from one pointing at nothing.
 */
export function checkFileAndLineRanges(walk: CodewalkFile, repoRoot: string): Finding[] {
  const findings: Finding[] = [];
  const lineCountCache = new Map<string, number | null>();

  function lineCountFor(file: string): number | null {
    if (!lineCountCache.has(file)) {
      const lines = readLinesOrNull(repoRoot, file);
      lineCountCache.set(file, lines === null ? null : lines.length);
    }
    return lineCountCache.get(file) ?? null;
  }

  for (const ref of collectCodeRefs(walk)) {
    const lineCount = lineCountFor(ref.file);
    if (lineCount === null) {
      findings.push({
        severity: 'error',
        code: 'file-missing',
        path: ref.path,
        file: ref.file,
        message: `Referenced file does not exist: ${ref.file}`,
      });
      continue;
    }
    if (ref.endLine > lineCount) {
      findings.push({
        severity: 'error',
        code: 'line-out-of-range',
        path: ref.path,
        file: ref.file,
        startLine: ref.startLine,
        endLine: ref.endLine,
        message: `endLine ${ref.endLine} is beyond the file's ${lineCount} lines`,
      });
    }
  }
  return findings;
}

function findingForAnchorStatus(ref: CodeRef, status: AnchorStatus): Finding | null {
  switch (status.kind) {
    case 'matched':
      return null;
    case 'unanchored':
      return {
        severity: 'warning',
        code: 'anchor-absent',
        path: ref.path,
        file: ref.file,
        message: 'No anchor set — this step loses stale-drift detection during playback',
      };
    case 'shifted':
      return {
        severity: 'warning',
        code: 'anchor-shifted',
        path: ref.path,
        file: ref.file,
        startLine: status.startLine,
        endLine: status.endLine,
        message: `Anchor content found at lines ${status.startLine}-${status.endLine} instead of the recorded range`,
      };
    case 'stale':
      return {
        severity: 'error',
        code: 'anchor-stale',
        path: ref.path,
        file: ref.file,
        startLine: ref.startLine,
        endLine: ref.endLine,
        message:
          status.reason === 'ambiguous'
            ? 'Anchor content appears more than once in the file — cannot determine which is correct'
            : 'Anchor content no longer appears in the file',
        detail: { reason: status.reason },
      };
  }
}

/**
 * Anchor layer: reuses {@link checkAnchorAgainstLines} verbatim so self-check
 * and the player's own stale-detection can never disagree about what counts
 * as stale (design.md decision 6). A `fileMissing` result is dropped here:
 * the location layer already reports that same fact as `file-missing`, and
 * one missing file must count as one error, not two.
 */
export function checkAnchors(walk: CodewalkFile, repoRoot: string): Finding[] {
  const findings: Finding[] = [];
  const lineCache = new Map<string, string[] | null>();

  function linesFor(file: string): string[] | null {
    if (!lineCache.has(file)) {
      lineCache.set(file, readLinesOrNull(repoRoot, file));
    }
    return lineCache.get(file) ?? null;
  }

  for (const ref of collectCodeRefs(walk)) {
    // `diff` items structurally have no `anchor` field — flagging them here would be a
    // permanent, unfixable false positive on every diff item in every walk.
    if (ref.kind === 'diff') continue;
    const status = checkAnchorAgainstLines(linesFor(ref.file), ref.startLine, ref.endLine, ref.anchor);
    if (status.kind === 'stale' && status.reason === 'fileMissing') continue;
    const finding = findingForAnchorStatus(ref, status);
    if (finding) findings.push(finding);
  }
  return findings;
}

/**
 * The three git facts the ref layer needs, bound to one repo root. Injectable
 * so the shared conformance fixtures can describe git state as data instead of
 * reading the codewalk repo's own (ever-moving) HEAD — `reading-progress`
 * design.md decision 4. Production callers never pass one; {@link gitQueriesFor}
 * is the default.
 */
export interface GitQueries {
  isRepo: () => Promise<boolean>;
  commitExists: (ref: string) => Promise<boolean>;
  /** `null` when HEAD cannot be read (e.g. a repo with no commits yet). */
  head: () => Promise<string | null>;
}

/** The real git queries: one `git` subprocess per question, any failure read as "no". */
export function gitQueriesFor(repoRoot: string): GitQueries {
  return {
    isRepo: async () => {
      try {
        await execFileAsync('git', ['rev-parse', '--is-inside-work-tree'], { cwd: repoRoot });
        return true;
      } catch {
        return false;
      }
    },
    commitExists: async (ref) => {
      try {
        await execFileAsync('git', ['cat-file', '-e', `${ref}^{commit}`], { cwd: repoRoot });
        return true;
      } catch {
        return false;
      }
    },
    head: async () => {
      try {
        const { stdout } = await execFileAsync('git', ['rev-parse', 'HEAD'], { cwd: repoRoot });
        return stdout.trim();
      } catch {
        return null;
      }
    },
  };
}

/**
 * Ref layer: unlike playback (where `ref` != HEAD is expected drift over
 * time), a mismatch at generation time is almost always the generator
 * getting the ref wrong — see design.md decision 7 for why the same fact
 * carries opposite meaning in these two moments. Both findings are warnings:
 * the walk still plays either way.
 */
export async function checkRef(walk: CodewalkFile, git: GitQueries): Promise<Finding[]> {
  if (!(await git.isRepo())) return [];

  const findings: Finding[] = [];
  const [exists, head] = await Promise.all([git.commitExists(walk.ref), git.head()]);

  if (!exists) {
    findings.push({
      severity: 'warning',
      code: 'ref-unknown',
      path: 'ref',
      message: `ref "${walk.ref}" does not resolve to a commit in this repo`,
    });
    return findings;
  }
  if (head !== null && head !== walk.ref) {
    findings.push({
      severity: 'warning',
      code: 'ref-not-head',
      path: 'ref',
      message:
        'ref does not match the current HEAD — expected at generation time unless this walk was made ahead of a commit',
    });
  }
  return findings;
}
