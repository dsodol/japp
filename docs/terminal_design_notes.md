# Terminal Subapp — Design Notes

Living document for migrating the terminal subapp from `src_legacy`
(`com.sodol.dscw`) into the current japp framework
(`com.sodol.japp.subapps.terminal`). Updated as the migration advances.

## 1. Goal & approach

A Windows ConPTY-backed terminal emulator subapp for japp: multiple instances,
ANSI/VT100 rendering, light/dark themes, configurable monospaced font.

**Approach:** rebuild incrementally on japp's own rendering stack. The legacy
code is a *reference for the problems a terminal must solve* (ConPTY lifecycle,
ANSI parsing, rendering, resize, key translation, selection/clipboard), NOT a
codebase to copy verbatim. The legacy rendering (raw SWT `GC.drawString` on a
plain `Canvas`) is explicitly discarded — the project moved away from that.

Build in small, separately verifiable steps; compile and have the user run/check
each before advancing.

## 2. Rendering — the correct foundation (`DS_Canvas`)

The project has a layered, GDI-backed rendering stack in `com.sodol.japp.ui`.
A custom-painted control MUST use it, not raw SWT drawing.

- **`IDrawingSurface`** — backend-agnostic 2D API: `fillBackground(colorRef)`,
  `fillRect`, `drawLine`, `drawRect`, `drawChar(x,y,c,colorRef,fontRef)`,
  `drawText(x,y,s,colorRef,fontRef)`, `getOrCreateFontRef(...)`,
  `getPhysicalWidth/Height()`, `getScrollX/Y()`.
- **`GdiDrawingSurface`** — the GDI/WinAPI implementation. Owns a font registry
  (`FontRef`) with real metrics (ascent/descent/cellHeight/char widths). Colors
  are Win32 COLORREF — build with `GDI32.RGB(r, g, b)` (note: COLORREF is
  `0x00BBGGRR`, but `GDI32.RGB(r,g,b)` handles the ordering).
- **`DS_Canvas`** (extends SWT `Canvas`, implements `IDrawingSurface`) — the
  class to extend. It:
  - registers the `SWT.Paint` listener itself (we never override SWT's
    package-private `wmPaint`),
  - on paint: prepares the HDC, calls `gdiDrawingSurface.startFrame(hdc)`, then
    calls our overridable `paint()`,
  - tracks physical size via `User32.GetClientRect(handle)` on `SWT.Resize`,
  - syncs scrollbars to the surface.
  - **Subclass contract:** override `paint()` and draw via the `IDrawingSurface`
    methods. Its own javadoc warns: *"DO NOT USE SWT FUNCS TO DRAW OR GET MOUSE
    COORDS."*
- Repaint is driven by SWT's normal paint path: call `redraw()` after state
  changes. No custom async render timer is needed for correctness.

Reference subclass that works today: `com.sodol.japp.dsml.core.DsmlEditorBase`
(constructed in `subapps/dsml_editor/DsmlEditorFrame.createContent`).

`MonoSpaceFontTextRenderer` is an older, standalone monospace canvas using the
same WinAPI calls directly; `DS_Canvas`/`GdiDrawingSurface` is the cleaner,
preferred abstraction.

## 3. Fonts — DPI and live config updates

- **DPI:** use the DPI-aware `DS_Canvas` constructor
  `DS_Canvas(parent, style, FontStyle, dpiScaleX, dpiScaleY)`, passing
  `getApp().getDpiScaleX()` / `getApp().getDpiScaleY()`. When DPI-aware, the
  `FontStyle` size is treated as **points** and converted to physical pixels
  inside `GdiDrawingSurface.FontRef`: `pixelHeight = size * 96 * dpiScaleY / 72`.
  The no-DPI constructor treats size as **raw pixels** → tiny text on high-DPI.
- **Font source:** do NOT hardcode. The terminal uses the app's configured
  monospaced font: `getApp().getDefaultMonospacedFontDataCfg()` →
  `new FontStyle(cfg.getName(), cfg.getHeight())`. (`App.createFont(...)` in the
  current `BaseApp` is an unfinished stub returning null — do not use it.)
- **Font changes are app config:** `defaultMonospacedFontDataCfg` is a `@DS_ORM`
  `@DS_Label("Default monospaced font")` field on `BaseApp_GUI_Foundation`,
  editable in Options and persisted.
