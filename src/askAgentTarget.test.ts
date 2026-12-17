import { describe, expect, it, vi } from 'vitest';
import {
  askAgentTargetMessage,
  deliverAskAgent,
  resolveAskAgentTarget,
  type AskAgentHost,
  type AskAgentTerminal,
} from './askAgentTarget';

describe('resolveAskAgentTarget', () => {
  it('defaults to chat when nothing is configured', () => {
    expect(resolveAskAgentTarget({})).toEqual({ kind: 'chat' });
  });

  it('treats an unknown or non-string target as chat', () => {
    expect(resolveAskAgentTarget({ target: 'email' })).toEqual({ kind: 'chat' });
    expect(resolveAskAgentTarget({ target: 42 })).toEqual({ kind: 'chat' });
  });

  it('resolves terminal', () => {
    expect(resolveAskAgentTarget({ target: 'terminal' })).toEqual({ kind: 'terminal' });
  });

  it('resolves command with its ID and label', () => {
    expect(
      resolveAskAgentTarget({
        target: 'command',
        commandId: 'workbench.action.focusPanel',
        commandLabel: 'Codex',
      }),
    ).toEqual({ kind: 'command', commandId: 'workbench.action.focusPanel', label: 'Codex' });
  });

  it('keeps command even when the ID is empty, so delivery can report commandNotFound instead of silently using chat', () => {
    expect(resolveAskAgentTarget({ target: 'command' })).toEqual({ kind: 'command', commandId: '' });
    expect(resolveAskAgentTarget({ target: 'command', commandId: '  ', commandLabel: '  ' })).toEqual({
      kind: 'command',
      commandId: '',
    });
  });
});

describe('askAgentTargetMessage', () => {
  it('sends the label as name only for command targets', () => {
    expect(askAgentTargetMessage({ kind: 'chat' })).toEqual({ type: 'askAgentTarget', kind: 'chat' });
    expect(askAgentTargetMessage({ kind: 'terminal' })).toEqual({ type: 'askAgentTarget', kind: 'terminal' });
    expect(askAgentTargetMessage({ kind: 'command', commandId: 'x', label: 'Codex' })).toEqual({
      type: 'askAgentTarget',
      kind: 'command',
      name: 'Codex',
    });
    expect(askAgentTargetMessage({ kind: 'command', commandId: 'x' })).toEqual({
      type: 'askAgentTarget',
      kind: 'command',
    });
  });
});

function fakeTerminal(): AskAgentTerminal & {
  sendText: ReturnType<typeof vi.fn>;
  show: ReturnType<typeof vi.fn>;
} {
  return { sendText: vi.fn(), show: vi.fn() };
}

function fakeHost(overrides: Partial<AskAgentHost> = {}): AskAgentHost & {
  writeClipboard: ReturnType<typeof vi.fn>;
  executeCommand: ReturnType<typeof vi.fn>;
} {
  return {
    writeClipboard: vi.fn(async () => {}),
    openChat: vi.fn(async () => {}),
    activeTerminal: vi.fn(() => undefined),
    commandExists: vi.fn(async () => true),
    executeCommand: vi.fn(async () => {}),
    ...overrides,
  } as never;
}

const PROMPT = '第一行\x1b[201~\n第二行';

describe('deliverAskAgent — clipboard', () => {
  it('copies and reports clipboard, regardless of the configured target', async () => {
    const host = fakeHost();
    expect(await deliverAskAgent('clipboard', { kind: 'terminal' }, PROMPT, host)).toEqual({
      type: 'askAgentResult',
      outcome: 'clipboard',
    });
    expect(host.writeClipboard).toHaveBeenCalledWith(PROMPT);
  });

  it('reports failed when the clipboard write throws', async () => {
    const host = fakeHost({ writeClipboard: vi.fn(async () => Promise.reject(new Error('x'))) });
    expect((await deliverAskAgent('clipboard', { kind: 'chat' }, PROMPT, host)).outcome).toBe('failed');
  });
});

describe('deliverAskAgent — chat', () => {
  it('reports delivered when chat opens, without touching the clipboard', async () => {
    const host = fakeHost();
    expect(await deliverAskAgent('target', { kind: 'chat' }, PROMPT, host)).toEqual({
      type: 'askAgentResult',
      outcome: 'delivered',
    });
    expect(host.openChat).toHaveBeenCalledWith(PROMPT);
    expect(host.writeClipboard).not.toHaveBeenCalled();
  });

  it('falls back to the clipboard with chatUnavailable when chat throws', async () => {
    const host = fakeHost({ openChat: vi.fn(async () => Promise.reject(new Error('no chat'))) });
    expect(await deliverAskAgent('target', { kind: 'chat' }, PROMPT, host)).toEqual({
      type: 'askAgentResult',
      outcome: 'fallback',
      reason: 'chatUnavailable',
    });
    expect(host.writeClipboard).toHaveBeenCalledWith(PROMPT);
  });

  it('reports failed when both chat and the clipboard fail', async () => {
    const host = fakeHost({
      openChat: vi.fn(async () => Promise.reject(new Error('no chat'))),
      writeClipboard: vi.fn(async () => Promise.reject(new Error('x'))),
    });
    expect((await deliverAskAgent('target', { kind: 'chat' }, PROMPT, host)).outcome).toBe('failed');
  });
});

