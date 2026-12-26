import { resolveLocale, setLocale, t } from '../shared/i18n';
import type {
  AskAgentDestination,
  HostToWebviewMessage,
  SnippetPreviewResult,
  WebviewToHostMessage,
} from '../shared/protocol';
import { applyEditorTheme, onHighlightReady } from './highlight';
import { resolveListKey, type ListItemRef } from './listKeyboard';
import { el, icon } from './render/dom';
import {
  applyPersistedUiState,
  cancelQuiz,
  closeAttemptMenu,
  createFileListState,
  createWalkingState,
  enterQuiz,
  nextStep,
  prevStep,
  restartWalk,
  retryQuiz,
  selectQuizAnswer,
  setPendingClear,
  submitQuiz,
  toggleAttemptMenu,
  toggleFolder,
  toggleTerm,
  type FileListState,
  type PersistedUiState,
  type QuizResult,
  type QuizState,
  type WalkingState,
} from './state';
import {
  renderError,
  renderFileList,
  renderQuiz,
  renderQuizResult,
  renderWalking,
  askAgentFeedbackFromResult,
  askAgentTargetIcon,
  askAgentTargetLabel,
  isTransientAskAgentFeedback,
  type AskAgentFeedback,
  type AskAgentTargetInfo,
} from './render';
import { buildWalkTree } from './walkTree';

declare function acquireVsCodeApi(): {
  postMessage: (message: WebviewToHostMessage) => void;
  setState: (state: unknown) => void;
  getState: () => unknown;
};
const vscode = acquireVsCodeApi();

// src/ 與 ui/ 是兩份獨立 bundle,各自持有 shared/i18n.ts 的模組狀態——這裡
// 的 setLocale() 只影響 webview 這一份,host 側在 extension.ts 的 activate()
// 已各自設定過(design.md 決策 2、5)。document.documentElement.lang 由
// viewProvider.ts 的 getHtml() 依 host locale 寫入,所以兩邊算出的 locale
// 相同。
setLocale(resolveLocale(document.documentElement.lang));

type Screen = FileListState | { screen: 'error'; message: string } | WalkingState | QuizState | QuizResult;

// host 回覆前是「尋找中」,不是「沒有導讀」
let current: Screen = createFileListState(null);
// 檔案跳轉失敗(如檔案不存在)是「這一步的暫時性警告」,不屬於導覽狀態機的一部分,
// 所以獨立用一個變數保管,切換 step 時清空。
let stepJumpError: string | null = null;
// snippet 預覽內容由 host 隨 walkLoaded/stepChanged 送達,是「目前 step 的暫時性資料」,
// 跟 stepJumpError 一樣不屬於狀態機本身,切換 step 時先清空、等新訊息到達再補上。
let snippetPreviews: SnippetPreviewResult[] = [];
// renderWalking() 每次都是整棵樹重繪(見下方 root.innerHTML = ''),若進場動畫直接
// 掛在容器上,連展開/收合術語這種跟「換步驟」無關的重繪也會整頁重播動畫、造成閃爍。
// 記住上次繪製的 stepIndex,只有真的換步驟(或剛進入 walking 畫面)才觸發動畫。
let lastWalkingStepIndex: number | null = null;
// 全樹重繪(root.innerHTML = '')會讓舊的選單控制項連同焦點一起被銷毀,鍵盤
// 操作者會被彈回文件最前面、得重新 Tab 一輪。記住最近一次互動過選單的導讀
// 路徑,重繪後把焦點還給同一列對應的控制項。
let menuFocusPath: string | null = null;
// 同上,但用於資料夾列與導讀標題:重繪前焦點所在,或剛展開、收合的資料夾。
let listItemFocus: ListItemRef | null = null;
// 列表狀態每次收到 walkFileList 都會重建,收合狀態要跨越進出導讀與重新載入,所以
// 另外保管。webview 被重建時回到全部展開,屬可接受的退化,不寫入 setState。
let collapsedFolders: ReadonlySet<string> = new Set();
// walkRestored 到達時若要還原捲動位置,得等 render() 把新畫面畫出來後才能設定
// window.scrollTo——用這個變數把「該還原到哪」從訊息處理帶到 render() 之後。
let pendingScrollRestore: number | null = null;