- **Live update path:** Options Apply → `BaseApp.onOptionsDlgApply()` →
  `notifyAppConfigChanged()` → every `Subapp.onAppConfigChanged()` → every owned
  `frame.onAppConfigChanged()`. So a frame reacts by **overriding
  `ContentFrame.onAppConfigChanged()`**, re-reading the font cfg, and pushing it
  to the canvas. The canvas swaps its `FontStyle` field and calls `redraw()`;
  the font registry caches per `FontStyle`, so the new font is resolved on the
  next paint (no manual font disposal).

## 4. japp framework integration facts

- **`Subapp`** is an abstract class (not interface). Constructor takes `App`;
  call `super(app)`. Override `initSubapp()` / `stopSubapp()`. Discovered
  automatically by naming convention: class in `com.sodol.japp.subapps.*` ending
  in `Subapp`.
- **Toolbar button:** `getApp().getToolbar().getSubappsSection().addButton(textOrIcon, tooltip, Runnable)`.
- **Menu item:** `getApp().getMenu().getNewMenu()` then a `MenuItem`.
- **Frame routing:** create frame, call `frame.createContent()` explicitly, then
  `getApp().route(frame, panel)`. (The subapp drives `createContent()`, unlike
  the legacy FrameManager.)
- **Frame base:** `ContentFrame extends Composite`. Override `getTitle()`,
  `getDefaultPanel()`, `createContent()`. Frame IS its own container (use `this`
  as parent, set a layout).
- **Frame state:** `onFrameStateChanged(FrameStateTransition t)` with
  `t.becameVisible()`, `t.becameHidden()`, `t.gainedFocus()`, `t.lostFocus()`.
- **Persistence:** implement `DS_SingleRowCfg` + `@DS_ORM` fields; serialized
  into the frame's persistence suffix. Subapp restores via
  `getOrCreateFrame(className, suffix)`.
- **Reused infra already present in japp:**
  - `com.sodol.infra.windows.Kernel32` — full ConPTY support (CreatePseudoConsole
    etc.), identical API to what the legacy `ConPty` expects.
  - `com.sodol.japp.core.DSThread` — frame-owned daemon thread with registry;
    constructor `DSThread(ContentFrame owner, Runnable target, String purpose)`.

## 5. Migration steps (status)

- [x] **Step 1 — Skeleton + rendering proof.** `TerminalSubapp` (toolbar/menu,
  multi-instance), `TerminalFrame` (FillLayout host), `TerminalCanvas extends
  DS_Canvas` painting hardcoded text. Verified: renders; font honors app
  monospaced cfg + DPI; live-updates on Options font change.
- [x] **Step 2 — Headless `TerminalEngine` (a real terminal, no UI).** Spawns a
  shell via ConPTY, reader thread pumps output through `AnsiParser` into
  `TerminalBuffer`. Zero SWT imports → testable headless. Verified with
  `TestTerminalEngine` CLI util driving a real `cmd.exe` (7/7 pass): banner +
  two `echo` commands land in the buffer, resize updates dims, clean stop. See
  section 7. Default theme: LIGHT.
- [x] **Step 3 — Wire canvas to engine + render + input + scrolling.**
  `TerminalFrame` owns a `TerminalEngine`; `TerminalCanvas` (extends DS_Canvas,
  `SWT.V_SCROLL`) renders the engine's buffer cell-by-cell (`fillRect` bg +
  `drawChar` glyph, reverse-video/underline/strike, block cursor) using
  `getColorRgb` (default fg/bg sentinels → theme fg/bg, fixed and verified
  headlessly). `engine.setOnUpdate` → `display.asyncExec(canvas::redraw)`;
  canvas resize → engine/PTY resize; `becameVisible` → focus the canvas.
  Keyboard input translated to VT bytes and written to the engine. Scrolling
  via the vertical scrollbar + wheel. See section 8.
- [x] **Step 4 — Selection + clipboard + theme switch.** Left-drag selection
  (absolute buffer coords, survives scrolling), inverted rendering; Copy
  (Ctrl+C with selection, else 0x03 interrupt) / Paste (Ctrl+V, Shift+Insert);
  right-click context menu (Copy/Paste + Light/Dark theme). See section 9.
  Persistence intentionally OUT of scope (per user: a terminal can't restore a
  dead shell).
