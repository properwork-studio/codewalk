// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest';
import { setLocale } from '../../shared/i18n';
import type { AnchorReport } from '../../shared/protocol';
import type { CodewalkFile } from '../../shared/schema';
import { createWalkingState } from '../state';
import {
  askAgentFeedbackFromResult,
  askAgentTargetLabel,
  renderWalking,
  type AskAgentFeedback,
  type WalkingHandlers,
} from './walking';

function walkWith(): CodewalkFile {
  return {
    title: '範例導讀',
    ref: 'a1b2c3d4',
    steps: [
      {
        title: '第一步',
        file: 'src/example.ts',
        startLine: 1,
        endLine: 3,
        narration: '說明文字',
      },
    ],
    quiz: [{ question: 'q', options: ['a', 'b'], correctIndex: 0 }],
  };
}

function emptyReport(): AnchorReport {
  return {
    anyAnchored: false,
    anyStale: false,
    staleCount: 0,
    steps: [{ step: { kind: 'unanchored' }, items: [] }],
  };
}

const noopHandlers: WalkingHandlers = {
  onNext: () => {},
  onPrev: () => {},
  onToggleTerm: () => {},
  onEnterQuiz: () => {},
  onOpenReference: () => {},
  onJumpToSnippet: () => {},
  onBackToList: () => {},
  onOpenStaleFile: () => {},
  onCopyRegenerateHint: () => {},
  onRevealCurrentStep: () => {},
  onAskAgent: () => {},
};

describe('renderWalking — ask-agent 入口', () => {
  it('常駐入口一律渲染,不受框選狀態影響(renderWalking 本身不知道有沒有框選)', () => {
    setLocale('zh-tw');
    const state = createWalkingState(walkWith(), false, emptyReport());
    const container = renderWalking(state, noopHandlers);
    expect(container.querySelector('.codewalk-ask-agent-chat')).not.toBeNull();
    expect(container.querySelector('.codewalk-ask-agent-copy')).not.toBeNull();
  });

  it('點送出目標按鈕呼叫 onAskAgent("target")', () => {
    setLocale('zh-tw');
    const onAskAgent = vi.fn();
    const state = createWalkingState(walkWith(), false, emptyReport());
    const container = renderWalking(state, { ...noopHandlers, onAskAgent });
    container.querySelector<HTMLButtonElement>('.codewalk-ask-agent-chat')?.click();
    expect(onAskAgent).toHaveBeenCalledWith('target');
  });

  it('點「複製提問」呼叫 onAskAgent("clipboard")', () => {
    setLocale('zh-tw');
    const onAskAgent = vi.fn();
    const state = createWalkingState(walkWith(), false, emptyReport());
    const container = renderWalking(state, { ...noopHandlers, onAskAgent });
    container.querySelector<HTMLButtonElement>('.codewalk-ask-agent-copy')?.click();
    expect(onAskAgent).toHaveBeenCalledWith('clipboard');
  });

  it('feedback 為 "copied" 時,複製按鈕文字暫時變成「已複製」', () => {
    setLocale('zh-tw');
    const state = createWalkingState(walkWith(), false, emptyReport());
    const container = renderWalking(state, noopHandlers, null, true, [], { kind: 'copied' });
    expect(container.querySelector('.codewalk-ask-agent-copy')?.textContent).toContain('已複製');
  });

  it('沒有 feedback 時,複製按鈕維持原本文字', () => {
    setLocale('zh-tw');
    const state = createWalkingState(walkWith(), false, emptyReport());
    const container = renderWalking(state, noopHandlers);
    expect(container.querySelector('.codewalk-ask-agent-copy')?.textContent).toContain('複製提問');
  });

  it('feedback 為 fallback/chatUnavailable 時顯示告知,不是靜默失敗', () => {
    setLocale('zh-tw');
    const state = createWalkingState(walkWith(), false, emptyReport());
    const container = renderWalking(state, noopHandlers, null, true, [], {
      kind: 'fallback',
      reason: 'chatUnavailable',
    });
    expect(container.textContent).toContain('沒有可用的 Chat');
  });

  it('feedback 為 "failed" 時顯示錯誤提示', () => {
    setLocale('zh-tw');
    const state = createWalkingState(walkWith(), false, emptyReport());
    const container = renderWalking(state, noopHandlers, null, true, [], { kind: 'failed' });
    expect(container.textContent).toContain('複製失敗');
  });

  it('feedback 為 null 時不顯示任何 ask-agent 警示', () => {
    setLocale('zh-tw');
    const state = createWalkingState(walkWith(), false, emptyReport());
    const container = renderWalking(state, noopHandlers);
    expect(container.textContent).not.toContain('複製失敗');
    expect(container.textContent).not.toContain('沒有可用的 Chat');
  });
});

