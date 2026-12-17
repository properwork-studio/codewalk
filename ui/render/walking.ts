/*
 * 走讀畫面:步驟敘述、術語卡、說明元件,以及失準時的重生引導。
 */

import { t } from '../../shared/i18n';
import { detectLanguage } from '../../shared/language';
import {
  effectiveLineRange,
  type AnchorStatus,
  type AskAgentDestination,
  type AskAgentFallbackReason,
  type AskAgentTargetKind,
  type HostToWebviewMessage,
  type SnippetPreviewResult,
} from '../../shared/protocol';
import type { CodewalkStep } from '../../shared/schema';
import { renderMarkdownBlock, renderMarkdownInline } from '../markdown';
import { isAtLastStep, type WalkingState } from '../state';
import { el, icon } from './dom';
import { renderItems, renderSnippetCode, renderStaleLabel } from './items';

/**
 * `askAgentResult` 的結果整理成畫面要呈現的回饋(ask-agent-targets design.md 決策 2):
 *
 * - `copied`、`delivered`:對應按鈕的文字暫時變化,不需要獨立橫幅。
 * - `commandOpened`:暫時性的提示,請讀者自己貼上。
 * - `fallback`、`failed`:警示區塊,保留到換步驟——讀者得知道提問沒送到目標。
 */
export type AskAgentFeedback =
  | { kind: 'copied' }
  | { kind: 'delivered' }
  | { kind: 'commandOpened'; name?: string }
  | { kind: 'fallback'; reason?: AskAgentFallbackReason; name?: string }
  | { kind: 'failed' };

/** host 告知的送出目標;webview 收到 `askAgentTarget` 之前一律視為 `{ kind: 'chat' }`。 */
export interface AskAgentTargetInfo {
  kind: AskAgentTargetKind;
  /** 外部文字(IDE action 顯示名稱或讀者自訂標籤),原樣顯示不翻譯。 */
  name?: string;
}

/** 空字串或全空白的名稱等同沒給——不然按鈕會變成「送進 」。 */
function presentName(name: string | undefined): string | undefined {
  return name !== undefined && name.trim().length > 0 ? name : undefined;
}

/**
 * 送出目標按鈕的文字。常駐入口與框選後浮出的入口共用,兩處的文字才不會不一致
 * (ask-agent capability「把當前步驟交給 AI 助手的入口」)。
 */
export function askAgentTargetLabel(target: AskAgentTargetInfo): string {
  switch (target.kind) {
    case 'chat':
      return t('askAgent.sendToChat');
    case 'terminal':
      return t('askAgent.sendToTerminal');
    case 'clipboard':
      return t('askAgent.sendToClipboard');
    case 'command': {
      const name = presentName(target.name);
      return name ? t('askAgent.sendToNamed', { name }) : t('askAgent.sendToCommand');
    }
  }
}

/** 把 host 回報的交付結果轉成畫面回饋;純函式,讓 `ui/main.ts` 只負責計時與重繪。 */
export function askAgentFeedbackFromResult(
  msg: Extract<HostToWebviewMessage, { type: 'askAgentResult' }>,
): AskAgentFeedback {
  switch (msg.outcome) {
    case 'delivered':
      return { kind: 'delivered' };
    case 'commandOpened':
      return { kind: 'commandOpened', name: presentName(msg.name) };
    case 'clipboard':
      return { kind: 'copied' };
    case 'fallback':
      return { kind: 'fallback', reason: msg.reason, name: presentName(msg.name) };
    case 'failed':
      return { kind: 'failed' };
  }
}

/** 暫時性回饋要靠計時器自己收尾;警示類則保留到換步驟。 */
export function isTransientAskAgentFeedback(feedback: AskAgentFeedback): boolean {
  return feedback.kind === 'copied' || feedback.kind === 'delivered' || feedback.kind === 'commandOpened';
}

