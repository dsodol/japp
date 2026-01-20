# WebView2 Java Interop Mechanism

This document describes the bidirectional communication mechanism between Java and JavaScript in WebView2, as implemented in the Literator POC.

## Overview

WebView2 provides **Host Objects** - a mechanism to expose Java objects to JavaScript. JavaScript code can call methods on these objects synchronously, and receive return values.

```
┌─────────────────────────────────────────────────────────────────────┐
│  JavaScript                                                         │
│  ─────────────────────────────────────────────────────────────────  │
│  chrome.webview.hostObjects.sync.editor.handleInput(...)            │
│                          │                                          │
│                          ▼                                          │
├─────────────────────────────────────────────────────────────────────┤
│  WebView2 Runtime (Chromium)                                        │
│  ─────────────────────────────────────────────────────────────────  │
│  IDispatch::GetIDsOfNames("handleInput") → DISPID                   │
│  IDispatch::Invoke(DISPID, args) → VARIANT result                   │
│                          │                                          │
│                          ▼                                          │
├─────────────────────────────────────────────────────────────────────┤
│  Java (DS_HostObject)                                               │
│  ─────────────────────────────────────────────────────────────────  │
│  HostMethodHandler.invoke(Object[] args) → Object result            │
└─────────────────────────────────────────────────────────────────────┘
```

## The COM IDispatch Interface

Host objects use the Windows COM **IDispatch** interface for late binding. This is the same mechanism used by VBScript, JScript, and automation clients.

### IDispatch Methods

| Method | Purpose |
|--------|---------|
| `GetIDsOfNames` | Converts method name string to numeric DISPID |
| `Invoke` | Calls the method by DISPID with arguments, returns result |
| `GetTypeInfoCount` | Returns 0 (no type info provided) |
| `GetTypeInfo` | Returns E_NOTIMPL |

### Call Sequence

When JavaScript executes `host.methodName(arg1, arg2)`:

1. **GetIDsOfNames** - WebView2 calls with `"methodName"` → Java returns DISPID (e.g., 1)
2. **Invoke** - WebView2 calls with DISPID=1, args in DISPPARAMS → Java executes handler, returns VARIANT

## DS_HostObject Implementation

`DS_HostObject` (`com.sodol.japp.webview2.DS_HostObject`) creates an IDispatch COM object using Java's Foreign Function & Memory API.

### Registration

```java
DS_HostObject hostObject = new DS_HostObject(arena, "editor");

hostObject.addMethod("handleInput", args -> {
    String inputType = (String) args[0];
    String data = (String) args[1];
    // ... process input ...
    return jsonResult;  // String returned to JavaScript
});

webView.addHostObjectToScript("editor", hostObject);
```

### Method Handler Interface

```java
@FunctionalInterface
public interface HostMethodHandler {
    Object invoke(Object[] args);
}
```

Handlers receive arguments as `Object[]` and return a value. The return value is converted to a COM VARIANT.

## Data Type Marshalling

### JavaScript → Java (Arguments)

| JavaScript Type | COM VARIANT Type | Java Type |
|-----------------|------------------|-----------|
| `number` (int)  | VT_I4            | `Integer` |
| `number` (float)| VT_R8            | `Double`  |
| `string`        | VT_BSTR          | `String`  |
| `boolean`       | VT_BOOL          | `Boolean` |
| `null`/`undefined` | VT_EMPTY      | `null`    |

### Java → JavaScript (Return Values)

| Java Type | COM VARIANT Type | JavaScript Type |
|-----------|------------------|-----------------|
| `Integer`, `Long` | VT_I4       | `number`        |
| `Double`, `Float` | VT_R8       | `number`        |
| `String`  | VT_BSTR          | `string`        |
| `Boolean` | VT_BOOL          | `boolean`       |
| `null`    | VT_EMPTY         | `undefined`     |

### String Handling (BSTR)

COM strings are BSTRs (Basic Strings) - UTF-16LE with a 4-byte length prefix. DS_HostObject uses `SysAllocString` from `oleaut32.dll` to create proper BSTRs.