describe('askAgentTargetLabel — 按鈕文字標示送出目標', () => {
  it.each([
    [{ kind: 'chat' as const }, '送進 Chat'],
    [{ kind: 'terminal' as const }, '送進終端機'],
    [{ kind: 'clipboard' as const }, '送到剪貼簿'],
    [{ kind: 'command' as const, name: 'Codex' }, '送進 Codex'],
    [{ kind: 'command' as const }, '送進命令'],
    [{ kind: 'command' as const, name: '  ' }, '送進命令'],
  ])('%o → %s', (target, label) => {
    setLocale('zh-tw');
    expect(askAgentTargetLabel(target)).toBe(label);
  });

  it('英文介面用對應英文文案,外部名稱原樣插入', () => {
    setLocale('en');
    expect(askAgentTargetLabel({ kind: 'terminal' })).toBe('Send to terminal');
    expect(askAgentTargetLabel({ kind: 'command', name: '送進 Codex 的工具' })).toBe(
      'Send to 送進 Codex 的工具',
    );
  });

  it('renderWalking 沒給目標時沿用「送進 Chat」,給了就跟著目標', () => {
    setLocale('zh-tw');
    const state = createWalkingState(walkWith(), false, emptyReport());
    expect(renderWalking(state, noopHandlers).querySelector('.codewalk-ask-agent-chat')?.textContent).toBe(
      '送進 Chat',
    );
    const container = renderWalking(state, noopHandlers, null, true, [], null, { kind: 'terminal' });
    expect(container.querySelector('.codewalk-ask-agent-chat')?.textContent).toBe('送進終端機');
  });
});

describe('askAgentFeedbackFromResult 與各 outcome 的回饋', () => {
  function render(feedback: AskAgentFeedback | null): HTMLElement {
    setLocale('zh-tw');
    const state = createWalkingState(walkWith(), false, emptyReport());
    return renderWalking(state, noopHandlers, null, true, [], feedback);
  }

  it('delivered:送出按鈕暫時顯示「已送出」,不顯示警示', () => {
    const feedback = askAgentFeedbackFromResult({ type: 'askAgentResult', outcome: 'delivered' });
    expect(feedback).toEqual({ kind: 'delivered' });
    const container = render(feedback);
    expect(container.querySelector('.codewalk-ask-agent-chat')?.textContent).toBe('已送出');
    expect(container.querySelector('.codewalk-warning')).toBeNull();
  });

  it('commandOpened:提示已複製並開啟,帶名稱與不帶名稱', () => {
    const named = askAgentFeedbackFromResult({
      type: 'askAgentResult',
      outcome: 'commandOpened',
      name: 'Junie',
    });
    expect(render(named).textContent).toContain('已複製並開啟 Junie,請貼上');
    const unnamed = askAgentFeedbackFromResult({ type: 'askAgentResult', outcome: 'commandOpened' });
    expect(render(unnamed).textContent).toContain('已複製並開啟命令,請貼上');
  });

  it('clipboard:複製按鈕顯示「已複製」', () => {
    const feedback = askAgentFeedbackFromResult({ type: 'askAgentResult', outcome: 'clipboard' });
    expect(render(feedback).querySelector('.codewalk-ask-agent-copy')?.textContent).toBe('已複製');
  });

  it.each([
    ['chatUnavailable' as const, undefined, '沒有可用的 Chat'],
    ['noTerminal' as const, undefined, '找不到終端機'],
    ['pasteUnsafe' as const, undefined, '無法安全貼上多行內容'],
    ['commandNotFound' as const, 'my.cmd', '找不到「my.cmd」'],
    ['commandNotFound' as const, undefined, '找不到設定的命令'],
    ['commandFailed' as const, 'Junie', '「Junie」執行失敗'],
    ['commandFailed' as const, undefined, '設定的命令執行失敗'],
  ])('fallback/%s(name=%s)以警示說明原因並註明已複製', (reason, name, text) => {
    const feedback = askAgentFeedbackFromResult({
      type: 'askAgentResult',
      outcome: 'fallback',
      reason,
      name,
    });
    const warning = render(feedback).querySelector('.codewalk-warning');
    expect(warning?.textContent).toContain(text);
    expect(warning?.textContent).toContain('剪貼簿');
  });

  it('fallback 沒帶 reason 時仍告知已改為複製', () => {
    const feedback = askAgentFeedbackFromResult({ type: 'askAgentResult', outcome: 'fallback' });
    expect(render(feedback).querySelector('.codewalk-warning')?.textContent).toContain('已改為複製到剪貼簿');
  });

  it('failed:顯示錯誤提示', () => {
    const feedback = askAgentFeedbackFromResult({ type: 'askAgentResult', outcome: 'failed' });
    expect(render(feedback).textContent).toContain('複製失敗');
  });
});
