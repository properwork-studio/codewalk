/*
 * 導讀列表的方向鍵規則,行為比照編輯器的檔案總管。純函式:輸入畫面上的樹、目前
 * 焦點與按鍵,輸出該做什麼;實際移動焦點與重繪在 `ui/main.ts`。
 */

import type { WalkTreeNode } from './walkTree';

/** 列表中可取得焦點的項目:資料夾以 workspace 相對路徑識別,導讀以 `WalkFileSummary.path` 識別。 */
export interface ListItemRef {
  kind: 'folder' | 'walk';
  path: string;
}

/** 按鍵的結果。沒有對應動作(例如已到首尾)時為 `null`,焦點停在原處。 */
export type ListKeyAction = { type: 'focus'; target: ListItemRef } | { type: 'toggle'; folderPath: string };

interface VisibleItem extends ListItemRef {
  parent: ListItemRef | null;
}

/** 依畫面由上到下攤平;收合的資料夾不含其內容。 */
function visibleItems(
  nodes: WalkTreeNode[],
  collapsedFolders: ReadonlySet<string>,
  parent: ListItemRef | null = null,
): VisibleItem[] {
  return nodes.flatMap((node): VisibleItem[] => {
    if (node.kind === 'walk') return [{ kind: 'walk', path: node.file.path, parent }];
    const self: ListItemRef = { kind: 'folder', path: node.path };
    const children = collapsedFolders.has(node.path)
      ? []
      : visibleItems(node.children, collapsedFolders, self);
    return [{ ...self, parent }, ...children];
  });
}

const toRef = ({ kind, path }: ListItemRef): ListItemRef => ({ kind, path });

/**
 * 決定方向鍵在導讀列表中的動作。
 *
 * @param key - `KeyboardEvent.key`;方向鍵以外一律回傳 `null`
 */
export function resolveListKey(
  tree: WalkTreeNode[],
  collapsedFolders: ReadonlySet<string>,
  focused: ListItemRef,
  key: string,
): ListKeyAction | null {
  const items = visibleItems(tree, collapsedFolders);
  const index = items.findIndex((item) => item.kind === focused.kind && item.path === focused.path);
  if (index === -1) return null;
  const item = items[index];
  const isExpanded = item.kind === 'folder' && !collapsedFolders.has(item.path);
  const focus = (target: ListItemRef | null | undefined): ListKeyAction | null =>
    target ? { type: 'focus', target: toRef(target) } : null;

  switch (key) {
    case 'ArrowDown':
      return focus(items[index + 1]);
    case 'ArrowUp':
      return focus(items[index - 1]);
    case 'ArrowRight':
      if (item.kind !== 'folder') return null;
      // 資料夾必定含有導讀,展開時下一個可見項目就是第一個子項目
      return isExpanded ? focus(items[index + 1]) : { type: 'toggle', folderPath: item.path };
    case 'ArrowLeft':
      return isExpanded ? { type: 'toggle', folderPath: item.path } : focus(item.parent);
    default:
      return null;
  }
}
