import { chmod, mkdtemp, mkdir, rm, symlink, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { afterEach, describe, expect, it } from 'vitest';
import { buildAgentWalkList } from './agentWalkList';
import { parseOpenUri } from './uriHandler';
import { findCodewalkFiles, loadCodewalkFile, listWalkFiles } from './walkLoader';
import { resolveInWorkspace } from './workspacePath';

/** Windows 沒有 POSIX 權限,root 則不受權限限制,兩者都做不出「讀不到」的情境。 */
const cannotDenyAccess = process.platform === 'win32' || process.getuid?.() === 0;

const dirsToClean: string[] = [];

async function makeWorkspace(): Promise<string> {
  const dir = await mkdtemp(join(tmpdir(), 'codewalk-test-'));
  dirsToClean.push(dir);
  return dir;
}

afterEach(async () => {
  await Promise.all(dirsToClean.splice(0).map((d) => rm(d, { recursive: true, force: true })));
});

function validSampleJson(title = '範例導讀') {
  return JSON.stringify({
    title,
    ref: 'a1b2c3d4',
    steps: [{ title: '第一步', file: 'src/index.ts', startLine: 1, endLine: 1, narration: '入口' }],
    quiz: Array.from({ length: 5 }, (_, i) => ({
      question: `題目 ${i + 1}`,
      options: ['A', 'B'],
      correctIndex: 0,
    })),
  });
}

function bigSampleJson(title: string) {
  return JSON.stringify({
    title,
    ref: 'a1b2c3d4',
    steps: Array.from({ length: 400 }, (_, i) => ({
      title: `第 ${i + 1} 步`,
      file: 'src/index.ts',
      startLine: 1,
      endLine: 1,
      narration: 'x'.repeat(500),
    })),
    quiz: Array.from({ length: 5 }, (_, i) => ({
      question: `題目 ${i + 1}`,
      options: ['A', 'B'],
      correctIndex: 0,
    })),
  });
}

describe('findCodewalkFiles', () => {
  it('returns an empty list when .codewalk/ does not exist', async () => {
    const workspaceRoot = await makeWorkspace();
    const result = await findCodewalkFiles(workspaceRoot);
    expect(result).toEqual([]);
  });

  it('returns full paths of codewalk files inside .codewalk/', async () => {
    const workspaceRoot = await makeWorkspace();
    const codewalkDir = join(workspaceRoot, '.codewalk');
    await mkdir(codewalkDir);
    await writeFile(join(codewalkDir, '2026-07-31-demo.codewalk.json'), validSampleJson());
    await writeFile(join(codewalkDir, 'README.md'), '# not a walk');

    const result = await findCodewalkFiles(workspaceRoot);
    expect(result).toEqual([join(codewalkDir, '2026-07-31-demo.codewalk.json')]);
  });

  // 納入、排除與排序的規則由 tests/conformance/walk-discovery 鎖住;這裡只測依賴作業系統的行為。

  it('does not follow directory symlinks, so a loop back to the root terminates', async () => {
    const workspaceRoot = await makeWorkspace();
    await mkdir(join(workspaceRoot, '.codewalk'));
    await mkdir(join(workspaceRoot, 'docs'));
    await writeFile(join(workspaceRoot, '.codewalk', 'a.codewalk.json'), validSampleJson());
    await symlink(workspaceRoot, join(workspaceRoot, 'docs', 'loop'));
    await symlink(workspaceRoot, join(workspaceRoot, 'docs', 'loop.codewalk.json'));

    expect(await findCodewalkFiles(workspaceRoot)).toEqual([
      join(workspaceRoot, '.codewalk', 'a.codewalk.json'),
    ]);
  });

  it('enters the root .codewalk even when it is itself a symlink', async () => {
    const workspaceRoot = await makeWorkspace();
    const elsewhere = await makeWorkspace();
    await mkdir(join(elsewhere, 'sub'));
    await writeFile(join(elsewhere, 'sub', 'a.codewalk.json'), validSampleJson());
    await symlink(elsewhere, join(workspaceRoot, '.codewalk'));

    expect(await findCodewalkFiles(workspaceRoot)).toEqual([
      join(workspaceRoot, '.codewalk', 'sub', 'a.codewalk.json'),
    ]);
  });

  it('lists symlinks that point to files', async () => {
    const workspaceRoot = await makeWorkspace();
    const elsewhere = await makeWorkspace();
    await writeFile(join(elsewhere, 'real.json'), validSampleJson());
    await symlink(join(elsewhere, 'real.json'), join(workspaceRoot, 'linked.codewalk.json'));

    expect(await findCodewalkFiles(workspaceRoot)).toEqual([join(workspaceRoot, 'linked.codewalk.json')]);
  });

  it.skipIf(cannotDenyAccess)('skips an unreadable directory and keeps the rest', async () => {
    const workspaceRoot = await makeWorkspace();
    const locked = join(workspaceRoot, 'locked');
    await mkdir(locked);
    await writeFile(join(locked, 'x.codewalk.json'), validSampleJson());
    await writeFile(join(workspaceRoot, 'a.codewalk.json'), validSampleJson());
    await chmod(locked, 0o000);
    try {
      expect(await findCodewalkFiles(workspaceRoot)).toEqual([join(workspaceRoot, 'a.codewalk.json')]);
    } finally {
      await chmod(locked, 0o755);
    }
  });
});

describe('loadCodewalkFile', () => {
  it('loads and validates a well-formed file', async () => {
    const workspaceRoot = await makeWorkspace();
    const filePath = join(workspaceRoot, 'walk.codewalk.json');
    await writeFile(filePath, validSampleJson());

    const result = await loadCodewalkFile(filePath);
    expect(result.valid).toBe(true);
  });

  it('reports a parse error for invalid JSON', async () => {
    const workspaceRoot = await makeWorkspace();
    const filePath = join(workspaceRoot, 'broken.codewalk.json');
    await writeFile(filePath, '{ not valid json');

    const result = await loadCodewalkFile(filePath);
    expect(result.valid).toBe(false);
  });

  it('reports schema errors for JSON that does not match the schema', async () => {
    const workspaceRoot = await makeWorkspace();
    const filePath = join(workspaceRoot, 'incomplete.codewalk.json');
    await writeFile(filePath, JSON.stringify({ title: 'x' }));

    const result = await loadCodewalkFile(filePath);
    expect(result.valid).toBe(false);
    if (!result.valid) {
      expect(result.errors.length).toBeGreaterThan(0);
    }
  });
});

describe('listWalkFiles', () => {
  it('falls back to the file name as title when a file fails validation', async () => {
    const workspaceRoot = await makeWorkspace();
    const codewalkDir = join(workspaceRoot, '.codewalk');
    await mkdir(codewalkDir);
    await writeFile(join(codewalkDir, 'good.codewalk.json'), validSampleJson('好的導讀'));
    await writeFile(join(codewalkDir, 'bad.codewalk.json'), '{ broken');

    const summaries = await listWalkFiles(workspaceRoot);
    expect(summaries).toEqual([
      {
        path: join(codewalkDir, 'bad.codewalk.json'),
        relativePath: '.codewalk/bad.codewalk.json',
        title: 'bad.codewalk.json',
      },
      {
        path: join(codewalkDir, 'good.codewalk.json'),
        relativePath: '.codewalk/good.codewalk.json',
        title: '好的導讀',
      },
    ]);
  });

  it.skipIf(cannotDenyAccess)('lists an unreadable file by name without failing the others', async () => {
    const workspaceRoot = await makeWorkspace();
    await writeFile(join(workspaceRoot, 'a.codewalk.json'), validSampleJson('甲導讀'));
    await writeFile(join(workspaceRoot, 'b.codewalk.json'), validSampleJson('乙導讀'));
    await writeFile(join(workspaceRoot, 'c.codewalk.json'), validSampleJson('丙導讀'));
    await chmod(join(workspaceRoot, 'b.codewalk.json'), 0o000);

    const summaries = await listWalkFiles(workspaceRoot);
    expect(summaries.map((s) => s.title)).toEqual(['甲導讀', 'b.codewalk.json', '丙導讀']);
  });

  it('gives agents paths that the open URI can resolve back to the same file', async () => {
    const workspaceRoot = await makeWorkspace();
    const files = ['.codewalk/onboarding/a.codewalk.json', 'packages/foo/.codewalk/b.codewalk.json'];
    for (const file of files) {
      await mkdir(dirname(join(workspaceRoot, file)), { recursive: true });
      await writeFile(join(workspaceRoot, file), validSampleJson());
    }

    const { walks } = buildAgentWalkList(await listWalkFiles(workspaceRoot), workspaceRoot);
    expect(walks.map((w) => w.path)).toEqual(files);
    for (const { path } of walks) {
      const request = parseOpenUri({ path: '/open', query: `walk=${encodeURIComponent(path)}` });
      expect(request && resolveInWorkspace(workspaceRoot, request.walk)).toBe(join(workspaceRoot, path));
    }
  });

  it('keeps file-name order even when the first file takes longest to read', async () => {
    const workspaceRoot = await makeWorkspace();
    const codewalkDir = join(workspaceRoot, '.codewalk');
    await mkdir(codewalkDir);
    // a 明顯大於其餘檔案:若改用「讀完就 push」的並行寫法,a 多半會掉到最後
    await writeFile(join(codewalkDir, 'a.codewalk.json'), bigSampleJson('大導讀'));
    await writeFile(join(codewalkDir, 'b.codewalk.json'), validSampleJson('乙導讀'));
    await writeFile(join(codewalkDir, 'c.codewalk.json'), validSampleJson('丙導讀'));

    const summaries = await listWalkFiles(workspaceRoot);
    expect(summaries.map((s) => s.title)).toEqual(['大導讀', '乙導讀', '丙導讀']);
  });

  it('attaches progress for files with a matching-ref entry, omits it otherwise', async () => {
    const workspaceRoot = await makeWorkspace();
    const codewalkDir = join(workspaceRoot, '.codewalk');
    await mkdir(codewalkDir);
    await writeFile(join(codewalkDir, 'a.codewalk.json'), validSampleJson('甲導讀'));
    await writeFile(join(codewalkDir, 'b.codewalk.json'), validSampleJson('乙導讀'));

    const summaries = await listWalkFiles(workspaceRoot, undefined, (filePath, ref) =>
      filePath.endsWith('a.codewalk.json') && ref === 'a1b2c3d4' ? { stepIndex: 3 } : undefined,
    );

    expect(summaries.find((s) => s.title === '甲導讀')?.progress).toEqual({ stepIndex: 3 });
    expect(summaries.find((s) => s.title === '乙導讀')?.progress).toBeUndefined();
  });
});