- [x] **Step 5 — Reusable control + interactive-app (Claude Code) support.**
  Extracted `TerminalControl` (reusable Composite owning engine+canvas+font);
  `TerminalFrame` (cmd) and `ClaudeTerminalFrame` (claude) are thin hosts.
  Interactive-app hardening: Shift+Tab (back-tab `ESC[Z` + traversal cancel),
  real alternate-screen swap, multi-font glyph fallback, wide-char width table,
  fit-to-cell glyph shrink, and a terminal-side cell-fill seam fix. See
  section 10.

## 6. Open questions / decisions

- **[RESOLVED in Step 3]** Default theme is **LIGHT**. The legacy color model
  filled default cells with ANSI index 0 (hard-black) / index 7, which only
  looked right on a dark background. Fixed with **sentinel default colors**:
  `TerminalBuffer.DEFAULT_FG = -1`, `DEFAULT_BG = -2`; cells/`currentFg/Bg`
  default to these; SGR reset/39/49 set them; `getColorRgb()` resolves -1 →
  `theme.getForeground()`, -2 → `theme.getBackground()`. Verified headlessly
  (`TestTerminalEngine`): LIGHT default bg → `0xFFFFFF`, fg → `0x000000`.
- Keep `TerminalWidget`-style separation (reusable terminal engine vs. frame
  identity) only if another frame needs to embed a terminal; user stated the
  terminal "can be used in other frames", so keep the rendering/engine reusable.
  Step 2 satisfies this: `TerminalEngine` is UI-free and embeddable by any frame.

## 7. Headless engine (`TerminalEngine`) — Step 2

`TerminalEngine` is the terminal core with NO UI dependency. It owns the live
pipeline and exposes a queryable buffer, so correctness is verifiable from a
plain CLI util without a window.

- **Internals (ported from legacy, package `subapps.terminal`):** `ConPty`
  (uses `com.sodol.infra.windows.Kernel32`), `AnsiParser`, `TerminalBuffer`,
  `TerminalLine`, `TerminalTheme` (default LIGHT via `byName` fallback + buffer
  field).
- **Reader thread:** a plain daemon `Thread` named `TerminalEngine-Reader` (NOT
  `DSThread`, which requires a `ContentFrame` owner and would couple the engine
  to the UI).
- **API:** `start(shell[,cols,rows])`, `write(String|byte[])`, `resize`,
  `stop`, `isRunning`, `getBuffer`, `setTheme`, `setOnUpdate(Runnable)` (fired on
  the reader thread after each parsed chunk — the UI uses it to repaint),
  `snapshotLines()` / `snapshotText()` (buffer → strings for tests/dumps).
- **Threading:** all buffer access synchronized on the buffer instance.
- **Logging (law):** every PTY read/write logged at TRACE with control chars
  escaped (`\e`, `\r\n`, `\x07`); state changes at DEBUG.

### CLI test util convention (verified against existing utils)

- Package `com.sodol.japp.cli_util_apps.test`. Logger via
  `LoggerFactory.getLogger(MethodHandles.lookup().lookupClass())`.
- Init: `AppLogger.initializeWithConsole(WORKING_DIR, ThisClass.class, Level.TRACE)`
  — TRACE so engine I/O is captured. Writes
  `logs/<full.class.name>/<Simple>_running_<PID>.log` AND console.
- Static `passed`/`failed` counters, `pass`→INFO / `fail`→ERROR, summary line,
  `System.exit(1)` if any failed.
- Write a dated report to `test_reports/` (project rule).
- Run via MCP `runJavaUtilityClassWithoutCompilation` (separate JVM, picks up
  fresh `out/` classes). `TestTerminalEngine` spawns a real `cmd.exe` — safe,
  short-lived.

## 8. Rendering, input, scrolling (`TerminalCanvas`) — Step 3

`TerminalCanvas extends DS_Canvas` (created with `SWT.V_SCROLL`). It only reads
the engine's buffer (synchronized on the buffer); the engine's reader thread
mutates it.

- **Wiring (`TerminalFrame`):** owns `TerminalEngine` + `TerminalCanvas`.
  `engine.setOnUpdate(this::redrawAsync)` — engine fires on the reader thread, so
  `redrawAsync` marshals `canvas.redraw()` via `display.asyncExec`. Canvas
  `SWT.Resize` → `engine.resize(cols,rows)` so the PTY matches the visible grid.
  `onFrameStateChanged` `becameVisible()` → `canvas.setFocus()` so the user can
  type immediately. `handleCloseRequest()` stops the engine then disposes.
