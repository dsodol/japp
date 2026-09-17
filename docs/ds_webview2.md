# DS WebView2 Implementation

**Purpose:** This document tracks the evolution of WebView2 implementation in japp. Changes are incremental — we keep all hypotheses and history to avoid repeating mistakes. WebView2 is complex and is a project on its own.

---

## 1. Current State (2026-01-20)

### 1.1 File Locations

| Type | Location | Notes |
|------|----------|-------|
| FFI sources (reference) | `src_ref/dev/webview2/ffi/` | Original jextract output, not compiled |
| FFI sources (local) | `src/main/java/com/sodol/japp/webview2/ffi/` | Repackaged FFI bindings, compiled |
| Reusable control | `src/main/java/com/sodol/japp/webview2/DS_WebView2.java` | Main reusable SWT control |
| Host object wrapper | `src/main/java/com/sodol/japp/webview2/DS_HostObject.java` | IDispatch implementation for JS→Java calls |
| Test frames | `src/main/java/com/sodol/japp/subapps/webview2/` | VW_01 to VW_04, Interop test frames |
| Test data | `data/webview2_test/` | HTML and JS for testing |
| Dependency analyzer | `src_ffi_analysis/DependencyAnalyzer.java` | Utility to extract FFI dependencies |

### 1.2 Implementation Overview

**WebView2Frame.java** — Singleton frame hosting WebView2 browser control.
- Contains `WebView2Control` as private inner class (~670 lines)
- Uses Java FFM (Foreign Function & Memory API) for COM interop
- No native DLL dependency beyond WebView2 runtime itself

**Supported operations:**
- `navigate(url)` — load a URL
- `executeScript(script, callback)` — run JavaScript, receive JSON result
- `addMessageListener(listener)` — receive messages from JS via `chrome.webview.postMessage()`
- `addScriptToExecuteOnDocumentCreated(script, callback)` — inject JS before page scripts
- `addWebResourceRequestedFilter(uri, context)` + `addWebResourceRequested(handler)` — intercept requests
- `callDevToolsProtocolMethod(method, params, callback)` — call Chrome DevTools Protocol
- `addHostObjectToScript(name, hostObject)` — expose Java objects to JavaScript

**Supporting files:**
- `EditorController.java` — Editor POC controller
- `DomOps.java` — DOM abstraction layer
- `data/webview2_test/webview2_sample.html` — basic test page
- `data/webview2_test/editor.html` — editor POC HTML
- `data/webview2_test/editor_events.js` — editor event handling
- `data/webview2_test/dom_ops.js` — DOM operations JavaScript

### 1.3 WebView2 Initialization Sequence

```
1. CreateCoreWebView2EnvironmentWithOptions(NULL, userDataPath, NULL, envHandler)
   └─► ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler::Invoke(hr, env)
       │
2.     └─► env->CreateCoreWebView2Controller(hwnd, ctrlHandler)
           └─► ICoreWebView2CreateCoreWebView2ControllerCompletedHandler::Invoke(hr, ctrl)
               │
3.             └─► ctrl->get_CoreWebView2(&webview)
                   ctrl->put_Bounds(rect)
                   webview->Navigate(url)
```

### 1.4 COM Reference Counting

Critical for avoiding crashes:
- Call `AddRef()` on controller and webview after receiving them
- Call `Release()` in `close()` method
- Call `Close()` on controller before releasing

### 1.5 Threading Model

- COM callbacks fire on different threads than SWT
- Use `volatile long` addresses instead of `MemorySegment` fields for cross-thread safety
- Use `Arena.ofShared()` for memory segments that cross thread boundaries
- Dispatch to SWT thread via `display.asyncExec()`

---

## 2. Design Decisions

### 2.1 Base Class for Reusable Control

**Decision:** `Control` is the correct base class.

**Rationale:**
- Minimal — provides HWND, bounds, events (exactly what WebView2 needs)
- Semantically honest — "I am a control that displays content"
- No baggage — no child management, no layout assumptions from Composite
- Full control — if we need something (like WS_CLIPCHILDREN), we add it explicitly

**Rejected alternatives:**
- `Composite` — SWT Browser uses this, but it's semantically wrong ("container for children"). SWT's Browser team made choices for their context (cross-platform, multiple backends, enterprise compatibility) — not for us.
- `Canvas` — for custom painting, which we don't do. WebView2 renders itself.
- `Scrollable` — WebView2 handles its own scrolling.

### 2.2 FFM vs SWT's Approach

| Aspect | SWT Edge | Our WebView2Control |
|--------|----------|---------------------|
| Native binding | `WebView2Loader.dll` + internal COM wrappers | Pure Java FFM + jextract bindings |
| COM handling | SWT callback system (`CreateSwtWebView2Callback`) | Manual vtable with upcall stubs |
| Dependency | Tightly coupled to SWT internals | Standalone, uses only FFM |

