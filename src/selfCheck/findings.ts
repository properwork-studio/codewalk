/**
 * Diagnostic types shared by every walk-selfcheck entry point (CLI, the
 * editor command, and the `codewalk_check_walk` MCP tool).
 *
 * @remarks
 * `code` is a public contract, on par with the `.codewalk.json` schema itself:
 * agents consuming self-check output branch on `code`, not on `message`.
 * Adding or renaming a code is a breaking change and must go through an
 * OpenSpec change, the same as editing `shared/schema.ts`.
 */

/** How much a finding should weigh when an entry point decides pass/fail. */
export type Severity = 'error' | 'warning';

/**
 * The stable identifiers a finding's `code` may take. See design.md decision
 * 4-5 (`add-walk-selfcheck`) for what triggers each one and why it is at that
 * severity.
 */
export const FINDING_CODES = [
  'json-syntax',
  'schema-invalid',
  'file-missing',
  'line-out-of-range',
  'anchor-stale',
  'anchor-shifted',
  'anchor-absent',
  'ref-unknown',
  'ref-not-head',
] as const;

export type FindingCode = (typeof FINDING_CODES)[number];

/**
 * One problem found in a walk. `path` follows the same JSON-path convention as
 * {@link import('../../shared/schema').validateCodewalk} errors (for example
 * `steps[2].narration`), so both layers point at problems the same way.
 * `file`/`startLine`/`endLine` name the referenced source location, not a
 * position inside the walk file itself — MVP self-check has no JSON-aware
 * parser to point precisely inside the walk (design.md decision 8).
 */
export interface Finding {
  severity: Severity;
  code: FindingCode;
  /** JSON path within the walk file, e.g. `steps[2]`. Empty when it could not be determined. */
  path: string;
  /** Referenced source file, workspace-relative. Omitted for findings that are not about a code reference. */
  file?: string;
  startLine?: number;
  endLine?: number;
  /** Human-readable explanation. Not a stable contract — agents branch on `code`, not this string. */
  message: string;
  /** Extra machine-readable context specific to a code, e.g. the anchor-stale reason. */
  detail?: Record<string, unknown>;
}

/** The result of checking a single walk file. */
export interface WalkCheckResult {
  /** Path to the walk file as given to the checker (relative or absolute, echoed back unchanged). */
  walk: string;
  /** True iff there are no `error`-severity findings. Warnings never affect this. */
  ok: boolean;
  summary: { errors: number; warnings: number };
  findings: Finding[];
}

/** Counts findings by severity; `ok` is derived from `errors` alone, so warnings never fail a walk. */
export function summarize(findings: Finding[]): WalkCheckResult['summary'] {
  return {
    errors: findings.filter((f) => f.severity === 'error').length,
    warnings: findings.filter((f) => f.severity === 'warning').length,
  };
}
