# WebView2 DOM Abstraction Layer - Design Document

## 1. Motivation

We want to build rich UI components (starting with an editor) where:
- **Rendering** happens in WebView2 (HTML/CSS gives us flexibility, fonts, styling)
- **Logic** lives in Java (type safety, debugging, integration with app)

The challenge: WebView2's `ExecuteScript` is asynchronous. We can't simply write:
```java
String text = element.getTextContent(); // This would require blocking
```

Instead of fighting this, we embrace it with a layered architecture where Java drives the DOM through a well-defined operation protocol.

## 2. Core Insight

For most UI work, especially editors, we don't need synchronous DOM reads:

| Operation Type | Frequency | Sync Needed? |
|---------------|-----------|--------------|
| Set text/HTML | Very high | No (fire-and-forget) |
| Set styles | High | No |
| Add/remove classes | High | No |
| Get selection range | Medium | Async OK |
| Handle keydown/click | High | Events flow TO Java |

The document model lives in Java. The DOM is a **projection** - Java tells it what to render.

## 3. Architecture

```
┌──────────────────────────────────────────────────────────────────┐
│  JAVA LAYER                                                      │
│                                                                  │
│  ┌─────────────────┐    ┌─────────────────────────────────────┐ │
│  │  Editor.java    │───▶│  DomOps.java                        │ │
│  │  (app logic)    │    │  - setText(sel, text)               │ │
│  │                 │    │  - setHtml(sel, html)               │ │
│  │  - Document     │    │  - addClass(sel, cls)               │ │
│  │  - Cursor       │    │  - batch(ops...)                    │ │
│  │  - Selection    │    │  - query(sel) → Future<String>      │ │
│  └─────────────────┘    └──────────────┬──────────────────────┘ │
│                                        │                         │
└────────────────────────────────────────┼─────────────────────────┘
                                         │ ExecuteScript / WebMessage
                                         ▼
┌──────────────────────────────────────────────────────────────────┐
│  JAVASCRIPT LAYER                                                │
│                                                                  │
│  ┌─────────────────────────────────────────────────────────────┐│
│  │  dom_ops.js - Atomic Operations Library                     ││
│  │                                                             ││
│  │  window.domOps = {                                          ││
│  │    setText: (sel, text) => ...,                             ││
│  │    setHtml: (sel, html) => ...,                             ││
│  │    addClass: (sel, cls) => ...,                             ││
│  │    batch: (ops) => ...,                                     ││
│  │    ...                                                      ││
│  │  }                                                          ││
│  └─────────────────────────────────────────────────────────────┘│
│                                                                  │
│  ┌─────────────────────────────────────────────────────────────┐│
│  │  Event Forwarder                                            ││
│  │                                                             ││
│  │  document.addEventListener('keydown', e => {                ││
│  │    chrome.webview.postMessage({type: 'keydown', ...});      ││
│  │  });                                                        ││
│  └─────────────────────────────────────────────────────────────┘│
│                                                                  │
│  ┌─────────────────────────────────────────────────────────────┐│
│  │  HTML/CSS (the actual UI)                                   ││
│  │  <div id="editor" contenteditable>...</div>                 ││
│  └─────────────────────────────────────────────────────────────┘│
└──────────────────────────────────────────────────────────────────┘
```

## 4. JavaScript Library: dom_ops.js

### 4.1 Design Principles

1. **Atomic operations** - Each function does one thing
2. **Selector-based** - Operations target elements via CSS selectors
3. **Null-safe** - Operations silently fail if element not found (no exceptions breaking batch)
4. **JSON-serializable** - All inputs/outputs are JSON-compatible
5. **Batchable** - Multiple operations can be sent in one call

### 4.2 Operations Catalog

