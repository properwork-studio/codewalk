import { exec as execCb } from 'node:child_process';
import { mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { promisify } from 'node:util';
import { afterEach, describe, expect, it } from 'vitest';
import type { CodewalkFile } from '../../shared/schema';
import { checkWalk, findRepoRoot, SelfCheckError, type GitQueries } from './index';

const exec = promisify(execCb);
const dirsToClean: string[] = [];

afterEach(async () => {
  await Promise.all(dirsToClean.splice(0).map((d) => rm(d, { recursive: true, force: true })));
});

async function makeRepo(files: Record<string, string>): Promise<{ dir: string; headSha: string }> {
  const dir = await mkdtemp(join(tmpdir(), 'codewalk-selfcheck-'));
  dirsToClean.push(dir);
  await exec('git init -q', { cwd: dir });
  await exec('git config user.email test@example.com', { cwd: dir });
  await exec('git config user.name Test', { cwd: dir });
  for (const [name, content] of Object.entries(files)) {
    await writeFile(join(dir, name), content);
  }
  await exec('git add .', { cwd: dir });
  await exec('git commit -q -m init', { cwd: dir });
  const { stdout } = await exec('git rev-parse HEAD', { cwd: dir });
  return { dir, headSha: stdout.trim() };
}

async function writeWalk(dir: string, walk: CodewalkFile): Promise<string> {
  const path = join(dir, 'walk.codewalk.json');
  await writeFile(path, JSON.stringify(walk, null, 2));
  return path;
}

function minimalWalk(overrides: Partial<CodewalkFile> = {}, ref: string): CodewalkFile {
  return {
    title: 'A walk',
    ref,
    steps: [{ title: 'Step 1', file: 'a.ts', startLine: 1, endLine: 1, narration: 'Explains line 1.' }],
    quiz: [{ question: 'Q?', options: ['yes', 'no'], correctIndex: 0 }],
    ...overrides,
  };
}

describe('checkWalk — structure layer', () => {
  it('reports nothing for a fully valid walk', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'const x = 1;\n' });
    const walk = minimalWalk(
      {
        steps: [
          { title: 'S', file: 'a.ts', startLine: 1, endLine: 1, narration: 'n', anchor: 'const x = 1;' },
        ],
      },
      headSha,
    );
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(true);
    expect(result.findings).toEqual([]);
  });

  it('reports a single json-syntax finding and skips further checks on invalid JSON', async () => {
    const dir = await mkdtemp(join(tmpdir(), 'codewalk-selfcheck-'));
    dirsToClean.push(dir);
    const path = join(dir, 'walk.codewalk.json');
    await writeFile(path, '{ not valid json');

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(false);
    expect(result.findings).toHaveLength(1);
    expect(result.findings[0].code).toBe('json-syntax');
  });

  it('reports every schema problem at once, each with its own path', async () => {
    const dir = await mkdtemp(join(tmpdir(), 'codewalk-selfcheck-'));
    dirsToClean.push(dir);
    const path = join(dir, 'walk.codewalk.json');
    await writeFile(
      path,
      JSON.stringify({
        title: '',
        ref: 'abc',
        steps: [{ title: 'S', file: 'a.ts', startLine: 1, endLine: 1, narration: '' }],
        quiz: [{ question: 'Q?', options: ['a', 'b'], correctIndex: 5 }],
      }),
    );

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(false);
    const codes = result.findings.map((f) => f.code);
    expect(codes).toEqual(['schema-invalid', 'schema-invalid', 'schema-invalid']);
    expect(result.findings.map((f) => f.path)).toEqual([
      'title',
      'steps[0].narration',
      'quiz[0].correctIndex',
    ]);
  });

  it('throws SelfCheckError when the walk file does not exist', async () => {
    const dir = await mkdtemp(join(tmpdir(), 'codewalk-selfcheck-'));
    dirsToClean.push(dir);
    await expect(checkWalk(join(dir, 'missing.codewalk.json'), dir)).rejects.toThrow(SelfCheckError);
  });
});

