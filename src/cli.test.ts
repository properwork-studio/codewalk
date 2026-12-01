import { exec as execCb } from 'node:child_process';
import { mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { promisify } from 'node:util';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { CodewalkFile } from '../shared/schema';
import { run } from './cli';

const exec = promisify(execCb);
const dirsToClean: string[] = [];

afterEach(async () => {
  await Promise.all(dirsToClean.splice(0).map((d) => rm(d, { recursive: true, force: true })));
  vi.restoreAllMocks();
});

async function makeRepo(files: Record<string, string>): Promise<{ dir: string; headSha: string }> {
  const dir = await mkdtemp(join(tmpdir(), 'codewalk-cli-'));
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

async function writeWalk(dir: string, walk: CodewalkFile, name = 'walk.codewalk.json'): Promise<string> {
  const path = join(dir, name);
  await writeFile(path, JSON.stringify(walk));
  return path;
}

function cleanWalk(ref: string): CodewalkFile {
  return {
    title: 'A walk',
    ref,
    steps: [{ title: 'S', file: 'a.ts', startLine: 1, endLine: 1, narration: 'n', anchor: 'const x = 1;' }],
    quiz: [{ question: 'Q?', options: ['a', 'b'], correctIndex: 0 }],
  };
}

function captureStdout(): { text: () => string; stderrText: () => string } {
  const out: string[] = [];
  const err: string[] = [];
  vi.spyOn(process.stdout, 'write').mockImplementation((chunk: unknown) => {
    out.push(String(chunk));
    return true;
  });
  vi.spyOn(process.stderr, 'write').mockImplementation((chunk: unknown) => {
    err.push(String(chunk));
    return true;
  });
  return { text: () => out.join(''), stderrText: () => err.join('') };
}

describe('cli run()', () => {
  it('exits 0 for a passing walk', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'const x = 1;\n' });
    const path = await writeWalk(dir, cleanWalk(headSha));
    captureStdout();

    expect(await run([path])).toBe(0);
  });

  it('exits 1 when the walk has an error-level finding', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'const x = 1;\n' });
    const walk = cleanWalk(headSha);
    walk.steps[0].file = 'missing.ts';
    const path = await writeWalk(dir, walk);
    captureStdout();

    expect(await run([path])).toBe(1);
  });

  it('exits 0 for warnings-only by default, 1 with --strict', async () => {
    const { dir } = await makeRepo({ 'a.ts': 'const x = 1;\n' });
    const walk = cleanWalk('not-a-real-sha');
    const path = await writeWalk(dir, walk);
    captureStdout();

    expect(await run([path])).toBe(0);
    expect(await run([path, '--strict'])).toBe(1);
  });

  it('exits 2 with a distinct message when the walk file does not exist', async () => {
    const { dir } = await makeRepo({ 'a.ts': 'x\n' });
    const out = captureStdout();

    expect(await run([join(dir, 'missing.codewalk.json')])).toBe(2);
    expect(out.stderrText()).toContain('Tool error');
  });

  it('exits 2 when no repo root can be found and does not throw', async () => {
    const dir = await mkdtemp(join(tmpdir(), 'codewalk-cli-norepo-'));
    dirsToClean.push(dir);
    const path = join(dir, 'walk.codewalk.json');
    await writeFile(path, '{}');
    captureStdout();

    expect(await run([path])).toBe(2);
  });

  it('--json prints a parseable array whose shape matches for one or many walks', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'const x = 1;\n' });
    const pathA = await writeWalk(dir, cleanWalk(headSha), 'a.codewalk.json');
    const pathB = await writeWalk(dir, cleanWalk(headSha), 'b.codewalk.json');
    const out = captureStdout();

    await run([pathA, '--json']);
    const single = JSON.parse(out.text());
    expect(Array.isArray(single)).toBe(true);
    expect(single).toHaveLength(1);

    const out2 = captureStdout();
    await run([pathA, pathB, '--json']);
    const multiple = JSON.parse(out2.text());
    expect(multiple).toHaveLength(2);
  });

  it('--json output contains no decorative text mixed into stdout', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'const x = 1;\n' });
    const path = await writeWalk(dir, cleanWalk(headSha));
    const out = captureStdout();

    await run([path, '--json']);
    expect(() => JSON.parse(out.text())).not.toThrow();
  });

  it('--root overrides repo root resolution', async () => {
    const { dir, headSha } = await makeRepo({ 'a.ts': 'const x = 1;\n' });
    const nested = join(dir, 'nested');
    await exec(`mkdir -p ${nested}`);
    const path = await writeWalk(nested, cleanWalk(headSha));
    captureStdout();

    // Without --root, findRepoRoot still finds `dir` since it walks up from `nested`.
    // --root pointed at the same place must behave identically.
    expect(await run([path, '--root', dir])).toBe(0);
  });
});
