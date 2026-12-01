import { describe, expect, it } from 'vitest';
import { determineSelfCheckTarget } from './selfCheckTarget';

describe('determineSelfCheckTarget', () => {
  it('prefers the active editor when it is a .codewalk.json file', () => {
    const target = determineSelfCheckTarget(
      '/repo/.codewalk/a.codewalk.json',
      '/repo/.codewalk/b.codewalk.json',
    );
    expect(target).toEqual({ kind: 'activeEditor', path: '/repo/.codewalk/a.codewalk.json' });
  });

  it('falls back to the playing walk when the active editor is not a walk file', () => {
    const target = determineSelfCheckTarget('/repo/src/viewProvider.ts', '/repo/.codewalk/b.codewalk.json');
    expect(target).toEqual({ kind: 'playingWalk', path: '/repo/.codewalk/b.codewalk.json' });
  });

  it('falls back to the playing walk when there is no active editor', () => {
    const target = determineSelfCheckTarget(undefined, '/repo/.codewalk/b.codewalk.json');
    expect(target).toEqual({ kind: 'playingWalk', path: '/repo/.codewalk/b.codewalk.json' });
  });

  it('asks the reader to pick when neither is available', () => {
    expect(determineSelfCheckTarget(undefined, undefined)).toEqual({ kind: 'needsSelection' });
    expect(determineSelfCheckTarget('/repo/src/viewProvider.ts', undefined)).toEqual({
      kind: 'needsSelection',
    });
  });
});
