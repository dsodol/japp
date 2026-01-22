# WinGUI: Custom Windows GUI Framework via FFM

## 1. Why This Project Exists

SWT (Standard Widget Toolkit) has served japp well, but it carries baggage:

1. **Cross-platform abstraction** — SWT abstracts Windows, Linux, macOS. We only need Windows. Every line of platform-switching code is dead weight.

2. **Complexity** — SWT's internals are hard to trace. When something goes wrong, debugging leads through layers of indirection, native callbacks, and platform-specific code paths.

3. **Control** — SWT decides how widgets behave. We compile it from source with modifications, but we're still working within someone else's architecture.

4. **Philosophy mismatch** — SWT uses private fields, final classes, and enterprise patterns. DS Java Guide prefers protected fields, method override for extension, and direct traceability.

WinGUI is an experiment: can we build something simpler that does exactly what we need?

---

## 2. Design Principles

### Convenience, Not Restriction

win_gui provides abstractions for **convenience**, not for hiding or restricting access.

```
Client code
    ↓ (uses for convenience)
win_gui abstractions (WinApp, WinWindow, FontData, etc.)
    ↓ (built on top of)
FFM bindings (Windows_h, comdlg32, etc.)
    ↓
Win32 API
```

**Key principle:** Client can work at ANY level. The higher levels make common tasks easier, but nothing prevents access to lower levels.

- Client uses `WinWindow` for convenience — but CAN call `Windows_h.CreateWindowExW()` directly if needed
- Client uses `FontDialog.show()` for convenience — but CAN call `Windows_h.ChooseFontW()` directly if needed
- All FFM bindings are accessible, not hidden

### Zero-Config with Full Customization

Classes should work out of the box with sensible defaults, while allowing full customization when needed.

**Pattern:**
```java
public class WinApp {
    // Zero-config constructor — sensible defaults
    public WinApp() {
        setDpiAwareness(DPI_PER_MONITOR_V2);  // default
        initApp();
    }

    // Constructor with customization
    public WinApp(long dpiAwareness) {
        setDpiAwareness(dpiAwareness);
        initApp();
    }

    // Methods accessible for direct use
    public void setDpiAwareness(long context) { ... }

    // Constants exposed for client use
    public static final long DPI_PER_MONITOR_V2 = -4L;
    public static final long DPI_SYSTEM_AWARE = -2L;
}
```

**Usage:**
```java
// Zero-config — just works
WinApp app = new WinApp();

// Or customize if needed
WinApp app = new WinApp(WinApp.DPI_SYSTEM_AWARE);

// Or call methods directly
WinApp app = new WinApp();
app.setDpiAwareness(WinApp.DPI_UNAWARE);
```

### DPI Handling

win_gui sets Per Monitor V2 DPI awareness by default. This means:

- Windows gives raw pixel values — no automatic scaling
- Font size 12 means 12 logical units (not points)
- Values passed to win_gui are used as-is, no conversion

**If client needs conversion:** Client does it, not the framework.

```java
// Client converts points to logical units if needed
int pointSize = 12;
int logicalUnits = pointSize * dpi / 72;
window.setFontData(new FontData("Segoe UI", logicalUnits));
```

The framework does not impose DPI conversion logic. Client decides what values mean.

### Protected Fields, Method Override

Following DS Java Guide:

- Fields are `protected`, not `private` — subclasses can access
- Behavior customization via method override, not listeners
- No dependency injection, no factories — direct construction

```java
// Customize via subclass and override
Button saveButton = new Button("Save", 20, 60, 100, 30) {
    @Override
    protected void onClick() {
        saveDocument();
    }
};
```

---

## 3. Architecture Overview

### The Three-Layer Design

