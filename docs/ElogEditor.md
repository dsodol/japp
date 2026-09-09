# ElogEditor

ElogEditor is a separate japp subapp for editing `.elog` documents. It uses the supplied `lib/antlr-4.13.2-complete.jar` to interpret ANTLR grammars at runtime. No generated Java lexer/parser sources or external ANTLR process are required.

## Opening the editor

Enable `elog_editor.ElogEditorSubapp` in Options → Subapps. Use File → New → ElogEditor document, the **EL** toolbar button, or File → Open in ElogEditor. Double-clicking an `.elog` file in the file browser opens it in ElogEditor while the subapp is enabled. An already-open file activates its existing tab.

Each document has a `SectionedBar3` toolbar, matching the other japp editor frames, with Save, Save as, Reload, Undo, Redo, Find, Replace, and Syntax controls. Save, Reload, Undo, and Redo availability follows the document state. The toolbar uses the application's font setting; document text and line numbers use ElogEditor's editor font.

The editor provides a light theme, line numbers, syntax colors, bracket matching, syntax details, literal find/replace, undo/redo, and line editing commands. Pinned saved documents restore their file, caret position, and scroll position through japp's frame persistence. Unsaved buffer contents are not persisted across a restart; closing a dirty document, exiting, or disabling the subapp prompts to save, discard, or cancel.

Right-click in the editor and use **Ligatures** to turn the selected font's ligatures on or off. This controls visual joining of character sequences such as `=>`. The setting defaults to off, applies immediately to all ElogEditor tabs, and is saved with the editor preferences. It is also available in MCP mode and does not change document text.

## Source view

The **Source** toolbar button shows a read-only source pane beside the editor and fills it with the current document, including unsaved edits. **Refresh Source** takes a new snapshot directly from the editor and positions the source caret at the editor's caret. The snapshot stays unchanged while you type, so use Refresh Source to inspect later changes.

The source pane supports selection, Copy, and Select all. Ctrl+F opens its own literal, case-insensitive find bar; Enter or F3 finds the next match, Shift+Enter or Shift+F3 finds the previous match, and Escape closes the bar. Searching and selecting source text do not move the editing caret. The source pane remains read-only in both ordinary editing and MCP mode.

Drag the divider to resize the panes. Source visibility and the split width are saved with each saved document and restored when it is reopened.

## Projects and code assistance

Use the **Projects** toolbar button or File → New → **Elog projects**. Each project has a name, one or more **Source directories**, and an optional syslib directory. Use **Add directory…** to add source directories and **Remove selected** to remove entries from the list. **Save project** adds or updates the registration; **Remove project** removes only the registration. Closing the management frame leaves indexing and assistance active.

Opening an `.elog` file under any of a project's source directories automatically associates it with that project. Assistance combines files across all of its directories and their subdirectories, together with the shared syslib. The most specific matching source directory across all projects determines file ownership, so a nested directory registered to another project is excluded. A more deeply registered directory can belong to the original project again. The same source directory cannot be assigned to two projects.

All source directories and the configured syslib are scanned recursively for `.elog` files, with overlapping paths included once. Project registrations are stored in `ElogProjects.json` inside the application's configuration directory. Existing single-directory registrations load as one-entry directory lists and are written in the new format when projects are saved.

The index updates in the background, including for closed files. Open tabs contribute their current unsaved text. Closing a tab restores its disk contents to the index; Save as changes its project association. **Reindex** forces a complete re-read. The project table and editor status line show indexing progress and errors. A file outside registered projects uses its own source for assistance. A syslib file opened directly uses library context; navigating into syslib from a project preserves that project's context for the tab.

- **Ctrl+Space** requests completion. Suggestions also appear after a dot or two identifier characters. Enter, Tab, or a click accepts the selected suggestion; Escape dismisses it. Suggestions show their kind and source file. Text changes only when a suggestion is accepted.
- **Ctrl+B** or Ctrl+click goes to a declaration. Multiple matches appear in a chooser.
- Hovering over a name, or **Ctrl+Q**, shows its declaration, preceding line comments, and source location.
- **Alt+F7** lists references across the current project and syslib. Select a result to open its location.
- These commands are also available in the context menu. MCP mode allows information and navigation; completion insertion remains disabled.

Assistance respects package names, local shadowing, declaration order in ordered scopes, forward declarations in unordered scopes, and the namespace transparency of envelopes. It indexes explicit predicates, objects, fields, functions, macros, and enaming members. Member lookup follows declared descriptions and straightforward positive unary predicate relationships, including field chains. It tolerates unfinished sentences and blocks.

