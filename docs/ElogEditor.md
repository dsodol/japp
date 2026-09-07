# ElogEditor

ElogEditor is a separate japp subapp for editing `.elog` documents. It uses the supplied `lib/antlr-4.13.2-complete.jar` to interpret ANTLR grammars at runtime. No generated Java lexer/parser sources or external ANTLR process are required.

## Opening the editor

Enable `elog_editor.ElogEditorSubapp` in Options → Subapps. Use File → New → ElogEditor document, the **EL** toolbar button, or File → Open in ElogEditor. Double-clicking an `.elog` file in the file browser opens it in ElogEditor while the subapp is enabled. An already-open file activates its existing tab.

The editor provides a light theme, line numbers, syntax colors, bracket matching, syntax details, literal find/replace, undo/redo, and line editing commands. Pinned saved documents restore their file, caret position, and scroll position through japp's frame persistence. Unsaved buffer contents are not persisted across a restart; closing a dirty document, exiting, or disabling the subapp prompts to save, discard, or cancel.

## Updating the grammar

The default grammar directory is `data/elog`, relative to the application's working directory. Change it in Options → ElogEditor if necessary. That directory contains:

- `ElogLexer.g4`: a separate ANTLR4 lexer grammar defining tokens and comments.
- `ElogParser.g4`: a separate ANTLR4 parser grammar with `options { tokenVocab=ElogLexer; }` and a `document` entry rule.

Save changes to either file. With automatic reload enabled, ElogEditor checks their contents every two seconds, builds replacement interpreter definitions in its background worker, and reanalyzes open documents. File → Reload Elog grammar forces another attempt. A failed update preserves the last successfully loaded grammar. The status line and Syntax details expose the error. If the initial grammar cannot load, ordinary text editing remains available.

Keep both files self-contained and declarative: ANTLR grammar imports, embedded target-language actions, and semantic predicates are rejected. Standard lexer commands such as `channel(HIDDEN)` are supported. Keep comments on the hidden channel instead of skipping them so the editor can color them. Keep whitespace token names beginning with `WHITESPACE`.

Colors use symbolic token-name prefixes, so additional tokens can join an existing category without changing Java:

| Token prefix | Appearance |
| --- | --- |
| `KEYWORD_` | Bold keyword color |
| `PREDICATE_` | Predicate/name color |
| `COMMENT_` | Comment color |
| `STRING_` | String/name-literal color |
| `NUMBER_` | Number color |
| `OP_`, `PACKAGE_` | Operator color |
| `BRACKET_` | Bracket color |
| `ERROR_` | Error color and underline |
| Other names | Default text color |

Bracket tokens should have paired names such as `BRACKET_PAREN_OPEN` and `BRACKET_PAREN_CLOSE`. Parser rule intervals support Extend selection. ANTLR's code-point positions are converted to SWT's UTF-16 offsets, including supplementary Unicode characters.

The supplied lexer covers the current Omega examples: Unicode upper/lowercase names, generated names with leading underscores, `$` keywords, quoted literals, the three comment forms, operators, package root `◆`, and the five bracket pairs. Block comments are non-nesting; unfinished block comments remain colored to EOF, and unfinished quoted literals recover at the next line.

The initial parser checks sentence and scope structure. It intentionally accepts general term sequences and an unfinished final sentence, allowing documents to be edited while Omega evolves. It does not resolve declarations, types, operator precedence, normalization, or inference. Those require the future Omega engine and a more specific language grammar. String escapes are recognized lexically; this editor does not assign them semantic values.

## Keyboard commands

Commands follow the default IntelliJ IDEA Windows keymap for the supported editing operations. Other navigation keys retain SWT's standard text behavior.

| Shortcut | Action |
| --- | --- |
| Ctrl+S | Save all open Elog documents |
| Ctrl+Z / Ctrl+Shift+Z | Undo / redo |
| Ctrl+X / Ctrl+C / Ctrl+V | Cut / copy / paste; cut and copy use the current line when nothing is selected |
| Ctrl+A | Select all |
| Ctrl+D | Duplicate line or selection |
| Ctrl+Y | Delete line |
| Alt+Shift+Up / Down | Move selected lines |
| Tab / Shift+Tab | Indent / unindent |
| Ctrl+/ / Ctrl+Shift+/ | Toggle line / block comment |
| Ctrl+Shift+J | Join lines |
| Enter | New line with indentation |
| Shift+Enter | New line below |
| Ctrl+Alt+Enter | New line above |
| Ctrl+W / Ctrl+Shift+W | Extend / shrink selection |
| Ctrl+F / Ctrl+R | Find / replace |
| F3 / Shift+F3 | Find next / previous |
| Ctrl+G | Go to line, optionally `line:column` |
| Ctrl+Shift+M | Go to matching bracket |
| Alt+Left / Right | Previous / next Elog editor tab in the same panel |
| Ctrl+F4 | Close the document |
| Escape in the find bar | Close the find bar |

Search is literal and offers Match case, Replace, and Replace all. This version does not include multiple carets, code completion, folding, or a language formatter.

## Files and settings

UTF-8 files (with or without BOM) and UTF-16 files with a BOM retain their encoding, BOM, and existing line endings. New documents use UTF-8 without BOM and CRLF. Inserted lines use the opened document's first line delimiter. Invalid encoded input is reported instead of silently replaced.

Saves write a sibling temporary file and replace the destination, requesting an atomic move where supported. A save failure keeps the buffer dirty. External file changes are checked while a document is visible and again before saving; overwriting an externally changed document requires confirmation. Reload file reads the new contents after confirming any unsaved changes.

Grammar directory, automatic reload, indentation width, font, colors, search case preference, and last directory are stored in `ElogEditor.json` inside japp's active configuration directory.

## Developer verification

Compile through the japp MCP `compile` tool with `mode=ds_build`. The headless utility is `src/main/java/com/sodol/japp/cli_util_apps/test/ElogEditorChecks.java`. It checks interpreted grammar loading and replacement, invalid grammar rejection, Unicode offsets, the current Omega system library, byte-preserving saves, external modifications, and failed saves. It creates temporary fixtures and a dated report under `test_reports/`.

The repository's `CLAUDE.md` requires permission before running tests or applications. Headless checks do not exercise SWT event ordering or keyboard behavior; those require a separate interactive editor check.
