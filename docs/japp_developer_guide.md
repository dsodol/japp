# japp Developer Guide

## 1. Overview

japp (`com.sodol.japp`) is Denis Sodol's Java application framework. The name comes from "Java App" — a personal project, not enterprise software.

The architecture follows a simple principle: **subapps contribute content to a shared shell**. The shell provides panels (tab containers), menus, toolbar, and status bar. Subapps create frames that live in those panels. Some subapps also run background services with monitoring frames to observe them.

This guide builds on `ds_java_guide_v06.md`. The philosophy there applies here: no enterprise patterns, base classes do real work, readable inheritance over framework magic. If you haven't read the Java guide, read it first — it explains why we avoid dependency injection, abstract skeletons, and enterprise ceremony.

**Tech stack:** Java 25, SWT (compiled from source), SLF4J/Logback, Jackson for JSON.

---

## 2. Architecture

### 2.1 The Big Picture

When japp starts, it creates a window with a toolbar, menu bar, status bar, and a workspace area divided into panels. Each panel is a tab folder that can hold multiple frames. Subapps are discovered and initialized, each potentially contributing frames, menu items, and background services.

```
┌─────────────────────────────────────────────────────────────────────┐
│  Menu Bar                                                           │
├─────────────────────────────────────────────────────────────────────┤
│  Toolbar                                                            │
├───────────────┬─────────────────────────────┬───────────────────────┤
│               │                             │                       │
│  LEFT_UPPER   │       CENTER_LEFT           │     RIGHT_UPPER       │
│  ┌─────┬────┐ │  ┌──────┬──────┬──────┐     │  ┌─────┬─────┐        │
│  │ FB2 │Log │ │  │File1 │File2 │File3 │     │  │ TOC │     │        │
│  └─────┴────┘ │  └──────┴──────┴──────┘     │  └─────┴─────┘        │
│               │                             │                       │
│  (FileBrowser,│  (TextEditor frames,        │  (Table of Contents,  │
│   Log frames) │   FileViewer frames)        │   other utilities)    │
│               │                             │                       │
├───────────────┼─────────────────────────────┼───────────────────────┤
│  LEFT_LOWER   │       CENTER_RIGHT          │     RIGHT_LOWER       │
│               │                             │                       │
└───────────────┴─────────────────────────────┴───────────────────────┤
│  Status Bar                                                         │
└─────────────────────────────────────────────────────────────────────┘
```

Frames can be dragged between panels, hidden to a staging area, or pinned to persist across restarts.

### 2.2 Three-Tier Initialization

The application builds up through three class layers. Each layer extends the previous, adding responsibilities. This isn't abstract — you can read each class and see exactly what it does.

**BaseApp_Generic_Foundation** handles non-GUI setup:
- Parses command-line arguments (especially `--wd` for working directory)
- Initializes the logging system
- Loads the configuration directory structure

**BaseApp_GUI_Foundation** creates the window and UI chrome:
- Creates the SWT `Display` and main `Shell`
- Sets up DPI scaling for high-resolution displays
- Enforces single-instance (only one app window at a time)
- Creates toolbar, status bar, menu bar
- Saves and restores window position, size, and maximized state

**BaseApp** wires everything together:
- Discovers and initializes subapps by scanning the classpath
- Manages frame routing between panels
- Restores pinned frames from the previous session
- Coordinates shutdown: save state, stop subapps, close

### 2.3 The App Interface

Subapps and frames don't access `BaseApp` directly. Instead, they use the `App` interface, which exposes the services they need:

- **SWT primitives:** `getDisplay()`, `getShell()` — for creating widgets
- **UI chrome:** `getMenu()`, `getToolbar()`, `getStatusBar()` — for adding items
- **Frame management:** `route(frame, panel)`, `activate(frame)`, `hide(frame)` — for moving frames around
- **Configuration:** `getWorkingDirectory()`, `getFilePathFavorites()` — for paths and settings
- **Cross-subapp access:** `getdefaultSubapp()` — access to core frames like FileBrowser

This interface is stable. Subapps written against it don't break when `BaseApp` internals change.

### 2.4 Panels and Layout

The workspace divides into named panels. The default layout provides seven:

| Panel | Typical Use |
|-------|-------------|
| `LEFT_UPPER` | FileBrowser, navigation |
| `LEFT_LOWER` | Log viewer, secondary tools |
| `CENTER_LEFT` | Main content (editors, viewers) |
| `CENTER_RIGHT` | Side-by-side comparison |
| `RIGHT_UPPER` | Table of contents, outlines |
| `RIGHT_LOWER` | Properties, details |
| `BOTTOM` | Output, terminals |

A hidden `STAGING` panel holds frames that exist but aren't visible. When you hide a frame, it moves to staging. When you show it, it routes to a visible panel.

Different layouts show different subsets of panels. When routing to a panel that doesn't exist in the current layout, the layout's `refit()` method suggests an alternative (e.g., `RIGHT_LOWER` → `RIGHT_UPPER`).

---

## 3. Applications & Launchers

BaseApp isn't a finished product — it's a foundation. You can run it directly for development, or extend it to create specialized applications. This section explains how applications work and how the launcher system ties everything together.

### 3.1 Running vs Extending BaseApp

**Running BaseApp directly** is the simplest path. During development, or when you want a general-purpose environment with all subapps available, just launch `BaseApp.exe`. This gives you FileBrowser, TextEditor, FileViewer, and every other subapp — a full-featured workbench.

