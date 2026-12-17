/*
 * 「問 AI」的送出目標:把設定值解析成目標,並依目標把提問交付出去
 * (ask-agent-targets design.md 決策 3、4、7)。
 *
 * 刻意不 import `vscode`——編輯器操作經 {@link AskAgentHost} 注入,由
 * `viewProvider.ts` 提供真實實作,分派與退回剪貼簿的規則才能在 Vitest 裡驗證。
 */

import type { AskAgentDestination, AskAgentFallbackReason, HostToWebviewMessage } from '../shared/protocol';
import { toSingleLine } from '../shared/terminalText';

/** 解析後的送出目標。VS Code 版沒有 `clipboard` 目標:「複製提問」按鈕本來就在旁邊。 */
export type ResolvedAskAgentTarget =
  | { kind: 'chat' }
  | { kind: 'terminal' }
  /** `commandId` 可能是空字串——交付時回報 `commandNotFound`,讓讀者看到設定沒填好。 */
  | { kind: 'command'; commandId: string; label?: string };

/** `codewalk.askAgent.*` 的原始設定值;型別是 unknown,因為讀者可以在 settings.json 填任何東西。 */
export interface AskAgentTargetConfig {
  target?: unknown;
  commandId?: unknown;
  commandLabel?: unknown;
}

function trimmedString(value: unknown): string {
  return typeof value === 'string' ? value.trim() : '';
}

/**
 * 把設定值轉成送出目標。非法值一律視為 `chat`(預設值,與本 change 之前的行為
 * 相同);`command` 沒填 ID 時仍解析成 `command`,不默默改走 Chat。
 */
export function resolveAskAgentTarget(config: AskAgentTargetConfig): ResolvedAskAgentTarget {
  switch (config.target) {
    case 'terminal':
      return { kind: 'terminal' };
    case 'command': {
      const label = trimmedString(config.commandLabel);
      return label
        ? { kind: 'command', commandId: trimmedString(config.commandId), label }
        : { kind: 'command', commandId: trimmedString(config.commandId) };
    }
    default:
      return { kind: 'chat' };
  }
}

/** 告知 webview 目前目標的訊息;`name` 只對 `command` 有意義,沒填標籤就不帶,由 webview 顯示「送進命令」。 */
export function askAgentTargetMessage(
  target: ResolvedAskAgentTarget,
): Extract<HostToWebviewMessage, { type: 'askAgentTarget' }> {
  return target.kind === 'command' && target.label
    ? { type: 'askAgentTarget', kind: 'command', name: target.label }
    : { type: 'askAgentTarget', kind: target.kind };
}

/** 交付用得到的終端機操作,對應 `vscode.Terminal` 的同名方法。 */
export interface AskAgentTerminal {
  sendText(text: string, shouldExecute: boolean): void;
  show(preserveFocus: boolean): void;
}

/** 交付需要的編輯器操作;每個方法失敗時一律拋錯,由 {@link deliverAskAgent} 決定退回方式。 */
export interface AskAgentHost {
  writeClipboard(text: string): Promise<void>;
  /** 把提問填入內建 Chat 的輸入框,不送出;編輯器沒有可用的 Chat 時拋錯。 */
  openChat(prompt: string): Promise<void>;
  /** 目前選取的終端機分頁;沒有任何終端機時為 undefined。 */
  activeTerminal(): AskAgentTerminal | undefined;
  commandExists(id: string): Promise<boolean>;
  /** 不帶參數執行——提問不當參數傳入,外部命令的參數格式各家不一(proposal Non-goals)。 */
  executeCommand(id: string): Promise<void>;
}

type AskAgentResult = Extract<HostToWebviewMessage, { type: 'askAgentResult' }>;

async function copyThen(
  host: AskAgentHost,
  prompt: string,
  onCopied: AskAgentResult,
): Promise<AskAgentResult> {
  try {
    await host.writeClipboard(prompt);
    return onCopied;
  } catch {
    return { type: 'askAgentResult', outcome: 'failed' };
  }
}

function fallback(reason: AskAgentFallbackReason, name?: string): AskAgentResult {
  return name
    ? { type: 'askAgentResult', outcome: 'fallback', reason, name }
    : { type: 'askAgentResult', outcome: 'fallback', reason };
}

/**
 * 依出口與目標交付提問,回傳要送給 webview 的結果。任何目標都只填不送:
 * 終端機不按 Enter,命令不帶參數(ask-agent capability「提問填入 Chat 後不自動送出」)。
 *
 * 終端機一律走單行:VS Code 的 extension API 讀不到 xterm 的 bracketed paste 模式
 * (design.md Spike S1),多行原文用 `sendText` 送出時每個換行都會被當成 Enter。
 */
export async function deliverAskAgent(
  destination: AskAgentDestination,
  target: ResolvedAskAgentTarget,
  prompt: string,
  host: AskAgentHost,
): Promise<AskAgentResult> {
  if (destination === 'clipboard') {
    return copyThen(host, prompt, { type: 'askAgentResult', outcome: 'clipboard' });
  }

  switch (target.kind) {
    case 'chat':
      try {
        await host.openChat(prompt);
        return { type: 'askAgentResult', outcome: 'delivered' };
      } catch {
        return copyThen(host, prompt, fallback('chatUnavailable'));
      }

    case 'terminal': {
      const terminal = host.activeTerminal();
      if (terminal) {
        try {
          // 清理在 toSingleLine 裡:導讀標題與框選內容不受信任,ESC 等控制字元
          // 一律在寫進終端機前移除(ask-agent capability「送往終端機的內容不含控制字元」)
          terminal.sendText(toSingleLine(prompt), false);
          terminal.show(false);
          return { type: 'askAgentResult', outcome: 'delivered' };
        } catch {
          // 取得後到寫入之間終端機被關掉,視同沒有終端機
        }
      }
      return copyThen(host, prompt, fallback('noTerminal'));
    }

    case 'command': {
      // 先複製再開啟:剪貼簿寫不進去就不觸發命令,否則讀者會面對一個沒東西可貼的輸入框
      try {
        await host.writeClipboard(prompt);
      } catch {
        return { type: 'askAgentResult', outcome: 'failed' };
      }
      // 先查存在才分得出 notFound 與 failed;只靠 executeCommand 的錯誤字串判斷太脆弱
      if (!target.commandId || !(await host.commandExists(target.commandId))) {
        return fallback('commandNotFound', target.label);
      }
      try {
        await host.executeCommand(target.commandId);
      } catch {
        return fallback('commandFailed', target.label);
      }
      return target.label
        ? { type: 'askAgentResult', outcome: 'commandOpened', name: target.label }
        : { type: 'askAgentResult', outcome: 'commandOpened' };
    }
  }
}
