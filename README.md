# CodeWalk

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

**Install:** [VS Code Marketplace](https://marketplace.visualstudio.com/items?itemName=properworkstudio.codewalk-reader) · [Open VSX](https://open-vsx.org/extension/properworkstudio/codewalk-reader) (Cursor, Windsurf, VSCodium)

English | [繁體中文](README.zh-TW.md)

> **Note:** The extension UI follows your VS Code display language (Traditional Chinese or English). Walk content (narration, quiz questions, etc.) is written by each walk's author and is shown as-is, unaffected by this setting.

The fastest way to actually understand someone else's code is to have a mentor sit next to you and walk you through it. CodeWalk brings that experience into the VS Code side panel.

CodeWalk reads a walkthrough file from your repo and guides you through it step by step: jumping to and highlighting the right lines, adding narration and glossary terms, and finishing with a quiz to check you actually understood it.

Useful for onboarding, picking up an unfamiliar module, sanity-checking a pile of AI-generated files, or getting a reviewer up to speed on a large diff before they review it.

![Demo: CodeWalk stepping through a six-step walk — the editor jumps to each file, a glossary term expands, and the walk ends in a quiz](docs/images/demo.gif)

![The CodeWalk panel stopped at step 3 — the left side shows the step's narration, terms, and a code snippet, while the editor on the right has jumped to shared/schema.ts with the matching line range selected](docs/images/panel-walking-en.png)

## Quick Start

**1. Install**

Search for `CodeWalk` in the VS Code Extensions panel. After installing, a path icon appears in the Activity Bar.

**Using a JetBrains IDE?** IntelliJ IDEA, PyCharm and other JetBrains IDEs 2024.2 or later are supported too. For now it ships as a zip while the Marketplace review is pending: open Settings → Plugins → ⚙️ → **Install Plugin from Disk…**, pick `codewalk-<version>.zip` from [GitHub Releases](https://github.com/properwork-studio/codewalk/releases/tag/jetbrains-v0.1.1), and restart the IDE — a `CodeWalk` tool window appears on the right. Once it is on the Marketplace, existing installs pick up updates automatically. Reading progress is remembered there too, and the **Self-check this walk** action (Find Action) lists a walk's problems in a `CodeWalk Self-Check` tool window at the bottom. The read-only MCP server works there too (see [Working with agents](#working-with-agents)). Walks can be opened from a terminal there too (see [Working with agents](#working-with-agents)). Asking AI about a selection works there too: it goes to the clipboard by default, and you can send it to the terminal or an AI plugin instead (see [Working with agents](#working-with-agents)).

**2. Prepare a walk**

Create a `.codewalk/` folder at your repo root and add a `*.codewalk.json` file ([format below](#codewalkjson-format)).

`.codewalk/` at the repo root is the recommended place, but not the only one: subfolders such as `.codewalk/onboarding/` work, and so do subprojects such as `packages/foo/.codewalk/`. The panel groups walks by folder. See [Where walks are found](#where-walks-are-found) for the exact rules.

Don't want to write JSON by hand? [**Authoring walks**](docs/authoring-walks.md) has a prompt you can hand to any AI assistant — it covers three scopes: the whole codebase, the current git diff, or an area you name.

> CodeWalk is a player only — **it does not generate walks for you**. Write the file however you like: by hand, with an AI, or with any tool — as long as it matches the format.

**3. Start walking**

Click the path icon in the Activity Bar, or run the `CodeWalk: Open Walk` command, then pick a walk to begin.

| Key | Action |
| --- | --- |
| `→` / `↓` | Next step |
| `←` / `↑` | Previous step |
| `Home` | Reveal this step's code location |
| `Esc` | Back to walk list |

In the walk list, with a folder or walk focused: `↑` / `↓` move between items, `→` / `←` expand and collapse folders, `Enter` opens a walk.

Keyboard shortcuts only work while the CodeWalk panel has focus — click anywhere in the panel to focus it.

## Features

- **Step-by-step walkthrough** — each step automatically opens the file, selects, and scrolls to the right line range. Focus stays on the panel, so your hands never leave the arrow keys
- **Glossary terms** — authors can annotate any step with terms; click to expand the explanation without cluttering the layout
- **Six kinds of supporting content** — tips, common misconceptions, todos, external references, code snippets, and diffs. Details in [Six Kinds of Supporting Content](#six-kinds-of-supporting-content) below
- **Syntax highlighting matches your theme** — powered by Shiki, colors come straight from your current VS Code theme. Supports 23 languages — see [Supported Languages](#supported-languages) below
- **Quiz mode** — take a quiz after finishing the walk to check whether you actually understood it. Every option explains why it's right or wrong, and a failing score suggests rereading the walk or retaking the quiz
- **Staleness detection** — a walk describes the code as it was at some point in time, and as the project keeps moving, it will eventually drift out of sync. CodeWalk checks each step: if the code merely shifted, it follows along automatically; if the content actually changed, it flags the step as stale and includes a one-click-copy way to regenerate the walk
- **Resume where you left off** — close and reopen your editor, and the walk list still shows your last position
- **Built for reading alongside an agent** — select text in the panel to send it, with the step's context attached, to your editor's chat or your clipboard; walks can be opened by URI; and a read-only local MCP server lets an agent ask where you are. See [Working with agents](#working-with-agents)

## Working with agents

CodeWalk assumes you're reading code with an AI agent nearby, and wires the two together in three directions.

**Ask about what you're reading.** Select any text in the panel — narration or code — and two buttons appear. One opens your editor's chat with a prompt already filled in, but not sent, so you can edit it first. The other copies the same prompt for a terminal agent. Either way the prompt carries your selection plus the current step's title, narration, and `file:line`, so you never have to re-explain where you are. If your editor has no chat command — older Cursor builds, for instance — it falls back to the clipboard.

**Choose where the prompt goes.** The first button sends to your *send target*, set with `codewalk.askAgent.target` in VS Code settings; the button label follows it. Whatever the target, the prompt is only filled in — nothing presses Enter for you.

| `codewalk.askAgent.target` | Button | What happens |
|---|---|---|
| `chat` (default) | Send to Chat | Fills the editor's built-in chat input, as described above. |
| `terminal` | Send to terminal | Types the prompt into the active terminal tab — handy when Claude Code or Codex is running there. VS Code can't tell whether the program in the terminal accepts a multi-line paste safely, so line breaks become spaces and the prompt arrives as one line. Control characters (such as escape sequences hidden in a walk title) are stripped first. With no terminal open, it copies to the clipboard and says so. |
| `command` | Send to *label* | Copies the prompt, then runs the command in `codewalk.askAgent.commandId` (with no arguments) so you can paste into whatever it opens. A missing or failing command falls back to the clipboard with the reason shown. |

For an AI extension that has its own panel, find the command that opens it in **Preferences: Open Keyboard Shortcuts** (right-click → **Copy Command ID**), then:

```jsonc
// settings.json
"codewalk.askAgent.target": "command",
"codewalk.askAgent.commandId": "workbench.action.chat.open",
"codewalk.askAgent.commandLabel": "Chat" // button reads "Send to Chat"; leave empty for "Send to command"
```

In a JetBrains IDE, set the send target in **Settings → Tools → CodeWalk**; it applies to every project window. The default is the clipboard, and the first time you use it CodeWalk shows a one-time notification linking to that page. The other choices:

- **Terminal**: types the prompt into the selected Terminal tab. In the classic terminal, a multi-line prompt is pasted as one block if the program there accepts bracketed paste (zsh, bash 5.1+, fish, most AI CLIs). If the program doesn't, nothing is typed and the prompt is copied instead. In the newer terminal of 2025.x, line breaks become spaces, as in VS Code. Pasting into the classic terminal goes through the clipboard, so it replaces what you had copied.
- **An AI plugin**: GitHub Copilot, Claude Code, JetBrains AI Assistant and Junie appear in the list when installed. CodeWalk copies the prompt and opens that plugin's chat (Claude Code: starts `claude` in the terminal) so you can paste.
- **An action**: copies the prompt, then runs any other IDE action so you can paste. Enter its action ID under **Custom action ID**; the button uses the action's own name. A missing or disabled action falls back to the clipboard with the reason shown.

**Open a walk by URI.** Whatever produced a walk can open it for you:

```bash
code --open-url "vscode://properworkstudio.codewalk-reader/open?walk=.codewalk/2026-01-30-auth-flow.codewalk.json&step=3"
```

`walk` is repo-relative; `step` is an optional 0-based index. On Cursor, swap both halves: `cursor --open-url` and a `cursor://` scheme. The panel opens even if it hasn't been opened yet this session.

In a JetBrains IDE, the IDE's built-in server takes the same parameters, plus an optional `project` (absolute repo root) for when several projects are open:

```bash
curl "http://127.0.0.1:63342/api/codewalk/open?walk=.codewalk/2026-01-30-auth-flow.codewalk.json&step=3"
```

It prints `ok`, or the reason the walk didn't open. With the JetBrains Toolbox App installed, `jetbrains://idea/codewalk/open?…` works too. If several JetBrains IDEs are running at once, only the first listens on 63342; the rest use 63343 and up. See [Authoring walks](docs/authoring-walks.md#once-its-generated) for details.

**Let an agent see where you are.** With a workspace open, CodeWalk runs a local read-only MCP server (Streamable HTTP on `127.0.0.1`) and records its port in `{tmpdir}/codewalk-mcp/{first 16 hex chars of sha256(workspace path)}.json` as `{"port": …, "pid": …}`. The workspace path is hashed without a trailing separator; on Windows it uses backslashes and a lowercase drive letter (`c:\repo`). VS Code and JetBrains IDEs write the same file in the same place, so an agent needs one setup for both. Point an agent at that port and it gets three tools:

| Tool | Returns |
| --- | --- |
| `codewalk_current_step` | The walk you're on, the step's index and title, its `file` and effective line range, and whether the anchor still matches |
| `codewalk_list_walks` | Every playable walk in the workspace, with paths and titles |
| `codewalk_check_walk` | Self-check results for one walk (`walk`: repo-relative path), in the same shape as the CLI's `--json` output |

All three are read-only — an agent can see your position, not move it. If the same workspace is open in two windows, only one of them serves; the other says so rather than silently taking over. This also holds across editors: when the same repo is open in both VS Code and a JetBrains IDE, whichever started first serves, and the agent sees that editor's reading position.

## Using it for code review

A walk committed onto a PR branch hands the reviewer a guided path through the diff instead of a wall of changed files.

1. Before opening the PR, generate a walk for the branch's diff — [Authoring walks](docs/authoring-walks.md) has a `git-diff` scope for exactly this
2. Commit `.codewalk/<date>-<topic>.codewalk.json` onto the PR branch
3. Say so in the PR description: *"walk through this with CodeWalk first"*
4. The reviewer checks out the branch, opens the panel, and arrow-keys through the change with your narration alongside it

Take your own quiz before you send it out: if you can't pass it, the change probably isn't ready for review. For the reviewer it stays optional — review is about going faster, and a mandatory quiz works against that.

## `.codewalk.json` format

Type definitions live in [`shared/schema.ts`](shared/schema.ts). Minimal example:

```json
{
  "title": "Example walk",
  "ref": "<pinned commit sha>",
  "steps": [
    {
      "title": "Entry point",
      "file": "src/index.ts",
      "startLine": 1,
      "endLine": 1,
      "narration": "This is where the program starts.",
      "terms": [{ "term": "entry point", "explanation": "Where the program begins executing" }]
    }
  ],
  "quiz": [
    {
      "question": "...",
      "options": ["A", "B"],
      "correctIndex": 0,
      "optionExplanations": ["Why A is wrong", "Why B is right"]
    }
  ]
}
```

### Key fields

| Field | Description |
| --- | --- |
| `ref` | The commit sha the walk was generated against |
| `steps[].anchor` | Optional but **strongly recommended**: the verbatim original code at those lines. Without it, staleness detection isn't possible — CodeWalk can only fall back to a rough comparison against `ref` |
| `quiz` | At least 1 question. Each can include `optionExplanations`, which must be the same length as `options` |
| `passThreshold` | Number of correct answers needed to pass. Defaults to a simple majority of the question count (e.g. 5 questions defaults to a pass threshold of 3) |
| `regenerateHint` | How to regenerate this walk. When staleness is detected, the panel shows a copy button for it |
| `steps[].items` | The step's array of supporting content items — see [Six Kinds of Supporting Content](#six-kinds-of-supporting-content) below |

### Six kinds of supporting content

Each element of the `steps[].items` array is distinguished by its `kind` field, and a single step can freely mix multiple kinds:

| kind | Name | Description |
| --- | --- | --- |
| `tip` | Tip | A block of supplementary text — useful for extra context or suggestions |
| `pitfall` | Common misconception | A "misconception" and "reality" pair that calls out a common misreading of the code |
| `todo` | Todo | Reminds the reader of a follow-up action, e.g. "remember to add a matching test" |
| `reference` | External reference | A label + URL linking out to external docs or resources |
| `snippet` | Code snippet | Quotes another piece of code (the file and line range can differ from the step's main range), with the same syntax highlighting and staleness detection |
| `diff` | Diff | Shows a before/after diff for a piece of code |

### Supported languages

Syntax highlighting for `snippet` and `diff` is determined by file extension. Currently supported (23 languages):

- TypeScript
- JavaScript
- JSON
- Python
- Go
- Rust
- Java
- Kotlin
- Groovy
- Scala
- Dart
- Swift
- C#
- C
- C++
- PHP
- Ruby
- SQL
- CSS
- HTML
- Markdown
- Bash
- YAML

For extensions outside this list, CodeWalk shows the content as plain text rather than guessing a language.

### Markdown support

Narration-style fields (like `narration`) accept a **closed subset of markdown** — to keep walks readable without ever letting formatting overshadow the code itself. Six syntax forms are supported:

- **Inline code**: `` `code` ``
- **Bold**: `**text**`
- **Links**: `[text](https://...)` — only http/https take effect; other URLs are shown as literal text and aren't clickable
- **Unordered lists**: `- item` (nested indentation supported)
- **Ordered lists**: `1. item`
- **Level-2 subheadings**: `## Heading` (depth 2 only; `#` and below `###` aren't supported)

Anything else (tables, images, blockquotes, code blocks, headings other than `#`/`###` and below, raw HTML, etc.) is shown **as literal plain text** rather than breaking the walk. Short fields like titles, options, and term names only support the first three forms (inline code, bold, links) — lists and subheadings don't take effect there either.

Which fields belong to which tier is documented in the JSDoc for each field in [`shared/schema.ts`](shared/schema.ts).

## Commands and shortcuts

The arrow keys, `Home`, and `Esc` inside the panel are handled by the webview itself, **not VS Code keybindings** — you won't find them in `keybindings.json`, and they don't need a `when` clause; they just work while the panel has focus.

The four commands below are real VS Code commands — searchable in the command palette and bindable to your own shortcuts:

| Command ID | Title | Purpose |
| --- | --- | --- |
| `codewalk.openWalk` | CodeWalk: Open Walk | Open (or focus) the side panel |
| `codewalk.nextStep` | CodeWalk: Next Step | Advance one step, even without panel focus |
| `codewalk.prevStep` | CodeWalk: Previous Step | Go back one step, even without panel focus |
| `codewalk.revealCurrentStep` | CodeWalk: Reveal Current Step | Jump back to the current step's code location |

`nextStep` / `prevStep` exist for when you're mid-edit in the editor and want to move to the next step without moving focus back to the panel. Bind them to a shortcut and go.

In `keybindings.json`:

```json
{ "key": "ctrl+alt+right", "command": "codewalk.nextStep" },
{ "key": "ctrl+alt+left",  "command": "codewalk.prevStep" }
```

CodeWalk currently has no settings (`contributes.configuration` is empty) — colors follow your editor theme, and everything else is driven by the walk file itself.

## Where walks are found

CodeWalk lists every file ending in `.codewalk.json` in the workspace, except inside these folders:

- `node_modules`, `dist`, `build`, `out`, `target`
- folders whose name starts with `.` (such as `.git` or `.github`), other than `.codewalk`

Nothing inside a `.codewalk/` folder is skipped, so `.codewalk/build/` is fine as a topic folder. Symbolic links to folders are not followed, except when the root `.codewalk` is itself a link.

**Known limitation**: file paths in a walk are always relative to the folder you opened, not to the walk file. A walk written with only `packages/foo` open is listed when you open the whole monorepo, but its steps can't jump to their files.

## FAQ

**The panel says "No walks found"**
Make sure the workspace contains a file ending in `.codewalk.json`, and that it isn't in a skipped folder (see [Where walks are found](#where-walks-are-found)).

**A "line numbers may have drifted" warning appears**
The current HEAD differs from the walk's pinned `ref`. If the walk includes `anchor`, CodeWalk falls back to a more accurate step-by-step comparison instead, and this warning won't appear.

**A step is marked "no longer matches the current code"**
That code genuinely changed. The panel shows the content as it was when generated so you can compare, with a button to open the current file. When this happens, regenerate the walk rather than manually fixing line numbers — a walk is meant to be disposable; let it be regenerated to match the latest code instead of patching it by hand.

**A snippet has no syntax highlighting**
The file's extension isn't among the 23 supported languages.

## Development

```bash
pnpm install
pnpm watch        # compile in watch mode
pnpm test         # Vitest unit tests
pnpm typecheck    # tsc --noEmit
pnpm format       # Prettier, whole project
pnpm package      # bundle into codewalk.vsix
```

Press `F5` in VS Code to launch the Extension Development Host for debugging.

Installing the VSIX locally:

```bash
pnpm package
code --install-extension codewalk.vsix
```

### JetBrains version

Requires JDK 17+ and pnpm. Gradle runs `pnpm build` first and bundles the webview into the plugin:

```bash
cd jetbrains
./gradlew runIde        # launch a sandbox IDE with CodeWalk installed
./gradlew test          # Kotlin tests (including the conformance fixtures shared with the VS Code version)
./gradlew buildPlugin   # produces build/distributions/codewalk-<version>.zip
```

## About this project

CodeWalk is currently maintained by one person, not a commercial product.

**Reporting issues** — [issues](https://github.com/properwork-studio/codewalk/issues) are welcome. I'll do my best to address them, but can't promise a response time.

**Contributing** — please [open an issue](https://github.com/properwork-studio/codewalk/issues/new) to discuss direction before sending a PR. This repo manages its behavior spec with [OpenSpec](https://github.com/Fission-AI/OpenSpec); changes that haven't been discussed first are likely to conflict with the existing spec and be hard to merge.

**Support** — if CodeWalk saved you some time, you can [buy me a coffee](https://ko-fi.com/properworkstudio). Entirely optional, and it doesn't buy priority support — the note above still applies.

## License

[MIT](LICENSE)
