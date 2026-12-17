/**
 * JetBrains 版 host 文案(`jetbrains/.../CodeWalkBundle{,_zh}.properties`)必須和
 * `shared/i18n.ts` 逐字相同:同一則提示或 ask-agent prompt 在兩個編輯器裡長得不一樣,
 * 讀者會以為是兩個產品。用測試比對,不另建建置期的文案產生器(add-jetbrains-player-core
 * design.md 決策 9)。
 */

import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { afterAll, describe, expect, it } from 'vitest';
import { setLocale, t, type TranslationKey } from '../shared/i18n';

const BUNDLE_DIR = join(__dirname, '..', 'jetbrains', 'src', 'main', 'resources', 'messages');

/** 只處理本專案 bundle 用到的 properties 子集:`key=value`、`#` 註解、UTF-8 原文(不用 \u 跳脫)。 */
function readProperties(file: string): Map<string, string> {
  const entries = new Map<string, string>();
  for (const line of readFileSync(join(BUNDLE_DIR, file), 'utf8').split('\n')) {
    if (line.trim() === '' || line.startsWith('#') || line.startsWith('!')) continue;
    const eq = line.indexOf('=');
    entries.set(line.slice(0, eq).trim(), line.slice(eq + 1));
  }
  return entries;
}

/** JetBrains host 會用到、必須和 webview 同源的 key。 */
const SHARED_KEYS: TranslationKey[] = [
  'host.noWorkspace',
  'host.fileNotFound',
  'host.invalidWalkPath',
  'mcp.anotherWindowServing',
  'askAgent.promptIntro',
  'askAgent.promptLocation',
  'askAgent.promptFileRef',
  'askAgent.promptStale',
  'askAgent.promptSelectionLabel',
  'askAgent.promptInstruction',
  'selfCheck.commandTitle',
  'selfCheck.pickWalkPrompt',
  'selfCheck.noWalksFound',
  'selfCheck.summaryPassed',
  'selfCheck.summaryFailed',
  'selfCheck.toolError',
];

afterAll(() => setLocale('en'));

describe('JetBrains bundle matches shared/i18n.ts', () => {
  const cases = [
    { locale: 'en' as const, file: 'CodeWalkBundle.properties' },
    { locale: 'zh-tw' as const, file: 'CodeWalkBundle_zh.properties' },
  ];

  for (const { locale, file } of cases) {
    const bundle = readProperties(file);
    it.each(SHARED_KEYS)(`${file}: %s`, (key) => {
      setLocale(locale);
      // 不帶參數時 t() 回傳原始模板,佔位符 {name} 保持原樣,可以直接逐字比對
      expect(bundle.get(key)).toBe(t(key));
    });

    it(`${file}: the self-check action is named like the VS Code command`, () => {
      setLocale(locale);
      expect(bundle.get('action.CodeWalk.SelfCheckWalk.text')).toBe(t('selfCheck.commandTitle'));
    });
  }
});
