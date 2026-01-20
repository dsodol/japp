# WebView2 FFM Integration - Proof of Concept

**Package:** `com.sodol.poc.webview2`

A proof of concept demonstrating Microsoft WebView2 browser control integration with Java using the Foreign Function & Memory (FFM) API and SWT.

## 🎯 Features

- **Pure Java** - No JNI code required, uses Java 22+ FFM API
- **SWT Integration** - Resizable panels with WebView2 in center
- **Full Browser Controls** - Back, Forward, Reload, Stop, URL bar
- **HTML Content** - Load HTML directly via `navigateToString()`
- **Async Initialization** - CompletableFuture-based API
- **COM Callbacks** - Proper IUnknown implementation via upcalls

## 📋 Requirements

| Requirement | Version | Notes |
|-------------|---------|-------|
| Java | 22+ (25 recommended) | FFM is standard in Java 22+ |
| OS | Windows 10/11 x64 | WebView2 is Windows-only |
| WebView2 Runtime | Latest | Usually pre-installed |
| SWT | 4.x | Windows x64 version |

## 📁 Project Structure

```
webview2-poc/
├── src/
│   ├── com/sodol/poc/webview2/    # Our wrapper code
│   │   ├── ComCallback.java           # IUnknown base implementation
│   │   ├── EnvironmentCompletedHandler.java
│   │   ├── ControllerCompletedHandler.java
│   │   ├── WebView2Browser.java       # High-level browser API
│   │   ├── WebView2Panel.java         # SWT Composite wrapper
│   │   ├── WebView2Demo.java          # Demo application
│   │   └── package-info.java          # Package documentation
│   │
│   └── dev/webview2/ffi/          # jextract-generated (~573 files, filtered)
│       ├── WebView2.java
│       ├── ICoreWebView2.java
│       └── ...
│
├── lib/                           # Dependencies (you provide)
│   ├── swt.jar
│   └── WebView2Loader.dll
│
├── out/                           # Compiled classes (generated)
├── doc/                           # Javadoc (generated)
│
├── build.bat                      # Build script
├── run.bat                        # Run script
├── run-debug.bat                  # Run with debug logging
└── README.md
```

## 🚀 Quick Start

### 1. Download Dependencies

**SWT:**
1. Go to https://download.eclipse.org/eclipse/downloads/
2. Select latest release → "SWT Binary and Source"
3. Download `swt-*-win32-win32-x86_64.zip`
4. Extract `swt.jar` to `lib/`

**WebView2Loader.dll:**
1. Go to https://www.nuget.org/packages/Microsoft.Web.WebView2
2. Download package, rename to `.zip`, extract
3. Copy `runtimes/win-x64/native/WebView2Loader.dll` to `lib/`

### 2. Build

```batch
build.bat
```

This compiles:
- ~573 FFI classes (WebView2-specific only)
- 6 POC classes
- Generates Javadoc in `doc/`

### 3. Run

```batch
run.bat
```

Or with debug logging:
```batch
run-debug.bat
```

