// @vitest-environment jsdom
import { describe, expect, it, vi } from 'vitest';
import { setLocale } from '../../shared/i18n';
import type { WalkFileSummary } from '../../shared/protocol';
import { renderError, renderFileList } from './fileList';

const noopHandlers = {
  onSelect: () => {},
  onToggleMenu: () => {},
  onTriggerClear: () => {},
  onResume: () => {},
  onToggleFolder: () => {},
};

const closedState = { openMenuPath: null, pendingClearPath: null, collapsedFolders: new Set<string>() };

function walk(relativePath: string, extra: Partial<WalkFileSummary> = {}): WalkFileSummary {
  return { path: `/repo/${relativePath}`, relativePath, title: relativePath, ...extra };
}

describe('renderFileList locale', () => {
  it('renders in English when setLocale has not been called', () => {
    // 刻意不呼叫 setLocale——驗證 shared/i18n.ts 的預設值本身就是英文,
    // 不是漂亮的巧合(design.md Risks:「setLocale() 沒被呼叫或呼叫太晚」)。
    const container = renderFileList([], closedState, noopHandlers);
    expect(container.textContent).toContain('No walks found');
  });

  it('renders in Traditional Chinese after setLocale("zh-tw")', () => {
    setLocale('zh-tw');
    const container = renderFileList([], closedState, noopHandlers);
    expect(container.textContent).toContain('找不到導讀檔案');
  });

  it('renders in English after setLocale("en")', () => {
    setLocale('en');
    const container = renderFileList([], closedState, noopHandlers);
    expect(container.textContent).toContain('No walks found');
  });
});

describe('renderFileList loading', () => {
  it('distinguishes "still looking" from "nothing found"', () => {
    setLocale('en');
    const loading = renderFileList(null, closedState, noopHandlers);
    expect(loading.querySelector('[role="status"]')?.textContent).toBe('Looking for walks…');
    expect(loading.textContent).not.toContain('No walks found');
    expect(renderFileList([], closedState, noopHandlers).textContent).toContain('No walks found');
    const found = renderFileList([walk('a.codewalk.json')], closedState, noopHandlers);
    expect(found.querySelector('.codewalk-empty')).toBeNull();
  });
});

describe('renderFileList tree', () => {
  const nested = [walk('.codewalk/intro.codewalk.json'), walk('.codewalk/onboarding/api.codewalk.json')];

  it('renders a plain list with no folder rows when every walk is in the root .codewalk/', () => {
    const container = renderFileList(
      [walk('.codewalk/a.codewalk.json'), walk('.codewalk/b.codewalk.json')],
      closedState,
      noopHandlers,
    );
    expect(container.querySelectorAll('ul')).toHaveLength(1);
    expect(container.querySelectorAll('ul > li.codewalk-file-item-row')).toHaveLength(2);
    expect(container.querySelector('.codewalk-folder-item')).toBeNull();
  });

  it('nests walks under an expanded folder button by default', () => {
    const container = renderFileList(nested, closedState, noopHandlers);
    const folder = container.querySelector<HTMLButtonElement>('button.codewalk-folder-item')!;
    expect(folder.textContent).toBe('onboarding');
    expect(folder.getAttribute('aria-expanded')).toBe('true');
    expect(folder.title).toBe('.codewalk/onboarding');
    expect(folder.parentElement!.querySelectorAll('ul .codewalk-file-item-row')).toHaveLength(1);
  });

  it('hides the contents of a collapsed folder and reports clicks with its path', () => {
    const onToggleFolder = vi.fn();
    const container = renderFileList(
      nested,
      { ...closedState, collapsedFolders: new Set(['.codewalk/onboarding']) },
      { ...noopHandlers, onToggleFolder },
    );
    const folder = container.querySelector<HTMLButtonElement>('.codewalk-folder-item')!;
    expect(folder.getAttribute('aria-expanded')).toBe('false');
    expect(container.querySelectorAll('.codewalk-file-item-row')).toHaveLength(1);
    folder.click();
    expect(onToggleFolder).toHaveBeenCalledWith('.codewalk/onboarding');
  });

  it('keeps attempt, resume and menu controls on walks inside folders', () => {
    const onResume = vi.fn();
    const file = walk('.codewalk/onboarding/api.codewalk.json', {
      lastAttempt: { at: 1, score: 3, total: 5, passed: true },
      progress: { stepIndex: 11 },
    });
    const container = renderFileList([file], closedState, { ...noopHandlers, onResume });
    const row = container.querySelector('.codewalk-file-item-row')!;
    expect(row.querySelector('.codewalk-attempt-summary')).not.toBeNull();
    expect(row.querySelector('.codewalk-attempt-menu-trigger')).not.toBeNull();
    row.querySelector<HTMLButtonElement>('.codewalk-continue-button')!.click();
    expect(onResume).toHaveBeenCalledWith(file.path);
  });
});

describe('renderError', () => {
  it('provides a way back to the list — a reader who hits a load error is not stuck on this screen', () => {
    setLocale('en');
    const onBackToList = vi.fn();
    const container = renderError('File not found', onBackToList);
    const button = container.querySelector('button');
    expect(button).not.toBeNull();
    button?.click();
    expect(onBackToList).toHaveBeenCalledOnce();
  });

  it('labels the back button per the current locale', () => {
    setLocale('zh-tw');
    const container = renderError('找不到檔案', () => {});
    expect(container.querySelector('button')?.textContent).toBe('返回列表');
  });
});