describe('checkWalk — location layer', () => {
  it('reports file-missing for a step pointing at a nonexistent file', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'x\n' });
    const walk = minimalWalk({}, headSha);
    walk.steps[0].file = 'does-not-exist.ts';
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(false);
    expect(result.findings).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ severity: 'error', code: 'file-missing', path: 'steps[0]' }),
      ]),
    );
  });

  it('reports line-out-of-range when endLine exceeds the file length', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'line1\nline2\n' });
    const walk = minimalWalk(
      { steps: [{ title: 'S', file: 'a.ts', startLine: 1, endLine: 10, narration: 'n' }] },
      headSha,
    );
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(false);
    expect(result.findings).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ severity: 'error', code: 'line-out-of-range', path: 'steps[0]' }),
      ]),
    );
  });

  it('still checks file existence for a step with no anchor', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'x\n' });
    const walk = minimalWalk(
      { steps: [{ title: 'S', file: 'missing.ts', startLine: 1, endLine: 1, narration: 'n' }] },
      headSha,
    );
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.findings.some((f) => f.code === 'file-missing')).toBe(true);
  });

  it('reports exactly one error for a missing file even when the step has an anchor', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'x\n' });
    const walk = minimalWalk(
      {
        steps: [{ title: 'S', file: 'missing.ts', startLine: 1, endLine: 1, narration: 'n', anchor: 'x' }],
      },
      headSha,
    );
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.findings).toEqual([
      expect.objectContaining({ severity: 'error', code: 'file-missing', path: 'steps[0]' }),
    ]);
  });
});

describe('checkWalk — anchor layer', () => {
  it('reports anchor-shifted with the new line range when content moved', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'padding\nconst x = 1;\n' });
    const walk = minimalWalk(
      {
        steps: [
          { title: 'S', file: 'a.ts', startLine: 1, endLine: 1, narration: 'n', anchor: 'const x = 1;' },
        ],
      },
      headSha,
    );
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(true);
    expect(result.findings).toEqual([
      expect.objectContaining({ severity: 'warning', code: 'anchor-shifted', startLine: 2, endLine: 2 }),
    ]);
  });

  it('reports anchor-stale with reason notFound when the anchor text is gone', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'something else\n' });
    const walk = minimalWalk(
      {
        steps: [
          { title: 'S', file: 'a.ts', startLine: 1, endLine: 1, narration: 'n', anchor: 'const x = 1;' },
        ],
      },
      headSha,
    );
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(false);
    expect(result.findings).toEqual([
      expect.objectContaining({ severity: 'error', code: 'anchor-stale', detail: { reason: 'notFound' } }),
    ]);
  });

  it('reports anchor-stale with reason ambiguous when the anchor text appears twice', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'different\nconst x = 1;\nconst x = 1;\n' });
    const walk = minimalWalk(
      {
        steps: [
          { title: 'S', file: 'a.ts', startLine: 1, endLine: 1, narration: 'n', anchor: 'const x = 1;' },
        ],
      },
      headSha,
    );
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.findings).toEqual([
      expect.objectContaining({ severity: 'error', code: 'anchor-stale', detail: { reason: 'ambiguous' } }),
    ]);
  });

  it('reports anchor-absent as a warning, not an error', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'x\n' });
    const walk = minimalWalk({}, headSha);
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(true);
    expect(result.findings).toEqual([
      expect.objectContaining({ severity: 'warning', code: 'anchor-absent' }),
    ]);
  });

  it('never reports anchor-absent for a diff item, which has no anchor field by schema', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'const x = 1;\n' });
    const walk = minimalWalk(
      {
        steps: [
          {
            title: 'S',
            file: 'a.ts',
            startLine: 1,
            endLine: 1,
            narration: 'n',
            anchor: 'const x = 1;',
            items: [
              {
                kind: 'diff',
                label: 'A change',
                file: 'a.ts',
                startLine: 1,
                endLine: 1,
                oldStartLine: 1,
                diffText: '-const x = 0;\n+const x = 1;',
              },
            ],
          },
        ],
      },
      headSha,
    );
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(true);
    expect(result.findings).toEqual([]);
  });
});