function isPersistedUiState(value: unknown): value is PersistedUiState {
  if (typeof value !== 'object' || value === null) return false;
  const v = value as Record<string, unknown>;
  return (
    typeof v.ref === 'string' &&
    (v.screen === 'walking' || v.screen === 'quiz' || v.screen === 'quizResult') &&
    typeof v.stepIndex === 'number' &&
    Array.isArray(v.expandedTerms) &&
    Array.isArray(v.answers) &&
    typeof v.scrollTop === 'number'
  );
}

function readPersistedUiState(): PersistedUiState | null {
  const raw = vscode.getState();
  return isPersistedUiState(raw) ? raw : null;
}

/**
 * 每次 render() 後把目前畫面存進 vscode.setState()——webview 真的被重建時,
 * VS Code 會把這份 state 原樣還給重建後的 script(design.md 決策 4)。
 */
function persistUiState(): void {
  if (current.screen !== 'walking' && current.screen !== 'quiz' && current.screen !== 'quizResult') return;
  const state: PersistedUiState = {
    ref: current.walk.ref,
    screen: current.screen,
    stepIndex: current.screen === 'walking' ? current.stepIndex : 0,
    expandedTerms: current.screen === 'walking' ? Array.from(current.expandedTerms) : [],
    answers: current.screen === 'quiz' || current.screen === 'quizResult' ? current.answers : [],
    scrollTop: window.scrollY,
  };
  vscode.setState(state);
}

/** 該元素是資料夾列或導讀標題時回傳其識別;列上的其他按鈕(接續、選單)不算。 */
function listItemRefOf(element: Element | null): ListItemRef | null {
  if (!(element instanceof HTMLElement)) return null;
  if (element.classList.contains('codewalk-folder-item')) {
    return { kind: 'folder', path: element.dataset.folderPath ?? '' };
  }
  if (element.classList.contains('codewalk-file-item')) {
    return { kind: 'walk', path: element.dataset.walkPath ?? '' };
  }
  return null;
}

/** 把焦點移到列表項目;項目已不在畫面上時不動作。 */
function focusListItem(root: HTMLElement, target: ListItemRef): void {
  Array.from(root.querySelectorAll<HTMLElement>('.codewalk-folder-item, .codewalk-file-item'))
    .find((element) => {
      const ref = listItemRefOf(element);
      return ref?.kind === target.kind && ref.path === target.path;
    })
    ?.focus();
}

function restoreFileListFocus(root: HTMLElement, state: FileListState): void {
  if (state.openMenuPath !== null) {
    // 選單剛展開(或維持展開中的確認態):焦點直接落在選單項目上,不需要
    // 讀者再按一次 Tab 才碰得到它。
    root.querySelector<HTMLButtonElement>('.codewalk-attempt-menu-item')?.focus();
    return;
  }
  if (menuFocusPath === null) {
    if (listItemFocus) focusListItem(root, listItemFocus);
    return;
  }
  const path = menuFocusPath;
  menuFocusPath = null;
  const row = Array.from(root.querySelectorAll<HTMLElement>('.codewalk-file-item-row')).find(
    (r) => r.dataset.walkPath === path,
  );
  if (!row) return;
  const trigger = row.querySelector<HTMLButtonElement>('.codewalk-attempt-menu-trigger');
  (trigger ?? row.querySelector<HTMLButtonElement>('.codewalk-file-item'))?.focus();
}

/**
 * event.composedPath() 在事件派發當下就固定路徑,不受後續 render() 整棵樹
 * 重建、把原始 target 逐出 DOM 影響——用它判斷「這次點擊是否發生在選單內」
 * 才不會撞上時序問題(design.md 決策 6)。
 */