```
┌─────────────────────────────────────────────────────────────┐
│                    Layer 3: WIDGETS                         │
│                                                             │
│   Button.java    Label.java    ComboBox.java               │
│                                                             │
│   "I am a button"  "I display text"  "I'm a dropdown"      │
│   onClick()        (no events)        onSelectionChanged() │
│                                                             │
│   Knows: identity, events to handle                         │
│   Doesn't know: Win32, handles, messages                    │
├─────────────────────────────────────────────────────────────┤
│                 Layer 2: ABSTRACTION                        │
│                                                             │
│   WinApp.java     WinWindow.java     WinControl.java       │
│                                                             │
│   Message loop    Window creation    Child control base     │
│   App lifecycle   WndProc dispatch   CreateWindowExW call   │
│   hwnd tracking   WM_COMMAND route   Control ID mgmt        │
│                                                             │
│   Knows: Win32 concepts, message handling                   │
│   Doesn't know: How to call native functions               │
├─────────────────────────────────────────────────────────────┤
│                  Layer 1: FFM BINDINGS                      │
│                                                             │
│   User32.java     Kernel32.java     GDI32.java             │
│                                                             │
│   CreateWindowExW  GetModuleHandle   CreateDC              │
│   RegisterClassExW CloseHandle       SelectObject          │
│   DefWindowProcW                     DeleteObject          │
│   GetMessageW                                               │
│   DispatchMessageW                                          │
│                                                             │
│   Knows: How to call Win32 via FFM                          │
│   Doesn't know: What those functions mean                   │
└─────────────────────────────────────────────────────────────┘
```

### Why This Separation Matters

**Testability**: Layer 3 widgets can be reasoned about without Win32 knowledge. A Button is a Button — it has text, it can be clicked.

**Maintainability**: When Win32 behaves unexpectedly, the bug is in Layer 2. When FFM has issues, it's Layer 1. When widget logic is wrong, it's Layer 3.

**Extensibility**: Adding a new widget means: (1) create a class in Layer 3, (2) return the right window class name and style, (3) handle the right notification codes. No FFM knowledge required.

**Traceability**: You can read a widget class and understand what it does. The Win32 mechanics are in a separate layer, visible when you need them, hidden when you don't.

---

## 3. Layer 1: FFM Bindings

### Location

`com.sodol.infra.windows` — existing package, extended as needed.

### Pattern

Each DLL gets its own class. Each function gets:
1. A private static MethodHandle (initialized in static block)
2. A public static wrapper method with Java-friendly signature
3. Related constants defined alongside

```java
public final class User32 {
    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup USER32;

    // Constants
    public static final int WS_OVERLAPPEDWINDOW = 0x00CF0000;
    public static final int WS_CHILD = 0x40000000;
    public static final int WS_VISIBLE = 0x10000000;

    // Method handles
    private static final MethodHandle createWindowExW;

    static {
        USER32 = SymbolLookup.libraryLookup("user32", Arena.global());

        createWindowExW = LINKER.downcallHandle(
            USER32.find("CreateWindowExW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.ADDRESS,      // HWND return
                ValueLayout.JAVA_INT,     // dwExStyle
                ValueLayout.ADDRESS,      // lpClassName
                ValueLayout.ADDRESS,      // lpWindowName
                ValueLayout.JAVA_INT,     // dwStyle
                ValueLayout.JAVA_INT,     // x
                ValueLayout.JAVA_INT,     // y
                ValueLayout.JAVA_INT,     // nWidth
                ValueLayout.JAVA_INT,     // nHeight
                ValueLayout.ADDRESS,      // hWndParent
                ValueLayout.ADDRESS,      // hMenu (or control ID)
                ValueLayout.ADDRESS,      // hInstance
                ValueLayout.ADDRESS       // lpParam
            )
        );
    }

    // Wrapper method
    public static long CreateWindowExW(int exStyle, String className, String windowName,
                                       int style, int x, int y, int width, int height,
                                       long hWndParent, long hMenu, long hInstance) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment classNameSeg = allocateWideString(arena, className);
            MemorySegment windowNameSeg = allocateWideString(arena, windowName);

            MemorySegment hwnd = (MemorySegment) createWindowExW.invokeExact(
                exStyle,
                classNameSeg,
                windowNameSeg,
                style,
                x, y, width, height,
                MemorySegment.ofAddress(hWndParent),
                MemorySegment.ofAddress(hMenu),
                MemorySegment.ofAddress(hInstance),
                MemorySegment.NULL
            );
            return hwnd.address();
        } catch (Throwable t) {
            throw new RuntimeException("CreateWindowExW failed", t);
        }
    }
}
```

### Functions Required for Phase 1

| Function | Purpose |
|----------|---------|
| RegisterClassExW | Register window class with wndproc |
| CreateWindowExW | Create windows and controls |
| DefWindowProcW | Default message handling |
| GetMessageW | Retrieve message from queue |
| TranslateMessage | Keyboard translation |
| DispatchMessageW | Send message to wndproc |
| PostQuitMessage | Signal app termination |
| SendMessageW | Send message directly |
| DestroyWindow | Close a window |
| SetWindowTextW | Set control text |
| GetWindowTextW | Get control text |
| GetWindowTextLengthW | Get text buffer size |

