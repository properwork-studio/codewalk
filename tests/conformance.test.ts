/**
 * 一致性 fixture 的 TS 端 runner:逐一讀 `tests/conformance/` 的 case,呼叫既有
 * 函式並與 expected 比對。JetBrains 版的 `ConformanceTest.kt` 跑同一組 case,
 * 兩邊都綠才代表兩份 host 實作行為一致(add-jetbrains-player-core design.md 決策 9)。
 *
 * 改到 schema/錨驗證/snippet 預覽/ask-agent prompt/語言判定/自檢判定/探索檔路徑/MCP 工具回傳形狀/URI 解析/workspace 邊界、終端機文字清理、導讀探索的行為時,必須新增
 * 或更新 fixture(`scripts/gen-conformance-fixtures.ts`),不能只改這裡的斷言。
 */

import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { afterAll, describe, expect, it } from 'vitest';
import { resolveLocale, setLocale } from '../shared/i18n';
import { detectLanguage } from '../shared/language';
import { resolvePassThreshold, scoreQuiz, validateCodewalk, type CodewalkFile } from '../shared/schema';
import { sanitizeForTerminal, toSingleLine } from '../shared/terminalText';
import { buildAgentWalkList } from '../src/agentWalkList';
import { buildAnchorReport } from '../src/anchorCheck';
import { buildAskAgentPrompt } from '../src/askAgentPrompt';
import { buildCurrentStepSnapshot } from '../src/currentStepSnapshot';
import { computeDiscoveryFileName, normalizeWorkspaceRoot } from '../src/mcpDiscovery';
import { checkWalk, type GitQueries } from '../src/selfCheck';
import { parseOpenUri } from '../src/uriHandler';
import { resolveInWorkspace } from '../src/workspacePath';
import { readSnippetPreviews } from '../src/snippetPreview';
import { findCodewalkFiles } from '../src/walkLoader';

const ROOT = join(__dirname, 'conformance');

function readJson(path: string): any {
  return JSON.parse(readFileSync(path, 'utf8'));
}

function caseDirs(category: string): string[] {
  const dir = join(ROOT, category);
  return readdirSync(dir, { withFileTypes: true })
    .filter((e) => e.isDirectory())
    .map((e) => e.name)
    .sort();
}

afterAll(() => setLocale('en'));

describe('conformance: schema', () => {
  it.each(caseDirs('schema'))('%s', (name) => {
    const dir = join(ROOT, 'schema', name);
    const result = validateCodewalk(readJson(join(dir, 'walk.json')));
    const actual = result.valid ? { ok: true } : { ok: false, errors: result.errors };
    expect(actual).toEqual(readJson(join(dir, 'expected.json')));
  });
});

describe('conformance: anchor', () => {
  it.each(caseDirs('anchor'))('%s', (name) => {
    const dir = join(ROOT, 'anchor', name);
    const report = buildAnchorReport(join(dir, 'files'), readJson(join(dir, 'walk.json')));
    expect(report).toEqual(readJson(join(dir, 'expected.json')));
  });
});

describe('conformance: snippet-preview', () => {
  it.each(caseDirs('snippet-preview'))('%s', async (name) => {
    setLocale('en');
    const dir = join(ROOT, 'snippet-preview', name);
    const root = join(dir, 'files');
    const walk: CodewalkFile = readJson(join(dir, 'walk.json'));
    const report = buildAnchorReport(root, walk);
    const perStep = await Promise.all(
      walk.steps.map((s, i) => readSnippetPreviews(root, s.items ?? [], report.steps[i].items)),
    );
    // toEqual 會把 undefined 欄位視同不存在,與 JSON 序列化後的 expected 一致
    expect(perStep).toEqual(readJson(join(dir, 'expected.json')));
  });
});

describe('conformance: ask-agent-prompt', () => {
  const walk: CodewalkFile = readJson(join(ROOT, 'ask-agent-prompt', 'walk.json'));
  it.each(caseDirs('ask-agent-prompt'))('%s', (name) => {
    const dir = join(ROOT, 'ask-agent-prompt', name);
    const input = readJson(join(dir, 'input.json'));
    setLocale(input.locale);
    const prompt = buildAskAgentPrompt({ walk, ...input });
    expect(prompt).toBe(readFileSync(join(dir, 'expected.txt'), 'utf8'));
  });
});

describe('conformance: quiz-score', () => {
  it.each(caseDirs('quiz-score'))('%s', (name) => {
    const dir = join(ROOT, 'quiz-score', name);
    const walk: CodewalkFile = readJson(join(dir, 'walk.json'));
    const { answers } = readJson(join(dir, 'input.json'));
    expect({ threshold: resolvePassThreshold(walk), ...scoreQuiz(walk, answers) }).toEqual(
      readJson(join(dir, 'expected.json')),
    );
  });
});