function isInsideAttemptMenu(event: MouseEvent): boolean {
  return event
    .composedPath()
    .some((node) => node instanceof Element && node.classList.contains('codewalk-attempt-menu'));
}

function render(): void {
  const root = document.getElementById('app');
  if (!root) return;
  // 任何訊息(例如列表更新、主題切換)都會重繪,焦點要跟著回到同一個項目
  listItemFocus ??= listItemRefOf(document.activeElement);
  root.innerHTML = '';

  if (current.screen === 'fileList') {
    lastWalkingStepIndex = null;
    root.appendChild(
      renderFileList(current.files, current, {
        onSelect: onSelectFile,
        onToggleMenu: onToggleAttemptMenu,
        onTriggerClear: onTriggerClearAttempt,
        onResume: onResumeWalk,
        onToggleFolder: onToggleFolder,
      }),
    );
    restoreFileListFocus(root, current);
  } else if (current.screen === 'error') {
    lastWalkingStepIndex = null;
    root.appendChild(renderError(current.message, onBackToList));
  } else if (current.screen === 'walking') {
    const isStepTransition = lastWalkingStepIndex !== current.stepIndex;
    lastWalkingStepIndex = current.stepIndex;
    root.appendChild(
      renderWalking(
        current,
        {
          onNext: onNextStep,
          onPrev: onPrevStep,
          onToggleTerm: onToggleTerm,
          onEnterQuiz: onEnterQuiz,
          onOpenReference: onOpenReference,
          onJumpToSnippet: onJumpToSnippet,
          onBackToList: onBackToList,
          onOpenStaleFile: onOpenStaleFile,
          onCopyRegenerateHint: onCopyRegenerateHint,
          onRevealCurrentStep: onRevealCurrentStep,
          onAskAgent: onAskAgent,
        },
        stepJumpError,
        isStepTransition,
        snippetPreviews,
        askAgentFeedback,
        askAgentTarget,
      ),
    );
  } else if (current.screen === 'quiz') {
    lastWalkingStepIndex = null;
    root.appendChild(renderQuiz(current, { onSelectAnswer, onSubmitQuiz, onCancelQuiz, onOpenReference }));
  } else if (current.screen === 'quizResult') {
    lastWalkingStepIndex = null;
    root.appendChild(
      renderQuizResult(current, {
        onRetryQuiz: onRetryQuiz,
        onRestartWalk: onRestartWalk,
        onBackToList: onBackToList,
        onOpenReference: onOpenReference,
      }),
    );
  }
  listItemFocus = null;
  persistUiState();
}

function onSelectFile(path: string): void {
  vscode.postMessage({ type: 'selectWalkFile', path });
}

function onResumeWalk(path: string): void {
  vscode.postMessage({ type: 'resumeWalk', path });
}

function onRevealCurrentStep(): void {
  vscode.postMessage({ type: 'revealCurrentStep' });
}

function onToggleAttemptMenu(path: string): void {
  if (current.screen !== 'fileList') return;
  menuFocusPath = path;
  current = toggleAttemptMenu(current, path);
  render();
}

function onToggleFolder(folderPath: string): void {
  if (current.screen !== 'fileList') return;
  // 選單會隨資料夾操作關閉,不該在下一次重繪時把焦點搶回去
  menuFocusPath = null;
  listItemFocus = { kind: 'folder', path: folderPath };
  current = toggleFolder(current, folderPath);
  collapsedFolders = current.collapsedFolders;
  render();
}

/** 焦點在資料夾列或導讀標題上時,以方向鍵移動與展開收合(規則見 `ui/listKeyboard.ts`)。 */
function onListArrowKey(event: KeyboardEvent, state: FileListState): void {
  if (!event.key.startsWith('Arrow') || state.files === null || state.openMenuPath !== null) return;
  if (event.shiftKey || event.ctrlKey || event.metaKey || event.altKey) return;
  const focused = listItemRefOf(document.activeElement);
  const root = document.getElementById('app');
  if (!focused || !root) return;
  // 到達首尾時也攔截,避免焦點停在原處、頁面卻捲動
  event.preventDefault();
  const action = resolveListKey(buildWalkTree(state.files), state.collapsedFolders, focused, event.key);
  if (action?.type === 'focus') focusListItem(root, action.target);
  else if (action?.type === 'toggle') onToggleFolder(action.folderPath);
}

