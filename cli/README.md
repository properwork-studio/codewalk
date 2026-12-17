# codewalk-check

Self-check a `.codewalk.json` walk before you hand it to a reader.

A walk is a guided tour of a codebase, played back step by step by [CodeWalk](https://github.com/properwork-studio/codewalk) in VS Code, Cursor or JetBrains IDEs. Each step points at a file and a line range, so a walk goes stale silently when the code moves. `codewalk-check` catches that before a reader does.

## Usage

```bash
npx @properworkstudio/codewalk-check .codewalk/my-walk.codewalk.json
```

Check several walks at once:

```bash
npx @properworkstudio/codewalk-check .codewalk/*.codewalk.json
```

Example output:

```text
.codewalk/my-walk.codewalk.json
  [warning] ref-not-head (ref): ref does not match the current HEAD — expected at generation time unless this walk was made ahead of a commit
  0 error(s), 1 warning(s)
```

## What it checks

- The file matches the `.codewalk.json` schema
- Every referenced `file` exists in the repo
- Every `startLine`/`endLine` range fits inside its file
- Every `anchor` still matches the code byte for byte, and if not, how it drifted
- `ref` resolves to a real commit, and whether it is the current HEAD

It does **not** judge whether the narration is accurate. A walk can pass every check and still describe the code wrongly, so read it yourself before shipping.

## Options

| Option         | Effect                                                                                          |
| -------------- | ----------------------------------------------------------------------------------------------- |
| `--json`       | Print a machine-readable JSON result instead of the text report                                 |
| `--strict`     | Treat warnings as failures (exit code 1)                                                        |
| `--root <dir>` | Repo root to resolve referenced files against. Default: the nearest `.git` above each walk file |

## Exit codes

| Code | Meaning                                                                   |
| ---- | ------------------------------------------------------------------------- |
| `0`  | Passed. Warnings may still be listed; they are worth fixing but not fatal |
| `1`  | The walk has problems (or warnings, with `--strict`)                      |
| `2`  | The tool itself could not run, e.g. bad arguments or an unreadable file   |

Scripts and AI agents can tell "the walk is wrong" (1) apart from "the check never ran" (2).

## JSON output

`--json` prints one entry per walk:

```json
[
  {
    "walk": ".codewalk/my-walk.codewalk.json",
    "ok": true,
    "summary": { "errors": 0, "warnings": 1 },
    "findings": [
      {
        "severity": "warning",
        "code": "ref-not-head",
        "path": "ref",
        "message": "ref does not match the current HEAD — expected at generation time unless this walk was made ahead of a commit"
      }
    ]
  }
]
```

## Requirements

Node.js 18 or later, and `git` on the `PATH` for the `ref` checks.

## Links

- [CodeWalk repository](https://github.com/properwork-studio/codewalk): the player and the walk format
- [Writing walks](https://github.com/properwork-studio/codewalk/blob/main/docs/authoring-walks.md): the guide AI agents follow when generating a walk
- [Issues](https://github.com/properwork-studio/codewalk/issues)

## License

MIT