Our approach is preferred because:
- No native DLL dependency (beyond WebView2 runtime)
- Pure Java — easier to debug and understand
- Not tied to SWT's internal abstractions

---

## 3. History

### 2026-01-19: Initial Working Implementation

- WebView2 integration working with FFM
- COM AddRef/Release implemented correctly
- User data folder set to `data_runtime/webview2_userdata`
- ExecuteScript support with Test JS button
- DOM abstraction layer and Editor POC added

### 2026-01-20: Code Organization

- Moved to dedicated `webview2` subapp for clear separation
- Documented design decisions
- Planned refactoring to `DS_WebView2 extends Control`

### 2026-01-20: DS_WebView2 Reusable Control

**Goal:** Create a standalone reusable SWT control instead of inner class approach.

**Implementation:**
1. **Dependency Analysis** — Created `DependencyAnalyzer.java` utility using Javassist to extract all FFI class dependencies from compiled bytecode
2. **Local FFI Bindings** — Copied 76 required FFI classes from `src_ref/dev/webview2/ffi/` to `src/main/java/com/sodol/japp/webview2/ffi/`, repackaged to `com.sodol.japp.webview2.ffi`
3. **DS_WebView2.java** — Created reusable control extending `DS_CustomControl`
4. **VW_03_Frame** — Test frame using the new control

**Code Improvements:**
- Replaced hardcoded class references with `this.getClass()` for `findVirtual()` calls
- Replaced hardcoded class references with `MethodHandles.lookup().lookupClass()` for `findStatic()` calls
- Fixed redundant `LoggerFactory.getLogger()` calls in static methods — now uses existing `log` field

**Files Created:**
- `src/main/java/com/sodol/japp/webview2/DS_WebView2.java`
- `src/main/java/com/sodol/japp/webview2/ffi/*.java` (76 files)
- `src/main/java/com/sodol/japp/subapps/webview2/VW_03_Frame.java`
- `src_ffi_analysis/DependencyAnalyzer.java`

### 2026-01-20: DPI Scaling Fix

**Problem:** WebView2 did not fill its parent container on high-DPI displays (e.g., 150% scaling). It worked correctly on 100% DPI machines.

**Root Cause:** `updateBounds()` used SWT's `host.getClientArea()` which returns coordinates in SWT points (scaled by DPI). WebView2's `put_Bounds()` expects physical pixels.

```java
// WRONG - returns scaled SWT points
Rectangle r = host.getClientArea();
```

**Solution:** Use Win32 `GetClientRect()` directly, which returns physical pixels when the process is Per-Monitor-DPI-Aware (which japp is — see `BaseApp_GUI_Foundation.java:276`).

```java
// CORRECT - returns physical pixels
RECT r = new RECT();
OS.GetClientRect(hwnd, r);
```

**Key Insight:** The behavior of `GetClientRect()` depends on the process DPI awareness mode:
- DPI Unaware: returns virtualized/scaled values (system lies)
- Per-Monitor DPI Aware V2: returns physical pixels

Since japp calls `User32.SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2)` before creating the Display, `GetClientRect()` returns physical pixels.

**Lesson:** When interfacing with native APIs that expect pixel coordinates (like WebView2), always use Win32 functions (`OS.GetClientRect`) rather than SWT abstractions (`getClientArea()`) which may apply DPI scaling.

### 2026-01-20: Script Injection (Interop Phase 1)

**Goal:** Implement `AddScriptToExecuteOnDocumentCreated` - inject JavaScript that runs before any page scripts.

**API Added:**
```java
webView.addScriptToExecuteOnDocumentCreated(script, scriptId -> {
    // scriptId can be used to remove the script later
});
```

**Implementation Notes:**
- Reused `ICoreWebView2ExecuteScriptCompletedHandlerVtbl` since both handlers have identical `Invoke(HRESULT, LPCWSTR)` signature
- Script persists across navigations until explicitly removed

**Test Frame:** `VW_Interop_Test_01` - validates script injection works by:
1. Injecting script that sets `window.injectedValue = "INJECTED_BY_JAVA"`
2. Loading test HTML that reads `window.injectedValue`
3. Verifying the value was available before page scripts ran

**Interop Test Frame Naming Scheme:**
| Frame | Feature |
|-------|---------|
| `VW_Interop_Test_01` | Script Injection |
| `VW_Interop_Test_02` | Resource Interception |
| `VW_Interop_Test_03` | DevTools Protocol |
| `VW_Interop_Test_04` | Host Objects |

### 2026-01-20: Resource Interception (Interop Phase 2)

**Goal:** Intercept HTTP requests and provide custom responses from Java (virtual files).