---

## 4. Layer 2: Win32 Abstraction

### WinApp: Application Lifecycle

WinApp manages the message loop — the heart of any Windows GUI application.

```java
public class WinApp {
    protected long hInstance;
    protected boolean running;

    public WinApp() {
        this.hInstance = Kernel32.GetModuleHandle(null);
    }

    public void run() {
        running = true;
        // MSG structure: 28 bytes on x64
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment msg = arena.allocate(48); // oversized for safety

            while (running) {
                int result = User32.GetMessageW(msg, 0, 0, 0);
                if (result == 0 || result == -1) {
                    break; // WM_QUIT or error
                }
                User32.TranslateMessage(msg);
                User32.DispatchMessageW(msg);
            }
        }
    }

    public void quit() {
        running = false;
        User32.PostQuitMessage(0);
    }
}
```

### WinWindow: Window Management

WinWindow handles window creation and the window procedure.

The critical insight: Win32 calls a C function pointer (WNDPROC) for every message. We create an upcall stub that routes to Java:

```java
public class WinWindow {
    // Static: one wndproc stub shared by all windows
    protected static final MemorySegment wndProcStub;
    protected static final Map<Long, WinWindow> hwndMap = new ConcurrentHashMap<>();

    // Instance
    protected long hwnd;
    protected String title;
    protected WinApp app;
    protected List<WinControl> children = new ArrayList<>();
    protected int nextControlId = 100;

    static {
        // Create upcall stub once
        MethodHandle wndProcMethod = MethodHandles.lookup().findStatic(
            WinWindow.class, "staticWindowProc",
            MethodType.methodType(long.class, long.class, int.class, long.class, long.class)
        );

        wndProcStub = Linker.nativeLinker().upcallStub(
            wndProcMethod,
            FunctionDescriptor.of(JAVA_LONG, JAVA_LONG, JAVA_INT, JAVA_LONG, JAVA_LONG),
            Arena.global()
        );
    }

    // Win32 calls this for every message to any WinWindow
    static long staticWindowProc(long hwnd, int msg, long wParam, long lParam) {
        WinWindow window = hwndMap.get(hwnd);
        if (window != null) {
            return window.windowProc(msg, wParam, lParam);
        }
        return User32.DefWindowProcW(hwnd, msg, wParam, lParam);
    }

    // Instance method handles messages
    protected long windowProc(int msg, long wParam, long lParam) {
        switch (msg) {
            case WM_CREATE:
                onCreate();
                return 0;
            case WM_COMMAND:
                dispatchCommand(wParam, lParam);
                return 0;
            case WM_CLOSE:
                onClose();
                return 0;
            case WM_DESTROY:
                onDestroy();
                User32.PostQuitMessage(0);
                return 0;
            default:
                return User32.DefWindowProcW(hwnd, msg, wParam, lParam);
        }
    }

    // Overridable lifecycle methods
    protected void onCreate() {}
    protected void onClose() { User32.DestroyWindow(hwnd); }
    protected void onDestroy() { hwndMap.remove(hwnd); }
}
```

### WinControl: Control Base Class

Controls are child windows. They share a common pattern:
- Declare a window class name ("BUTTON", "STATIC", "COMBOBOX")
- Declare window style flags
- Handle notification codes via WM_COMMAND

```java
public abstract class WinControl {
    protected long hwnd;
    protected WinWindow parent;
    protected int x, y, width, height;
    protected int controlId;
    protected String text;

    // Subclass declares identity
    protected abstract String windowClass();
    protected abstract int windowStyle();

    // Called by parent window
    void create() {
        this.controlId = parent.allocateControlId();
        this.hwnd = User32.CreateWindowExW(
            0,
            windowClass(),
            text,
            windowStyle(),
            x, y, width, height,
            parent.hwnd,
            controlId,  // hMenu parameter is control ID for children
            parent.app.hInstance,
            0
        );
    }

    // Called by parent when WM_COMMAND arrives for this control
    protected void handleCommand(int notificationCode) {
        // Override in subclass
    }
}
```

---

## 5. Layer 3: Widgets

### Design Principle