function onTriggerClearAttempt(path: string): void {
  if (current.screen !== 'fileList') return;
  menuFocusPath = path;
  if (current.pendingClearPath === path) {
    vscode.postMessage({ type: 'clearAttempt', path });
    current = closeAttemptMenu(current);
  } else {
    current = setPendingClear(current, path);
  }
  render();
}

function onNextStep(): void {
  if (current.screen === 'walking') {
    current = nextStep(current);
    stepJumpError = null;
    clearAskAgentFeedback();
    snippetPreviews = [];
    render();
  }
  vscode.postMessage({ type: 'nextStep' });
}

function onPrevStep(): void {
  if (current.screen === 'walking') {
    current = prevStep(current);
    stepJumpError = null;
    clearAskAgentFeedback();
    snippetPreviews = [];
    render();
  }
  vscode.postMessage({ type: 'prevStep' });
}

function onOpenReference(url: string): void {
  vscode.postMessage({ type: 'openReference', url });
}

function onJumpToSnippet(itemIndex: number): void {
  if (current.screen === 'walking') {
    vscode.postMessage({ type: 'jumpToSnippet', stepIndex: current.stepIndex, itemIndex });
  }
}

/**
 * 失準的主 step 沒有既有的點擊跳轉(只有 snippet 項目有),重用既有的
 * jumpToStep 訊息重新觸發 host 端的自動跳轉——host 會依失準狀態走開檔不選取模式。
 */
function onOpenStaleFile(): void {
  if (current.screen === 'walking') {
    vscode.postMessage({ type: 'jumpToStep', stepIndex: current.stepIndex });
  }
}

function onCopyRegenerateHint(): void {
  vscode.postMessage({ type: 'copyRegenerateHint' });
}

function onToggleTerm(term: string): void {
  if (current.screen === 'walking') {
    current = toggleTerm(current, term);
    render();
  }
}

function onEnterQuiz(): void {
  if (current.screen === 'walking') {
    current = enterQuiz(current);
    render();
  }
}

function onSelectAnswer(questionIndex: number, optionIndex: number): void {
  if (current.screen === 'quiz') {
    current = selectQuizAnswer(current, questionIndex, optionIndex);
    render();
  }
}

function onSubmitQuiz(): void {
  if (current.screen === 'quiz') {
    const result = submitQuiz(current);
    vscode.postMessage({ type: 'quizSubmitted', answers: result.answers.map((a) => a ?? -1) });
    current = result;
    render();
  }
}

function onCancelQuiz(): void {
  if (current.screen === 'quiz') {
    const walking = cancelQuiz(current);
    current = walking;
    render();
    vscode.postMessage({ type: 'jumpToStep', stepIndex: walking.stepIndex });
  }
}

function onRetryQuiz(): void {
  if (current.screen === 'quizResult') {
    current = retryQuiz(current);
    render();
  }
}

function onRestartWalk(): void {
  if (current.screen === 'quizResult') {
    current = restartWalk(current);
    render();
    vscode.postMessage({ type: 'jumpToStep', stepIndex: 0 });
  }
}

function onBackToList(): void {
  if (current.screen === 'quizResult' || current.screen === 'walking' || current.screen === 'error') {
    current = createFileListState(null, collapsedFolders);
    render();
    // 不能重用 webviewReady——host 用 currentWalk 是否存在判斷「該不該回灌
    // walkRestored」,若沿用 webviewReady 會讓 host 誤以為仍在同一份導讀,
    // 剛回到列表就被 walkRestored 立刻拉回去(shared/protocol.ts 的說明)。
    vscode.postMessage({ type: 'backToList' });
  }
}