**API Added:**
```java
// 1. Register URL pattern to intercept (context 0 = ALL resources)
webView.addWebResourceRequestedFilter("https://virtual.local/*", 0);

// 2. Register handler for intercepted requests
webView.addWebResourceRequested(request -> {
    log.info("Intercepted: {} {}", request.getMethod(), request.getUri());

    // Provide custom response
    byte[] body = "{\"hello\": \"from Java\"}".getBytes(StandardCharsets.UTF_8);
    request.setResponse(200, "OK", "application/json", body);
});
```

**Implementation Notes:**
- Uses `ICoreWebView2WebResourceRequestedEventHandler` for event handling
- Creates `IStream` via `CreateStreamOnHGlobal` (from `ole32.dll`, lazy-loaded) + `IStream::Write` for response body
- Response created via `ICoreWebView2Environment::CreateWebResourceResponse`
- Handler callback receives `WebResourceRequestInfo` with URI, method, and `setResponse()` capability
- **CORS headers required:** Responses must include `Access-Control-Allow-Origin: *` for fetch to work

**Gotchas:**
- `CreateStreamOnHGlobal` is in `ole32.dll`, not WebView2Loader.dll — requires manual FFM downcall via `SymbolLookup.libraryLookup()`
- Must seek IStream back to position 0 after writing, before passing to WebView2
- Without CORS headers, fetch() fails with "TypeError: Failed to fetch" even though interception succeeds

**FFI Files Added:**
- `ICoreWebView2WebResourceRequestedEventHandler.java` + Vtbl
- `ICoreWebView2WebResourceRequestedEventArgs.java` + Vtbl
- `ICoreWebView2WebResourceRequest.java` + Vtbl
- `ICoreWebView2WebResourceResponse.java` + Vtbl
- `IStream.java` + Vtbl

**Test Frame:** `VW_Interop_Test_02` - validates resource interception by:
1. Adding filter for `https://virtual.local/*`
2. Registering handler that returns JSON
3. Loading HTML page that fetches virtual URL
4. Verifying fetch received Java-provided response

### 2026-01-20: DevTools Protocol (Interop Phase 3)

**Goal:** Call Chrome DevTools Protocol methods from Java.

**API Added:**
```java
webView.callDevToolsProtocolMethod("Browser.getVersion", "{}", result -> {
    // result is JSON string with version info
});

webView.callDevToolsProtocolMethod("DOM.getDocument", "{}", result -> {
    // result is JSON with DOM tree
});
```

**Implementation Notes:**
- Uses `ICoreWebView2CallDevToolsProtocolMethodCompletedHandler` for callback
- Handler has same `Invoke(HRESULT, LPCWSTR)` signature as ExecuteScriptCompletedHandler
- Result is always a JSON string (CDP responses are JSON-RPC style)

**Useful CDP Methods:**
| Method | Description |
|--------|-------------|
| `Browser.getVersion` | Browser and V8 version info |
| `DOM.getDocument` | DOM tree root node |
| `Page.getFrameTree` | Frame/iframe hierarchy |
| `Page.captureScreenshot` | Capture page as base64 PNG |
| `Network.enable` | Start network event monitoring |

**FFI Files Added:**
- `ICoreWebView2CallDevToolsProtocolMethodCompletedHandler.java` + Vtbl

**Test Frame:** `VW_Interop_Test_03` - validates DevTools Protocol by:
1. Loading a test HTML page
2. Calling various CDP methods (Browser.getVersion, DOM.getDocument, Page.getFrameTree)
3. Displaying JSON results

**Reference:** https://chromedevtools.github.io/devtools-protocol/

### 2026-01-20: Host Objects (Interop Phase 4)

**Goal:** Expose Java objects to JavaScript via `AddHostObjectToScript`. JavaScript can call methods on Java objects directly.

**API Added:**
```java
// Create host object
DS_HostObject hostObject = new DS_HostObject(Arena.ofShared(), "testHost");

// Register methods
hostObject.addMethod("add", args -> {
    int a = ((Number) args[0]).intValue();
    int b = ((Number) args[1]).intValue();
    return a + b;
});

hostObject.addMethod("greet", args -> {
    String name = args.length > 0 ? args[0].toString() : "Guest";
    return "Hello, " + name + "!";
});

// Expose to JavaScript
webView.addHostObjectToScript("testHost", hostObject);
```

**JavaScript Usage:**
```javascript
// Synchronous access
const host = chrome.webview.hostObjects.sync.testHost;
const result = host.add(2, 3);      // returns 5
const greeting = host.greet("World"); // returns "Hello, World!"
```

**Implementation Notes:**

1. **Pure IDispatch without Type Library** — Unlike Microsoft's official sample which uses `ITypeInfo::Invoke` with a .tlb file, our implementation manually handles `GetIDsOfNames` and `Invoke`.

