/*
 * `codewalk.selfCheckWalk` 指令:對讀者選定的導讀執行 walk-selfcheck 並在
 * Problems 面板呈現。與 CLI、MCP 工具共用同一個 `checkWalk()` 核心
 * (design.md 決策 1、9,spec「三個入口的判定結果一致」)——這裡只負責決定
 * 檢查誰、把結果轉成 vscode.Diagnostic、報一則摘要通知。
 */

import { basename } from 'node:path';
import * as vscode from 'vscode';
import { t } from '../shared/i18n';
import { checkWalk, SelfCheckError, type Finding, type WalkCheckResult } from './selfCheck/index';
import { determineSelfCheckTarget } from './selfCheckTarget';
import type { WalkPlayerViewProvider } from './viewProvider';
import { findCodewalkFiles } from './walkLoader';
import { toWorkspaceRelativePath } from './workspacePath';

function getWorkspaceRoot(): string | undefined {
  return vscode.workspace.workspaceFolders?.[0]?.uri.fsPath;
}

/**
 * `Finding.severity` → VS Code 的診斷嚴重度,一比一對應——自檢的分級本身
 * (design.md 決策 5)已經決定了什麼該擋交件,這裡不重新判斷一次。
 */
function toDiagnosticSeverity(severity: Finding['severity']): vscode.DiagnosticSeverity {
  return severity === 'error' ? vscode.DiagnosticSeverity.Error : vscode.DiagnosticSeverity.Warning;
}

/**
 * 把一筆 finding 轉成掛在導讀檔第 1 行的診斷。MVP 沒有能回報位置的 JSON
 * parser,無法精確指到 JSON 內的第幾行,所以位置一律落在檔案開頭,靠
 * `message` 裡的 `path`(如 `steps[3]`)讓讀者知道要找哪一段(design.md 決策 8,
 * 列為後續而非遺漏)。
 */
function toDiagnostic(finding: Finding): vscode.Diagnostic {
  const location = finding.path ? ` (${finding.path})` : '';
  const diagnostic = new vscode.Diagnostic(
    new vscode.Range(0, 0, 0, 0),
    `[${finding.code}]${location} ${finding.message}`,
    toDiagnosticSeverity(finding.severity),
  );
  diagnostic.source = 'CodeWalk';
  return diagnostic;
}

function showSummary(result: WalkCheckResult): void {
  const walk = basename(result.walk);
  const message = result.ok
    ? t('selfCheck.summaryPassed', { walk, warnings: result.summary.warnings })
    : t('selfCheck.summaryFailed', {
        walk,
        errors: result.summary.errors,
        warnings: result.summary.warnings,
      });
  if (result.ok) {
    void vscode.window.showInformationMessage(message);
  } else {
    void vscode.window.showWarningMessage(message);
  }
}

/** QuickPick 讓讀者從目前 workspace 可播放的導讀中選一份(spec「無法判定要檢查哪一份」)。 */
async function pickWalkPath(workspaceRoot: string): Promise<string | undefined> {
  const paths = await findCodewalkFiles(workspaceRoot);
  if (paths.length === 0) {
    void vscode.window.showInformationMessage(t('selfCheck.noWalksFound'));
    return undefined;
  }
  const picked = await vscode.window.showQuickPick(
    paths.map((path) => ({
      label: basename(path),
      description: toWorkspaceRelativePath(workspaceRoot, path),
      path,
    })),
    { placeHolder: t('selfCheck.pickWalkPrompt') },
  );
  return picked?.path;
}

export function registerSelfCheckCommand(
  context: vscode.ExtensionContext,
  provider: WalkPlayerViewProvider,
): vscode.Disposable {
  const diagnostics = vscode.languages.createDiagnosticCollection('codewalk');
  context.subscriptions.push(diagnostics);

  return vscode.commands.registerCommand('codewalk.selfCheckWalk', async () => {
    const root = getWorkspaceRoot();
    if (!root) {
      void vscode.window.showInformationMessage(t('host.noWorkspace'));
      return;
    }

    const target = determineSelfCheckTarget(
      vscode.window.activeTextEditor?.document.uri.fsPath,
      provider.getCurrentWalkPath(),
    );
    const walkPath = target.kind === 'needsSelection' ? await pickWalkPath(root) : target.path;
    if (!walkPath) return;

    let result: WalkCheckResult;
    try {
      result = await checkWalk(walkPath, root);
    } catch (err) {
      const message = err instanceof SelfCheckError ? err.message : String(err);
      void vscode.window.showErrorMessage(t('selfCheck.toolError', { message }));
      return;
    }

    diagnostics.clear();
    diagnostics.set(vscode.Uri.file(walkPath), result.findings.map(toDiagnostic));
    showSummary(result);
  });
}