This is source-level assistance: it does not execute Elog, expand arbitrary macros, or perform the complete Omega inference process. Generic predicate parameters and more complex inferred relationships may therefore have no resolved members. Unresolved names are not reported as semantic errors. The implementation is entirely within japp and has no code dependencies on the Elog or Astra projects.

## MCP collaboration

Run ElogEditor in the same application as HeadlessRider, Claude Code UI, or Codex UI. The toolbar's session chooser lists open chats from all enabled providers, including a short session id to distinguish equal titles. Save the document, select its collaboration session, then check **MCP mode**. The checkbox remains unavailable while the document is unsaved or dirty, or no available session is selected.

MCP mode makes the document read-only, including editing shortcuts, clipboard mutations, undo/redo, snippets, Replace, and Save as. Find, copy, navigation, and syntax colors remain available. External changes reload every two seconds even in background tabs. Invalid or temporarily missing files keep the last good buffer and show an error in the status line; polling retries automatically. Reloads clear undo history and the MCP row marker.

The file's selected session and MCP mode are saved immediately under `ElogEditorFiles/<document-id>.json` in the application's configuration directory. A closed or unavailable session remains selected by identity; another chat is never substituted automatically. The file stays read-only until MCP mode is turned off. Changing session or turning MCP mode off clears the marker. Switching modes first reads the current file, and keeps the existing mode if that read fails.

While ordinary user editing is enabled, ElogEditor uses the same in-process file protection as TinyMCE. MCP mode releases its protection so the existing MCP file tools can write the file, subject to their sandbox roots.

### Guided reading tools

HeadlessRider and Codex UI register two tools on each chat's MCP context. Currently ElogEditor supports guided reading.

Call `guided_reading_list_editors` with `{}` to enumerate eligible editors. It returns only open documents with MCP mode enabled, the calling live session selected, and paths accessible within that session's file sandbox. Background tabs are included. Each entry contains `path`, `title`, `editorType`, `lineCount`, `highlightedRow` (1-based or null), and `visible`. With no eligible documents, it returns `{"editors":[]}`.

Enumeration is read-only: it does not reload files, change markers, activate tabs, or move the caret. Row counts describe the current editor buffers. Use a returned path with `guided_reading_highlight_row`:

```json
{"path":"C:/path/to/integer.elog","row":42,"reveal":true}
```

- `path` must name an already-open document and be accessible in the caller's file sandbox.
- `row` is a required 1-based integer. Use `"row":null` to clear the marker.
- A successful response includes `path`, `row`, `lineCount`, `rowText`, and `revealed`. `rowText` is the exact text of the highlighted row in the synchronized editor buffer, preserving whitespace and excluding the line ending. An empty row returns `""`; clearing the marker returns `null`. Text and row count are captured together when applying the highlight, including when `reveal` is false.
- `reveal` defaults to true: show the editor and scroll the row into view. False leaves tab visibility and scrolling unchanged.
- Only the selected chat can apply or clear a marker, and MCP mode must be enabled. The caller's identity comes from the server context, not from tool arguments.
- The tool synchronizes external changes before validating the row, then paints a pale full-row background, including the line-number gutter. Caret, selection, and syntax foreground colors are preserved. Only one row is highlighted per file.
- Invalid rows, closed files, disabled MCP mode, unavailable sessions, and session mismatches return explicit errors. Text changes clear the marker.

The new tool registration becomes available after rebuilding and restarting the hosting application/MCP sessions.

## Updating the grammar

Choose the **Lexer file** and **Parser file** in the Elog projects frame, then use **Apply grammar files**. They are also available as Lexer Grammar File and Parser Grammar File in Options → ElogEditor. Each setting names one file; the files may have different names and reside in different directories. Relative paths are resolved against the application's working directory.

New settings use the grammar files supplied in japp's `data/elog`. Existing grammar-directory settings migrate to two explicit file paths. Migration also recognizes the move from `elog_dropbox` to its `omega` subdirectory when the old files are absent and both relocated files exist.

The lexer file must contain a lexer grammar. The parser file must contain a parser grammar whose `tokenVocab` names that lexer grammar and which has a `document` entry rule.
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

The 2026-09-07 notation includes `$local _a;`, `$peers radix:Integer, maxDigit:Integer;`, and anonymous values such as `AxiomaticInteger.Two()`. These use the existing keyword, name, punctuation, and call syntax; no additional lexer tokens are needed. The current notation document no longer contains the earlier `$alias` section, but `omega/syslib/radix_int.elog` still uses `$alias`; the editor continues to accept it.