describe('deliverAskAgent — terminal', () => {
  it('falls back to the clipboard with noTerminal when there is no active terminal', async () => {
    const host = fakeHost();
    expect(await deliverAskAgent('target', { kind: 'terminal' }, PROMPT, host)).toEqual({
      type: 'askAgentResult',
      outcome: 'fallback',
      reason: 'noTerminal',
    });
    expect(host.writeClipboard).toHaveBeenCalledWith(PROMPT);
  });

  it('sends a sanitized single line without Enter, then shows the terminal', async () => {
    const terminal = fakeTerminal();
    const host = fakeHost({ activeTerminal: () => terminal });
    expect(await deliverAskAgent('target', { kind: 'terminal' }, PROMPT, host)).toEqual({
      type: 'askAgentResult',
      outcome: 'delivered',
    });
    expect(terminal.sendText).toHaveBeenCalledWith('第一行[201~ 第二行', false);
    expect(terminal.show).toHaveBeenCalledWith(false);
    expect(host.writeClipboard).not.toHaveBeenCalled();
  });

  it('falls back with noTerminal when writing to the terminal throws (e.g. it was just closed)', async () => {
    const terminal = fakeTerminal();
    terminal.sendText.mockImplementation(() => {
      throw new Error('disposed');
    });
    const host = fakeHost({ activeTerminal: () => terminal });
    const result = await deliverAskAgent('target', { kind: 'terminal' }, PROMPT, host);
    expect(result).toMatchObject({ outcome: 'fallback', reason: 'noTerminal' });
    expect(host.writeClipboard).toHaveBeenCalledWith(PROMPT);
  });
});

describe('deliverAskAgent — command', () => {
  const target = { kind: 'command' as const, commandId: 'my.ai.open', label: 'Codex' };

  it('does not run the command when the clipboard write fails', async () => {
    const host = fakeHost({ writeClipboard: vi.fn(async () => Promise.reject(new Error('x'))) });
    expect((await deliverAskAgent('target', target, PROMPT, host)).outcome).toBe('failed');
    expect(host.executeCommand).not.toHaveBeenCalled();
  });

  it('reports commandNotFound when the command does not exist', async () => {
    const host = fakeHost({ commandExists: vi.fn(async () => false) });
    expect(await deliverAskAgent('target', target, PROMPT, host)).toEqual({
      type: 'askAgentResult',
      outcome: 'fallback',
      reason: 'commandNotFound',
      name: 'Codex',
    });
    expect(host.writeClipboard).toHaveBeenCalledWith(PROMPT);
    expect(host.executeCommand).not.toHaveBeenCalled();
  });

  it('reports commandNotFound without looking up an empty command ID', async () => {
    const host = fakeHost();
    const result = await deliverAskAgent('target', { kind: 'command', commandId: '' }, PROMPT, host);
    expect(result).toEqual({ type: 'askAgentResult', outcome: 'fallback', reason: 'commandNotFound' });
    expect(host.commandExists).not.toHaveBeenCalled();
  });

  it('reports commandFailed when the command throws', async () => {
    const host = fakeHost({ executeCommand: vi.fn(async () => Promise.reject(new Error('boom'))) });
    expect(await deliverAskAgent('target', target, PROMPT, host)).toEqual({
      type: 'askAgentResult',
      outcome: 'fallback',
      reason: 'commandFailed',
      name: 'Codex',
    });
  });

  it('copies first, then runs the command with no arguments, and reports commandOpened', async () => {
    const order: string[] = [];
    const host = fakeHost({
      writeClipboard: vi.fn(async () => {
        order.push('clipboard');
      }),
      executeCommand: vi.fn(async () => {
        order.push('execute');
      }),
    });
    expect(await deliverAskAgent('target', target, PROMPT, host)).toEqual({
      type: 'askAgentResult',
      outcome: 'commandOpened',
      name: 'Codex',
    });
    expect(order).toEqual(['clipboard', 'execute']);
    expect(host.executeCommand).toHaveBeenCalledWith('my.ai.open');
  });
});
