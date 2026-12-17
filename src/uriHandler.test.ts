import { describe, expect, it, vi } from 'vitest';
import { createUriHandler, parseOpenUri } from './uriHandler';

describe('parseOpenUri', () => {
  it('解析不含 step 的 URI', () => {
    expect(parseOpenUri({ path: '/open', query: 'walk=.codewalk/tour.codewalk.json' })).toEqual({
      walk: '.codewalk/tour.codewalk.json',
    });
  });

  it('解析帶 step 的 URI(0-based)', () => {
    expect(parseOpenUri({ path: '/open', query: 'walk=.codewalk/tour.codewalk.json&step=6' })).toEqual({
      walk: '.codewalk/tour.codewalk.json',
      stepIndex: 6,
    });
  });

  it('step=0 視為有效索引,不是「未提供」', () => {
    expect(parseOpenUri({ path: '/open', query: 'walk=tour.codewalk.json&step=0' })).toEqual({
      walk: 'tour.codewalk.json',
      stepIndex: 0,
    });
  });

  it('path 不是 /open 時回傳 null', () => {
    expect(parseOpenUri({ path: '/other', query: 'walk=tour.codewalk.json' })).toBeNull();
  });

  it('缺少 walk 參數時回傳 null', () => {
    expect(parseOpenUri({ path: '/open', query: 'step=1' })).toBeNull();
  });

  it('step 不是合法非負整數時,忽略 step、仍視為有效的開啟請求', () => {
    expect(parseOpenUri({ path: '/open', query: 'walk=tour.codewalk.json&step=abc' })).toEqual({
      walk: 'tour.codewalk.json',
    });
    expect(parseOpenUri({ path: '/open', query: 'walk=tour.codewalk.json&step=-1' })).toEqual({
      walk: 'tour.codewalk.json',
    });
  });

  it('step 只接受十進位數字:空值、指數、十六進位都忽略(與 JetBrains 版同一套規則)', () => {
    for (const step of ['', '1e1', '0x10', ' 6']) {
      expect(parseOpenUri({ path: '/open', query: `walk=t.codewalk.json&step=${step}` }), step).toEqual({
        walk: 't.codewalk.json',
      });
    }
  });

  it('帶 JetBrains 版用的 project 參數時照常解析,不受影響', () => {
    expect(
      parseOpenUri({
        path: '/open',
        query: 'walk=tour.codewalk.json&step=2&project=%2FUsers%2Freader%2Frepo',
      }),
    ).toEqual({ walk: 'tour.codewalk.json', stepIndex: 2 });
  });
});

describe('createUriHandler', () => {
  it('解析成功時呼叫 provider.openWalkFromUri', () => {
    const openWalkFromUri = vi.fn();
    const handler = createUriHandler({ openWalkFromUri } as unknown as Parameters<
      typeof createUriHandler
    >[0]);

    handler.handleUri({ path: '/open', query: 'walk=tour.codewalk.json&step=2' });

    expect(openWalkFromUri).toHaveBeenCalledWith('tour.codewalk.json', 2);
  });

  it('解析失敗時不呼叫 provider.openWalkFromUri', () => {
    const openWalkFromUri = vi.fn();
    const handler = createUriHandler({ openWalkFromUri } as unknown as Parameters<
      typeof createUriHandler
    >[0]);

    handler.handleUri({ path: '/other', query: '' });

    expect(openWalkFromUri).not.toHaveBeenCalled();
  });
});