**Extending BaseApp** creates specialized applications. Suppose you want a proxy server that runs headless on a remote machine. You create `MayakProxyApp extends BaseApp`, configure it to enable only the subapps it needs, and build a separate launcher. Now you have two applications sharing the same codebase but serving different purposes:

- `BaseApp.exe` — the general-purpose development environment
- `MayakProxyApp.exe` — the specialized server tool

Each runs independently, with its own logs, configs, and window title.

### 3.2 What the App Class Name Affects

The concrete class name propagates through the system. When you extend BaseApp, your class name becomes the application's identity:

| Aspect | How It's Derived | Example |
|--------|------------------|---------|
| Window title | `getClass().getSimpleName()` | "MayakProxyApp [build_123]" |
| Log directory | `logs/<SimpleName>/` | `logs/MayakProxyApp/` |
| Config directory | `data_runtime/<SimpleName>/` | `data_runtime/MayakProxyApp/` |
| Windows AppUserModelID | `getClass().getName()` | `com.sodol.japp.apps.MayakProxyApp` |
| Single-instance mutex | Class name + working dir | Prevents duplicate instances |

This separation means you can run BaseApp and MayakProxyApp simultaneously — they don't share configs or log files, and Windows treats them as distinct applications for taskbar pinning.

### 3.3 The Launcher System

Applications don't run via `java -cp ... MainClass`. Each gets its own `.exe` launcher, which provides:

- Native Windows integration (taskbar icon, proper process name)
- Embedded JDK path (no JAVA_HOME dependency)
- Consistent command-line arguments

Launchers are registered in `data/apps.json`:

```json
{
  "ds_base_app": {
    "mainClass": "com.sodol.japp.core.BaseApp",
    "description": "DS base GUI app",
    "icon": "data/icons/ds_base_app.ico"
  },
  "mayak_proxy": {
    "mainClass": "com.sodol.japp.apps.MayakProxyApp",
    "title": "Mayak Proxy",
    "icon": "data/icons/mayak.ico",
    "cli": true
  }
}
```

**apps.json fields:**

| Field | Required | Description |
|-------|----------|-------------|
| `mainClass` | Yes | Fully qualified class name. Exe name derived from simple name. |
| `title` | No | Display name for dialogs/properties. Defaults to exe name. |
| `icon` | No | Path to `.ico` file relative to project root. |
| `cli` | No | If `true`, creates console app. If absent/false, creates GUI app. |
| `args` | No | Extra arguments appended to command line. |

### 3.4 INI File Configuration

Each `.exe` has a matching `.ini` file containing runtime configuration:

```ini
jdk=C:\Misc\jdk_25_01
args=--enable-native-access=ALL-UNNAMED -cp "lib\*;out" com.sodol.japp.core.BaseApp --wd "C:\Users\dsodo\project\2026\japp"
```

**Fields:**

