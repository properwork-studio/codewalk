/*
 * 把 host 送來的平面導讀清單組成資料夾樹。樹是呈現方式、不屬於協定,所以只存在
 * webview:改變分組形式時不必動兩個編輯器的 host。純函式,不碰 DOM。
 */

import type { WalkFileSummary } from '../shared/protocol';

/** 樹上的一份導讀。 */
export interface WalkLeafNode {
  kind: 'walk';
  file: WalkFileSummary;
}

/** 樹上的一個資料夾,必定直接或間接含有導讀。 */
export interface WalkFolderNode {
  kind: 'folder';
  /**
   * workspace 相對路徑,作為收合狀態的識別。合併成一列時取最深一層,之後若因
   * 新增導讀而拆開,原本收合的那一層仍對得上。
   */
  path: string;
  /** 顯示名稱;合併單一路徑後可能含多層,例如 `packages/foo/.codewalk`。 */
  label: string;
  children: WalkTreeNode[];
}

/** 導讀列表樹的節點。 */
export type WalkTreeNode = WalkFolderNode | WalkLeafNode;

const ROOT_WALK_DIRECTORY = '.codewalk';

/** 依剩餘路徑分層;`depth` 是目前處理到相對路徑的第幾段。 */
function buildLevel(files: WalkFileSummary[], depth: number): WalkTreeNode[] {
  const folders = new Map<string, WalkFileSummary[]>();
  const leaves: WalkLeafNode[] = [];
  for (const file of files) {
    const segments = file.relativePath.split('/');
    if (segments.length === depth + 1) {
      leaves.push({ kind: 'walk', file });
      continue;
    }
    const name = segments[depth];
    const siblings = folders.get(name);
    if (siblings) siblings.push(file);
    else folders.set(name, [file]);
  }

  const folderNodes = Array.from(folders, ([name, contained]): WalkFolderNode => {
    const children = buildLevel(contained, depth + 1);
    const only = children.length === 1 ? children[0] : undefined;
    if (only?.kind === 'folder') return { ...only, label: `${name}/${only.label}` };
    const path = contained[0].relativePath
      .split('/')
      .slice(0, depth + 1)
      .join('/');
    return { kind: 'folder', path, label: name, children };
  });
  return [...folderNodes, ...leaves];
}

/**
 * 建立導讀列表的樹:同一層先資料夾、後導讀,各自維持輸入的順序。
 *
 * @remarks
 * 兩條規則都是為了在窄側邊欄減少縮排與點擊:所有導讀都在根目錄 `.codewalk/`
 * 之下時省略該層(只用第一層的讀者看到的仍是平面列表);只有單一子資料夾的
 * 路徑合併成一列。
 */
export function buildWalkTree(files: WalkFileSummary[]): WalkTreeNode[] {
  const allInRoot = files.every((file) => file.relativePath.startsWith(`${ROOT_WALK_DIRECTORY}/`));
  return buildLevel(files, allInRoot ? 1 : 0);
}
