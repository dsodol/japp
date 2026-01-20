package com.sodol.japp.subapps.webview2;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import dev.webview2.ffi.*;
import org.eclipse.swt.SWT;
import org.eclipse.swt.internal.win32.OS;
import org.eclipse.swt.internal.win32.RECT;
import org.eclipse.swt.events.ControlListener;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * VW_01_Frame - Exact copy of WebView2Frame for baseline testing.
 */
public class VW_01_Frame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private Composite hostComposite;
    private WebView2Control webView2;
    private EditorController editorController;
    private boolean initialized = false;

    public VW_01_Frame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "VW_01";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        // Toolbar
        ToolBar toolbar = new ToolBar(this, SWT.FLAT);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        ToolItem showButton = new ToolItem(toolbar, SWT.PUSH);
        showButton.setText("Show");
        showButton.addListener(SWT.Selection, e -> onShowClicked());

        ToolItem testJsButton = new ToolItem(toolbar, SWT.PUSH);
        testJsButton.setText("Test JS");
        testJsButton.addListener(SWT.Selection, e -> onTestJsClicked());

        ToolItem editorButton = new ToolItem(toolbar, SWT.PUSH);
        editorButton.setText("Editor");
        editorButton.addListener(SWT.Selection, e -> onEditorClicked());

        // Host composite for WebView2
        hostComposite = new Composite(this, SWT.NONE);
        hostComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        addDisposeListener(e -> {
            if (webView2 != null) webView2.close();
        });
        log.debug("WebView2Frame created");
    }

    private void onShowClicked() {
        if (initialized) {
            log.info("WebView2 already initialized");
            return;
        }
        initialized = true;
        initWebView2();
    }

    private void onTestJsClicked() {
        if (webView2 == null) {
            log.warn("WebView2 not initialized");
            return;
        }
        // Find text containing "WebView2" and replace with "MODIFIED"
        String script = """
            (function() {
                var body = document.body;
                if (!body) return 'No body';
                var html = body.innerHTML;
                var count = (html.match(/WebView2/g) || []).length;
                if (count === 0) return 'Text not found';
                body.innerHTML = html.replace(/WebView2/g, 'MODIFIED');
                return 'Replaced ' + count + ' occurrence(s)';
            })()
            """;
        webView2.executeScript(script, result -> {
            log.info("ExecuteScript result: {}", result);
        });
    }

    private void onEditorClicked() {
        if (!initialized) {
            log.info("Initializing WebView2 for editor...");
            initialized = true;
            initWebView2ForEditor();
        } else if (editorController == null) {
            // WebView2 already init, just load editor
            loadEditor();
        } else {
            log.info("Editor already loaded");
        }
    }

    private void initWebView2ForEditor() {
        webView2 = new WebView2Control(hostComposite);
        webView2.initialize(() -> {
            log.info("WebView2 initialized for editor");
            getDisplay().asyncExec(this::loadEditor);
        });
    }

    private void loadEditor() {
        // Create editor controller and wire up message listener
        editorController = new EditorController(webView2::executeScript);
        webView2.addMessageListener(editorController::handleMessage);

        // Load the editor HTML
        Path editorPath = getApp().getWorkingDirectory().resolve("data/webview2_test/editor.html");
        String url = editorPath.toUri().toString();
        log.info("Loading editor: {}", url);
        webView2.navigate(url);
    }

    private void initWebView2() {
        log.info("Initializing WebView2...");
        webView2 = new WebView2Control(hostComposite);
        webView2.initialize(() -> {
            log.info("WebView2 initialized successfully");
            getDisplay().asyncExec(this::loadSampleHtml);
        });
    }

    private void loadSampleHtml() {
        Path htmlPath = getApp().getWorkingDirectory().resolve("data/webview2_test/webview2_sample.html");
        String url = htmlPath.toUri().toString();
        log.info("Loading: {}", url);
        webView2.navigate(url);
    }

    public void navigate(String url) {
        if (webView2 != null) webView2.navigate(url);
    }

    // ==========================================================================
    // Inner class: WebView2Control - Encapsulates all WebView2 COM/FFM logic
    // ==========================================================================

    /**
     * WebView2Control - Embeds Microsoft Edge WebView2 browser control using Java FFM.
     *
     * <h2>Overview</h2>
     * <p>This implementation follows the official Microsoft WebView2 C++ sample line-by-line,
     * translating COM vtable access patterns directly to Java Foreign Function &amp; Memory API.
     * No abstraction layers - raw FFM calls matching the C++ exactly.</p>
     *
     * <h2>WebView2 Initialization Sequence</h2>
     * <p>WebView2 uses asynchronous COM callbacks. The sequence is:</p>
     * <pre>
     * 1. CreateCoreWebView2EnvironmentWithOptions(NULL, NULL, NULL, envHandler)
     *    └─► ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler::Invoke(hr, env)
     *        │
     * 2.     └─► env-&gt;CreateCoreWebView2Controller(hwnd, ctrlHandler)
     *            └─► ICoreWebView2CreateCoreWebView2ControllerCompletedHandler::Invoke(hr, ctrl)
     *                │
     * 3.             └─► ctrl-&gt;get_CoreWebView2(&amp;webview)
     *                    ctrl-&gt;put_Bounds(rect)
     *                    webview-&gt;Navigate(url)
     * </pre>
     *
     * <h2>COM Vtable Pattern</h2>
     * <p>All COM objects have this memory layout:</p>
     * <pre>
     * struct ICoreWebView2Controller {
     *     ICoreWebView2ControllerVtbl* lpVtbl;  // First 8 bytes = pointer to vtable
     * };
     *
     * struct ICoreWebView2ControllerVtbl {
     *     // IUnknown methods (offsets 0, 8, 16)
     *     HRESULT (*QueryInterface)(self, riid, ppv);
     *     ULONG   (*AddRef)(self);
     *     ULONG   (*Release)(self);
     *     // ICoreWebView2Controller methods
     *     HRESULT (*get_IsVisible)(self, *value);
     *     HRESULT (*put_IsVisible)(self, value);
     *     HRESULT (*get_Bounds)(self, *bounds);
     *     HRESULT (*put_Bounds)(self, bounds);
     *     ...
     * };
     * </pre>
     *
     * <p>C++ syntax {@code controller->put_Bounds(rect)} translates to:</p>
     * <pre>
     * controller-&gt;lpVtbl-&gt;put_Bounds(controller, rect)
     * </pre>
     *
     * <p>In Java FFM:</p>
     * <pre>
     * MemorySegment vtblPtr = controller.get(ValueLayout.ADDRESS, 0);  // read lpVtbl
     * MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
     * MemorySegment putBoundsFn = ICoreWebView2ControllerVtbl.put_Bounds(vtbl);
     * ICoreWebView2ControllerVtbl.put_Bounds.invoke(putBoundsFn, controller, rect);
     * </pre>
     *
     * <h2>References</h2>
     * <ul>
     *   <li><a href="https://learn.microsoft.com/en-us/microsoft-edge/webview2/get-started/win32">
     *       Getting Started with WebView2 in Win32</a></li>
     *   <li><a href="https://github.com/MicrosoftEdge/WebView2Samples">
     *       Official WebView2Samples GitHub Repository</a></li>
     *   <li><a href="https://github.com/MicrosoftEdge/WebView2Samples/blob/main/SampleApps/WebView2APISample/AppWindow.cpp">
     *       AppWindow.cpp - Main C++ reference implementation</a></li>
     *   <li><a href="https://learn.microsoft.com/en-us/microsoft-edge/webview2/reference/win32/icorewebview2controller">
     *       ICoreWebView2Controller API Reference</a></li>
     *   <li><a href="https://github.com/MicrosoftEdge/WebView2Feedback/issues/1124">
     *       Pure C Implementation Example (GitHub Issue #1124)</a></li>
     * </ul>
     *
     * @see <a href="https://learn.microsoft.com/en-us/microsoft-edge/webview2/concepts/win32-api-conventions">
     *      Win32 C++ WebView2 API Conventions</a>
     */
    private static class WebView2Control implements AutoCloseable {
        private static final Logger log = LoggerFactory.getLogger(WebView2Control.class);

        // ========== Host ==========
        private final Composite host;
        private final long hwnd;

        // ========== Native Memory ==========
        private final Arena arena;

        // ========== COM Object Addresses (volatile long for thread-safe cross-thread access) ==========
        // We store raw addresses instead of MemorySegment objects to avoid any potential
        // thread-safety issues with MemorySegment object sharing across threads.
        // Each method creates a fresh MemorySegment from the address when needed.

        /** ICoreWebView2Environment* address */
        private volatile long environmentAddr;

        /** ICoreWebView2Controller* address */
        private volatile long controllerAddr;

        /** ICoreWebView2* address */
        private volatile long webviewAddr;

        // ========== Callback Handlers (prevent GC) ==========
        private MemorySegment envHandlerInstance;
        private MemorySegment envHandlerVtbl;
        private final AtomicInteger envHandlerRefCount = new AtomicInteger(1);

        private MemorySegment ctrlHandlerInstance;
        private MemorySegment ctrlHandlerVtbl;
        private final AtomicInteger ctrlHandlerRefCount = new AtomicInteger(1);

        // ========== Callback ==========
        private Runnable onReady;

        // ========== ExecuteScript Callbacks (prevent GC) ==========
        private record ScriptResultHolder(Consumer<String> onResult) {}
        private final List<ScriptResultHolder> scriptResultHolders = new ArrayList<>();

        // ========== WebMessage Listeners ==========
        private final List<Consumer<String>> messageListeners = new ArrayList<>();
        private MemorySegment webMessageHandlerInstance;
        private MemorySegment webMessageHandlerVtbl;
        private final AtomicInteger webMessageHandlerRefCount = new AtomicInteger(1);

        // ========== Constructor ==========

        WebView2Control(Composite host) {
            this.host = host;
            this.hwnd = host.handle;
            this.arena = Arena.ofShared();

            host.addControlListener(ControlListener.controlResizedAdapter(this::handleResize));
            log.trace("[VW01] Constructor: hwnd=0x{}", Long.toHexString(hwnd));
        }

        // ========== Initialization ==========

        /**
         * Initialize WebView2 asynchronously.
         * @param onReady called when initialization completes successfully
         */
        void initialize(Runnable onReady) {
            this.onReady = onReady;
            log.trace("[VW01] initialize: hwnd=0x{}", Long.toHexString(hwnd));

            if (hwnd == 0) {
                log.trace("[VW01] initialize: HWND is 0, cannot proceed");
                return;
            }

            // Create environment handler and call CreateCoreWebView2EnvironmentWithOptions
            MemorySegment envHandler = createEnvironmentCompletedHandler();
            log.trace("[VW01] initialize: envHandler=0x{}", Long.toHexString(envHandler.address()));

            // Set user data folder to avoid creating folder next to executable (e.g., BaseApp.exe.WebView2/)
            // See: https://learn.microsoft.com/en-us/microsoft-edge/webview2/concepts/user-data-folder
            Path userDataFolder = Path.of("data_runtime/webview2_userdata");
            MemorySegment userDataPathSeg = toWideString(userDataFolder.toAbsolutePath().toString());
            log.trace("initialize: userDataFolder={}", userDataFolder.toAbsolutePath());

            int hr = WebView2.CreateCoreWebView2EnvironmentWithOptions(
                    MemorySegment.NULL, userDataPathSeg, MemorySegment.NULL, envHandler);
            log.info("initialize: CreateCoreWebView2EnvironmentWithOptions hr=0x{}", Integer.toHexString(hr));

            if (hr != 0) {
                log.error("initialize: failed with hr=0x{}", Integer.toHexString(hr));
            }
        }

        /** Step 2: Environment created - create controller. */
        private void onEnvironmentCreated(int errorCode, MemorySegment envRaw) {
            log.trace("onEnvironmentCreated: errorCode=0x{}, env=0x{}",
                    Integer.toHexString(errorCode), Long.toHexString(envRaw.address()));

            if (errorCode != 0) {
                log.error("onEnvironmentCreated: failed hr=0x{}", Integer.toHexString(errorCode));
                return;
            }

            // Store raw address for cross-thread access
            this.environmentAddr = envRaw.address();

            // Create local segment for immediate use in THIS callback
            MemorySegment env = MemorySegment.ofAddress(envRaw.address())
                    .reinterpret(ICoreWebView2Environment.layout().byteSize(), arena, null);

            // env->lpVtbl->CreateCoreWebView2Controller(env, hwnd, handler)
            MemorySegment ctrlHandler = createControllerCompletedHandler();
            MemorySegment envVtblPtr = env.get(ValueLayout.ADDRESS, 0);
            MemorySegment envVtbl = envVtblPtr.reinterpret(ICoreWebView2EnvironmentVtbl.layout().byteSize());
            MemorySegment createFn = ICoreWebView2EnvironmentVtbl.CreateCoreWebView2Controller(envVtbl);

            log.trace("onEnvironmentCreated: envVtblPtr=0x{}, createFn=0x{}",
                    Long.toHexString(envVtblPtr.address()), Long.toHexString(createFn.address()));

            log.trace("[VW01] onEnvironmentCreated: calling CreateCoreWebView2Controller with hwnd=0x{}", Long.toHexString(hwnd));
            int hr = ICoreWebView2EnvironmentVtbl.CreateCoreWebView2Controller.invoke(
                    createFn, env, MemorySegment.ofAddress(hwnd), ctrlHandler);
            log.trace("[VW01] onEnvironmentCreated: CreateCoreWebView2Controller hr=0x{}", Integer.toHexString(hr));

            if (hr != 0) {
                log.error("onEnvironmentCreated: CreateCoreWebView2Controller failed hr=0x{}", Integer.toHexString(hr));
            }
        }

        /** Step 3: Controller created - get webview, set bounds, notify ready. */
        private void onControllerCreated(int errorCode, MemorySegment ctrlRaw) {
            log.trace("onControllerCreated: errorCode=0x{}, ctrl=0x{}",
                    Integer.toHexString(errorCode), Long.toHexString(ctrlRaw.address()));

            if (errorCode != 0) {
                log.error("onControllerCreated: failed hr=0x{}", Integer.toHexString(errorCode));
                return;
            }

            // Create local segment for immediate use in THIS callback
            MemorySegment ctrl = MemorySegment.ofAddress(ctrlRaw.address())
                    .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);

            // CRITICAL: Call AddRef to prevent COM from releasing the controller!
            // C++ wil::com_ptr does this automatically on assignment.
            MemorySegment ctrlVtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
            MemorySegment ctrlVtbl = ctrlVtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
            MemorySegment addRefFn = ICoreWebView2ControllerVtbl.AddRef(ctrlVtbl);
            int refCount = ICoreWebView2ControllerVtbl.AddRef.invoke(addRefFn, ctrl);
            log.info("onControllerCreated: ctrlAddr=0x{}, vtblPtr=0x{}, AddRef refCount={}",
                    Long.toHexString(ctrl.address()), Long.toHexString(ctrlVtblPtr.address()), refCount);

            // Store raw address for cross-thread access (AFTER AddRef!)
            this.controllerAddr = ctrlRaw.address();

            // ctrl->lpVtbl->get_CoreWebView2(ctrl, &webview)
            MemorySegment webviewPtr = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment getFn = ICoreWebView2ControllerVtbl.get_CoreWebView2(ctrlVtbl);
            int hr = ICoreWebView2ControllerVtbl.get_CoreWebView2.invoke(getFn, ctrl, webviewPtr);
            log.trace("onControllerCreated: get_CoreWebView2 hr=0x{}", Integer.toHexString(hr));

            if (hr != 0) {
                log.error("onControllerCreated: get_CoreWebView2 failed hr=0x{}", Integer.toHexString(hr));
                return;
            }

            // Get webview and call AddRef on it too
            MemorySegment wv = MemorySegment.ofAddress(webviewPtr.get(ValueLayout.ADDRESS, 0).address())
                    .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);
            MemorySegment wvVtblPtr = wv.get(ValueLayout.ADDRESS, 0);
            MemorySegment wvVtbl = wvVtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
            MemorySegment wvAddRefFn = ICoreWebView2Vtbl.AddRef(wvVtbl);
            int wvRefCount = ICoreWebView2Vtbl.AddRef.invoke(wvAddRefFn, wv);
            log.info("onControllerCreated: webviewAddr=0x{}, AddRef refCount={}",
                    Long.toHexString(wv.address()), wvRefCount);

            // Store webview address for cross-thread access (AFTER AddRef!)
            this.webviewAddr = wv.address();

            // Register WebMessageReceived handler
            registerWebMessageHandler(wv, wvVtbl);

            // Schedule UI update on SWT thread
            host.getDisplay().asyncExec(this::onControllerReady);
        }

        /** Register handler for messages from JavaScript via chrome.webview.postMessage() */
        private void registerWebMessageHandler(MemorySegment wv, MemorySegment wvVtbl) {
            webMessageHandlerVtbl = arena.allocate(ICoreWebView2WebMessageReceivedEventHandlerVtbl.layout());
            ICoreWebView2WebMessageReceivedEventHandlerVtbl.QueryInterface(webMessageHandlerVtbl, createQueryInterfaceStub());
            ICoreWebView2WebMessageReceivedEventHandlerVtbl.AddRef(webMessageHandlerVtbl, createAddRefStub(webMessageHandlerRefCount));
            ICoreWebView2WebMessageReceivedEventHandlerVtbl.Release(webMessageHandlerVtbl, createReleaseStub(webMessageHandlerRefCount));
            ICoreWebView2WebMessageReceivedEventHandlerVtbl.Invoke(webMessageHandlerVtbl, createWebMessageInvokeStub());

            webMessageHandlerInstance = arena.allocate(ICoreWebView2WebMessageReceivedEventHandler.layout());
            webMessageHandlerInstance.set(ValueLayout.ADDRESS, 0, webMessageHandlerVtbl);

            // Call add_WebMessageReceived(handler, &token)
            MemorySegment tokenOut = arena.allocate(EventRegistrationToken.layout());
            MemorySegment addFn = ICoreWebView2Vtbl.add_WebMessageReceived(wvVtbl);
            int hr = ICoreWebView2Vtbl.add_WebMessageReceived.invoke(addFn, wv, webMessageHandlerInstance, tokenOut);
            log.info("registerWebMessageHandler: hr=0x{}", Integer.toHexString(hr));
        }

        /** Called on SWT thread after controller is ready. Sets bounds and visibility. */
        private void onControllerReady() {
            try {
                if (host.isDisposed()) {
                    log.trace("onControllerReady: host disposed, skipping");
                    return;
                }

                // Read volatile address and create fresh segment on THIS thread
                long ctrlAddr = this.controllerAddr;
                if (ctrlAddr == 0) {
                    log.error("onControllerReady: controllerAddr is 0!");
                    return;
                }

                // Create fresh segment from address
                MemorySegment ctrl = MemorySegment.ofAddress(ctrlAddr)
                        .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);

                // Log to verify
                MemorySegment vtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
                log.trace("[VW01] onControllerReady: ctrlAddr=0x{}, vtblPtr=0x{}",
                        Long.toHexString(ctrlAddr), Long.toHexString(vtblPtr.address()));

                log.trace("[VW01] onControllerReady: calling updateBounds()");
                updateBounds();
                setWebViewVisible(true);
                log.trace("[VW01] onControllerReady: WebView2 ready!");
                if (onReady != null) onReady.run();
            } catch (Throwable t) {
                log.error("onControllerReady: EXCEPTION", t);
            }
        }

        // ========== Operations ==========

        /** Called by SWT resize listener. Wraps updateBounds with try-catch. */
        private void handleResize(org.eclipse.swt.events.ControlEvent e) {
            try {
                updateBounds();
            } catch (Throwable t) {
                log.error("handleResize: EXCEPTION", t);
            }
        }

        void updateBounds() {
            // Read volatile address and create fresh segment
            long ctrlAddr = this.controllerAddr;
            if (ctrlAddr == 0 || host.isDisposed()) {
                log.trace("[VW01] updateBounds: SKIP ctrlAddr={}, disposed={}", ctrlAddr, host.isDisposed());
                return;
            }

            MemorySegment ctrl = MemorySegment.ofAddress(ctrlAddr)
                    .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);

            // Use Win32 GetClientRect for physical pixels (DPI-aware)
            RECT r = new RECT();
            OS.GetClientRect(hwnd, r);
            log.trace("[VW01] updateBounds: hwnd=0x{}, rect={}x{}", Long.toHexString(hwnd), r.right, r.bottom);

            MemorySegment rect = arena.allocate(tagRECT.layout());
            tagRECT.left(rect, r.left);
            tagRECT.top(rect, r.top);
            tagRECT.right(rect, r.right);
            tagRECT.bottom(rect, r.bottom);

            MemorySegment vtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
            MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
            MemorySegment fn = ICoreWebView2ControllerVtbl.put_Bounds(vtbl);

            int hr = ICoreWebView2ControllerVtbl.put_Bounds.invoke(fn, ctrl, rect);
            log.trace("[VW01] updateBounds: put_Bounds hr=0x{}", Integer.toHexString(hr));
        }

        private void setWebViewVisible(boolean visible) {
            // Read volatile address and create fresh segment
            long ctrlAddr = this.controllerAddr;
            if (ctrlAddr == 0) return;

            MemorySegment ctrl = MemorySegment.ofAddress(ctrlAddr)
                    .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);

            MemorySegment vtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
            MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
            MemorySegment fn = ICoreWebView2ControllerVtbl.put_IsVisible(vtbl);
            ICoreWebView2ControllerVtbl.put_IsVisible.invoke(fn, ctrl, visible ? 1 : 0);
        }

        void navigate(String url) {
            // Read volatile address and create fresh segment
            long wvAddr = this.webviewAddr;
            if (wvAddr == 0) {
                log.warn("navigate: webview not ready");
                return;
            }
            log.trace("navigate: {}", url);

            MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                    .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);

            MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
            MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
            MemorySegment fn = ICoreWebView2Vtbl.Navigate(vtbl);
            int hr = ICoreWebView2Vtbl.Navigate.invoke(fn, wv, toWideString(url));
            log.trace("navigate: hr=0x{}", Integer.toHexString(hr));
        }

        /**
         * Execute JavaScript in the WebView2 and receive the result.
         * @param script JavaScript code to execute
         * @param onResult callback receiving the JSON-encoded result (or null on error)
         */
        void executeScript(String script, Consumer<String> onResult) {
            long wvAddr = this.webviewAddr;
            if (wvAddr == 0) {
                log.warn("executeScript: webview not ready");
                if (onResult != null) onResult.accept(null);
                return;
            }
            log.trace("executeScript: {}", script);

            MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                    .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);

            MemorySegment handler = createExecuteScriptCompletedHandler(onResult);

            MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
            MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
            MemorySegment fn = ICoreWebView2Vtbl.ExecuteScript(vtbl);

            int hr = ICoreWebView2Vtbl.ExecuteScript.invoke(fn, wv, toWideString(script), handler);
            log.trace("executeScript: hr=0x{}", Integer.toHexString(hr));
        }

        /**
         * Add a listener for messages from JavaScript.
         * Messages sent via chrome.webview.postMessage() will be delivered here.
         */
        void addMessageListener(Consumer<String> listener) {
            messageListeners.add(listener);
        }

        /** Called when a web message is received from JavaScript */
        private void onWebMessageReceived(String message) {
            log.trace("onWebMessageReceived: {}", message);
            for (Consumer<String> listener : messageListeners) {
                try {
                    listener.accept(message);
                } catch (Throwable t) {
                    log.error("onWebMessageReceived: listener exception", t);
                }
            }
        }

        @Override
        public void close() {
            log.trace("close: releasing resources");

            // Release webview (matching AddRef in onControllerCreated)
            long wvAddr = this.webviewAddr;
            if (wvAddr != 0) {
                try {
                    MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                            .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);
                    MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
                    MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
                    MemorySegment fn = ICoreWebView2Vtbl.Release(vtbl);
                    int refCount = ICoreWebView2Vtbl.Release.invoke(fn, wv);
                    log.trace("close: webview Release refCount={}", refCount);
                } catch (Throwable t) {
                    log.error("close: webview Release EXCEPTION", t);
                }
            }

            // Close and Release controller (matching AddRef in onControllerCreated)
            long ctrlAddr = this.controllerAddr;
            if (ctrlAddr != 0) {
                try {
                    MemorySegment ctrl = MemorySegment.ofAddress(ctrlAddr)
                            .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);
                    MemorySegment vtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
                    MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());

                    // First Close, then Release
                    MemorySegment closeFn = ICoreWebView2ControllerVtbl.Close(vtbl);
                    ICoreWebView2ControllerVtbl.Close.invoke(closeFn, ctrl);

                    MemorySegment releaseFn = ICoreWebView2ControllerVtbl.Release(vtbl);
                    int refCount = ICoreWebView2ControllerVtbl.Release.invoke(releaseFn, ctrl);
                    log.trace("close: controller Release refCount={}", refCount);
                } catch (Throwable t) {
                    log.error("close: controller EXCEPTION", t);
                }
            }

            arena.close();
        }

        // ========== COM Handler Creation ==========

        private MemorySegment createEnvironmentCompletedHandler() {
            envHandlerVtbl = arena.allocate(ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandlerVtbl.layout());
            ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandlerVtbl.QueryInterface(envHandlerVtbl, createQueryInterfaceStub());
            ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandlerVtbl.AddRef(envHandlerVtbl, createAddRefStub(envHandlerRefCount));
            ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandlerVtbl.Release(envHandlerVtbl, createReleaseStub(envHandlerRefCount));
            ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandlerVtbl.Invoke(envHandlerVtbl, createEnvInvokeStub());

            envHandlerInstance = arena.allocate(ICoreWebView2CreateCoreWebView2EnvironmentCompletedHandler.layout());
            envHandlerInstance.set(ValueLayout.ADDRESS, 0, envHandlerVtbl);
            return envHandlerInstance;
        }

        private MemorySegment createControllerCompletedHandler() {
            ctrlHandlerVtbl = arena.allocate(ICoreWebView2CreateCoreWebView2ControllerCompletedHandlerVtbl.layout());
            ICoreWebView2CreateCoreWebView2ControllerCompletedHandlerVtbl.QueryInterface(ctrlHandlerVtbl, createQueryInterfaceStub());
            ICoreWebView2CreateCoreWebView2ControllerCompletedHandlerVtbl.AddRef(ctrlHandlerVtbl, createAddRefStub(ctrlHandlerRefCount));
            ICoreWebView2CreateCoreWebView2ControllerCompletedHandlerVtbl.Release(ctrlHandlerVtbl, createReleaseStub(ctrlHandlerRefCount));
            ICoreWebView2CreateCoreWebView2ControllerCompletedHandlerVtbl.Invoke(ctrlHandlerVtbl, createCtrlInvokeStub());

            ctrlHandlerInstance = arena.allocate(ICoreWebView2CreateCoreWebView2ControllerCompletedHandler.layout());
            ctrlHandlerInstance.set(ValueLayout.ADDRESS, 0, ctrlHandlerVtbl);
            return ctrlHandlerInstance;
        }

        private MemorySegment createExecuteScriptCompletedHandler(Consumer<String> onResult) {
            MemorySegment vtbl = arena.allocate(ICoreWebView2ExecuteScriptCompletedHandlerVtbl.layout());

            // IUnknown methods
            ICoreWebView2ExecuteScriptCompletedHandlerVtbl.QueryInterface(vtbl, createQueryInterfaceStub());
            AtomicInteger refCount = new AtomicInteger(1);
            ICoreWebView2ExecuteScriptCompletedHandlerVtbl.AddRef(vtbl, createAddRefStub(refCount));
            ICoreWebView2ExecuteScriptCompletedHandlerVtbl.Release(vtbl, createReleaseStub(refCount));

            // Invoke callback
            ICoreWebView2ExecuteScriptCompletedHandlerVtbl.Invoke(vtbl, createScriptInvokeStub(onResult));

            MemorySegment instance = arena.allocate(ICoreWebView2ExecuteScriptCompletedHandler.layout());
            instance.set(ValueLayout.ADDRESS, 0, vtbl);
            return instance;
        }

        // ========== IUnknown Stubs ==========

        private MemorySegment createQueryInterfaceStub() {
            try {
                MethodHandle mh = MethodHandles.lookup()
                        .findVirtual(WebView2Control.class, "queryInterface",
                                MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class))
                        .bindTo(this);
                return Linker.nativeLinker().upcallStub(mh,
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS), arena);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }

        @SuppressWarnings("unused")
        private int queryInterface(MemorySegment self, MemorySegment riid, MemorySegment ppv) {
            try {
                // ppv arrives with byteSize=0, must reinterpret to write
                MemorySegment ppvSafe = ppv.reinterpret(ValueLayout.ADDRESS.byteSize());
                ppvSafe.set(ValueLayout.ADDRESS, 0, self);
            } catch (Throwable t) {
                log.error("queryInterface: EXCEPTION", t);
            }
            return 0;
        }

        private MemorySegment createAddRefStub(AtomicInteger refCount) {
            try {
                MethodHandle mh = MethodHandles.lookup()
                        .findStatic(WebView2Control.class, "addRef",
                                MethodType.methodType(int.class, AtomicInteger.class, MemorySegment.class))
                        .bindTo(refCount);
                return Linker.nativeLinker().upcallStub(mh,
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS), arena);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }

        @SuppressWarnings("unused")
        private static int addRef(AtomicInteger refCount, MemorySegment self) {
            try {
                return refCount.incrementAndGet();
            } catch (Throwable t) {
                LoggerFactory.getLogger(WebView2Control.class).error("addRef: EXCEPTION", t);
                return 1;
            }
        }

        private MemorySegment createReleaseStub(AtomicInteger refCount) {
            try {
                MethodHandle mh = MethodHandles.lookup()
                        .findStatic(WebView2Control.class, "release",
                                MethodType.methodType(int.class, AtomicInteger.class, MemorySegment.class))
                        .bindTo(refCount);
                return Linker.nativeLinker().upcallStub(mh,
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS), arena);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }

        @SuppressWarnings("unused")
        private static int release(AtomicInteger refCount, MemorySegment self) {
            try {
                return refCount.decrementAndGet();
            } catch (Throwable t) {
                LoggerFactory.getLogger(WebView2Control.class).error("release: EXCEPTION", t);
                return 0;
            }
        }

        // ========== Invoke Stubs ==========

        private MemorySegment createEnvInvokeStub() {
            try {
                MethodHandle mh = MethodHandles.lookup()
                        .findVirtual(WebView2Control.class, "envInvoke",
                                MethodType.methodType(int.class, MemorySegment.class, int.class, MemorySegment.class))
                        .bindTo(this);
                return Linker.nativeLinker().upcallStub(mh,
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS), arena);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }

        @SuppressWarnings("unused")
        private int envInvoke(MemorySegment self, int errorCode, MemorySegment env) {
            try {
                log.info("envInvoke: errorCode=0x{}, env=0x{}", Integer.toHexString(errorCode), Long.toHexString(env.address()));
                onEnvironmentCreated(errorCode, env);
            } catch (Throwable t) {
                log.error("envInvoke: EXCEPTION", t);
            }
            return 0;
        }

        private MemorySegment createCtrlInvokeStub() {
            try {
                MethodHandle mh = MethodHandles.lookup()
                        .findVirtual(WebView2Control.class, "ctrlInvoke",
                                MethodType.methodType(int.class, MemorySegment.class, int.class, MemorySegment.class))
                        .bindTo(this);
                return Linker.nativeLinker().upcallStub(mh,
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS), arena);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }

        @SuppressWarnings("unused")
        private int ctrlInvoke(MemorySegment self, int errorCode, MemorySegment ctrl) {
            try {
                log.info("ctrlInvoke: errorCode=0x{}, ctrl=0x{}", Integer.toHexString(errorCode), Long.toHexString(ctrl.address()));
                onControllerCreated(errorCode, ctrl);
            } catch (Throwable t) {
                log.error("ctrlInvoke: EXCEPTION", t);
            }
            return 0;
        }

        private MemorySegment createScriptInvokeStub(Consumer<String> onResult) {
            try {
                // Capture onResult in a holder to prevent GC and allow access from static method
                ScriptResultHolder holder = new ScriptResultHolder(onResult);
                scriptResultHolders.add(holder);

                MethodHandle mh = MethodHandles.lookup()
                        .findStatic(WebView2Control.class, "scriptInvoke",
                                MethodType.methodType(int.class, ScriptResultHolder.class,
                                        MemorySegment.class, int.class, MemorySegment.class))
                        .bindTo(holder);
                return Linker.nativeLinker().upcallStub(mh,
                        FunctionDescriptor.of(ValueLayout.JAVA_INT,
                                ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
                        arena);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }

        @SuppressWarnings("unused")
        private static int scriptInvoke(ScriptResultHolder holder, MemorySegment self, int errorCode, MemorySegment resultPtr) {
            try {
                String result = null;
                if (errorCode == 0 && resultPtr.address() != 0) {
                    result = fromWideString(resultPtr);
                }
                log.info("scriptInvoke: errorCode=0x{}, result={}", Integer.toHexString(errorCode), result);
                if (holder.onResult() != null) {
                    holder.onResult().accept(result);
                }
            } catch (Throwable t) {
                log.error("scriptInvoke: EXCEPTION", t);
            }
            return 0;
        }

        private MemorySegment createWebMessageInvokeStub() {
            try {
                MethodHandle mh = MethodHandles.lookup()
                        .findVirtual(WebView2Control.class, "webMessageInvoke",
                                MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class))
                        .bindTo(this);
                return Linker.nativeLinker().upcallStub(mh,
                        FunctionDescriptor.of(ValueLayout.JAVA_INT,
                                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS),
                        arena);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }

        @SuppressWarnings("unused")
        private int webMessageInvoke(MemorySegment self, MemorySegment sender, MemorySegment argsRaw) {
            try {
                // Get the message string from args
                MemorySegment args = argsRaw.reinterpret(ICoreWebView2WebMessageReceivedEventArgs.layout().byteSize());
                MemorySegment argsVtblPtr = args.get(ValueLayout.ADDRESS, 0);
                MemorySegment argsVtbl = argsVtblPtr.reinterpret(ICoreWebView2WebMessageReceivedEventArgsVtbl.layout().byteSize());

                // Try to get message as string first (simpler), fall back to JSON
                MemorySegment msgPtr = arena.allocate(ValueLayout.ADDRESS);
                MemorySegment tryGetFn = ICoreWebView2WebMessageReceivedEventArgsVtbl.TryGetWebMessageAsString(argsVtbl);
                int hr = ICoreWebView2WebMessageReceivedEventArgsVtbl.TryGetWebMessageAsString.invoke(tryGetFn, args, msgPtr);

                String message = null;
                if (hr == 0 && msgPtr.get(ValueLayout.ADDRESS, 0).address() != 0) {
                    message = fromWideString(msgPtr.get(ValueLayout.ADDRESS, 0));
                } else {
                    // Fall back to JSON format
                    MemorySegment jsonFn = ICoreWebView2WebMessageReceivedEventArgsVtbl.get_WebMessageAsJson(argsVtbl);
                    hr = ICoreWebView2WebMessageReceivedEventArgsVtbl.get_WebMessageAsJson.invoke(jsonFn, args, msgPtr);
                    if (hr == 0 && msgPtr.get(ValueLayout.ADDRESS, 0).address() != 0) {
                        message = fromWideString(msgPtr.get(ValueLayout.ADDRESS, 0));
                    }
                }

                if (message != null) {
                    // Dispatch on SWT thread
                    final String msg = message;
                    host.getDisplay().asyncExec(() -> onWebMessageReceived(msg));
                }
            } catch (Throwable t) {
                log.error("webMessageInvoke: EXCEPTION", t);
            }
            return 0;
        }

        // ========== Utilities ==========

        private MemorySegment toWideString(String s) {
            byte[] bytes = s.getBytes(StandardCharsets.UTF_16LE);
            MemorySegment seg = arena.allocate(bytes.length + 2);
            seg.copyFrom(MemorySegment.ofArray(bytes));
            seg.set(ValueLayout.JAVA_SHORT, bytes.length, (short) 0);
            return seg;
        }

        private static String fromWideString(MemorySegment seg) {
            // Read UTF-16LE until null terminator
            MemorySegment unbounded = seg.reinterpret(Long.MAX_VALUE);
            int len = 0;
            while (unbounded.get(ValueLayout.JAVA_SHORT, len * 2) != 0) {
                len++;
            }
            byte[] bytes = new byte[len * 2];
            MemorySegment.copy(unbounded, ValueLayout.JAVA_BYTE, 0, bytes, 0, bytes.length);
            return new String(bytes, StandardCharsets.UTF_16LE);
        }
    }
}