## 🏗️ Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                        WebView2Demo.java                         │
│                    (SWT Shell + Resizable Panels)                │
├─────────────────────────────────────────────────────────────────┤
│                        WebView2Panel.java                        │
│                   (SWT Composite + Lifecycle)                    │
├─────────────────────────────────────────────────────────────────┤
│                       WebView2Browser.java                       │
│              (High-level API, Arena management)                  │
├─────────────────────────────────────────────────────────────────┤
│   EnvironmentCompletedHandler    ControllerCompletedHandler      │
│                 (COM Callback Implementations)                   │
├─────────────────────────────────────────────────────────────────┤
│                        ComCallback.java                          │
│            (IUnknown: QueryInterface/AddRef/Release)             │
├─────────────────────────────────────────────────────────────────┤
│                   dev.webview2.ffi.* (~573)                      │
│          (WebView2-specific jextract bindings)                   │
├─────────────────────────────────────────────────────────────────┤
│                     java.lang.foreign (FFM)                      │
├─────────────────────────────────────────────────────────────────┤
│                      WebView2Loader.dll                          │
│                    (Microsoft native library)                    │
└─────────────────────────────────────────────────────────────────┘
```

## 🎨 Demo Application

The demo (`WebView2Demo.java`) creates a window with three resizable panels:

```
┌──────────┬─────────────────────────────────┬──────────┐
│          │  ◀ ▶ ↻ ✕ [URL Bar........] Go 🏠 │          │
│ Bookmarks├─────────────────────────────────┤   Log    │
│          │                                 │          │
│ • Google │                                 │ [12:00]  │
│ • GitHub │      WebView2 Browser           │ Init...  │
│ • SO     │                                 │ [12:01]  │
│ • Wiki   │                                 │ Ready    │
│          │                                 │          │
│ [Demo]   │                                 │ [Clear]  │
├──────────┴─────────────────────────────────┴──────────┤
│ Status: Ready                    com.sodol.poc v1.0   │
└───────────────────────────────────────────────────────┘
```

## 📖 API Usage

### Basic Usage

```java
// Create panel in SWT composite
WebView2Panel panel = new WebView2Panel(parent, SWT.NONE);
panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

// Initialize (async)
panel.initialize()
    .thenRun(() -> {
        panel.navigate("https://www.google.com");
    })
    .exceptionally(ex -> {
        System.err.println("Error: " + ex.getMessage());
        return null;
    });
```

### Lower-Level API

```java
// Direct browser control
WebView2Browser browser = new WebView2Browser(hwnd);
browser.initialize()
    .thenRun(() -> {
        browser.setBounds(0, 0, 800, 600);
        browser.setVisible(true);
        browser.navigate("https://example.com");
    });

// Navigation
browser.goBack();
browser.goForward();
browser.reload();
browser.stop();

// HTML content
browser.navigateToString("<html><body>Hello!</body></html>");

// Cleanup
browser.close();
```

## 🔧 Troubleshooting

### "Failed to create environment"
- Ensure WebView2 Runtime is installed
- Check Windows Event Viewer for errors
- Run `run-debug.bat` for verbose logging

### "HRESULT 0x80070002" (File not found)
- `WebView2Loader.dll` not in `java.library.path`
- Verify `lib/WebView2Loader.dll` exists
- Check `-Djava.library.path=out` in run script

### "UnsatisfiedLinkError"
- Wrong DLL architecture (need x64 for 64-bit Java)
- DLL not accessible

### SWT Issues
- Ensure SWT JAR matches your OS/architecture
- Add `--add-opens java.base/java.lang=ALL-UNNAMED`

## 📚 Documentation

After building, open `doc/index.html` for Javadoc.

Key classes:
- `WebView2Panel` - SWT integration
- `WebView2Browser` - Core browser API
- `ComCallback` - COM callback base class

## 🔬 How It Works

### COM Callbacks via FFM

WebView2 uses COM interfaces with callbacks. FFM handles this through "upcalls":

```java
// Create method handle for Java method
MethodHandle mh = MethodHandles.lookup()
    .findVirtual(MyClass.class, "invoke", ...)
    .bindTo(this);

// Create native function pointer
MemorySegment stub = Linker.nativeLinker()
    .upcallStub(mh, descriptor, arena);

// Set in vtable
vtbl.set(ADDRESS, offset, stub);
```

### Initialization Sequence

```
1. CreateCoreWebView2EnvironmentWithOptions()
   └─→ EnvironmentCompletedHandler.invoke(env)
   
2. env.CreateCoreWebView2Controller(hwnd)
   └─→ ControllerCompletedHandler.invoke(ctrl)
   
3. ctrl.get_CoreWebView2()
   └─→ webview ready for Navigate(), etc.
```

## 📄 License

This proof of concept is provided as-is for educational purposes.

- WebView2: Microsoft license
- SWT: Eclipse Public License
- jextract output: Based on WebView2 headers

---

**Package:** `com.sodol.poc.webview2`  
**Java:** 25  
**Platform:** Windows x64