```javascript
window.domOps = {
    // ══════════════════════════════════════════════════════════════
    // QUERIES (return values)
    // ══════════════════════════════════════════════════════════════

    getText: (sel) => {
        const el = document.querySelector(sel);
        return el ? el.textContent : null;
    },

    getHtml: (sel) => {
        const el = document.querySelector(sel);
        return el ? el.innerHTML : null;
    },

    getAttr: (sel, attr) => {
        const el = document.querySelector(sel);
        return el ? el.getAttribute(attr) : null;
    },

    hasClass: (sel, cls) => {
        const el = document.querySelector(sel);
        return el ? el.classList.contains(cls) : false;
    },

    getSelection: () => {
        const sel = window.getSelection();
        if (!sel.rangeCount) return null;
        const range = sel.getRangeAt(0);
        return {
            collapsed: range.collapsed,
            startOffset: range.startOffset,
            endOffset: range.endOffset,
            text: sel.toString()
        };
    },

    // ══════════════════════════════════════════════════════════════
    // MUTATIONS (fire-and-forget)
    // ══════════════════════════════════════════════════════════════

    setText: (sel, text) => {
        const el = document.querySelector(sel);
        if (el) el.textContent = text;
    },

    setHtml: (sel, html) => {
        const el = document.querySelector(sel);
        if (el) el.innerHTML = html;
    },

    setAttr: (sel, attr, value) => {
        const el = document.querySelector(sel);
        if (el) el.setAttribute(attr, value);
    },

    removeAttr: (sel, attr) => {
        const el = document.querySelector(sel);
        if (el) el.removeAttribute(attr);
    },

    addClass: (sel, cls) => {
        const el = document.querySelector(sel);
        if (el) el.classList.add(cls);
    },

    removeClass: (sel, cls) => {
        const el = document.querySelector(sel);
        if (el) el.classList.remove(cls);
    },

    toggleClass: (sel, cls) => {
        const el = document.querySelector(sel);
        if (el) el.classList.toggle(cls);
    },

    setStyle: (sel, prop, value) => {
        const el = document.querySelector(sel);
        if (el) el.style[prop] = value;
    },

    // ══════════════════════════════════════════════════════════════
    // STRUCTURE (create/move/remove elements)
    // ══════════════════════════════════════════════════════════════

    append: (parentSel, tag, attrs = {}) => {
        const parent = document.querySelector(parentSel);
        if (!parent) return null;
        const el = document.createElement(tag);
        Object.entries(attrs).forEach(([k, v]) => el.setAttribute(k, v));
        parent.appendChild(el);
        return el.id || null;
    },

    remove: (sel) => {
        const el = document.querySelector(sel);
        if (el) el.remove();
    },

    // ══════════════════════════════════════════════════════════════
    // RICH TEXT (for editor)
    // ══════════════════════════════════════════════════════════════

    execCommand: (cmd, value = null) => {
        document.execCommand(cmd, false, value);
    },

    wrapSelection: (tag) => {
        const sel = window.getSelection();
        if (!sel.rangeCount) return;
        const range = sel.getRangeAt(0);
        const wrapper = document.createElement(tag);
        range.surroundContents(wrapper);
    },

    insertAtCursor: (html) => {
        document.execCommand('insertHTML', false, html);
    },

    // ══════════════════════════════════════════════════════════════
    // BATCH EXECUTION
    // ══════════════════════════════════════════════════════════════

    batch: (ops) => {
        return ops.map(op => {
            const fn = domOps[op.fn];
            return fn ? fn(...(op.args || [])) : null;
        });
    }
};
```

### 4.3 Event Forwarding

```javascript
// Forward relevant events to Java
const forwardEvent = (type, extractor) => {
    document.addEventListener(type, e => {
        const data = extractor(e);
        if (data !== null) {
            chrome.webview.postMessage({ type, ...data });
        }
    });
};

forwardEvent('keydown', e => ({
    key: e.key,
    code: e.code,
    ctrl: e.ctrlKey,
    shift: e.shiftKey,
    alt: e.altKey,
    meta: e.metaKey
}));

forwardEvent('keyup', e => ({
    key: e.key,
    code: e.code
}));

forwardEvent('mousedown', e => ({
    button: e.button,
    x: e.clientX,
    y: e.clientY,
    target: e.target.id || null
}));

forwardEvent('mouseup', e => ({
    button: e.button,
    x: e.clientX,
    y: e.clientY
}));

// Selection change is special - debounced
let selectionTimeout;
document.addEventListener('selectionchange', () => {
    clearTimeout(selectionTimeout);
    selectionTimeout = setTimeout(() => {
        chrome.webview.postMessage({
            type: 'selectionchange',
            selection: domOps.getSelection()
        });
    }, 50);
});

// Input events for contenteditable
document.addEventListener('input', e => {
    if (e.target.matches('[contenteditable]')) {
        chrome.webview.postMessage({
            type: 'input',
            inputType: e.inputType,
            data: e.data,
            targetId: e.target.id || null
        });
    }
});
```

## 5. Java API: DomOps.java

### 5.1 Core Class

