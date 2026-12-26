/*
 * 導讀檔的探索、讀取與驗證。探索範圍是整個 workspace,略過依賴套件、建置產物與
 * 工具資料目錄;JetBrains 版的 `WalkLoader.kt` 遵守同一套規則,由
 * `tests/conformance/walk-discovery/` 鎖住。
 */

import type { Dirent } from 'node:fs';
import { readdir, readFile, stat } from 'node:fs/promises';
import { basename, join } from 'node:path';
import { validateCodewalk, type ValidationResult } from '../shared/schema';
import type { AttemptSummary, WalkFileSummary, WalkProgressSummary } from '../shared/protocol';
import { toWorkspaceRelativePath } from './workspacePath';

const WALK_FILE_SUFFIX = '.codewalk.json';
const WALK_DIRECTORY = '.codewalk';

/**
 * 尋找導讀時略過的目錄名稱(點開頭的目錄另外處理,不必列在這裡)。
 *
 * @remarks
 * 刻意不含 `vendor`、`bin`、`coverage`:這些也常是正式的原始碼目錄,漏掉讀者的
 * 導讀比多列出幾份更難察覺。
 */
const EXCLUDED_DIRECTORIES = new Set(['node_modules', 'dist', 'build', 'out', 'target']);

/** `.codewalk` 之下的分類由讀者自訂,`.codewalk/build/` 可能是「建置系統」主題,所以不套用排除。 */
function shouldEnterDirectory(name: string, insideWalkDirectory: boolean): boolean {
  if (insideWalkDirectory || name === WALK_DIRECTORY) return true;
  return !name.startsWith('.') && !EXCLUDED_DIRECTORIES.has(name);
}

/** 連結目標是否為目錄;斷掉的連結視為否,讓它比照壞檔以檔名列出。 */
async function pointsToDirectory(path: string): Promise<boolean> {
  try {
    return (await stat(path)).isDirectory();
  } catch {
    return false;
  }
}

/** 遞迴收集導讀檔的相對路徑(正斜線,未排序)。讀不到的目錄安靜略過,不影響其他結果。 */
async function collectWalkFiles(
  absoluteDir: string,
  relativeDir: string,
  insideWalkDirectory: boolean,
): Promise<string[]> {
  let entries: Dirent[];
  try {
    entries = await readdir(absoluteDir, { withFileTypes: true });
  } catch {
    return [];
  }
  const found = await Promise.all(
    entries.map(async (entry) => {
      const absolutePath = join(absoluteDir, entry.name);
      const relativePath = relativeDir ? `${relativeDir}/${entry.name}` : entry.name;
      const isWalkName = entry.name.endsWith(WALK_FILE_SUFFIX);
      // 不跟隨指向目錄的連結,避免循環與重複;根目錄的 `.codewalk` 是唯一例外
      const isRootWalkDirectory = relativePath === WALK_DIRECTORY;

      let isDirectory = entry.isDirectory();
      if (entry.isSymbolicLink()) {
        if (!isWalkName && !isRootWalkDirectory) return [];
        isDirectory = await pointsToDirectory(absolutePath);
        if (isDirectory && !isRootWalkDirectory) return [];
      }
      if (isDirectory) {
        if (!shouldEnterDirectory(entry.name, insideWalkDirectory)) return [];
        return collectWalkFiles(
          absolutePath,
          relativePath,
          insideWalkDirectory || entry.name === WALK_DIRECTORY,
        );
      }
      return isWalkName ? [relativePath] : [];
    }),
  );
  return found.flat();
}

/**
 * 列出 workspace 中所有導讀檔的絕對路徑,依 workspace 相對路徑(正斜線)排序,
 * 順序不隨作業系統與檔案系統浮動。
 *
 * @returns 找不到任何導讀時回傳空陣列——沒有導讀不是錯誤,面板顯示空列表即可
 *
 * @remarks
 * 自行走訪而不用 `vscode.workspace.findFiles`:後者受使用者的 `files.exclude`
 * 影響,無法與 JetBrains 版得到相同結果,也會讓本模組依賴 vscode 而無法單元測試。
 */
export async function findCodewalkFiles(workspaceRoot: string): Promise<string[]> {
  const relativePaths = await collectWalkFiles(workspaceRoot, '', false);
  return relativePaths.sort().map((path) => join(workspaceRoot, path));
}

/**
 * 讀取並驗證單一導讀檔。
 *
 * @returns JSON 解析失敗與 schema 驗證失敗都回傳 `{ valid: false }`,錯誤訊息
 * 格式一致,呼叫端不需要分辨是哪一種
 * @throws 檔案不存在或無法讀取時,由 `readFile` 直接拋出
 */
export async function loadCodewalkFile(filePath: string): Promise<ValidationResult> {
  const content = await readFile(filePath, 'utf-8');
  let data: unknown;
  try {
    data = JSON.parse(content);
  } catch (err) {
    // .codewalk.json 的解析錯誤與 shared/schema.ts 的驗證錯誤同屬格式合約的
    // 診斷輸出,一併固定英文、不經 t()(interface-localization capability
    // 「格式驗證錯誤固定英文」)。
    return { valid: false, errors: [`Failed to parse JSON: ${(err as Error).message}`] };
  }
  return validateCodewalk(data);
}

/**
 * 組出導讀列表畫面所需的完整資料:掃描、讀檔、驗證,並併入作答紀錄與閱讀進度。
 *
 * @param getAttempt - 查詢該導讀的最後作答紀錄;省略則列表不顯示作答狀態
 * @param getProgress - 查詢該導讀的閱讀進度;省略則列表不顯示接續入口
 *
 * @remarks
 * 兩個查詢以回呼傳入而非直接相依 store,是為了讓本模組不必碰 vscode 的
 * workspaceState,維持可獨立測試。驗證失敗或讀不到的檔案仍會列出(標題退回檔名),
 * 讓讀者點得進去看到錯誤訊息,而不是安靜消失。
 */
export async function listWalkFiles(
  workspaceRoot: string,
  getAttempt?: (filePath: string, ref: string) => AttemptSummary | undefined,
  getProgress?: (filePath: string, ref: string) => WalkProgressSummary | undefined,
): Promise<WalkFileSummary[]> {
  const filePaths = await findCodewalkFiles(workspaceRoot);
  // 並行讀取:Promise.all 保證回傳順序等同 filePaths,與檔案讀完的先後無關
  return Promise.all(
    filePaths.map(async (filePath) => {
      // 掃描後才被刪除、或沒有讀取權限的檔案:比照格式錯誤以檔名列出,不拖垮整份列表
      const result = await loadCodewalkFile(filePath).catch(() => null);
      const summary: WalkFileSummary = {
        path: filePath,
        relativePath: toWorkspaceRelativePath(workspaceRoot, filePath),
        title: result?.valid ? result.value.title : basename(filePath),
      };
      if (result?.valid && getAttempt) {
        const lastAttempt = getAttempt(filePath, result.value.ref);
        if (lastAttempt) {
          summary.lastAttempt = lastAttempt;
        }
      }
      if (result?.valid && getProgress) {
        const progress = getProgress(filePath, result.value.ref);
        if (progress) {
          summary.progress = progress;
        }
      }
      return summary;
    }),
  );
}