2. **PROPERTYGET vs METHOD Flag Handling** — WebView2's sync proxy first calls `Invoke` with `DISPATCH_PROPERTYGET` (flags=2) to check if the member is a property. For methods, we return `DISP_E_MEMBERNOTFOUND`, which triggers WebView2 to retry with `DISPATCH_METHOD` (flags=1) and include arguments.

3. **BSTR String Handling** — Uses `SysAllocString` from `oleaut32.dll` for creating BSTR return values. Reading BSTR requires accessing length at `address - 4` (BSTR stores length prefix before string data).

4. **VARIANT Conversion:**
   | VT Code | Java Type | Notes |
   |---------|-----------|-------|
   | VT_I4 (3) | Integer | 32-bit int |
   | VT_R8 (5) | Double | 64-bit float |
   | VT_BSTR (8) | String | Via SysAllocString |
   | VT_BOOL (11) | Boolean | -1=true, 0=false |
   | VT_DISPATCH (9) | IDispatch* | For host object itself |

5. **IAgileObject Support** — QueryInterface returns S_OK for IAgileObject (marker interface for cross-apartment access), though WebView2 doesn't appear to require it.

**Gotchas:**
- WebView2 queries for several unknown internal IIDs during registration — returning `E_NOINTERFACE` for these is fine
- DISPPARAMS arguments are in **reverse order** in `rgvarg` array
- All COM callbacks must be wrapped in try-catch to prevent crashes

**FFI Files Added:**
- `IDispatch.java` + `IDispatchVtbl.java` — Core IDispatch interface
- `tagVARIANT.java`, `VARIANT.java`, `VARIANTARG.java` — VARIANT type
- `tagDISPPARAMS.java`, `DISPPARAMS.java` — Invoke arguments
- `tagEXCEPINFO.java`, `EXCEPINFO.java` — Error info
- `tagDEC.java` — VARIANT union member

**Files Created:**
- `src/main/java/com/sodol/japp/webview2/DS_HostObject.java` — IDispatch wrapper (~640 lines)
- `src/main/java/com/sodol/japp/subapps/webview2/VW_Interop_Test_04.java` — Test frame

**Test Frame:** `VW_Interop_Test_04` - validates host objects by:
1. Registering host object with `add`, `greet`, `multiply` methods
2. HTML page has test buttons that call Java methods from JavaScript
3. Verifies return values are correctly passed back

**References:**
- [GitHub Issue #4803](https://github.com/MicrosoftEdge/WebView2Feedback/issues/4803) — PROPERTYGET behavior explanation
- [GitHub Issue #513](https://github.com/MicrosoftEdge/WebView2Feedback/issues/513) — Sync proxy issues and solutions

---

### 2026-09-16: Native Script Failure Diagnostics and Callback Lifetime

ExecuteScript, document-created scripts and DevTools calls now record native dispatch/completion
failures with HRESULT, browser identity and input length. Scripts and returned message contents
are not logged. An immediate failed HRESULT completes the callback with null instead of leaving
the caller waiting for a completion that will not arrive.

Native callback holders remain alive with their arena, but release the application consumer when
completed. The same consumer cannot run twice if a rejected dispatch is followed by a late callback.
This avoids retaining completed transcript batches for the lifetime of the browser.

## 4. Known Issues / TODO

- [x] Refactor `WebView2Control` to `DS_WebView2 extends DS_CustomControl` (proper SWT widget) — Done 2026-01-20
- [x] Script Injection (`AddScriptToExecuteOnDocumentCreated`) — Done 2026-01-20
- [x] Resource Interception (`AddWebResourceRequestedFilter`, `add_WebResourceRequested`) — Done 2026-01-20
- [x] DevTools Protocol (`CallDevToolsProtocolMethod`) — Done 2026-01-20
- [x] Host Objects (`AddHostObjectToScript`) — Done 2026-01-20
- [ ] Investigate if `WS_CLIPCHILDREN` window style is needed
- [ ] Add navigation controls (back, forward, refresh)
- [ ] Add navigation events (started, completed, failed)
- [ ] Handle DevTools (F12)

---

## 5. References

- [Getting Started with WebView2 in Win32](https://learn.microsoft.com/en-us/microsoft-edge/webview2/get-started/win32)
- [Official WebView2Samples GitHub Repository](https://github.com/MicrosoftEdge/WebView2Samples)
- [AppWindow.cpp - Main C++ reference implementation](https://github.com/MicrosoftEdge/WebView2Samples/blob/main/SampleApps/WebView2APISample/AppWindow.cpp)
- [ICoreWebView2Controller API Reference](https://learn.microsoft.com/en-us/microsoft-edge/webview2/reference/win32/icorewebview2controller)
- [Pure C Implementation Example (GitHub Issue #1124)](https://github.com/MicrosoftEdge/WebView2Feedback/issues/1124)