- **`paint()`:** font via `getOrCreateFontRef(fontStyle)`; `cellH =
  getCellHeight()`, `cellW = getTextWidth("M")` (monospace). Page fill =
  `theme.getBackground()`. Per cell: `fillRect` background (colours via
  `buffer.getColorRgb`), `drawChar` glyph; reverse-video swaps fg/bg; underline/
  strike via `drawLine`. Block cursor = `fillRect(fg)` + glyph in bg.
- **Scrolling (whole-line, bottom-aligned):** scroll in LINE units, not pixels —
  a character grid must align to cells, and line-unit scrolling prevents the
  bottom row being clipped. `visibleRows = physicalHeight / cellH` (whole rows
  only). Vertical bar: maximum = total lines, thumb = visibleRows, increment = 1,
  page = visibleRows; selection = top line index. `firstLine = total -
  visibleRows` when sticking to bottom, so the last line is flush at the bottom
  and fully visible. SWT routes the mouse wheel to the bar automatically.
  - **Follow vs. freeze:** `stickToBottom` flag — at bottom, new output follows;
    scrolled up, view freezes on history; typing snaps back to bottom.
- **Input (`translateKeyToAnsi` → `engine.write`):** Enter→`\r`, Tab→`\t`,
  Esc→ESC; arrows→`ESC[`/`ESCO` (the latter in application-cursor-keys mode);
  Home/End/PgUp/PgDn/Ins/Del→CSI; Ctrl+A..Z→control bytes 0x01..0x1a.
  `e.doit=false` after sending so SWT doesn't also process the key (Tab
  traversal). Click-to-focus on `SWT.MouseDown`.
  - **Backspace = DEL (0x7f), NOT BS (0x08).** Windows ConPTY/cmd.exe treats
    0x08 as "erase the whole input region"; 0x7f deletes one char. Proven by the
    TRACE byte trace + a permanent regression check in `TestTerminalEngine`
    (`ABCDEFGH` + Backspace → `ABCDEFG`, delta=1). The legacy sent `\b` and was
    wrong here — a case where "redesign, don't copy legacy" mattered.
- **Diagnosing render bugs:** the engine logs every PTY read/write at TRACE, and
  the buffer is assertable headlessly. So an on-screen glitch can be split into
  "engine/buffer wrong" (check the headless test + TRACE) vs. "paint math wrong"
  (cellW/cellH, firstLine, cursor position).

## 9. Selection, clipboard, theme switch (`TerminalCanvas`) — Step 4

- **Selection model:** stored as two endpoints in ABSOLUTE buffer coordinates
  `(col, line)` (not screen rows) so it stays anchored to its text while
  scrolling / as new output arrives. `selAnchorLine == -1` means none.
  `isSelected(col, absLine)` normalizes the two endpoints and tests membership;
  `paintLine` inverts fg/bg for selected cells.
- **Mouse:** left `MouseDown` sets anchor=end at the cell under the cursor and
  starts selecting; `MouseMove` with button 1 extends; `MouseUp` ends.
  `paint()` stashes `lastCellW/H/FirstLine`; `mouseToCell()` maps the physical
  mouse position (`User32.GetPhysicalCursorPos` + `ScreenToClient` — physical
  pixels, per the DS_Canvas "don't use SWT for mouse coords" rule) to
  `(col, absLine)`.
- **Clipboard (standard SWT):** `copySelection()` →
  `Clipboard.setContents({text}, {TextTransfer})`; `paste()` →
  `getContents(TextTransfer)` then `engine.write(text)`. `getSelectedText()`
  joins selected lines with `\n`, trimming trailing spaces per line.
- **Key bindings:** `Ctrl+C` copies IF there is a selection, otherwise falls
  through to send 0x03 (interrupt) — the standard terminal disambiguation.
  `Ctrl+V` / `Shift+Insert` paste. Typing clears the selection and snaps to
  bottom.
- **Theme switch:** right-click context menu (`setMenu(buildContextMenu())`)
  with Copy / Paste / Light theme / Dark theme. Theme items call
  `engine.setTheme(...)`; the engine fires onUpdate → async redraw. Both themes
  render correctly thanks to the sentinel default-colour model (§6).