```java
public class DomOps {
    private final WebView2Control webview;
    private final List<Op> pendingBatch = new ArrayList<>();

    public DomOps(WebView2Control webview) {
        this.webview = webview;
    }

    // ══════════════════════════════════════════════════════════════
    // QUERIES (async, return CompletableFuture)
    // ══════════════════════════════════════════════════════════════

    public CompletableFuture<String> getText(String selector) {
        return query("getText", selector);
    }

    public CompletableFuture<String> getHtml(String selector) {
        return query("getHtml", selector);
    }

    public CompletableFuture<String> getAttr(String selector, String attr) {
        return query("getAttr", selector, attr);
    }

    public CompletableFuture<Selection> getSelection() {
        return query("getSelection").thenApply(Selection::fromJson);
    }

    // ══════════════════════════════════════════════════════════════
    // MUTATIONS (fire-and-forget)
    // ══════════════════════════════════════════════════════════════

    public void setText(String selector, String text) {
        exec("setText", selector, text);
    }

    public void setHtml(String selector, String html) {
        exec("setHtml", selector, html);
    }

    public void setAttr(String selector, String attr, String value) {
        exec("setAttr", selector, attr, value);
    }

    public void addClass(String selector, String cls) {
        exec("addClass", selector, cls);
    }

    public void removeClass(String selector, String cls) {
        exec("removeClass", selector, cls);
    }

    public void setStyle(String selector, String prop, String value) {
        exec("setStyle", selector, prop, value);
    }

    // ══════════════════════════════════════════════════════════════
    // RICH TEXT
    // ══════════════════════════════════════════════════════════════

    public void bold() {
        exec("execCommand", "bold");
    }

    public void italic() {
        exec("execCommand", "italic");
    }

    public void underline() {
        exec("execCommand", "underline");
    }

    public void insertHtml(String html) {
        exec("insertAtCursor", html);
    }

    // ══════════════════════════════════════════════════════════════
    // BATCHING
    // ══════════════════════════════════════════════════════════════

    public BatchBuilder batch() {
        return new BatchBuilder(this);
    }

    void executeBatch(List<Op> ops) {
        String json = toJson(ops);
        webview.executeScript("domOps.batch(" + json + ")", null);
    }

    // ══════════════════════════════════════════════════════════════
    // INTERNAL
    // ══════════════════════════════════════════════════════════════

    private void exec(String fn, Object... args) {
        String argsJson = toJsonArgs(args);
        webview.executeScript("domOps." + fn + "(" + argsJson + ")", null);
    }

    private CompletableFuture<String> query(String fn, Object... args) {
        CompletableFuture<String> future = new CompletableFuture<>();
        String argsJson = toJsonArgs(args);
        webview.executeScript("domOps." + fn + "(" + argsJson + ")", result -> {
            future.complete(result);
        });
        return future;
    }

    private String toJsonArgs(Object... args) {
        // Convert args to JSON: "arg1", "arg2", ...
        return Arrays.stream(args)
            .map(this::toJsonValue)
            .collect(Collectors.joining(", "));
    }

    private String toJsonValue(Object value) {
        if (value == null) return "null";
        if (value instanceof String) return "\"" + escapeJson((String) value) + "\"";
        if (value instanceof Number) return value.toString();
        if (value instanceof Boolean) return value.toString();
        return "\"" + value + "\"";
    }
}
```

### 5.2 Batch Builder

```java
public class BatchBuilder {
    private final DomOps dom;
    private final List<Op> ops = new ArrayList<>();

    BatchBuilder(DomOps dom) {
        this.dom = dom;
    }

    public BatchBuilder setText(String sel, String text) {
        ops.add(new Op("setText", sel, text));
        return this;
    }

    public BatchBuilder setHtml(String sel, String html) {
        ops.add(new Op("setHtml", sel, html));
        return this;
    }

    public BatchBuilder addClass(String sel, String cls) {
        ops.add(new Op("addClass", sel, cls));
        return this;
    }

    public BatchBuilder removeClass(String sel, String cls) {
        ops.add(new Op("removeClass", sel, cls));
        return this;
    }

    public BatchBuilder setStyle(String sel, String prop, String value) {
        ops.add(new Op("setStyle", sel, prop, value));
        return this;
    }

    public void execute() {
        if (!ops.isEmpty()) {
            dom.executeBatch(ops);
        }
    }

    record Op(String fn, Object... args) {}
}
```

## 6. Editor POC Design

### 6.1 Overview

A simple rich-text editor with:
- Basic text editing (contenteditable)
- Bold (Ctrl+B)
- Italic (Ctrl+I)
- Underline (Ctrl+U)
- Undo/Redo (Ctrl+Z / Ctrl+Y)

