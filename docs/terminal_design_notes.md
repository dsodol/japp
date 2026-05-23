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
- [ ] **Step 3 — Wire canvas to engine.** `TerminalFrame` owns a
  `TerminalEngine`; `TerminalCanvas.paint()` draws the engine's buffer cells
  (fg/bg per cell) via `drawChar`/`fillRect`; `engine.setOnUpdate` →
  `display.asyncExec(canvas::redraw)`. Resolve default fg/bg → theme bg/fg
  (see section 6).
- [ ] **Step 4 — Input (key translation), resize on canvas resize,
  selection/clipboard, persistence.**

## 6. Open questions / decisions

- Default theme must be **LIGHT** (user requirement). Legacy color model maps
  ANSI index 0→black, 7→white-in-dark/black-in-light, and fills default cells
  with bg index 0 (black) — this looked correct only in the dark theme. The
  Step 3 rendering must resolve "default fg/bg" to the theme's background/
  foreground rather than ANSI palette index 0/7, so LIGHT renders correctly.
  (To be designed and verified in Step 3, the rendering step.)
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