window.addEventListener('message', (event: MessageEvent<HostToWebviewMessage>) => {
  const msg = event.data;
  switch (msg.type) {
    case 'walkFileList':
      current = createFileListState(msg.files, collapsedFolders);
      break;
    case 'walkLoaded':
      // createWalkingState() 固定從 stepIndex 0 起始(既有函式,原本只給「一律從
      // 頭開始」的載入路徑用)——「接續上次」會讓 host 送非 0 的 stepIndex,這裡
      // 要覆寫回去,否則永遠卡在第一步(reading-progress capability「接續上次的
      // 閱讀進度」)。
      current = {
        ...createWalkingState(msg.walk, msg.refDrifted, msg.anchorReport),
        stepIndex: msg.stepIndex,
      };
      stepJumpError = null;
      clearAskAgentFeedback();
      snippetPreviews = msg.snippetPreviews;
      break;
    case 'walkRestored': {
      const persisted = readPersistedUiState();
      const restored = applyPersistedUiState(
        msg.walk,
        msg.stepIndex,
        msg.refDrifted,
        msg.anchorReport,
        persisted,
      );
      current = restored;
      stepJumpError = null;
      clearAskAgentFeedback();
      // snippetPreviews 是 host 依 msg.stepIndex 讀出的內容——只有還原結果
      // 剛好落在同一步時才能沿用,否則寧可先留白,等讀者切步驟時自然補上。
      snippetPreviews =
        restored.screen === 'walking' && restored.stepIndex === msg.stepIndex ? msg.snippetPreviews : [];
      pendingScrollRestore = persisted && persisted.ref === msg.walk.ref ? persisted.scrollTop : null;
      break;
    }
    case 'stepChanged':
      if (current.screen === 'walking') {
        current = { ...current, stepIndex: msg.stepIndex };
        stepJumpError = null;
        clearAskAgentFeedback();
        snippetPreviews = msg.snippetPreviews;
      }
      break;
    case 'loadError':
      current = { screen: 'error', message: msg.message };
      break;
    case 'stepJumpError':
      stepJumpError = msg.message;
      break;
    case 'askAgentResult': {
      clearAskAgentFeedback();
      const feedback = askAgentFeedbackFromResult(msg);
      askAgentFeedback = feedback;
      if (isTransientAskAgentFeedback(feedback)) {
        // 「已複製」「已送出」這類是暫時性的變化,不是恆常狀態——與 stepJumpError
        // 這類要等到換步驟才清除的錯誤不同,靠計時器自己收尾。「已複製並開啟」
        // 是一整句要讀者照做的提示,停留久一點。
        askAgentFeedbackTimer = setTimeout(
          () => {
            askAgentFeedback = null;
            askAgentFeedbackTimer = null;
            if (current.screen === 'walking') render();
          },
          feedback.kind === 'commandOpened' ? 5000 : 1500,
        );
      }
      break;
    }
    case 'askAgentTarget':
      askAgentTarget = { kind: msg.kind, name: msg.name };
      updateAskAgentPopupLabel();
      break;
    case 'themeChanged':
      // applyEditorTheme() 是非同步(loadTheme 要等 Shiki 內部處理完成),下面的
      // render() 這時多半還在用舊主題;等套用完成後再補一次 render() 才會真的
      // 換色。目前畫面若剛好不是 walking(沒有 snippet/diff 要重繪)就不必補繪。
      void applyEditorTheme(msg.theme, msg.kind).then(() => {
        if (current.screen === 'walking') render();
      });
      break;
  }
  render();
  if (pendingScrollRestore !== null) {
    const target = pendingScrollRestore;
    pendingScrollRestore = null;
    requestAnimationFrame(() => window.scrollTo({ top: target }));
  }
});

// 高亮引擎初始化是非同步的(見 ui/highlight.ts);就緒前 snippet/diff 已經以
// 純文字先顯示(design.md 決策 6),這裡在就緒後補一次重繪讓它們換上顏色。
onHighlightReady(() => {
  if (current.screen === 'walking') render();
});