### 6.2 HTML Template (editor.html)

```html
<!DOCTYPE html>
<html>
<head>
    <meta charset="UTF-8">
    <style>
        * { box-sizing: border-box; }
        body {
            margin: 0;
            padding: 16px;
            font-family: 'Segoe UI', sans-serif;
            font-size: 14px;
        }

        .toolbar {
            display: flex;
            gap: 4px;
            padding: 8px;
            border-bottom: 1px solid #ddd;
            background: #f5f5f5;
        }

        .toolbar button {
            padding: 6px 12px;
            border: 1px solid #ccc;
            background: white;
            cursor: pointer;
            font-size: 14px;
        }

        .toolbar button:hover {
            background: #e8e8e8;
        }

        .toolbar button.active {
            background: #0078d4;
            color: white;
            border-color: #0078d4;
        }

        #editor {
            min-height: 300px;
            padding: 16px;
            border: 1px solid #ddd;
            outline: none;
            line-height: 1.6;
        }

        #editor:focus {
            border-color: #0078d4;
        }

        #status {
            padding: 8px;
            font-size: 12px;
            color: #666;
            border-top: 1px solid #ddd;
        }
    </style>
</head>
<body>
    <div class="toolbar">
        <button id="btn-bold" title="Bold (Ctrl+B)"><b>B</b></button>
        <button id="btn-italic" title="Italic (Ctrl+I)"><i>I</i></button>
        <button id="btn-underline" title="Underline (Ctrl+U)"><u>U</u></button>
        <textRun style="width: 1px; background: #ccc; margin: 0 8px;"></textRun>
        <button id="btn-undo" title="Undo (Ctrl+Z)">Undo</button>
        <button id="btn-redo" title="Redo (Ctrl+Y)">Redo</button>
    </div>

    <div id="editor" contenteditable="true">
        <p>This is a simple editor. Try selecting text and making it <b>bold</b> or <i>italic</i>.</p>
        <p>All the logic is handled in Java!</p>
    </div>

    <div id="status">Ready</div>

    <script src="dom_ops.js"></script>
    <script src="editor_events.js"></script>
</body>
</html>
```

### 6.3 Editor-Specific Events (editor_events.js)

```javascript
// Editor-specific event handling
(function() {
    const editor = document.getElementById('editor');

    // Track formatting state on selection change
    document.addEventListener('selectionchange', () => {
        const sel = window.getSelection();
        if (!sel.rangeCount) return;

        // Check what formatting is active at cursor
        const state = {
            bold: document.queryCommandState('bold'),
            italic: document.queryCommandState('italic'),
            underline: document.queryCommandState('underline')
        };

        // Update toolbar buttons
        document.getElementById('btn-bold').classList.toggle('active', state.bold);
        document.getElementById('btn-italic').classList.toggle('active', state.italic);
        document.getElementById('btn-underline').classList.toggle('active', state.underline);

        // Notify Java
        chrome.webview.postMessage({
            type: 'formatState',
            ...state
        });
    });

    // Toolbar button clicks - notify Java, let Java decide what to do
    document.querySelectorAll('.toolbar button').forEach(btn => {
        btn.addEventListener('click', e => {
            e.preventDefault();
            chrome.webview.postMessage({
                type: 'toolbarClick',
                button: btn.id.replace('btn-', '')
            });
            editor.focus();
        });
    });

    // Keyboard shortcuts - notify Java
    editor.addEventListener('keydown', e => {
        if (e.ctrlKey && !e.altKey && !e.shiftKey) {
            const shortcuts = {
                'b': 'bold',
                'i': 'italic',
                'u': 'underline',
                'z': 'undo',
                'y': 'redo'
            };

            const action = shortcuts[e.key.toLowerCase()];
            if (action) {
                e.preventDefault();
                chrome.webview.postMessage({
                    type: 'shortcut',
                    action: action
                });
            }
        }
    });

    // Content changes
    editor.addEventListener('input', e => {
        chrome.webview.postMessage({
            type: 'contentChanged',
            html: editor.innerHTML
        });
    });
})();
```

### 6.4 Java Editor Controller

