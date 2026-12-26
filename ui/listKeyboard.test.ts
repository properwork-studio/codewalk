import { describe, expect, it } from 'vitest';
import { resolveListKey, type ListItemRef } from './listKeyboard';
import { buildWalkTree } from './walkTree';

const tree = buildWalkTree(
  [
    '.codewalk/intro.codewalk.json',
    '.codewalk/onboarding/api.codewalk.json',
    '.codewalk/onboarding/deep/x.codewalk.json',
  ].map((relativePath) => ({ path: `/repo/${relativePath}`, relativePath, title: relativePath })),
);
// 畫面由上到下:onboarding > (deep > x), api;intro
const folder = (name: string): ListItemRef => ({ kind: 'folder', path: `.codewalk/${name}` });
const walk = (name: string): ListItemRef => ({ kind: 'walk', path: `/repo/.codewalk/${name}.codewalk.json` });
const none = new Set<string>();
const collapsed = new Set(['.codewalk/onboarding']);
const focus = (target: ListItemRef) => ({ type: 'focus', target });
const toggle = (name: string) => ({ type: 'toggle', folderPath: `.codewalk/${name}` });

describe('resolveListKey', () => {
  it('moves through visible items in screen order', () => {
    const order = [
      folder('onboarding'),
      folder('onboarding/deep'),
      walk('onboarding/deep/x'),
      walk('onboarding/api'),
      walk('intro'),
    ];
    for (let i = 0; i < order.length - 1; i++) {
      expect(resolveListKey(tree, none, order[i], 'ArrowDown')).toEqual(focus(order[i + 1]));
      expect(resolveListKey(tree, none, order[i + 1], 'ArrowUp')).toEqual(focus(order[i]));
    }
  });

  it('stays put at the first and last item', () => {
    expect(resolveListKey(tree, none, folder('onboarding'), 'ArrowUp')).toBeNull();
    expect(resolveListKey(tree, none, walk('intro'), 'ArrowDown')).toBeNull();
  });

  it('skips the contents of a collapsed folder', () => {
    expect(resolveListKey(tree, collapsed, folder('onboarding'), 'ArrowDown')).toEqual(focus(walk('intro')));
  });

  it('expands with right, then moves to the first child', () => {
    expect(resolveListKey(tree, collapsed, folder('onboarding'), 'ArrowRight')).toEqual(toggle('onboarding'));
    expect(resolveListKey(tree, none, folder('onboarding'), 'ArrowRight')).toEqual(
      focus(folder('onboarding/deep')),
    );
  });

  it('goes to the parent with left, then collapses it', () => {
    expect(resolveListKey(tree, none, walk('onboarding/api'), 'ArrowLeft')).toEqual(
      focus(folder('onboarding')),
    );
    expect(resolveListKey(tree, none, folder('onboarding'), 'ArrowLeft')).toEqual(toggle('onboarding'));
  });

  it('does nothing for left on a collapsed top-level folder or right on a walk', () => {
    expect(resolveListKey(tree, collapsed, folder('onboarding'), 'ArrowLeft')).toBeNull();
    expect(resolveListKey(tree, none, walk('intro'), 'ArrowRight')).toBeNull();
    expect(resolveListKey(tree, none, walk('intro'), 'ArrowLeft')).toBeNull();
  });

  it('ignores other keys and items that are no longer visible', () => {
    expect(resolveListKey(tree, none, walk('intro'), 'Enter')).toBeNull();
    expect(resolveListKey(tree, collapsed, walk('onboarding/api'), 'ArrowDown')).toBeNull();
  });
});