// 不依賴 VS Code 指令系統的 keybinding when 條件比對——直接在 webview 內監聽鍵盤事件,
// 只要面板本身有 DOM focus(見下方 #app.focus())就會生效,行為更可預期。
window.addEventListener('keydown', (event: KeyboardEvent) => {
  if (current.screen === 'fileList') {
    if (event.key === 'Escape' && current.openMenuPath !== null) {
      menuFocusPath = current.openMenuPath;
      current = closeAttemptMenu(current);
      render();
    } else {
      onListArrowKey(event, current);
    }
    return;
  }
  if (current.screen === 'walking') {
    // 任一修飾鍵按下時不攔截,交還給面板自身處理——Shift+方向鍵是逐字選取、
    // Cmd/Alt+方向鍵是跳行首行尾與逐詞移動,全都是文字選取與游標移動操作,
    // 逐一列舉按鍵組合會漏(walk-player capability「步驟導覽」MODIFIED
    // requirement,design.md 決策 11)。
    if (event.shiftKey || event.ctrlKey || event.metaKey || event.altKey) return;
    if (event.key === 'ArrowRight' || event.key === 'ArrowDown') {
      event.preventDefault();
      onNextStep();
    } else if (event.key === 'ArrowLeft' || event.key === 'ArrowUp') {
      event.preventDefault();
      onPrevStep();
    } else if (event.key === 'Escape') {
      event.preventDefault();
      onBackToList();
    } else if (event.key === 'Home' || event.key === 'r' || event.key === 'R') {
      // 主鍵是 Home,不是字母鍵——中文輸入法作用中時,字母鍵的 keydown 可能被
      // 輸入法攔截去組字,事件到不了這裡(實測 R 在中文輸入法環境下完全無反應,
      // 方向鍵/Escape 因為不是字母鍵而不受影響)。保留 r/R 給英文鍵盤環境當備用鍵。
      event.preventDefault();
      onRevealCurrentStep();
    }
  }
});

// 選單收合的「點擊外部」判定——見上方 isInsideAttemptMenu 的時序陷阱說明。
window.addEventListener('click', (event: MouseEvent) => {
  if (current.screen !== 'fileList' || current.openMenuPath === null) return;
  if (isInsideAttemptMenu(event)) return;
  menuFocusPath = current.openMenuPath;
  current = closeAttemptMenu(current);
  render();
});

// askAgent 相關的暫態——都不進 PersistedUiState(design.md 決策 9)。
// currentSelection 由 selectionchange 更新,是「host 送出提問時該不該帶框選
// 文字」的唯一真相來源,常駐入口與就近浮出入口共用同一個值、同一個 onAskAgent。
let currentSelection: string | undefined;
let askAgentFeedback: AskAgentFeedback | null = null;
let askAgentFeedbackTimer: ReturnType<typeof setTimeout> | null = null;
let askAgentPopup: HTMLElement | null = null;
let askAgentPopupTargetIcon: HTMLElement | null = null;
let askAgentPopupTargetLabel: HTMLElement | null = null;
// host 送 askAgentTarget 之前一律當作 chat(ask-agent-targets design.md 決策 1)。
let askAgentTarget: AskAgentTargetInfo = { kind: 'chat' };

function clearAskAgentFeedback(): void {
  askAgentFeedback = null;
  if (askAgentFeedbackTimer !== null) {
    clearTimeout(askAgentFeedbackTimer);
    askAgentFeedbackTimer = null;
  }
}

function onAskAgent(destination: AskAgentDestination): void {
  vscode.postMessage({ type: 'askAgent', destination, selection: currentSelection });
}

/**
 * 就近浮出入口——與常駐入口是同一組動作的加強版位置,不是獨立功能,兩者共用
 * `onAskAgent()`。掛在 `document.body` 而非 `#app` 內,因為 `render()` 每次
 * 重繪都整棵樹替換 `#app`,掛在裡面會被連帶清空(design.md 決策 9)。
 */