```java
// Reading BSTR from JavaScript
private String readBstr(MemorySegment bstr) {
    long bstrAddr = bstr.address();
    // Length is 4 bytes BEFORE the string data
    MemorySegment lengthPtr = MemorySegment.ofAddress(bstrAddr - 4);
    int byteLength = lengthPtr.get(ValueLayout.JAVA_INT, 0);
    byte[] bytes = bstr.reinterpret(byteLength).toArray(ValueLayout.JAVA_BYTE);
    return new String(bytes, StandardCharsets.UTF_16LE);
}
```

## JavaScript Access Patterns

### Synchronous Access

```javascript
const host = chrome.webview.hostObjects.sync.editor;
const result = host.handleInput("insertText", "a", "p1", 5);
// result is available immediately
```

### Asynchronous Access

```javascript
const host = chrome.webview.hostObjects.editor;  // no 'sync'
host.handleInput("insertText", "a", "p1", 5).then(result => {
    // result available in promise
});
```

The Literator POC uses **synchronous** access for minimal latency.

## Literator POC Communication Pattern

### Event Flow

```
User types 'a'
     │
     ▼
beforeinput event (JavaScript)
     │
     ├── e.preventDefault()  ← CRITICAL: stops browser from modifying DOM
     │
     ▼
editor.handleInput("insertText", "a", "p1", 5)
     │
     ▼
Java: update document model, return JSON commands
     │
     ▼
JavaScript: executeCommands(commands)
     │
     ├── setText("p1", "Hello a")
     └── setCaret("p1", 6)
```

### Command Response Format

Java returns JSON describing DOM operations for JavaScript to execute:

```json
{
  "commands": [
    {"type": "setText", "elementId": "p1", "text": "Hello a"},
    {"type": "setCaret", "elementId": "p1", "offset": 6}
  ]
}
```

### Command Types

| Command | Fields | Purpose |
|---------|--------|---------|
| `setText` | elementId, text | Set element's textContent |
| `setInnerHtml` | elementId, html | Set element's innerHTML (for formatting) |
| `createElement` | tag, id, text, afterId | Create and insert element |
| `removeElement` | elementId | Remove element from DOM |
| `setCaret` | elementId, offset | Position caret in text node |
| `setSelection` | startId, startOffset, endId, endOffset | Set selection range |
| `regenerateBody` | html | Replace entire body (fallback) |

## Architecture Principles

### Java is Authoritative

- All editing logic lives in Java
- JavaScript only captures events and executes DOM commands
- Document model exists only in Java
- Browser is a rendering layer, not a data store

### Synchronous for Latency

- Synchronous host object calls ensure sub-50ms response
- Measured latency: 3-23ms keystroke to character visible
- Asynchronous would add unpredictable delays

### IDs for Addressability

- Every paragraph has a unique 4-character ID
- Every inline format (bold/italic span) has a unique ID
- Commands reference elements by ID, not DOM path
- IDs survive DOM regeneration

## Files

| File | Purpose |
|------|---------|
| `DS_HostObject.java` | Generic IDispatch implementation |
| `DS_WebView2.java` | WebView2 wrapper, `addHostObjectToScript()` |
| `LiteratorEditorHost.java` | Editor-specific host object |
| `LiteratorDocument.java` | Document model |

## Limitations

1. **Single-threaded** - All COM calls happen on the SWT UI thread
2. **No complex types** - Only primitives and strings marshal automatically
3. **No callbacks** - Java cannot call JavaScript methods on host objects
4. **Windows only** - COM/IDispatch is Windows-specific

## Future Improvements

The current implementation uses string-based HTML generation. A cleaner approach would:

1. Define Element/Attribute abstractions in Java
2. Send structured element operations (not HTML strings) to JavaScript
3. Have JavaScript build DOM from element descriptions

This would eliminate HTML string manipulation and make the Java↔JS contract explicit.