/** 走讀畫面各項互動的回呼;由 `ui/main.ts` 提供,一律轉成送往 host 的訊息。 */
export interface WalkingHandlers {
  onNext: () => void;
  onPrev: () => void;
  onToggleTerm: (term: string) => void;
  onEnterQuiz: () => void;
  onOpenReference: (url: string) => void;
  onJumpToSnippet: (itemIndex: number) => void;
  onBackToList: () => void;
  onOpenStaleFile: () => void;
  onCopyRegenerateHint: () => void;
  onRevealCurrentStep: () => void;
  /** 把目前步驟(併入 host 端此刻持有的框選文字,若有)交給 AI 助手。 */
  onAskAgent: (destination: AskAgentDestination) => void;
}

/**
 * 導讀含任一失準目標時顯示,提示與 refDrifted 使用同一套系統層級警告樣式
 * (stale-step-detection capability「重生引導」)。
 */
function renderRegeneratePrompt(
  regenerateHint: string | undefined,
  onCopyRegenerateHint: () => void,
): HTMLElement {
  const warning = el('div', 'codewalk-warning codewalk-regenerate-prompt');
  warning.appendChild(icon('warning'));
  const text = el('div', 'codewalk-regenerate-prompt-text');
  text.appendChild(el('span', undefined, t('walking.regeneratePrompt')));
  warning.appendChild(text);
  if (regenerateHint) {
    const copyButton = el('button', 'codewalk-regenerate-copy');
    copyButton.appendChild(icon('copy'));
    copyButton.appendChild(el('span', undefined, t('walking.copyRegenerateHint')));
    copyButton.addEventListener('click', onCopyRegenerateHint);
    warning.appendChild(copyButton);
  }
  return warning;
}

/** step 本身沒有既有的預覽 UI,只在失準時插入(design.md 決策 4)。 */
function renderStepStaleBlock(
  step: CodewalkStep,
  status: Extract<AnchorStatus, { kind: 'stale' }>,
  onOpenStaleFile: () => void,
): HTMLElement {
  const container = el('div', 'codewalk-snippet codewalk-snippet--stale');
  const canOpen = status.reason !== 'fileMissing';
  const header = el(canOpen ? 'button' : 'div', 'codewalk-snippet-header');
  header.appendChild(icon('warning'));
  const headerText = el('span', 'codewalk-snippet-header-text');
  headerText.appendChild(
    el('span', 'codewalk-snippet-label', canOpen ? t('stale.openCurrentFile') : t('stale.fileNotFound')),
  );
  headerText.appendChild(el('span', 'codewalk-snippet-file-ref', step.file));
  header.appendChild(headerText);
  if (canOpen && header instanceof HTMLButtonElement) {
    header.addEventListener('click', onOpenStaleFile);
  }
  container.appendChild(header);
  container.appendChild(renderStaleLabel());
  if (step.anchor && step.anchor.trim().length > 0) {
    container.appendChild(renderSnippetCode(step.anchor, detectLanguage(step.file), step.startLine));
  }
  return container;
}

const TARGET_ICONS: Record<AskAgentTargetKind, string> = {
  chat: 'comment-discussion',
  terminal: 'terminal',
  clipboard: 'clippy',
  command: 'link-external',
};

/** 送出目標按鈕的 codicon 名稱;純裝飾,文字才是主要資訊。常駐與浮出入口共用。 */
export function askAgentTargetIcon(kind: AskAgentTargetKind): string {
  return TARGET_ICONS[kind];
}

/**
 * 常駐的「問 AI」入口:與 `codewalk-reveal-step` 並列成一組步驟動作
 * (design.md 決策 8)。`aria-live` 讓按鈕文字的暫時變化被螢幕閱讀器唸出。
 */
