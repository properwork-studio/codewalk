/**
 * Tool-level failures — the checker itself could not run — as opposed to
 * {@link import('./findings').Finding}s, which describe a problem *in* the
 * walk. Entry points must keep these two apart (design.md decision 5):
 * conflating them would make an agent "fix" a walk that was never checked
 * because the CLI was pointed at the wrong path.
 */
export class SelfCheckError extends Error {
  constructor(
    public readonly reason: 'file-not-found' | 'repo-root-not-found',
    message: string,
  ) {
    super(message);
    this.name = 'SelfCheckError';
  }
}