describe('conformance: language', () => {
  const cases: { file: string; language: string }[] = readJson(join(ROOT, 'language', 'cases.json'));
  it.each(cases)('$file → $language', ({ file, language }) => {
    expect(detectLanguage(file)).toBe(language);
  });
});

describe('conformance: locale', () => {
  const cases: { input: string | null; locale: string }[] = readJson(join(ROOT, 'locale', 'cases.json'));
  it.each(cases)('$input → $locale', ({ input, locale }) => {
    expect(resolveLocale(input ?? undefined)).toBe(locale);
  });
});

describe('conformance: selfcheck', () => {
  it.each(caseDirs('selfcheck'))('%s', async (name) => {
    const dir = join(ROOT, 'selfcheck', name);
    const git: { isRepo: boolean; head: string | null; commits: string[] } = readJson(join(dir, 'git.json'));
    const fakeGit: GitQueries = {
      isRepo: async () => git.isRepo,
      commitExists: async (ref) => git.commits.includes(ref),
      head: async () => git.head,
    };
    const result = await checkWalk(join(dir, 'walk.txt'), join(dir, 'files'), fakeGit);
    // message 不是合約,walk 是原樣回傳的輸入路徑,兩者都不比對
    const actual = {
      ok: result.ok,
      summary: result.summary,
      findings: result.findings.map(({ message: _message, ...rest }) => rest),
    };
    expect(actual).toEqual(readJson(join(dir, 'expected.json')));
  });
});

describe('conformance: mcp-discovery', () => {
  it.each(caseDirs('mcp-discovery'))('%s', (name) => {
    const dir = join(ROOT, 'mcp-discovery', name);
    const { root, platform } = readJson(join(dir, 'input.json'));
    expect({
      normalized: normalizeWorkspaceRoot(root, platform),
      fileName: computeDiscoveryFileName(root, platform),
    }).toEqual(readJson(join(dir, 'expected.json')));
  });
});

describe('conformance: agent-tools', () => {
  const walk: CodewalkFile = readJson(join(ROOT, 'agent-tools', 'walk.json'));
  it.each(caseDirs('agent-tools'))('%s', (name) => {
    const dir = join(ROOT, 'agent-tools', name);
    const input = readJson(join(dir, 'input.json'));
    const actual =
      input.tool === 'current_step'
        ? buildCurrentStepSnapshot({
            walk: input.active ? walk : undefined,
            walkPath: input.active ? input.walkPath : undefined,
            workspaceRoot: input.workspaceRoot,
            stepIndex: input.stepIndex,
            stepStatus: input.stepStatus,
          })
        : buildAgentWalkList(input.files, input.workspaceRoot);
    expect(actual).toEqual(readJson(join(dir, 'expected.json')));
  });
});

describe('conformance: open-uri', () => {
  it.each(caseDirs('open-uri'))('%s', (name) => {
    const dir = join(ROOT, 'open-uri', name);
    expect(parseOpenUri(readJson(join(dir, 'input.json')))).toEqual(readJson(join(dir, 'expected.json')));
  });
});

describe('conformance: workspace-path', () => {
  it.each(caseDirs('workspace-path'))('%s', (name) => {
    const dir = join(ROOT, 'workspace-path', name);
    const { root, file } = readJson(join(dir, 'input.json'));
    expect({ resolved: resolveInWorkspace(root, file) }).toEqual(readJson(join(dir, 'expected.json')));
  });
});

describe('conformance: terminal-text', () => {
  it.each(caseDirs('terminal-text'))('%s', (name) => {
    const dir = join(ROOT, 'terminal-text', name);
    const { text } = readJson(join(dir, 'input.json'));
    expect({ sanitized: sanitizeForTerminal(text), singleLine: toSingleLine(text) }).toEqual(
      readJson(join(dir, 'expected.json')),
    );
  });
});

describe('conformance: walk-discovery', () => {
  it.each(caseDirs('walk-discovery'))('%s', async (name) => {
    const dir = join(ROOT, 'walk-discovery', name);
    const { files }: { files: string[] } = readJson(join(dir, 'input.json'));
    const workspace = mkdtempSync(join(tmpdir(), 'codewalk-discovery-'));
    try {
      for (const file of files) {
        mkdirSync(dirname(join(workspace, file)), { recursive: true });
        writeFileSync(join(workspace, file), '{}');
      }
      const expected: string[] = readJson(join(dir, 'expected.json'));
      expect(await findCodewalkFiles(workspace)).toEqual(expected.map((file) => join(workspace, file)));
    } finally {
      rmSync(workspace, { recursive: true, force: true });
    }
  });
});

describe('conformance: fixture layout', () => {
  it('every workspace-based case has a files/ directory', () => {
    for (const category of ['anchor', 'snippet-preview', 'selfcheck']) {
      for (const name of caseDirs(category)) {
        expect(existsSync(join(ROOT, category, name, 'files')), `${category}/${name}`).toBe(true);
      }
    }
  });
});