function renderAskAgentActions(
  onAskAgent: (destination: AskAgentDestination) => void,
  feedback: AskAgentFeedback | null,
  target: AskAgentTargetInfo,
): HTMLElement {
  const group = el('div', 'codewalk-ask-agent-actions');

  const targetButton = el('button', 'codewalk-ask-agent-chat');
  targetButton.setAttribute('aria-live', 'polite');
  targetButton.appendChild(icon(askAgentTargetIcon(target.kind)));
  targetButton.appendChild(
    el(
      'span',
      undefined,
      feedback?.kind === 'delivered' ? t('askAgent.delivered') : askAgentTargetLabel(target),
    ),
  );
  targetButton.addEventListener('click', () => onAskAgent('target'));
  group.appendChild(targetButton);

  const copyButton = el('button', 'codewalk-ask-agent-copy');
  copyButton.setAttribute('aria-live', 'polite');
  copyButton.appendChild(icon('copy'));
  copyButton.appendChild(
    el('span', undefined, feedback?.kind === 'copied' ? t('askAgent.copied') : t('askAgent.copyPrompt')),
  );
  copyButton.addEventListener('click', () => onAskAgent('clipboard'));
  group.appendChild(copyButton);

  return group;
}

/** 退回剪貼簿的說明;spec 要求講明原因,不能只說「已複製」。 */
function fallbackText(reason: AskAgentFallbackReason | undefined, name: string | undefined): string {
  switch (reason) {
    case 'chatUnavailable':
      return t('askAgent.chatUnavailable');
    case 'noTerminal':
      return t('askAgent.noTerminal');
    case 'pasteUnsafe':
      return t('askAgent.pasteUnsafe');
    case 'commandNotFound':
      return name ? t('askAgent.commandNotFound', { name }) : t('askAgent.commandNotFoundUnnamed');
    case 'commandFailed':
      return name ? t('askAgent.commandFailed', { name }) : t('askAgent.commandFailedUnnamed');
    case undefined:
      return t('askAgent.fallback');
  }
}

/** 退回剪貼簿或連剪貼簿都失敗時的警示——沿用既有 `.codewalk-warning` 樣式(design.md Open Question 2)。 */
function renderAskAgentWarning(
  feedback: Extract<AskAgentFeedback, { kind: 'fallback' | 'failed' }>,
): HTMLElement {
  const warning = el('div', 'codewalk-warning');
  warning.appendChild(icon('warning'));
  warning.appendChild(
    el(
      'span',
      undefined,
      feedback.kind === 'fallback' ? fallbackText(feedback.reason, feedback.name) : t('askAgent.failed'),
    ),
  );
  return warning;
}

/** 「已複製並開啟」的暫時提示;`role="status"` 讓螢幕閱讀器唸出又不打斷讀者。 */
function renderCommandOpenedNotice(name: string | undefined): HTMLElement {
  const notice = el(
    'p',
    'codewalk-hint',
    name ? t('askAgent.commandOpened', { name }) : t('askAgent.commandOpenedUnnamed'),
  );
  notice.setAttribute('role', 'status');
  return notice;
}

function createStepDots(current: number, total: number): HTMLElement {
  const dots = el('div', 'codewalk-step-dots');
  dots.setAttribute('role', 'img');
  dots.setAttribute('aria-label', t('walking.stepProgress', { current: current + 1, total }));
  for (let i = 0; i < total; i++) {
    const classes = ['codewalk-step-dot'];
    if (i === current) classes.push('is-current');
    else if (i < current) classes.push('is-done');
    const dot = el('span', classes.join(' '));
    dot.title = t('walking.stepDotTitle', { n: i + 1 });
    dots.appendChild(dot);
  }
  return dots;
}

/**
 * 渲染走讀畫面的完整內容:警告區、標題與進度、步驟敘述、說明元件、術語卡、
 * 上下步導覽,以及走到最後一步時的 quiz 入口。
 *
 * @param jumpError - 這一步的跳轉錯誤訊息(通常是檔案不存在);null 代表無錯誤
 * @param animateStepChange - 是否播放進場動畫。只有真的換步驟時才傳 true——
 * 展開術語這類重繪也播動畫會造成整頁閃爍
 * @param snippetPreviews - 目前步驟的 snippet 內容;切換步驟後、新內容送達前
 * 會是空陣列,此時 snippet 只顯示標題列
 * @param askAgentFeedback - 最近一次「問 AI」動作的結果,`null` 代表沒有要顯示的回饋
 * @param askAgentTarget - host 告知的送出目標,決定送出按鈕的文字
 */
