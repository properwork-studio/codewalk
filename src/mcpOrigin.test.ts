import { describe, expect, it } from 'vitest';
import { isAllowedOrigin } from './mcpOrigin';

describe('isAllowedOrigin', () => {
  it('沒帶 Origin(agent、curl 等非瀏覽器 client)放行', () => {
    expect(isAllowedOrigin(undefined)).toBe(true);
  });

  it('本機來源放行', () => {
    for (const origin of [
      'http://localhost',
      'http://localhost:3000',
      'http://127.0.0.1:8080',
      'http://[::1]:5173',
    ]) {
      expect(isAllowedOrigin(origin), origin).toBe(true);
    }
  });

  it('外部網域、偽裝成 localhost 的網域、null 與無法解析的值都拒絕', () => {
    for (const origin of [
      'https://evil.example',
      'http://localhost.evil.example',
      'null',
      'not a url',
      'http://127.0.0.2',
    ]) {
      expect(isAllowedOrigin(origin), origin).toBe(false);
    }
  });
});
