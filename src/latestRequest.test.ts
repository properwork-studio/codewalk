import { describe, expect, it } from 'vitest';
import { LatestRequest } from './latestRequest';

describe('LatestRequest', () => {
  it('keeps the only request current', () => {
    const isCurrent = new LatestRequest().begin();
    expect(isCurrent()).toBe(true);
  });

  it('drops an earlier request once a newer one begins', () => {
    const requests = new LatestRequest();
    const first = requests.begin();
    const second = requests.begin();
    expect(first()).toBe(false);
    expect(second()).toBe(true);
  });

  it('drops a pending request when something else takes over the screen', () => {
    const requests = new LatestRequest();
    const pending = requests.begin();
    requests.invalidate();
    expect(pending()).toBe(false);
    expect(requests.begin()()).toBe(true);
  });
});