The editor grammar checks sentence and scope structure. It accepts general term sequences and an unfinished final sentence, allowing documents to be edited while Omega evolves. The separate source index described above provides declaration and member lookup. Operator precedence, normalization, and complete semantic inference belong to an interpreter. String escapes are recognized lexically; this editor does not assign them semantic values.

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
| Ctrl+Space | Complete code |
| Ctrl+B / Ctrl+click | Go to definition |
| Ctrl+Q | Quick information |
| Alt+F7 | Find usages |
| Ctrl+Shift+M | Go to matching bracket |
| Alt+Left / Right | Previous / next Elog editor tab in the same panel |
| Ctrl+F4 | Close the document |
| Escape in the find bar | Close the find bar |

Search is literal and offers Match case, Replace, and Replace all. This version does not include multiple carets, folding, or a language formatter.

## Files and settings

UTF-8 files (with or without BOM) and UTF-16 files with a BOM retain their encoding, BOM, and existing line endings. New documents use UTF-8 without BOM and CRLF. Inserted lines use the opened document's first line delimiter. Invalid encoded input is reported instead of silently replaced.

Saves write a sibling temporary file and replace the destination, requesting an atomic move where supported. A save failure keeps the buffer dirty. External file changes are checked while a document is visible and again before saving; overwriting an externally changed document requires confirmation. Reload file reads the new contents after confirming any unsaved changes.

Lexer and parser grammar file paths, automatic reload, indentation width, font, colors, ligatures, search case preference, and last directory are stored in `ElogEditor.json` inside japp's active configuration directory. Project registrations are stored separately in `ElogProjects.json`.

## Developer verification

`com.sodol.japp.cli_util_apps.test.ElogAssistanceChecks` contains headless checks for custom grammar file paths, completion and navigation, scope boundaries, package names, unsaved buffers, multiple source directories, overlapping and nested project directories, shared syslib, external changes, and configuration migration and persistence. It uses japp's bundled grammars and temporary source fixtures, opens no windows, and writes a dated report under `test_reports/`. Running it requires the permission specified in `CLAUDE.md`.

Compile through the japp MCP `compile` tool with `mode=ds_build`. The headless utility is `src/main/java/com/sodol/japp/cli_util_apps/test/ElogEditorChecks.java`. It checks interpreted grammar loading and replacement, invalid grammar rejection, Unicode offsets, the current Omega system library, byte-preserving saves, external modifications, and failed saves. It creates temporary fixtures and a dated report under `test_reports/`.

The repository's `CLAUDE.md` requires permission before running tests or applications. Headless checks do not exercise SWT event ordering or keyboard behavior; those require a separate interactive editor check.

After approval, check collaboration in a separate application instance with temporary files:

1. Open a saved file and two chat sessions. Confirm MCP mode is unavailable until a session is selected, and unavailable while the buffer is dirty.
2. Enable MCP mode. Try typing, Cut/Paste, Ctrl+D, Ctrl+Y, comments, indentation, Undo/Redo, Replace/Replace all, snippets, and Save as. Confirm document bytes and text remain unchanged while Find, copy, selection, and navigation work.
3. Call `guided_reading_list_editors` from both sessions. Confirm each sees only its assigned MCP-mode editors within its sandbox, including background tabs, and receives an empty list when none qualify. Confirm metadata matches each buffer and enumeration leaves focus, selection, scroll, and marker unchanged. Call `guided_reading_highlight_row` through the selected session's MCP context using a returned path. Check first/last/empty rows, replacement of a marker, `row:null`, and `reveal:false`. Check the background and gutter while syntax colors, caret, and selection remain intact.
4. Reject calls from the other session, with mode off, with an unopened file, outside sandbox roots, with missing/fractional/zero/out-of-range rows, or after the selected session closes.
5. Modify the temporary file externally, including in a background tab. Confirm automatic reload and marker clearing, immediate reload before a highlight call, and no Undo of external changes. Temporarily remove the file or write invalid UTF-8; confirm the last good buffer survives and polling recovers after restoration.
6. Switch sessions and modes; close and reopen the document, then restart the test instance. Confirm per-file settings restore, unavailable sessions do not retarget, and user-mode MCP file protection is released on mode change and close.
7. Change app and editor font sizes and resize the editor panel. Check toolbar wrapping, line numbers, and full-row painting.

For highlight responses, compare `rowText` with the actual highlighted row, including indentation, trailing spaces, Unicode, empty rows, external reloads, and `reveal:false`. Clearing must return `rowText:null`.

These collaboration checks have been prepared, not executed.