```java
public class EditorController {
    private static final Logger log = LoggerFactory.getLogger(EditorController.class);

    private final DomOps dom;
    private final WebView2Control webview;

    // Editor state (lives in Java!)
    private boolean isBold = false;
    private boolean isItalic = false;
    private boolean isUnderline = false;
    private String lastContent = "";

    public EditorController(WebView2Control webview) {
        this.webview = webview;
        this.dom = new DomOps(webview);

        // Register for WebView2 messages
        webview.addMessageListener(this::handleMessage);
    }

    private void handleMessage(String messageJson) {
        try {
            JsonObject msg = JsonParser.parseString(messageJson).getAsJsonObject();
            String type = msg.get("type").getAsString();

            switch (type) {
                case "toolbarClick" -> handleToolbarClick(msg.get("button").getAsString());
                case "shortcut" -> handleShortcut(msg.get("action").getAsString());
                case "formatState" -> updateFormatState(msg);
                case "contentChanged" -> handleContentChanged(msg.get("html").getAsString());
                case "keydown" -> handleKeyDown(msg);
            }
        } catch (Exception e) {
            log.error("handleMessage failed", e);
        }
    }

    private void handleToolbarClick(String button) {
        log.debug("Toolbar click: {}", button);
        executeFormatCommand(button);
    }

    private void handleShortcut(String action) {
        log.debug("Shortcut: {}", action);
        executeFormatCommand(action);
    }

    private void executeFormatCommand(String command) {
        switch (command) {
            case "bold" -> dom.bold();
            case "italic" -> dom.italic();
            case "underline" -> dom.underline();
            case "undo" -> dom.exec("execCommand", "undo");
            case "redo" -> dom.exec("execCommand", "redo");
        }
        updateStatus("Applied: " + command);
    }

    private void updateFormatState(JsonObject msg) {
        isBold = msg.get("bold").getAsBoolean();
        isItalic = msg.get("italic").getAsBoolean();
        isUnderline = msg.get("underline").getAsBoolean();

        // Could update Java-side UI here if needed
    }

    private void handleContentChanged(String html) {
        lastContent = html;
        int charCount = html.replaceAll("<[^>]*>", "").length();
        updateStatus("Characters: " + charCount);
    }

    private void updateStatus(String text) {
        dom.setText("#status", text);
    }

    // Public API for Java code to control editor

    public void setContent(String html) {
        dom.setHtml("#editor", html);
    }

    public CompletableFuture<String> getContent() {
        return dom.getHtml("#editor");
    }

    public void insertText(String text) {
        dom.insertHtml(escapeHtml(text));
    }

    public void applyBold() {
        dom.bold();
    }

    public void applyItalic() {
        dom.italic();
    }
}
```

## 7. Implementation Phases

### Phase 1: Core Infrastructure
1. Create `dom_ops.js` with basic operations
2. Create `DomOps.java` wrapper
3. Add WebMessage listener support to WebView2Control
4. Test with simple operations

### Phase 2: Event System
1. Add event forwarding in JS
2. Add message listener registration in Java
3. Test keyboard and mouse events

### Phase 3: Editor POC
1. Create editor HTML template
2. Create EditorController.java
3. Wire up toolbar and shortcuts
4. Test basic editing

### Phase 4: Polish
1. Add undo/redo support
2. Add more formatting options
3. Handle edge cases (empty selection, etc.)
4. Add status bar updates

## 8. File Structure

```
src/main/java/com/sodol/japp/subapps/default_subapp/
├── WebView2Frame.java          # Existing
├── webview2/
│   ├── DomOps.java             # DOM operations wrapper
│   ├── BatchBuilder.java       # Batch operation builder
│   └── EditorController.java   # Editor logic

data_runtime/
├── webview2/
│   ├── dom_ops.js              # Core JS library
│   ├── editor.html             # Editor template
│   └── editor_events.js        # Editor-specific events
```

## 9. Open Questions

1. **Undo/Redo**: Use browser's built-in (execCommand) or implement in Java?
   - Browser: Simple, but limited control
   - Java: Full control, can persist, but complex

2. **Content Model**: Store as HTML or custom structure?
   - HTML: Simple, matches DOM
   - Custom: Cleaner for complex operations (like collaborative editing)

3. **Performance**: At what point does batching become necessary?
   - Test with keystroke-level operations first
   - Add batching if latency becomes noticeable

## 10. References

- [WebView2 Web Messaging](https://learn.microsoft.com/en-us/microsoft-edge/webview2/how-to/communicate-btwn-web-native)
- [document.execCommand MDN](https://developer.mozilla.org/en-US/docs/Web/API/Document/execCommand)
- [contenteditable MDN](https://developer.mozilla.org/en-US/docs/Web/HTML/Global_attributes/contenteditable)
