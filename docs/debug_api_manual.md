# Debug API Manual

> **CRITICAL: DO NOT RUN APPS WITHOUT HUMAN PERMISSION.**
> Always ask before executing `mcp__ds-build__run`.

> **CRITICAL: AFTER STARTING AN APP, ALWAYS CHECK THE LOGS.**
> Verify startup completed and Debug API port before proceeding.

---

## Table of Contents

1. [About This Project](#1-about-this-project)
   - 1.1 [Applications](#11-applications)
   - 1.2 [Log Files](#12-log-files)
2. [Debug API Overview](#2-debug-api-overview)
   - 2.1 [Port Configuration](#21-port-configuration)
   - 2.2 [How to Call](#22-how-to-call)
   - 2.3 [Response Format](#23-response-format)
3. [Endpoints Reference](#3-endpoints-reference)
   - 3.1 [Help](#31-help)
   - 3.2 [Control Discovery](#32-control-discovery)
   - 3.3 [Mouse Input](#33-mouse-input)
   - 3.4 [Keyboard Input](#34-keyboard-input)
   - 3.5 [Window Management](#35-window-management)
   - 3.6 [Screenshots](#36-screenshots)
   - 3.7 [Application Control](#37-application-control)
   - 3.8 [Debug Helpers](#38-debug-helpers)
   - 3.9 [HeadlessRider API](#39-headlessrider-api)
4. [Typical Workflows](#4-typical-workflows)
   - 4.1 [Starting and Verifying an App](#41-starting-and-verifying-an-app)
   - 4.2 [Clicking a Control](#42-clicking-a-control)
   - 4.3 [Opening a Menu Item](#43-opening-a-menu-item)
   - 4.4 [Filling a Form](#44-filling-a-form)
   - 4.5 [Closing a Dialog](#45-closing-a-dialog)
   - 4.6 [Low-Level Mouse Operations](#46-low-level-mouse-operations)
   - 4.7 [Verifying UI State](#47-verifying-ui-state)

---

## 1. About This Project

This project contains several GUI applications built on a common framework. Each app is registered in `data/apps.json` and can be launched via the MCP build tools.

### 1.1 Applications

**Example apps:**
- `ds_base_app` — Main workstation with file browser, snippets, and subapps
- `headless_rider` — Standalone Claude Code chat client
- `dscw` — Full Claude Workstation with all features enabled

To list all apps: `mcp__ds-build__list_apps`

To run an app: `mcp__ds-build__run(app: "ds_base_app")`

### 1.2 Log Files

Each app writes logs to:
```
logs/<full.package.MainClass>/
```

**File naming:**
- `<ClassName>_running_<PID>.log` — Current running instance
- `<ClassName>_old_<timestamp>.log` — Previous runs (keeps 3 most recent)

**Examples:**
```
logs/com.sodol.dscw.BaseApp/DSBaseApp_running_16300.log
logs/com.sodol.dscw.BaseApp/DSBaseApp_old_20260107_204500.log
logs/com.sodol.dscw.apps.HeadlessRiderApp/HeadlessRiderApp_running_12345.log
```

---

## 2. Debug API Overview

Apps with UI include a Debug API — an HTTP server for automation and runtime inspection.

### 2.1 Port Configuration

- Default port: configured in `data/debug_settings.json` (typically 9876)
- If port is busy, tries up to 100 consecutive ports
- Check the `_running_` log for: `Debug API started on port XXXX`

### 2.2 How to Call

Use the `http_request` MCP tool:

```
mcp__ds-build__http_request(
    url: "http://localhost:9876/api/endpoint",
    method: "GET" or "POST",
    headers: {"Content-Type": "application/json"},
    body: "{...}"  // for POST requests
)
```

### 2.3 Response Format

**Success:**
```json
{"success": true, "time": "20:48:14.764", "data": {...}}
```

**Error:**
```json
{"success": false, "time": "20:48:14.764", "error": "Error message"}
```

---

## 3. Endpoints Reference

### 3.1 Help

#### 3.1.1 `/api/manual`

**Method:** GET

**Purpose:** Returns this documentation.

**Parameters:** None

**Response:**
```json
{
  "manual": "# Debug API Manual\n\n..."
}
```

**Alias:** `/api/endpoints` returns the same content.

**Note:** Also returned on 404 (unknown endpoint) to guide users.

---

### 3.2 Control Discovery

#### 3.2.1 `/api/control/click`

**Method:** POST

**Purpose:** Find and click a control by type and/or text, with animated mouse movement.

**Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `type` | string | No* | Control class: Button, Label, Text, Combo, CTabItem, ToolItem, etc. |
| `text` | string | No* | Text content to match |
| `index` | int | No | Index to select when multiple matches |

*At least one of `type` or `text` required.

**Response (unique match):**
```json
{
  "clicked": true,
  "type": "Button",
  "text": "Edit",
  "x": 1090, "y": 117, "width": 32, "height": 25,
  "screenshot": "C:\\...\\screenshot_xxx.png"
}
```

**Response (multiple matches):**
```json
{
  "error": "Multiple matches found, specify 'index'",
  "matches": [
    {"type": "Button", "text": "", "x": 11, "y": 58, "width": 28, "height": 26, "centerX": 25, "centerY": 71, "index": 0},
    {"type": "Button", "text": "Edit", "x": 1090, "y": 117, "width": 32, "height": 25, "centerX": 1106, "centerY": 129, "index": 1}
  ]
}
```

**Examples:**
```json
{"type": "Button"}                    // List all buttons
{"type": "Button", "text": "OK"}      // Click OK button
{"text": "Cancel"}                    // Click by text only
{"type": "CTabItem", "text": "Log"}   // Click tab by name
{"type": "Button", "index": 2}        // Click 3rd button from list
```

#### 3.2.2 `/api/cursor/info`

**Method:** GET

**Purpose:** Get control hierarchy at current cursor position without moving or clicking.

**Parameters:** None

**Response:**
```json
{
  "path": "Shell > Composite > SashForm > CTabFolder > Composite > Button",
  "control": "Button",
  "text": "Edit",
  "x": 1090, "y": 117, "width": 32, "height": 25
}
```

#### 3.2.3 `/api/menu/click`

**Method:** POST

**Purpose:** Navigate and click a menu item by path. Handles L-shape movement automatically.

**Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `path` | string | Yes | Menu path separated by `/` |

**Response:**
```json
{
  "clicked": [
    {"text": "File", "x": 0, "y": 38, "width": 31, "height": 20},
    {"text": "Options", "x": 0, "y": 78, "width": 150, "height": 22}
  ],
  "screenshot": "C:\\...\\screenshot_xxx.png"
}
```

**Examples:**
```json
{"path": "File/Options"}              // Open Options dialog
{"path": "File/New/Kleopatra"}        // Navigate submenu
{"path": "File/Exit"}                 // Close app via menu
```

### 3.3 Mouse Input

#### 3.3.1 `/api/input/move`

**Method:** POST

**Purpose:** Move mouse cursor with visible 500ms animation.

**Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `x` | int | Yes | Target X coordinate (physical pixels) |
| `y` | int | Yes | Target Y coordinate (physical pixels) |

**Response:**
```json
{
  "moved": true,
  "from": {"x": 100, "y": 200},
  "to": {"x": 500, "y": 300},
  "duration": 500,
  "screenshot": "...",
  "controls": [...],
  "toPath": "Shell > Composite > Button"
}
```

#### 3.3.2 `/api/input/click`

**Method:** POST

**Purpose:** Click at coordinates or current position.

**Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `x` | int | No | Target X coordinate (if provided, moves first) |
| `y` | int | No | Target Y coordinate (if provided, moves first) |
| `button` | string | No | `left` (default), `right`, or `middle` |

**Response:**
```json
{
  "clicked": true,
  "button": "left",
  "position": {"x": 500, "y": 300},
  "screenshot": "...",
  "controls": [...],
  "toPath": "Shell > Composite > Button"
}
```

#### 3.3.3 `/api/input/doubleclick`

**Method:** POST

**Purpose:** Double-click to trigger DefaultSelection events (open files, activate items).

**Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `x` | int | No | Target X coordinate (if provided, moves first) |
| `y` | int | No | Target Y coordinate (if provided, moves first) |

**Response:**
```json
{
  "doubleClicked": true,
  "position": {"x": 500, "y": 300},
  "screenshot": "...",
  "controls": [...]
}
```

#### 3.3.4 `/api/input/drag`

**Method:** POST

**Purpose:** Drag from one position to another (for resizing splitters, moving items).

**Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `fromX` | int | Yes | Start X coordinate |
| `fromY` | int | Yes | Start Y coordinate |
| `toX` | int | Yes | End X coordinate |
| `toY` | int | Yes | End Y coordinate |

**Response:**
```json
{
  "dragged": true,
  "from": {"x": 100, "y": 200},
  "to": {"x": 300, "y": 200},
  "screenshot": "...",
  "controls": [...]
}
```

---

### 3.4 Keyboard Input

#### 3.4.1 `/api/input/type`

**Method:** POST

**Purpose:** Type a text string at current keyboard focus.

**Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `text` | string | Yes | Text to type |

**Response:**
```json
{
  "typed": true,
  "length": 12
}
```

#### 3.4.2 `/api/input/key`

**Method:** POST

**Purpose:** Press a key with optional modifiers.

**Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `key` | string | Yes | Key name: `Enter`, `Tab`, `Escape`, `F1`-`F12`, or single character |
| `ctrl` | bool | No | Hold Ctrl |
| `alt` | bool | No | Hold Alt |
| `shift` | bool | No | Hold Shift |

**Response:**
```json
{
  "pressed": true,
  "key": "S",
  "ctrl": true,
  "alt": false,
  "shift": false
}
```

**Examples:**
```json
{"key": "Enter"}                      // Press Enter
{"key": "Escape"}                     // Close dialog
{"key": "S", "ctrl": true}            // Ctrl+S (save)
{"key": "Tab"}                        // Move focus
{"key": "F5"}                         // Refresh
```

---

### 3.5 Window Management

#### 3.5.1 `/api/window/bounds`

**Method:** GET or POST

**Purpose:** Get or set window position and size.

**GET Response:**
```json
{
  "x": 100, "y": 50,
  "width": 1200, "height": 800,
  "maximized": false,
  "minimized": false
}
```

**POST Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `x` | int | No | New X position |
| `y` | int | No | New Y position |
| `width` | int | No | New width |
| `height` | int | No | New height |

All fields optional — omitted fields keep current value. Auto-unmaximizes if window is maximized.

#### 3.5.2 `/api/window/activate`

**Method:** POST

**Purpose:** Bring window to foreground and give it keyboard focus.

**Parameters:** None

**Response:**
```json
{
  "activated": true,
  "active": true
}
```

**Note:** Uses Windows API `SetForegroundWindow`. If a modal dialog is open, activates the dialog instead.

---

### 3.6 Screenshots

#### 3.6.1 `/api/screenshot`

**Method:** GET

**Purpose:** Capture window screenshot with cursor overlay.

**Parameters:** None

**Response:**
```json
{
  "image": "C:\\...\\screenshot_xxx.png",
  "mouse": {"x": 500, "y": 300},
  "window": {
    "main": {"x": 0, "y": 0, "width": 1200, "height": 800},
    "children": [
      {"title": "Options", "x": 300, "y": 200, "width": 400, "height": 300}
    ]
  }
}
```

**Note:** `children` array lists open dialogs.

---

### 3.7 Application Control

#### 3.7.1 `/api/status`

**Method:** GET

**Purpose:** Check if application is responsive.

**Parameters:** None

**Response:**
```json
{
  "alive": true,
  "visible": true,
  "disposed": false,
  "active": true
}
```

| Field | Description |
|-------|-------------|
| `alive` | Process exists |
| `visible` | Window is shown |
| `disposed` | Window has been destroyed |
| `active` | Window has keyboard focus |

#### 3.7.2 `/api/close`

**Method:** POST

**Purpose:** Close the application gracefully.

**Parameters:** None

**Response:**
```json
{
  "closing": true
}
```

**Note:** Returns immediately, then closes asynchronously. Exits even when the app is configured to minimize to the tray on close.

---

### 3.8 Debug Helpers

#### 3.8.1 `/api/marker/show`

**Method:** POST

**Purpose:** Display a red cross marker overlay at specified coordinates (for calibration/verification).

**Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `x` | int | Yes | Screen X coordinate |
| `y` | int | Yes | Screen Y coordinate |
| `size` | int | No | Marker size in pixels (default: 50) |

**Response:**
```json
{
  "shown": true,
  "x": 500, "y": 300, "size": 50
}
```

#### 3.8.2 `/api/marker/hide`

**Method:** POST

**Purpose:** Remove the marker overlay.

**Parameters:** None

**Response:**
```json
{
  "hidden": true,
  "wasVisible": true
}
```

#### 3.8.3 `/api/cursor/show`

**Method:** POST

**Purpose:** Show the debug cursor overlay: a large marker that follows the mouse across the whole screen while the system cursor is hidden over the main window. The overlay is **off by default** and nothing switches it on implicitly, because it is visible even when the app window is minimized.

**Parameters:** None

**Response:**
```json
{
  "active": true
}
```

#### 3.8.4 `/api/cursor/hide`

**Method:** POST

**Purpose:** Hide the debug cursor overlay and restore the system cursor.

**Parameters:** None

**Response:**
```json
{
  "active": false
}
```

#### 3.8.5 `/api/browser/script`

**Method:** POST

**Purpose:** Execute JavaScript in embedded browser (e.g., ClaudeFrame's WebView).

**Parameters:**

| Name | Type | Required | Description |
|------|------|----------|-------------|
| `script` | string | Yes | JavaScript code to execute |

**Response:**
```json
{
  "result": "return value from script"
}
```

**Note:** Requires a DebuggableFrame to be active (e.g., ClaudeFrame with browser).

---

### 3.9 HeadlessRider API

These endpoints integrate with Claude Code sessions via HeadlessRider.

#### 3.9.1 `/hr/connect`

**Method:** POST

**Purpose:** Connect to a Claude Code session.

#### 3.9.2 `/hr/send`

**Method:** POST

**Purpose:** Send a message to Claude.

#### 3.9.3 `/hr/disconnect`

**Method:** POST

**Purpose:** Disconnect from the session.

#### 3.9.4 `/hr/state`

**Method:** GET

**Purpose:** Get current connection state.

#### 3.9.5 `/hr/poll`

**Method:** GET

**Purpose:** Poll for new messages from Claude.

#### 3.9.6 `/hr/answer`

**Method:** POST

**Purpose:** Answer a question from Claude.

**Note:** See HeadlessRider documentation for full parameter details.

---

## 4. Typical Workflows

### 4.1 Starting and Verifying an App

```
1. Ask human for permission to run the app
2. mcp__ds-build__run(app: "ds_base_app")
3. Check logs for startup:
   mcp__ds-build__tail_file(path: "logs/com.sodol.dscw.BaseApp/DSBaseApp_running_<PID>.log")
4. Look for: "Debug API started on port XXXX"
5. GET /api/status to confirm responsive
6. POST /api/window/activate if window is in background
7. POST /api/cursor/show only if you want the highlighted cursor; hide it again with /api/cursor/hide
```

### 4.2 Clicking a Control

```
# By type and text (preferred)
POST /api/control/click {"type": "Button", "text": "OK"}

# By text only
POST /api/control/click {"text": "Cancel"}

# List controls first, then select by index
POST /api/control/click {"type": "Button"}
# Response shows matches with indices
POST /api/control/click {"type": "Button", "index": 2}
```

### 4.3 Opening a Menu Item

```
# Single call handles all navigation
POST /api/menu/click {"path": "File/Options"}
POST /api/menu/click {"path": "File/New/Kleopatra"}
```

### 4.4 Filling a Form

```
# 1. Click the text field
POST /api/control/click {"type": "Text", "text": ""}
# or by label near it
POST /api/control/click {"text": "Name:"}

# 2. Type the value
POST /api/input/type {"text": "my input value"}

# 3. Click OK
POST /api/control/click {"text": "OK"}
```

### 4.5 Closing a Dialog

```
# By button text
POST /api/control/click {"text": "Cancel"}
POST /api/control/click {"text": "OK"}

# By keyboard
POST /api/input/key {"key": "Escape"}
POST /api/input/key {"key": "Enter"}
```

### 4.6 Low-Level Mouse Operations

Use when `control/click` can't find the target:

```
# Take screenshot to see coordinates
GET /api/screenshot

# Move and verify position
POST /api/input/move {"x": 500, "y": 300}
# Check toPath in response

# Click at current position
POST /api/input/click {}

# Or move and click in one call
POST /api/input/click {"x": 500, "y": 300}
```

### 4.7 Verifying UI State

```
# Check what's under cursor
GET /api/cursor/info

# Take screenshot with control list
GET /api/screenshot

# List all controls of a type
POST /api/control/click {"type": "Button"}
# Returns matches without clicking (when multiple found)
```