export function renderWalking(
  state: WalkingState,
  handlers: WalkingHandlers,
  jumpError: string | null = null,
  animateStepChange = true,
  snippetPreviews: SnippetPreviewResult[] = [],
  askAgentFeedback: AskAgentFeedback | null = null,
  askAgentTarget: AskAgentTargetInfo = { kind: 'chat' },
): HTMLElement {
  const step = state.walk.steps[state.stepIndex];
  const stepReport = state.anchorReport.steps[state.stepIndex] ?? {
    step: { kind: 'unanchored' as const },
    items: [],
  };
  const container = el('div', `codewalk-walking${animateStepChange ? ' is-step-transition' : ''}`);

  const backButton = el('button', 'codewalk-back-to-list');
  backButton.appendChild(icon('list-unordered'));
  backButton.appendChild(el('span', undefined, t('walking.backToList')));
  backButton.addEventListener('click', handlers.onBackToList);
  container.appendChild(backButton);

  // 導讀含任一具備有效 anchor 的目標時,改以逐步失準狀態取代整份漂移警告
  // (walk-player capability「ref 漂移偵測」MODIFIED requirement)。
  if (state.refDrifted && !state.anchorReport.anyAnchored) {
    const warning = el('div', 'codewalk-warning');
    warning.appendChild(icon('warning'));
    warning.appendChild(el('span', undefined, t('walking.refDriftWarning')));
    container.appendChild(warning);
  }

  if (state.anchorReport.anyStale) {
    container.appendChild(renderRegeneratePrompt(state.walk.regenerateHint, handlers.onCopyRegenerateHint));
  }

  if (jumpError) {
    const warning = el('div', 'codewalk-warning');
    warning.appendChild(icon('warning'));
    warning.appendChild(el('span', undefined, jumpError));
    container.appendChild(warning);
  }

  const walkTitle = document.createElement('h2');
  walkTitle.appendChild(renderMarkdownInline(state.walk.title, handlers.onOpenReference));
  container.appendChild(walkTitle);
  container.appendChild(
    el(
      'p',
      'codewalk-progress',
      t('walking.stepProgress', { current: state.stepIndex + 1, total: state.walk.steps.length }),
    ),
  );
  container.appendChild(createStepDots(state.stepIndex, state.walk.steps.length));
  const stepTitle = document.createElement('h3');
  stepTitle.appendChild(renderMarkdownInline(step.title, handlers.onOpenReference));
  container.appendChild(stepTitle);
  const { startLine: stepStartLine, endLine: stepEndLine } = effectiveLineRange(step, stepReport.step);
  container.appendChild(el('p', 'codewalk-file-ref', `${step.file}:${stepStartLine}-${stepEndLine}`));

  // 每個 step 都必定有對應的程式碼位置(schema 的 file/startLine/endLine 為必填),
  // 所以這顆按鈕一律顯示——恢復閱讀進度後,把編輯器帶回目前步驟的顯式入口
  // (walk-player capability「回到本步專案位置」,design.md 決策 8)。
  const revealButton = el('button', 'codewalk-reveal-step');
  revealButton.appendChild(icon('go-to-file'));
  revealButton.appendChild(el('span', undefined, t('walking.revealStep')));
  // 快捷鍵主鍵是 Home,不是字母鍵——中文輸入法作用中時字母鍵的 keydown 可能
  // 被攔截去組字(實測結果),Home 不受影響;英文鍵盤環境另外保留 R 當備用鍵。
  revealButton.title = t('walking.revealStepTitle');
  revealButton.addEventListener('click', handlers.onRevealCurrentStep);

  // 「回到本步位置」與「問 AI」同性質——對這一步做點什麼,不是改變閱讀狀態,
  // 並列成一組步驟動作(design.md 決策 8)。
  const stepActions = el('div', 'codewalk-step-actions');
  stepActions.appendChild(revealButton);
  stepActions.appendChild(renderAskAgentActions(handlers.onAskAgent, askAgentFeedback, askAgentTarget));
  container.appendChild(stepActions);

  if (askAgentFeedback?.kind === 'commandOpened') {
    container.appendChild(renderCommandOpenedNotice(askAgentFeedback.name));
  } else if (askAgentFeedback?.kind === 'fallback' || askAgentFeedback?.kind === 'failed') {
    container.appendChild(renderAskAgentWarning(askAgentFeedback));
  }

  if (stepReport.step.kind === 'stale') {
    container.appendChild(renderStepStaleBlock(step, stepReport.step, handlers.onOpenStaleFile));
  }

  const narration = el('div', 'codewalk-narration');
  narration.appendChild(renderMarkdownBlock(step.narration, handlers.onOpenReference));
  container.appendChild(narration);

  if (step.items && step.items.length > 0) {
    container.appendChild(
      renderItems(step.items, snippetPreviews, stepReport.items, {
        onOpenReference: handlers.onOpenReference,
        onJumpToSnippet: handlers.onJumpToSnippet,
      }),
    );
  }

  if (step.terms && step.terms.length > 0) {
    const termsContainer = el('div', 'codewalk-terms');
    for (const term of step.terms) {
      const details = document.createElement('details');
      details.className = 'codewalk-term';
      details.open = state.expandedTerms.has(term.term);
      const summary = document.createElement('summary');
      summary.appendChild(icon('symbol-keyword', 'codewalk-term-icon'));
      const termLabel = el('span', 'codewalk-term-label');
      // term.term 顯示在有 click handler 的 <summary> 內,onOpenLink 傳 null
      // 避免巢狀可點擊元素(見 renderReference 的說明)。
      termLabel.appendChild(renderMarkdownInline(term.term, null));
      summary.appendChild(termLabel);
      summary.appendChild(icon('chevron-right', 'codewalk-term-chevron'));
      // 用 click + preventDefault 取代監聽 'toggle':設定 details.open 本身就會非同步觸發
      // 'toggle' 事件,若同時監聽 'toggle' 會在下一輪重繪時被自己觸發的事件二次呼叫,
      // 造成「點開又立刻收合」的無窮迴圈。
      summary.addEventListener('click', (event) => {
        event.preventDefault();
        handlers.onToggleTerm(term.term);
      });
      details.appendChild(summary);
      const explanation = el('div');
      explanation.appendChild(renderMarkdownBlock(term.explanation, handlers.onOpenReference));
      details.appendChild(explanation);
      termsContainer.appendChild(details);
    }
    container.appendChild(termsContainer);
  }

  const nav = el('div', 'codewalk-nav');
  const prevButton = el('button', 'codewalk-nav-prev');
  prevButton.appendChild(icon('chevron-left'));
  prevButton.appendChild(el('span', undefined, t('walking.prev')));
  prevButton.disabled = state.stepIndex === 0;
  prevButton.addEventListener('click', handlers.onPrev);
  const nextButton = el('button', 'codewalk-nav-next');
  nextButton.appendChild(el('span', undefined, t('walking.next')));
  nextButton.appendChild(icon('chevron-right'));
  nextButton.disabled = isAtLastStep(state);
  nextButton.addEventListener('click', handlers.onNext);
  nav.appendChild(prevButton);
  nav.appendChild(nextButton);
  container.appendChild(nav);

  if (isAtLastStep(state)) {
    const completeBanner = el('div', 'codewalk-walk-complete');
    completeBanner.appendChild(icon('rocket'));
    completeBanner.appendChild(el('p', 'codewalk-hint', t('walking.completeHint')));
    const quizButton = el('button', 'codewalk-enter-quiz', t('walking.startQuiz'));
    quizButton.addEventListener('click', handlers.onEnterQuiz);
    completeBanner.appendChild(quizButton);
    container.appendChild(completeBanner);
  }

  return container;
}