- **Headless-test limitation:** selection lives in the canvas (needs SWT/GUI),
  so it is verified visually, not by the CLI util. The pieces it builds on
  (engine `setTheme`, the buffer/colour model) are covered headlessly.

## 10. Reusable control + interactive-app support — Step 5

### Reusable control
- **`TerminalControl extends Composite`** is the unit of reuse: owns one
  `TerminalEngine` + `TerminalCanvas`, the monospaced font (app cfg + DPI, live
  updates), output→async-redraw, canvas-resize→PTY-resize, focus, an optional
  title callback, and stops the engine on dispose. Construct with
  `new TerminalControl(parent, app, command)`.
- Frames are thin hosts: **`TerminalFrame`** runs `"cmd.exe"` (always cmd);
  **`ClaudeTerminalFrame`** runs `"claude"`. `TerminalSubapp` offers both
  (toolbar buttons `>_` / `✶`, File→New items). Shell command is per-frame-type
  (an abstract/literal command), deliberately NOT a subapp setting.
- `TerminalEngine.setOnTitleChanged(...)` exposes the shell's OSC title.

### Interactive-app (Claude Code) support
- **Shift+Tab:** SWT consumed Tab/Shift+Tab as focus traversal before KeyDown.
  A `SWT.Traverse` listener cancels `TRAVERSE_TAB_NEXT/PREVIOUS`; Shift+Tab then
  sends back-tab `ESC[Z` (plain Tab → `\t`). Verified live (Claude cycles modes).
- **Alternate screen (the key TUI fix):** `setAlternateScreen(true)` saves the
  primary screen+scrollback and switches to a fresh blank screen with NO
  scrollback; `(false)` restores the primary exactly. Full-screen scroll on the
  alt screen drops the top line instead of growing scrollback. Verified
  headlessly (5 checks): primary preserved across an alt-screen session.
- **Multi-font glyph fallback:** `GdiDrawingSurface.drawChar` resolves a
  per-glyph font — if the primary font lacks the glyph (`GDI32.HasGlyph` via
  `GetGlyphIndicesW`, cached per char), it draws with the first fallback face
  that has it (`Segoe UI Symbol` → `Emoji` → `Historic`). Proven: JetBrains Mono
  lacks `⏵`/`⏸` (matches the official JetBrains symbol list); Segoe UI Symbol
  has both.
- **Wide characters (`CharWidth`):** East-Asian Wide/Fullwidth + emoji-
  presentation ranges are width 2 (cursor advances 2, trailing `'\0'` spacer,
  renderer draws across 2 cells, skips the spacer). Verified headlessly
  (`A⏸B` → cells `['A','⏸','\0','B']`, cursor +4). **Important:** the
  Misc-Technical media-control block (U+23E9..U+23FA, incl. `⏵`/`⏸`) is
  East-Asian-Ambiguous and is treated as **width 1** — Claude positions following
  text assuming one cell, so making it wide corrupts the status line.
- **Fit-to-cell glyph shrink:** a fallback glyph can be wider than the mono cell
  (measured: JetBrains Mono cell ≈10px, Segoe UI Symbol `⏸`/`⏵` ≈16px at the
  same height). `drawCharFit(x,y,c,color,font,cellW,cellH)` shrinks the point
  size toward the cell and centres the glyph, with a **0.8 minimum scale** floor
  (the raw advance ratio over-shrinks because of side bearings; a little overflow
  into the usually-blank neighbour cell beats a tiny glyph). Plain `drawChar`
  delegates with no shrink, so other DS_Canvas users are unaffected.
- **Cell-fill seam fix (terminal-side):** the shared `GdiDrawingSurface.fillRect`
  uses GDI `Rectangle`+NULL_PEN, which fills 1px short, leaving a hairline gap
  between cells (visible on selection). The terminal's `fillCell()` compensates
  by filling `width+1 × height+1`. Kept in terminal code (shared `fillRect`
  unchanged) per requirement.

### Diagnostic util
- `TestFontGlyphCoverage` (CLI) proves glyph presence (`GetGlyphIndicesW`) and
  advance widths for a face — used to confirm JetBrains Mono lacks `⏵`/`⏸` and
  to size the fit-to-cell shrink. Note: pass face names in code, not as MCP args
  (whitespace tokenization splits multi-word names like "JetBrains Mono").