function ensureAskAgentPopup(): HTMLElement {
  if (askAgentPopup) return askAgentPopup;
  const popup = el('div', 'codewalk-ask-agent-popup');
  // 用行內 style.display 控制顯隱,不用 hidden 屬性——hidden 是靠瀏覽器內建的
  // `[hidden] { display: none }` 生效,但 theme.css 對這個 class 自己也設了
  // display,同優先度下作者樣式表永遠贏過瀏覽器內建樣式,會讓 hidden 屬性
  // 完全失效(浮出後永遠消不掉)。行內樣式的優先度贏過任何 class 規則,
  // 徹底避開這個衝突。
  popup.style.display = 'none';

  const targetButton = el('button');
  targetButton.type = 'button';
  askAgentPopupTargetIcon = el('span');
  askAgentPopupTargetLabel = el('span');
  targetButton.appendChild(askAgentPopupTargetIcon);
  targetButton.appendChild(askAgentPopupTargetLabel);
  targetButton.addEventListener('click', () => {
    onAskAgent('target');
    hideAskAgentPopup();
  });
  popup.appendChild(targetButton);

  const copyButton = el('button');
  copyButton.type = 'button';
  copyButton.appendChild(icon('copy'));
  copyButton.appendChild(el('span', undefined, t('askAgent.copyPrompt')));
  copyButton.addEventListener('click', () => {
    onAskAgent('clipboard');
    hideAskAgentPopup();
  });
  popup.appendChild(copyButton);

  document.body.appendChild(popup);
  askAgentPopup = popup;
  updateAskAgentPopupLabel();
  return popup;
}

/**
 * 浮出入口只建一次、不隨 render() 重建,送出目標變了要自己補上新文字,
 * 否則會和常駐入口的按鈕文字不一致。
 */
function updateAskAgentPopupLabel(): void {
  if (!askAgentPopupTargetIcon || !askAgentPopupTargetLabel) return;
  askAgentPopupTargetIcon.replaceWith(
    (askAgentPopupTargetIcon = icon(askAgentTargetIcon(askAgentTarget.kind))),
  );
  askAgentPopupTargetLabel.textContent = askAgentTargetLabel(askAgentTarget);
}

function hideAskAgentPopup(): void {
  if (askAgentPopup) askAgentPopup.style.display = 'none';
}

/**
 * 垂直跟隨選取結尾、水平貼齊 `#app` 容器左緣——面板很窄,若水平追隨游標,
 * 靠右選取時必然溢出,得再寫一套 clamp 邏輯(design.md 決策 9)。
 */
function positionAskAgentPopup(range: Range): void {
  const app = document.getElementById('app');
  if (!app) return;
  const popup = ensureAskAgentPopup();
  const rangeRect = range.getBoundingClientRect();
  const appRect = app.getBoundingClientRect();
  popup.style.left = `${appRect.left + 8}px`;
  popup.style.top = `${rangeRect.bottom + 4}px`;
  popup.style.display = 'flex';
}

document.addEventListener('selectionchange', () => {
  if (current.screen !== 'walking') {
    currentSelection = undefined;
    hideAskAgentPopup();
    return;
  }
  const selection = document.getSelection();
  const text = selection && !selection.isCollapsed ? selection.toString().trim() : '';
  if (!selection || !text) {
    currentSelection = undefined;
    hideAskAgentPopup();
    return;
  }
  currentSelection = text;
  positionAskAgentPopup(selection.getRangeAt(0));
});

// 捲動位置屬於「webview 自行保留的細節狀態」(design.md 決策 4),沒有對應的
// 互動事件可以掛,所以用節流過的 scroll 監聽補齊——rAF旗標避免同一畫面每個
// scroll 事件都重新寫入 setState。
let scrollPersistScheduled = false;
window.addEventListener(
  'scroll',
  () => {
    if (scrollPersistScheduled) return;
    scrollPersistScheduled = true;
    requestAnimationFrame(() => {
      scrollPersistScheduled = false;
      persistUiState();
    });
  },
  { passive: true },
);

render();
document.getElementById('app')?.focus();
vscode.postMessage({ type: 'webviewReady' });
