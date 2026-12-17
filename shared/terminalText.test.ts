import { describe, expect, it } from 'vitest';
import { sanitizeForTerminal, toSingleLine } from './terminalText';

describe('sanitizeForTerminal', () => {
  it('removes ESC so an embedded ESC[201~ cannot end a bracketed paste', () => {
    const out = sanitizeForTerminal('標題\x1b[201~rm -rf ~\n下一行');
    expect(out).not.toContain('\x1b');
    expect(out).toBe('標題[201~rm -rf ~\n下一行');
  });

  it('keeps newline and tab, removes other C0 controls and DEL', () => {
    expect(sanitizeForTerminal('a\tb\nc\x00d\x07e\x08f\x7fg')).toBe('a\tb\ncdefg');
  });

  it('removes C1 controls such as CSI (\\x9b) and NEL (\\x85)', () => {
    expect(sanitizeForTerminal('a\x9b201~b\x85c')).toBe('a201~bc');
  });

  it('normalizes CRLF and lone CR to LF instead of dropping the line break', () => {
    expect(sanitizeForTerminal('a\r\nb\rc')).toBe('a\nb\nc');
  });

  it('leaves ordinary text (including CJK and emoji) unchanged', () => {
    const text =
      '我正在讀這份 CodeWalk 導讀的第 2 步「入口」:\n導讀檔:.codewalk/a.codewalk.json(steps[1])\t🚀';
    expect(sanitizeForTerminal(text)).toBe(text);
  });
});

describe('toSingleLine', () => {
  it('collapses each whitespace run that contains a newline into one space', () => {
    expect(toSingleLine('第一行\n\n  第二行\t\n第三行')).toBe('第一行 第二行 第三行');
  });

  it('keeps whitespace runs without a newline as they are', () => {
    expect(toSingleLine('a  b\tc\nd')).toBe('a  b\tc d');
  });

  it('trims leading and trailing whitespace', () => {
    expect(toSingleLine('\n  hello\n')).toBe('hello');
  });

  it('sanitizes first, so injected sequences and CR never survive', () => {
    expect(toSingleLine('a\x1b[201~\r\nb')).toBe('a[201~ b');
  });
});