describe('checkWalk — ref layer', () => {
  it('reports nothing when ref is the current HEAD', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'x\n' });
    const path = await writeWalk(dir, minimalWalk({}, headSha));

    const result = await checkWalk(path, dir);

    expect(result.findings.filter((f) => f.path === 'ref')).toEqual([]);
  });

  it('reports ref-unknown as a warning when ref does not resolve to a commit', async () => {
    const { dir } = await makeRepo({ 'a.ts': 'x\n' });
    const path = await writeWalk(dir, minimalWalk({}, 'not-a-real-sha'));

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(true);
    expect(result.findings).toEqual(
      expect.arrayContaining([expect.objectContaining({ severity: 'warning', code: 'ref-unknown' })]),
    );
  });

  it('reports ref-not-head as a warning when ref is a real but older commit', async () => {
    const { dir, headSha: firstSha } = await makeRepo({ 'a.ts': 'x\n' });
    await writeFile(join(dir, 'b.ts'), 'y\n');
    await exec('git add .', { cwd: dir });
    await exec('git commit -q -m second', { cwd: dir });
    const path = await writeWalk(dir, minimalWalk({}, firstSha));

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(true);
    expect(result.findings).toEqual(
      expect.arrayContaining([expect.objectContaining({ severity: 'warning', code: 'ref-not-head' })]),
    );
  });

  it('skips the ref layer entirely outside a git repo', async () => {
    const dir = await mkdtemp(join(tmpdir(), 'codewalk-selfcheck-nogit-'));
    dirsToClean.push(dir);
    await writeFile(join(dir, 'a.ts'), 'x\n');
    const path = await writeWalk(dir, minimalWalk({}, 'whatever'));

    const result = await checkWalk(path, dir);

    expect(result.findings.filter((f) => f.path === 'ref')).toEqual([]);
  });
});

describe('checkWalk — ref layer with injected git queries', () => {
  function fakeGit(state: { isRepo: boolean; head: string | null; commits: string[] }): GitQueries {
    return {
      isRepo: async () => state.isRepo,
      commitExists: async (ref) => state.commits.includes(ref),
      head: async () => state.head,
    };
  }

  async function refCodes(ref: string, git: GitQueries): Promise<string[]> {
    const dir = await mkdtemp(join(tmpdir(), 'codewalk-selfcheck-'));
    dirsToClean.push(dir);
    await writeFile(join(dir, 'a.ts'), 'const x = 1;\n');
    const path = await writeWalk(dir, minimalWalk({}, ref));
    const result = await checkWalk(path, dir, git);
    return result.findings.filter((f) => f.path === 'ref').map((f) => f.code);
  }

  it('reports nothing when ref exists and equals HEAD', async () => {
    expect(await refCodes('abc', fakeGit({ isRepo: true, head: 'abc', commits: ['abc'] }))).toEqual([]);
  });

  it('reports ref-unknown when ref is not a commit', async () => {
    expect(await refCodes('zzz', fakeGit({ isRepo: true, head: 'abc', commits: ['abc'] }))).toEqual([
      'ref-unknown',
    ]);
  });

  it('reports ref-not-head when ref is a commit other than HEAD', async () => {
    expect(await refCodes('def', fakeGit({ isRepo: true, head: 'abc', commits: ['abc', 'def'] }))).toEqual([
      'ref-not-head',
    ]);
  });

  it('skips the ref layer when not in a git repo', async () => {
    expect(await refCodes('zzz', fakeGit({ isRepo: false, head: null, commits: [] }))).toEqual([]);
  });
});

describe('checkWalk — checks positions, not prose', () => {
  it('passes even when narration completely misdescribes the code', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'const x = 1;\n' });
    const walk = minimalWalk(
      {
        steps: [
          {
            title: 'S',
            file: 'a.ts',
            startLine: 1,
            endLine: 1,
            narration: 'This deletes the entire database on every request.',
            anchor: 'const x = 1;',
          },
        ],
      },
      headSha,
    );
    const path = await writeWalk(dir, walk);

    const result = await checkWalk(path, dir);

    expect(result.ok).toBe(true);
    expect(result.findings).toEqual([]);
  });
});

describe('findRepoRoot', () => {
  it('finds the nearest .git directory above the walk file', async () => {
    const { dir } = await makeRepo({ 'a.ts': 'x\n' });
    const path = await writeWalk(dir, minimalWalk({}, 'x'));

    expect(findRepoRoot(path)).toBe(dir);
  });

  it('throws SelfCheckError when no .git is found', async () => {
    const dir = await mkdtemp(join(tmpdir(), 'codewalk-selfcheck-norepo-'));
    dirsToClean.push(dir);
    const path = join(dir, 'walk.codewalk.json');
    await writeFile(path, '{}');

    expect(() => findRepoRoot(path)).toThrow(SelfCheckError);
  });
});