Widgets know nothing about Win32. They:
1. Extend WinControl
2. Return their class name and style
3. Translate notification codes to meaningful events

### Label

The simplest control — just displays text.

```java
public class Label extends WinControl {

    public Label(WinWindow parent, String text, int x, int y, int w, int h) {
        this.parent = parent;
        this.text = text;
        this.x = x;
        this.y = y;
        this.width = w;
        this.height = h;
    }

    @Override
    protected String windowClass() {
        return "STATIC";
    }

    @Override
    protected int windowStyle() {
        return WS_CHILD | WS_VISIBLE | SS_LEFT;
    }
}
```

### Button

Buttons notify on click. User overrides `onClick()`.

```java
public class Button extends WinControl {

    public Button(WinWindow parent, String text, int x, int y, int w, int h) {
        this.parent = parent;
        this.text = text;
        this.x = x;
        this.y = y;
        this.width = w;
        this.height = h;
    }

    @Override
    protected String windowClass() {
        return "BUTTON";
    }

    @Override
    protected int windowStyle() {
        return WS_CHILD | WS_VISIBLE | BS_PUSHBUTTON;
    }

    @Override
    protected void handleCommand(int notificationCode) {
        if (notificationCode == BN_CLICKED) {
            onClick();
        }
    }

    // User overrides this
    protected void onClick() {
        // default: do nothing
    }
}
```

### ComboBox

Dropdowns have items and selection.

```java
public class ComboBox extends WinControl {

    public ComboBox(WinWindow parent, int x, int y, int w, int h) {
        this.parent = parent;
        this.text = "";
        this.x = x;
        this.y = y;
        this.width = w;
        this.height = h;
    }

    @Override
    protected String windowClass() {
        return "COMBOBOX";
    }

    @Override
    protected int windowStyle() {
        return WS_CHILD | WS_VISIBLE | CBS_DROPDOWNLIST;
    }

    public void addItem(String item) {
        User32.SendMessageW(hwnd, CB_ADDSTRING, 0, item);
    }

    public int getSelectedIndex() {
        return (int) User32.SendMessageW(hwnd, CB_GETCURSEL, 0, 0);
    }

    public void setSelectedIndex(int index) {
        User32.SendMessageW(hwnd, CB_SETCURSEL, index, 0);
    }

    @Override
    protected void handleCommand(int notificationCode) {
        if (notificationCode == CBN_SELCHANGE) {
            onSelectionChanged();
        }
    }

    protected void onSelectionChanged() {
        // default: do nothing
    }
}
```

---

## 6. Usage Example

```java
public class MyApp {
    public static void main(String[] args) {
        WinApp app = new WinApp();

        WinWindow window = new WinWindow(app, "My Application", 800, 600) {
            @Override
            protected void onCreate() {
                Label label = new Label(this, "Hello, WinGUI!", 20, 20, 200, 25);
                addControl(label);

                Button button = new Button(this, "Click Me", 20, 60, 100, 30) {
                    @Override
                    protected void onClick() {
                        System.out.println("Button clicked!");
                    }
                };
                addControl(button);

                ComboBox combo = new ComboBox(this, 20, 100, 150, 200) {
                    @Override
                    protected void onSelectionChanged() {
                        System.out.println("Selected: " + getSelectedIndex());
                    }
                };
                addControl(combo);
                combo.addItem("Option 1");
                combo.addItem("Option 2");
                combo.addItem("Option 3");
            }
        };

        window.show();
        app.run();
    }
}
```

---

## 7. Comparison with SWT

| Aspect | SWT | WinGUI |
|--------|-----|--------|
| Cross-platform | Yes | No (Windows only) |
| Binding mechanism | JNI | FFM |
| Code size | ~500K lines | Target: <5K lines |
| Widget subclassing | Discouraged ("not intended to be subclassed") | Encouraged |
| Event model | Listeners | Method override |
| Field visibility | Private | Protected |
| Dependencies | Native DLLs | None (pure Java + system DLLs) |

---

## 8. Current Status

**Phase 1 (In Progress)**
- [ ] FFM bindings for window creation
- [ ] WinApp message loop
- [ ] WinWindow with wndproc
- [ ] Label, Button, ComboBox
- [ ] Demo application

**Future Phases**
- Text input (Edit control)
- Layouts (manual positioning only for now)
- More controls as needed
- Graphics/painting