- **jdk** — Path to JDK installation. Can be absolute or relative (starting with `.\`). If omitted, launcher searches PATH for `java.exe`.
- **args** — Full Java command line. The `--wd` argument specifies the working directory where logs and configs live.

The launcher merges INI args with command-line args (INI first, command line appended), so you can override settings when needed.

### 3.5 Launcher Flags

Special command-line flags control launcher behavior:

- **`--console`** — For GUI apps, allocates a console window showing stdout/stderr. Useful for debugging.
- **`--no-ini`** — Skip the `.ini` file entirely. Use when running from an IDE that provides its own arguments.

The launcher also sets system properties your code can read:
- `-Dlauncher.exe=<path>` — Full path to the executing `.exe`
- `-Dlauncher.cmdline=<args>` — The merged command line

### 3.6 Creating a New Specialized App

To create a specialized application:

1. **Create the app class** extending BaseApp (or implementing App directly):
   ```java
   public class MayakProxyApp extends BaseApp {
       // Override methods to customize behavior
   }
   ```

2. **Add entry to `data/apps.json`** with mainClass pointing to your class

3. **Create an icon** in `data/icons/` (256×256 PNG, convert to ICO)

4. **Build the launcher** by running `launcher_build/build.ps1`

5. **Your app now exists** as `MayakProxyApp.exe` + `MayakProxyApp.ini`

### 3.7 Directory Structure

Applications share the codebase but maintain separate runtime data:

```
project/
├── BaseApp.exe              # General-purpose launcher
├── BaseApp.ini
├── MayakProxyApp.exe        # Specialized launcher
├── MayakProxyApp.ini
├── data/
│   ├── apps.json            # App registry
│   └── icons/
│       ├── ds_base_app.ico
│       └── mayak.ico
├── data_runtime/
│   ├── BaseApp/             # BaseApp configs
│   │   └── *.json
│   └── MayakProxyApp/       # MayakProxyApp configs (separate)
│       └── *.json
├── logs/
│   ├── BaseApp/             # BaseApp logs
│   └── MayakProxyApp/       # MayakProxyApp logs (separate)
├── lib/                     # Shared dependencies
└── out/                     # Shared compiled classes
```

---

## 4. Subapps

Think of japp as an empty container that becomes useful through subapps. The core framework knows how to manage windows, panels, and persistence — but it doesn't know what to *do* with files. Subapps bring that knowledge. TextEditorSubapp knows how to edit text. FileViewerSubapp knows how to display images and documents. RedaktorMcpSubapp knows how to run an MCP server.

This separation keeps the core small and stable. You can add new capabilities without touching `BaseApp`. You can disable subapps you don't need. Each subapp is self-contained: its frames, menus, settings, and services live together in one package.

### 4.1 Discovery

When japp starts, it scans the classpath for subapp classes. The pattern is simple: any class in `com.sodol.japp.subapps.*` whose name ends in `Subapp` is discovered. No registration file, no manifest, no annotations — just naming convention.

```
com.sodol.japp.subapps.texteditor.TextEditorSubapp    ✓ discovered
com.sodol.japp.subapps.fileviewer.FileViewerSubapp    ✓ discovered
com.sodol.japp.subapps.demo.DemoHelper                ✗ not a subapp
```

Users can enable or disable subapps in the Options dialog. Disabled subapps aren't initialized — their frames don't appear, their services don't run, their menus don't show.

### 4.2 Subapp Categories

Subapps fall into three categories, each with a different relationship to frames and services.

**Default Subapp** (`DefaultSubapp`)

The DefaultSubapp is special. It's always enabled, always initialized first, and provides the core infrastructure that other subapps depend on. FileBrowser lives here — the frame where users navigate files and double-click to open them. Log lives here — the frame showing application logs. TOC (Table of Contents) lives here — the outline view for documents.

Other subapps can access these via `app.getdefaultSubapp()`. When TextEditor wants to reveal the current file in FileBrowser, it calls `app.getdefaultSubapp().getFileBrowser().navigateTo(path)`.

**UI-Oriented Subapps**

These subapps exist to display or edit content. TextEditorSubapp opens text files. FileViewerSubapp shows images, PDFs, and other file types. Each file gets its own frame instance — open three `.java` files, get three TextEditor frames.

The subapp tracks which files are open and deduplicates: if you try to open a file that's already open, it activates the existing frame instead of creating a duplicate.

**Service-Oriented Subapps**

These subapps run background services — HTTP servers, file watchers, protocol handlers. The service runs whether or not any frames are visible. RedaktorMcpSubapp runs an MCP server; MayakSubapp monitors a backend.

Service subapps typically have monitoring frames. The monitoring frame shows service status, logs HTTP exchanges, and provides start/stop controls. The frame doesn't *do* the work — the subapp does. The frame just observes and controls.

### 4.3 Lifecycle

A subapp moves through a predictable lifecycle, controlled by `BaseApp`.

**Constructor**

Called during discovery. The subapp receives the `App` interface and stores it. Do minimal work here — the subapp might be disabled and never actually initialized. For singletons like FileBrowser, you might create the frame instance here, but don't route it or start services.

**initSubapp()**

Called after all subapps are discovered, in order. Now you can safely create frames, register menu items, and start services. If you implement `DS_SingleRowCfg`, call `loadCfg()` here to restore your settings from the previous session.

For service subapps, check your `autoStart` setting and start the service if true. For UI subapps, register your file extensions with FileBrowser's double-click handler.

**stopSubapp()**

Called during shutdown, or when the user disables the subapp at runtime (via Options dialog). Stop any running services, remove your menu items, close your frames. If you implement `DS_SingleRowCfg`, call `saveCfg()` here to persist settings.

Clean shutdown matters. A service that doesn't stop blocks application exit. A frame that doesn't close leaves orphaned resources.

**getOrCreateFrame()**

Called during frame restoration at startup. `BaseApp` remembers which frames were pinned when the app closed. It calls this method with the frame's class name and a JSON "suffix" containing the frame's persisted state.

Your job: parse the suffix (use ORM), figure out what frame it represents (e.g., which file), create or find that frame, and return it. Return `null` if restoration is impossible — for example, if the file was deleted since last run.

### 4.4 Interface Reference

See `core/Subapp.java` for the full interface. Key methods:

- `initSubapp()`, `stopSubapp()` — lifecycle
- `getOrCreateFrame(className, suffix)` — frame restoration
- `canCreateNew()`, `getMenuLabel()` — menu integration
- `onFrameClosed(frame)` — cleanup notification
- `getApp()` — access to application services

---

## 5. Frames

Frames are the content areas that appear as tabs within panels. Each frame extends `ContentFrame`, which itself extends SWT `Composite`. A frame is owned by exactly one subapp, displayed in exactly one panel at a time, and progresses through a defined lifecycle.

### 5.0 Singleton frames

Singleton frames must extend com.sodol.japp.core.SingletonFrame.

### 5.1 Frame Lifecycle (5 States)

Understanding frame states is crucial. The framework tracks where each frame is and what it should be doing. Your frame reacts to state changes — starting file watchers, grabbing menus, refreshing content.

```
┌─────────────────────────────────────────────────────────────────────────┐
│                         FRAME LIFECYCLE                                  │
├─────────────────────────────────────────────────────────────────────────┤
│                                                                          │
│   ┌─────────┐     route()     ┌──────────────────┐                      │
│   │ STAGING │ ───────────────→│ ROUTED_BACKGROUND│                      │
│   └─────────┘                 └──────────────────┘                      │
│        ↑                              ↓ ↑                               │
│     hide()                    tab     │ │ another tab                   │
│        │                    selected  │ │ selected                      │
│        │                              ↓ │                               │
│        │                      ┌──────────────────┐                      │
│        │                      │ROUTED_FOREGROUND │ ← visible, working   │
│        │                      └──────────────────┘                      │
│        │                              ↓ ↑                               │
│        │                     click/   │ │ another frame                 │
│        │                    activate  │ │ activated                     │
│        │                              ↓ │                               │
│        │                      ┌──────────────────┐                      │
│        └──────────────────────│  ACTIVE_FOCUS    │ ← owns keyboard/menu │
│                               └──────────────────┘                      │
│                                       │                                 │
│                                    close()                              │
│                                       ↓                                 │
│                               ┌──────────────────┐                      │
│                               │    DISPOSED      │ ← terminal           │
│                               └──────────────────┘                      │
└─────────────────────────────────────────────────────────────────────────┘
```

**STAGING** — Frame exists but is hidden. Either just created and not yet routed, or explicitly hidden by the user (e.g., closed but not disposed). The frame is in memory, its UI exists, but it's not in any visible panel.

**ROUTED_BACKGROUND** — Frame is in a visible panel, but another tab is selected. The user sees the tab header ("File1.java") but not the frame's content. This is the "resting" state for frames in panels.

**ROUTED_FOREGROUND** — Frame's tab is selected, content is visible. The user can see and interact with this frame. Multiple frames can be in this state simultaneously — one per panel. This is where the frame should be "working": watching files for changes, auto-refreshing content, running animations.

**ACTIVE_FOCUS** — Frame has app-wide focus. Only ONE frame at a time can be in this state. This frame owns the keyboard (receives key events) and the menus (Save, Undo, Cut/Copy/Paste). When the user clicks a different frame, that frame becomes `ACTIVE_FOCUS` and this one drops to `ROUTED_FOREGROUND`.

**DISPOSED** — Frame is destroyed. Terminal state. The SWT widget is disposed, resources are freed.

The key insight: `ROUTED_FOREGROUND` and `ACTIVE_FOCUS` are both "visible" states, but only `ACTIVE_FOCUS` owns the keyboard and menus. A FileBrowser can keep watching the directory (it's `ROUTED_FOREGROUND`, visible in the left panel) while a TextEditor in the center panel has `ACTIVE_FOCUS` for editing.

### 5.2 Responding to State Changes

Your frame responds to lifecycle changes by overriding `onFrameStateChanged(oldState, newState)`. The framework calls this whenever your frame's state changes — you don't poll, you react.

The typical pattern defines two boolean helpers: `becameVisible` (entering either visible state from a hidden state) and `becameHidden` (leaving a visible state). Then separate checks for gaining/losing `ACTIVE_FOCUS`.

```java
boolean becameVisible = (newState == ROUTED_FOREGROUND || newState == ACTIVE_FOCUS)
        && (oldState == STAGING || oldState == ROUTED_BACKGROUND);

boolean becameHidden = (newState == STAGING || newState == ROUTED_BACKGROUND)
        && (oldState == ROUTED_FOREGROUND || oldState == ACTIVE_FOCUS);

if (becameVisible) {
    startFileWatcher();    // Start watching files when content becomes visible
}
if (becameHidden) {
    stopFileWatcher();     // Stop watching when no longer visible
}
if (newState == ACTIVE_FOCUS) {
    app.getMenu().setSaveHandler(this::save);   // Take ownership of Save menu
}
if (oldState == ACTIVE_FOCUS) {
    app.getMenu().setSaveHandler(null);         // Release Save menu
}
```

This pattern separates two concerns:
- **Visibility** (`becameVisible`/`becameHidden`) — Should I be doing my job? Watching files, refreshing content, running animations?
- **Focus** (`ACTIVE_FOCUS`) — Do I own the keyboard and menus?

For FileBrowser, visibility matters: it watches the directory for changes when visible, stops when hidden. Focus doesn't much matter — FileBrowser doesn't have a Save handler.

For TextEditor, both matter: it doesn't need to watch files (it has the content in memory), but it does need to grab the Save handler when focused.

### 5.3 Frame Patterns

Frames follow one of two patterns, determined by their relationship to content.

**Singleton Frames**

A singleton frame exists once for the lifetime of its subapp. FileBrowser is a singleton — there's one FileBrowser, always available. Log is a singleton. TOC is a singleton.

Create singletons in the subapp constructor or `initSubapp()`. When the user clicks the close button, hide the frame (move to staging) rather than disposing it — the singleton persists, ready to show again via the context menu. The subapp keeps a direct reference: `this.fileBrowserFrame = new FileBrowser2Frame(this)`.

Singleton frames typically return `true` from `getDefaultPinned()`. They survive restarts.

**Multi-Instance Frames**

A multi-instance frame exists per file or document. TextEditorSubapp creates one TextEditorFrame per open file. Open three files, get three frames. Close a file, that frame disposes.

The subapp tracks instances in a map, typically keyed by `Path`:

```java
Map<Path, TextEditorFrame> openFrames = new HashMap<>();

public void openFile(Path path) {
    if (openFrames.containsKey(path)) {
        getApp().activate(openFrames.get(path));  // Already open, just activate
        return;
    }
    TextEditorFrame frame = new TextEditorFrame(this, path);
    openFrames.put(path, frame);
    getApp().route(frame, PanelName.CENTER_LEFT);
}
```

This deduplication is important. Users expect double-clicking the same file twice to bring up the existing editor, not create a duplicate. The subapp is responsible for this — the framework doesn't deduplicate for you.

### 5.4 Interface Reference

See `core/ContentFrame.java` for the base class. Key methods to override:

- `getTitle()` — tab text
- `createContent()` — build UI (use `this` as parent)
- `handleCloseRequest()` — what happens when user clicks X
- `getDefaultPanel()` — initial panel placement
- `getDefaultPinned()` — persist across restarts?
- `onFrameStateChanged(old, new)` — react to visibility/focus changes

---

## 6. Persistence & ORM

Applications need to remember things between runs. Window position, user preferences, which files were open, per-subapp settings. Enterprise Java solves this with heavyweight frameworks — Hibernate, JPA, Spring Data. japp takes a different path: a simple JSON-based ORM that does one thing well.

The philosophy: **annotate the fields you want persisted, call load/save, done**. No XML configuration, no entity managers, no transaction boundaries. The ORM reads `@DS_ORM` annotations, serializes annotated fields to JSON, writes to `data_runtime/`. On load, it reads the JSON back and populates the fields. Missing fields keep their defaults. Extra fields in the JSON are ignored.

### 6.1 Core Interfaces

Three pieces make up the persistence system:

**DS_Cfg** — Base marker interface for all persistable objects. Any class that wants persistence capabilities implements this. It provides `loadCfg()`, `saveCfg()` (for top-level objects) and `loadFromNode()`, `saveToNode()` (for nested objects within a JSON tree).

**DS_SingleRowCfg** — Extends `DS_Cfg`. For objects that persist as a single JSON file. Most subapps implement this — one JSON file holds all the subapp's settings. Frames can implement it too, with their state stored in a "suffix" within the pinned frame registry.

**@DS_ORM** — The annotation that marks fields for persistence. Put it on a field, that field gets saved and loaded. Leave it off, the field is ignored. Field visibility doesn't matter — private fields work fine. The ORM uses reflection.

### 6.2 File Layout

Each class gets its own JSON file in `data_runtime/`:

```
data_runtime/{fully.qualified.ClassName}.json
```

Example: `data_runtime/com.sodol.japp.subapps.texteditor.TextEditorSubapp.json`

### 6.3 Basic Usage

Implement `DS_SingleRowCfg`, annotate fields with `@DS_ORM`, call `loadCfg()`/`saveCfg()`:

```java
public class MySubapp implements Subapp, DS_SingleRowCfg {
    @DS_ORM protected boolean autoStart = false;
    @DS_ORM protected int maxItems = 100;

    @Override
    public void initSubapp() {
        loadCfg();  // Load from JSON, or use defaults if file missing
        // ...
    }

    @Override
    public void stopSubapp() {
        saveCfg();  // Persist to JSON
    }
}
```

### 6.4 Supported Types

Primitives, Strings, enums, `Path`, and nested `DS_Cfg` objects work automatically. For collections, specify the element class:

```java
@DS_ORM(elementClass = MyRowCfg.class)
protected Map<String, MyRowCfg> items = new LinkedHashMap<>();
```

### 6.5 Nested Objects

Objects implementing `DS_Cfg` can be nested:

```java
public class MySubapp implements Subapp, DS_SingleRowCfg {
    @DS_ORM protected ServerSettingsCfg serverSettings = new ServerSettingsCfg();
}

public class ServerSettingsCfg implements DS_Cfg {
    @DS_ORM protected int port = 8080;
    @DS_ORM protected boolean ssl = false;
}
```

The nested object is serialized inline in the parent's JSON.

### 6.6 Frame Persistence

Frame persistence is more complex than subapp persistence because frames can be multi-instance. You might have three TextEditor frames open for three different files. On restart, all three should reappear in the same panels, showing the same files, with the same scroll positions.

japp solves this with a two-layer system:

**Layer 1: Pinned Frame Registry**

BaseApp maintains a registry of pinned frames in `data_runtime/BaseApp_PinnedFrames.json`. For each pinned frame, it stores:
- The frame's class name (`com.sodol.japp.subapps.texteditor.TextEditorFrame`)
- The panel where it lives (`CENTER_LEFT`)
- A JSON "suffix" containing the frame's own state

On startup, BaseApp iterates through this registry and calls `subapp.getOrCreateFrame(className, suffix)` for each entry. The subapp recreates the frame, the frame restores its state from the suffix, and BaseApp routes it to the saved panel.

**Layer 2: Frame State (Suffix)**

The suffix is a JSON object containing whatever the frame needs to recreate itself. For a TextEditorFrame, that might be the file path and scroll position. For a custom frame, it might be document ID, view mode, filter settings — whatever `@DS_ORM` fields you've declared.

```java
public class TextEditorFrame extends ContentFrame implements DS_SingleRowCfg {
    @DS_ORM private Path filePath;      // Which file
    @DS_ORM private int scrollPosition; // Where in the file
}
```

When BaseApp saves pinned frames, it asks each frame for its persistence suffix. The ORM serializes the frame's `@DS_ORM` fields to JSON. When restoring, the subapp receives this suffix and must:

1. Parse it to identify the frame (e.g., extract `filePath`)
2. Create the frame (or find existing if already open)
3. Call `frame.loadPersistenceSuffix(suffix)` to restore state
4. Return the frame (or `null` if restoration is impossible — file deleted, etc.)

### 6.6.1 Persisting Transient UI State (Sash Weights Example)

Some frame state exists only at runtime — sash positions, scroll offsets, column widths. These values live in SWT widgets, not in your fields. To persist them:

1. **Declare individual fields** — the ORM doesn't support arrays, so use separate `int` fields
2. **Override `getPersistenceSuffix()`** — capture widget state into fields before serialization
3. **Override `loadPersistenceSuffix()`** — apply loaded values to already-created widgets

**Complete example** (from `LiteratorPoc_01_Frame`):

```java
public class MyFrame extends SingletonFrame implements DS_Cfg {

    // Individual int fields — ORM doesn't support int[]
    @DS_ORM protected int leftPaneWeight = 40;
    @DS_ORM protected int centerPaneWeight = 30;
    @DS_ORM protected int rightPaneWeight = 30;

    private DS_SashForm sashForm;

    @Override
    public void createContent() {
        // ... create sashForm and its children ...

        // Apply persisted (or default) weights
        sashForm.setWeights(new int[]{leftPaneWeight, centerPaneWeight, rightPaneWeight});
    }

    @Override
    public ObjectNode getPersistenceSuffix() {
        // Capture current widget state into fields
        int[] w = sashForm.getWeights();
        leftPaneWeight = w[0];
        centerPaneWeight = w[1];
        rightPaneWeight = w[2];
        return super.getPersistenceSuffix();
    }

    @Override
    public void loadPersistenceSuffix(ObjectNode suffix) {
        super.loadPersistenceSuffix(suffix);
        // Fields now populated — apply to already-created widget
        sashForm.setWeights(new int[]{leftPaneWeight, centerPaneWeight, rightPaneWeight});
        sashForm.layout(true);
    }
}
```

**Why individual fields instead of `int[]`?**
- The ORM only supports simple types (primitives, String, Path, enums) — not arrays
- Individual fields produce self-documenting JSON: `"leftPaneWeight": 40` vs `[40, 30, 30]`
- See `ThreePanelLayout` for the same pattern in layout persistence

**Lifecycle timing:**
- `createContent()` runs first with default values
- `loadPersistenceSuffix()` runs later (only for restored pinned frames)
- `getPersistenceSuffix()` runs on app close (only for pinned frames)

**Note:** The frame must be pinned for persistence to work — `getPersistenceSuffix()` is only called for pinned frames during `savePinnedFrames()`.

### 6.7 Multi-Row Collections

For maps where each entry is a separate row (e.g., per-class log levels):

```java
Map<String, LogLevelRowCfg> classLevels = new LinkedHashMap<>();
AppCfgJson.load(classLevels, LogLevelRowCfg.class);
AppCfgJson.save(classLevels, LogLevelRowCfg.class);
```

This stores one JSON file with all entries keyed by the map key.

### 6.8 Schema Evolution

- **Missing fields in JSON:** POJO defaults are preserved
- **Extra fields in JSON:** Ignored (forward compatibility)
- **Renamed fields:** Old data is lost (no migration system)

### 6.9 Source Reference

See `core/cfg/DS_Cfg.java`, `core/cfg/DS_SingleRowCfg.java`, `core/cfg/DS_ORM.java`, and `core/cfg/AppCfgJson.java` for full implementation.

---

## 7. Options Dialog & Auto-Generated UI

Every subapp needs configuration UI. Users need to set ports, enable features, choose directories. The traditional approach: write a settings panel, create labels and text fields, wire up event handlers, validate input, copy values back to your settings object. Repeat for every subapp.

japp rejects this redundancy. The philosophy: **if you've already declared your settings with `@DS_ORM`, you shouldn't have to write UI code.** The system knows your fields, their types, their names. It can generate appropriate editors automatically.

This isn't just convenience — it enforces consistency. Every boolean is a checkbox. Every enum is a dropdown. Every Path field gets a browse button. Users learn one UI pattern and apply it everywhere.

### 7.1 Zero-Code Options Tab

If your subapp implements `DS_SingleRowCfg`, it automatically gets an Options tab. You write zero UI code — the generator inspects your `@DS_ORM` fields and creates editors for each:

```java
public class MySubapp implements Subapp, DS_SingleRowCfg {
    @DS_ORM protected int maxConnections = 10;
    @DS_ORM protected boolean autoReconnect = true;
    @DS_ORM protected String serverUrl = "localhost";
}
```

That's it. The Options dialog will show:
- A spinner for `maxConnections`
- A checkbox for `autoReconnect`
- A text field for `serverUrl`

Tab name is derived from class name: `MySubapp` → "My Subapp".

### 7.2 Type-to-Widget Mapping

The generator maps types to appropriate widgets:

| Type | Widget |
|------|--------|
| `boolean` | Checkbox |
| `int`, `long` | Spinner or text field |
| `String` | Text field |
| `String` (field name ends with "Path") | Text field + browse button |
| `Path` | Text field + browse button (file or directory based on field name) |
| `Enum` | Dropdown combo |
| `FontDataCfg` | Font preview + choose button |
| `RectangleCfg` | Four spinners (X, Y, W, H) |
| Nested `DS_Cfg` | Group box with nested editors |

### 7.3 Controlling the UI

**Custom labels:** Field names are auto-converted from camelCase to "Title Case". Override with `@DS_Label`:

```java
@DS_ORM @DS_Label("Maximum Connections")
protected int maxConnections = 10;
```

**Hide from UI:** Some fields should persist but not appear in Options:

```java
@DS_ORM @DS_No_UI_Gen
protected long lastSyncTimestamp;
```

### 7.4 Custom Options UI

Auto-generation handles most cases, but sometimes you need more. A service subapp might want start/stop buttons and live status indicators. A complex subapp might need grouped sections or conditional visibility.

Override `createOptionsDlgCfgUI()` to provide custom UI:

```java
@Override
public CfgUI createOptionsDlgCfgUI(Composite parent) {
    Composite panel = new Composite(parent, SWT.NONE);
    panel.setLayout(new GridLayout(2, false));

    // Status indicator
    Label statusLabel = new Label(panel, SWT.NONE);
    statusLabel.setText(isRunning() ? "Running" : "Stopped");

    // Start/Stop button
    Button toggleButton = new Button(panel, SWT.PUSH);
    toggleButton.setText(isRunning() ? "Stop" : "Start");
    toggleButton.addListener(SWT.Selection, e -> toggleServer());

    // Auto-generated fields below custom UI
    CfgUI autoCfgUI = CfgEditUtils.createCfgUI(panel, this);

    return new CfgUI(panel, autoCfgUI);  // Compose custom + auto
}
```

You can mix approaches: custom UI for live controls, auto-generated UI for persistent settings. The `CfgUI` wrapper handles the apply/cancel lifecycle for both.

### 7.5 Apply Behavior

When user clicks OK or Apply:
1. `CfgUI.apply()` copies edited values back to the settings object
2. `Subapp.onOptionsDlgApply(cfgUI)` is called
3. Override `onOptionsDlgApply()` to react (restart services, apply changes)

### 7.6 Source Reference

See `ui/options/CfgEditUtils.java` for the generator, `ui/options/CfgUI.java` for the wrapper, and `core/cfg/DS_Label.java`, `core/cfg/DS_No_UI_Gen.java` for annotations.

---

## 8. Creating a Subapp

You've read about subapps, frames, persistence, and options dialogs. Now let's put it together. This section walks through creating new subapps from scratch.

### 8.1 UI-Oriented Subapp

A UI-oriented subapp manages frames that display or edit content. Think TextEditor or FileViewer: the user opens files, each file gets a frame, the subapp tracks what's open.

**Step 1: Create the package and class**

Create `com.sodol.japp.subapps.myviewer/MyViewerSubapp.java`. The class must implement `Subapp` and probably `DS_SingleRowCfg` for settings:

```java
public class MyViewerSubapp implements Subapp, DS_SingleRowCfg {
    private final App app;
    private final Map<Path, MyViewerFrame> openFrames = new HashMap<>();

    @DS_ORM protected boolean wordWrap = true;  // User-configurable setting

    public MyViewerSubapp(App app) {
        this.app = app;
    }

    @Override public App getApp() { return app; }
}
```

**Step 2: Implement lifecycle**

In `initSubapp()`, load your settings and register with FileBrowser for file types you handle. In `stopSubapp()`, save settings and close frames:

```java
@Override
public void initSubapp() {
    loadCfg();
    // Register to handle .myext files when double-clicked in FileBrowser
    app.getdefaultSubapp().getFileBrowser().registerHandler(".myext", this::openFile);
}

@Override
public void stopSubapp() {
    saveCfg();
    openFrames.values().forEach(ContentFrame::dispose);
    openFrames.clear();
}
```

**Step 3: Implement file opening with deduplication**

When the user opens a file, check if it's already open. If so, activate the existing frame. If not, create a new one:

```java
public void openFile(Path path) {
    if (openFrames.containsKey(path)) {
        app.activate(openFrames.get(path));
        return;
    }
    MyViewerFrame frame = new MyViewerFrame(this, path);
    openFrames.put(path, frame);
    app.route(frame, PanelName.CENTER_LEFT);
}
```

**Step 4: Implement frame restoration**

When japp restarts, it calls `getOrCreateFrame()` for each pinned frame. Parse the suffix to find the file path, then call your `openFile()` method:

```java
@Override
public ContentFrame getOrCreateFrame(String className, ObjectNode suffix) {
    if (!className.equals(MyViewerFrame.class.getName())) return null;

    Path path = DS_OrmHelper.extractPath(suffix, "filePath");
    if (path == null || !Files.exists(path)) return null;  // File gone

    openFile(path);
    return openFrames.get(path);
}
```

**Reference:** See `TextEditorSubapp.java` for a complete working example.

### 8.2 Service-Oriented Subapp

A service-oriented subapp runs a background service — an HTTP server, file watcher, or protocol handler. The service runs independently of any frames. A monitoring frame lets users observe and control it.

**Step 1: Create the subapp with service configuration**

```java
public class MyServerSubapp implements Subapp, DS_SingleRowCfg {
    private final App app;
    private MyServer server;
    private MyServerMonitorFrame monitorFrame;

    @DS_ORM protected int port = 8080;
    @DS_ORM protected boolean autoStart = false;

    public MyServerSubapp(App app) {
        this.app = app;
        this.monitorFrame = new MyServerMonitorFrame(this);  // Singleton
    }
}
```

**Step 2: Start/stop service in lifecycle methods**

```java
@Override
public void initSubapp() {
    loadCfg();
    if (autoStart) {
        startServer();
    }
}

@Override
public void stopSubapp() {
    stopServer();
    saveCfg();
}

public void startServer() {
    if (server != null) return;
    server = new MyServer(port);
    server.start();
    monitorFrame.updateStatus();
}

public void stopServer() {
    if (server == null) return;
    server.stop();
    server = null;
    monitorFrame.updateStatus();
}
```

**Step 3: Create custom options UI with start/stop controls**

Auto-generated UI handles the port and autoStart settings. Add custom UI for live controls:

```java
@Override
public CfgUI createOptionsDlgCfgUI(Composite parent) {
    Composite panel = new Composite(parent, SWT.NONE);
    // ... status indicator, start/stop button ...
    CfgUI autoCfgUI = CfgEditUtils.createCfgUI(panel, this);
    return new CfgUI(panel, autoCfgUI);
}
```

**Reference:** See `RedaktorMcpSubapp.java` for a complete MCP server example with monitoring frame.

---

## 9. Creating a Frame

Frames are the content areas users interact with. Each frame is an SWT Composite that lives in a panel tab. Here's how to build them.

### 9.1 Basic Frame

Every frame extends `ContentFrame`. The minimal implementation needs a title, content, and close behavior:

```java
public class MyFrame extends ContentFrame {
    private final MySubapp subapp;

    public MyFrame(MySubapp subapp) {
        super(subapp);
        this.subapp = subapp;
    }

    @Override
    public String getTitle() {
        return "My Frame";  // Tab text
    }

    @Override
    public void createContent() {
        setLayout(new GridLayout(1, false));

        Label label = new Label(this, SWT.NONE);
        label.setText("Hello from MyFrame");
        label.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        // Add more widgets...
    }

    @Override
    public void handleCloseRequest() {
        // For singleton: hide to staging (can be shown again)
        getApp().hide(this);

        // For multi-instance: dispose (gone forever)
        // dispose();
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;  // Where to route by default
    }
}
```

The `createContent()` method builds your UI. Use `this` as the parent composite — the frame *is* the composite. SWT layout managers (`GridLayout`, `FillLayout`) control widget arrangement.

### 9.2 Frame with Persistence

To survive restarts, implement `DS_SingleRowCfg` and mark fields with `@DS_ORM`:

```java
public class MyViewerFrame extends ContentFrame implements DS_SingleRowCfg {
    @DS_ORM private Path filePath;
    @DS_ORM private int scrollPosition;
    @DS_ORM private boolean wordWrapEnabled;

    public MyViewerFrame(MyViewerSubapp subapp, Path filePath) {
        super(subapp);
        this.filePath = filePath;
    }

    @Override
    public boolean getDefaultPinned() {
        return true;  // Persist across restarts
    }

    @Override
    public String getTitle() {
        return filePath.getFileName().toString();
    }
}
```

When BaseApp saves pinned frames, it serializes your `@DS_ORM` fields to JSON. On restore, your subapp's `getOrCreateFrame()` receives this JSON and recreates the frame.

### 9.3 Frame with File Watching

Frames that display file content often need to refresh when the file changes. Use the frame lifecycle to start/stop watching:

```java
private FileChangeWatcher watcher;

@Override
public void onFrameStateChanged(FrameState oldState, FrameState newState) {
    boolean becameVisible = (newState == FrameState.ROUTED_FOREGROUND || newState == FrameState.ACTIVE_FOCUS)
            && (oldState == FrameState.STAGING || oldState == FrameState.ROUTED_BACKGROUND);

    boolean becameHidden = (newState == FrameState.STAGING || newState == FrameState.ROUTED_BACKGROUND)
            && (oldState == FrameState.ROUTED_FOREGROUND || oldState == FrameState.ACTIVE_FOCUS);

    if (becameVisible) {
        watcher = new FileChangeWatcher(filePath, this::reloadContent);
        watcher.start();
    }
    if (becameHidden) {
        if (watcher != null) {
            watcher.stop();
            watcher = null;
        }
    }
}
```

This pattern conserves resources. The watcher runs only when the frame is visible — no point watching a file nobody is looking at.

### 9.4 Frame with Menu Integration

Frames that edit content need to handle Save, Undo, Cut/Copy/Paste. Take ownership when focused, release when unfocused:

```java
@Override
public void onFrameStateChanged(FrameState oldState, FrameState newState) {
    if (newState == FrameState.ACTIVE_FOCUS) {
        // Take ownership of menus
        getApp().getMenu().setSaveHandler(this::save);
        getApp().getMenu().setUndoHandler(this::undo);
        getApp().getMenu().setRedoHandler(this::redo);
    }
    if (oldState == FrameState.ACTIVE_FOCUS) {
        // Release menus
        getApp().getMenu().setSaveHandler(null);
        getApp().getMenu().setUndoHandler(null);
        getApp().getMenu().setRedoHandler(null);
    }
}

private void save() {
    Files.writeString(filePath, editor.getText());
    setDirty(false);
}
```

The framework ensures only one frame has `ACTIVE_FOCUS` at a time. When focus moves to another frame, your frame automatically loses focus and releases its menu handlers.

---

## 10. Key Source Files

| File | Purpose |
|------|---------|
| `core/App.java` | Interface exposing BaseApp services |
| `core/BaseApp.java` | Main application, subapp/frame management |
| `core/Subapp.java` | Interface all subapps implement |
| `core/ContentFrame.java` | Base class for all frames |
| `core/FrameState.java` | 5-state lifecycle enum |
| `core/DSPanel.java` | Tab container for frames |
| `core/PanelName.java` | Panel identifiers |
| `core/cfg/DS_Cfg.java` | Base persistence interface |
| `core/cfg/DS_SingleRowCfg.java` | Single-object persistence |
| `core/cfg/DS_ORM.java` | Field annotation for persistence |
| `core/cfg/DS_Label.java` | Custom label annotation |
| `core/cfg/DS_No_UI_Gen.java` | Hide from Options UI |
| `core/cfg/AppCfgJson.java` | JSON persistence backend |
| `ui/options/CfgEditUtils.java` | Auto-generates Options UI |
| `ui/options/CfgUI.java` | Options UI wrapper |
| `subapps/default_subapp/DefaultSubapp.java` | Core infrastructure subapp |
| `subapps/texteditor/TextEditorSubapp.java` | UI-oriented example |
| `subapps/redaktor/RedaktorMcpSubapp.java` | Service-oriented example |
