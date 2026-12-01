/**
 * Decides which walk the editor's self-check command should check, kept as a
 * pure function so the priority order (spec requirement "編輯器內可對導讀執行
 * 自檢並看到結果") is independently testable rather than buried in a command
 * handler: the active editor is a `.codewalk.json` first, then the walk
 * currently playing in the panel, and only then does the reader need to pick.
 */
export type SelfCheckTarget =
  { kind: 'activeEditor'; path: string } | { kind: 'playingWalk'; path: string } | { kind: 'needsSelection' };

export function determineSelfCheckTarget(
  activeEditorPath: string | undefined,
  playingWalkPath: string | undefined,
): SelfCheckTarget {
  if (activeEditorPath?.endsWith('.codewalk.json')) {
    return { kind: 'activeEditor', path: activeEditorPath };
  }
  if (playingWalkPath) {
    return { kind: 'playingWalk', path: playingWalkPath };
  }
  return { kind: 'needsSelection' };
}
