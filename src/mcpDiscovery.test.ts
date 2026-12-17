import { join, sep } from 'node:path';
import { describe, expect, it } from 'vitest';
import {
  computeDiscoveryFileName,
  computeDiscoveryFilePath,
  isOwnDiscovery,
  normalizeWorkspaceRoot,
} from './mcpDiscovery';

describe('isOwnDiscovery', () => {
  const own = { port: 4000, pid: 123 };

  it('port 與 pid 都相同才是自己寫的', () => {
    expect(isOwnDiscovery({ port: 4000, pid: 123 }, own)).toBe(true);
  });

  it('被其他視窗(含 JetBrains IDE)覆寫後不是自己的', () => {
    expect(isOwnDiscovery({ port: 5000, pid: 999 }, own)).toBe(false);
    expect(isOwnDiscovery({ port: 4000, pid: 999 }, own)).toBe(false);
    expect(isOwnDiscovery({ port: 5000, pid: 123 }, own)).toBe(false);
  });

  it('檔案已不存在或讀不出來時不是自己的', () => {
    expect(isOwnDiscovery(null, own)).toBe(false);
  });
});

const tmpDir = join(sep, 'tmp');

describe('computeDiscoveryFilePath', () => {
  it('同一個 workspaceRoot 穩定得到同一個路徑', () => {
    const a = computeDiscoveryFilePath(tmpDir, '/home/reader/myrepo', 'darwin');
    const b = computeDiscoveryFilePath(tmpDir, '/home/reader/myrepo', 'darwin');
    expect(a).toBe(b);
  });

  it('不同 workspaceRoot 得到不同路徑', () => {
    const a = computeDiscoveryFilePath(tmpDir, '/home/reader/repo-a', 'darwin');
    const b = computeDiscoveryFilePath(tmpDir, '/home/reader/repo-b', 'darwin');
    expect(a).not.toBe(b);
  });

  it('落在 tmpDir 底下的 codewalk-mcp 子目錄,副檔名是 .json', () => {
    const path = computeDiscoveryFilePath(tmpDir, '/home/reader/myrepo', 'darwin');
    expect(path.startsWith(join(tmpDir, 'codewalk-mcp') + sep)).toBe(true);
    expect(path.endsWith('.json')).toBe(true);
  });

  it('結尾有分隔符的路徑和沒有的落在同一份探索檔', () => {
    expect(computeDiscoveryFilePath(tmpDir, '/home/reader/myrepo/', 'darwin')).toBe(
      computeDiscoveryFilePath(tmpDir, '/home/reader/myrepo', 'darwin'),
    );
  });
});

describe('normalizeWorkspaceRoot', () => {
  it('POSIX:去掉結尾的 /', () => {
    expect(normalizeWorkspaceRoot('/home/reader/myrepo/', 'darwin')).toBe('/home/reader/myrepo');
    expect(normalizeWorkspaceRoot('/home/reader/myrepo//', 'linux')).toBe('/home/reader/myrepo');
  });

  it('POSIX:根目錄 / 保持不變', () => {
    expect(normalizeWorkspaceRoot('/', 'darwin')).toBe('/');
  });

  it('POSIX:已經是正規形式的路徑不變(對既有 VS Code 使用者是 no-op)', () => {
    expect(normalizeWorkspaceRoot('/home/reader/my repo', 'darwin')).toBe('/home/reader/my repo');
  });

  it('Windows:結尾的 \\ 或 / 都去掉', () => {
    expect(normalizeWorkspaceRoot('c:\\repo\\', 'win32')).toBe('c:\\repo');
    expect(normalizeWorkspaceRoot('c:\\repo/', 'win32')).toBe('c:\\repo');
  });

  it('Windows:JetBrains 的 C:/repo 與 VS Code 的 c:\\repo 得到同一個結果', () => {
    expect(normalizeWorkspaceRoot('C:/repo', 'win32')).toBe('c:\\repo');
    expect(normalizeWorkspaceRoot('c:\\repo', 'win32')).toBe('c:\\repo');
    expect(computeDiscoveryFileName('C:/repo', 'win32')).toBe(computeDiscoveryFileName('c:\\repo', 'win32'));
  });

  it('Windows:磁碟根目錄保留結尾分隔符', () => {
    expect(normalizeWorkspaceRoot('D:/', 'win32')).toBe('d:\\');
    expect(normalizeWorkspaceRoot('d:\\', 'win32')).toBe('d:\\');
  });
});
