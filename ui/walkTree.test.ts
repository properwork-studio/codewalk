import { describe, expect, it } from 'vitest';
import type { WalkFileSummary } from '../shared/protocol';
import { buildWalkTree, type WalkTreeNode } from './walkTree';

function walks(...relativePaths: string[]): WalkFileSummary[] {
  return relativePaths.map((relativePath) => ({
    path: `/repo/${relativePath}`,
    relativePath,
    title: relativePath,
  }));
}

/** 只留形狀,讓斷言讀起來像畫面上的樹:字串是導讀,`[標籤, 子項目]` 是資料夾。 */
type Outline = string | [string, Outline[]];
function outline(nodes: WalkTreeNode[]): Outline[] {
  return nodes.map((node) =>
    node.kind === 'walk' ? node.file.relativePath : [node.label, outline(node.children)],
  );
}

describe('buildWalkTree', () => {
  it('lists walks without any folder when all sit directly in the root .codewalk/', () => {
    const files = walks('.codewalk/a.codewalk.json', '.codewalk/b.codewalk.json');
    expect(outline(buildWalkTree(files))).toEqual(['.codewalk/a.codewalk.json', '.codewalk/b.codewalk.json']);
  });

  it('omits the .codewalk level and puts folders before walks', () => {
    const files = walks('.codewalk/intro.codewalk.json', '.codewalk/onboarding/api.codewalk.json');
    expect(outline(buildWalkTree(files))).toEqual([
      ['onboarding', ['.codewalk/onboarding/api.codewalk.json']],
      '.codewalk/intro.codewalk.json',
    ]);
  });

  it('merges a chain of single subfolders into one row', () => {
    const files = walks('.codewalk/a.codewalk.json', 'packages/foo/.codewalk/b.codewalk.json');
    const tree = buildWalkTree(files);
    expect(outline(tree)).toEqual([
      ['.codewalk', ['.codewalk/a.codewalk.json']],
      ['packages/foo/.codewalk', ['packages/foo/.codewalk/b.codewalk.json']],
    ]);
    expect(tree.map((node) => node.kind === 'folder' && node.path)).toEqual([
      '.codewalk',
      'packages/foo/.codewalk',
    ]);
  });

  it('keeps a shared parent when several subprojects branch below it', () => {
    const files = walks('packages/bar/.codewalk/b.codewalk.json', 'packages/foo/.codewalk/a.codewalk.json');
    expect(outline(buildWalkTree(files))).toEqual([
      [
        'packages',
        [
          ['bar/.codewalk', ['packages/bar/.codewalk/b.codewalk.json']],
          ['foo/.codewalk', ['packages/foo/.codewalk/a.codewalk.json']],
        ],
      ],
    ]);
  });

  it('does not merge a folder that holds a walk of its own', () => {
    const files = walks('docs/a.codewalk.json', 'docs/deep/b.codewalk.json');
    expect(outline(buildWalkTree(files))).toEqual([
      ['docs', [['deep', ['docs/deep/b.codewalk.json']], 'docs/a.codewalk.json']],
    ]);
  });

  it('identifies folders by full workspace path even when the .codewalk level is omitted', () => {
    const [folder] = buildWalkTree(walks('.codewalk/x/y/a.codewalk.json'));
    expect(folder).toMatchObject({ kind: 'folder', label: 'x/y', path: '.codewalk/x/y' });
  });

  it('returns an empty tree for no walks', () => {
    expect(buildWalkTree([])).toEqual([]);
  });
});
