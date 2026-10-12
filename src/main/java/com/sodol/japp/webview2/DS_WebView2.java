package com.sodol.japp.webview2;

import com.sodol.infra.windows.Kernel32;
import com.sodol.japp.webview2.ffi.*;
import org.eclipse.swt.SWT;
import org.eclipse.swt.internal.win32.OS;
import org.eclipse.swt.internal.win32.RECT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DS_CustomControl;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * DS_WebView2 - A reusable SWT Control that embeds Microsoft Edge WebView2.
 *
 * <p>This is a proper SWT control (extends Control) that uses Java FFM
 * (Foreign Function & Memory API) for COM interop with WebView2.</p>
 *
 * <h2>Usage</h2>
 * <pre>
 * // Option A: Callback via onReady()
 * var webview = new DS_WebView2(parent, SWT.NONE);
 * webview.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
 * webview.onReady(() -> webview.navigate("https://example.com"));
 *
 * // Option B: Callback in constructor
 * var webview = new DS_WebView2(parent, SWT.NONE, () -> {
 *     webview.navigate("https://example.com");
 * });
 * </pre>
 *
 * <h2>Key Differences from Inner Class Approach</h2>
 * <ul>
 *   <li>Extends Control - uses own HWND via this.handle</li>
 *   <li>Overrides setBounds() for WebView2 bounds sync</li>
 *   <li>Automatic cleanup via SWT dispose mechanism</li>
 * </ul>
 *
 *  see docs/ds_webview2.md for history and design of the implementation.
 *
 */
public class DS_WebView2 extends DS_CustomControl {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // ========== Native Memory ==========
    private final Arena arena;

    // ========== COM Object Addresses (volatile long for thread-safe cross-thread access) ==========
    private volatile long environmentAddr;
    private volatile long controllerAddr;
    private volatile long webviewAddr;

    // ========== Callback Handlers (prevent GC) ==========
    private MemorySegment envHandlerInstance;
    private MemorySegment envHandlerVtbl;
    private final AtomicInteger envHandlerRefCount = new AtomicInteger(1);

    private MemorySegment ctrlHandlerInstance;
    private MemorySegment ctrlHandlerVtbl;
    private final AtomicInteger ctrlHandlerRefCount = new AtomicInteger(1);

    // ========== Ready Callbacks ==========
    private final List<Runnable> readyCallbacks = new ArrayList<>();

    // ========== ExecuteScript Callbacks (prevent GC) ==========
    private static final class ScriptResultHolder {
        private final String operation;
        private final long webview;
        private final int inputChars;
        private final AtomicReference<Consumer<String>> onResult;

        ScriptResultHolder(String operation, long webview, int inputChars, Consumer<String> onResult) {
            this.operation = operation;
            this.webview = webview;
            this.inputChars = inputChars;
            this.onResult = new AtomicReference<>(onResult);
        }

        void complete(String phase, int errorCode, MemorySegment resultPtr) {
            // The native stub lives until disposal; release captured application data immediately.
            Consumer<String> callback = onResult.getAndSet(null);
            String result = null;
            if (errorCode < 0) {
                log.warn("WebView {} {} failed: hr=0x{}, browser=0x{}, inputChars={}",
                        operation, phase, Integer.toHexString(errorCode), Long.toHexString(webview), inputChars);
            } else if (resultPtr.address() == 0) {
                log.warn("WebView {} {} returned no result: hr=0x{}, browser=0x{}, inputChars={}",
                        operation, phase, Integer.toHexString(errorCode), Long.toHexString(webview), inputChars);
            } else {
                result = fromWideString(resultPtr);
            }
            if (callback != null) callback.accept(result);
        }
    }
    private final List<ScriptResultHolder> scriptResultHolders = new ArrayList<>();

    // ========== WebMessage Listeners ==========
    private final List<Consumer<String>> messageListeners = new ArrayList<>();
    private MemorySegment webMessageHandlerInstance;
    private MemorySegment webMessageHandlerVtbl;
    private final AtomicInteger webMessageHandlerRefCount = new AtomicInteger(1);

    // ========== WebResourceRequested (Resource Interception) ==========
    private WebResourceRequestedHandler resourceRequestedHandler;
    private MemorySegment webResourceRequestedHandlerInstance;
    private MemorySegment webResourceRequestedHandlerVtbl;
    private final AtomicInteger webResourceRequestedHandlerRefCount = new AtomicInteger(1);

    // ========== NavigationCompleted callback ==========
    private Runnable navigationCompletedCallback;
    private MemorySegment navigationCompletedHandlerInstance;
    private MemorySegment navigationCompletedHandlerVtbl;
    private final AtomicInteger navigationCompletedHandlerRefCount = new AtomicInteger(1);
    private MemorySegment navigationCompletedToken;

    // ========== SourceChanged callback ==========
    // Persistent listener for URL changes. Fires for full navigations and
    // same-document history changes. Registered once when the controller is
    // ready; the callback is read live on each event (null = no-op).
    private volatile Consumer<String> sourceChangedCallback;
    private MemorySegment sourceChangedHandlerInstance;
    private MemorySegment sourceChangedHandlerVtbl;
    private final AtomicInteger sourceChangedHandlerRefCount = new AtomicInteger(1);
    private MemorySegment sourceChangedToken;

    // ========== AcceleratorKeyPressed handler ==========
    private AcceleratorKeyFilter acceleratorKeyFilter;
    private MemorySegment acceleratorKeyHandlerInstance;
    private MemorySegment acceleratorKeyHandlerVtbl;
    private final AtomicInteger acceleratorKeyHandlerRefCount = new AtomicInteger(1);

    /**
     * Filter for accelerator keys. By default, all keys pass through to the browser.
     * Set a filter to block specific keys the caller doesn't want the browser to handle.
     */
    @FunctionalInterface
    public interface AcceleratorKeyFilter {
        /**
         * Called when an accelerator key is pressed.
         * @param virtualKey Windows virtual key code (e.g., 'S' = 0x53, VK_F5 = 0x74)
         * @param ctrl true if Ctrl is held
         * @param shift true if Shift is held
         * @param alt true if Alt is held
         * @return true to ALLOW key through to browser, false to BLOCK
         */
        boolean allowKey(int virtualKey, boolean ctrl, boolean shift, boolean alt);
    }

    /**
     * Handler interface for intercepted web resource requests.
     */
    @FunctionalInterface
    public interface WebResourceRequestedHandler {
        /**
         * Called when a web resource request matches a registered filter.
         * @param request the request info with URI, method, and ability to set response
         */
        void onRequest(WebResourceRequestInfo request);
    }

    /**
     * Information about an intercepted web resource request.
     * Call setResponse() to provide a custom response, or do nothing to let the request proceed normally.
     */
    public class WebResourceRequestInfo {
        private final String uri;
        private final String method;
        private final MemorySegment eventArgs;
        private boolean responseSet = false;

        WebResourceRequestInfo(String uri, String method, MemorySegment eventArgs) {
            this.uri = uri;
            this.method = method;
            this.eventArgs = eventArgs;
        }

        public String getUri() { return uri; }
        public String getMethod() { return method; }
        public boolean isResponseSet() { return responseSet; }

        /**
         * Set a custom response for this request.
         * @param statusCode HTTP status code (e.g., 200)
         * @param reasonPhrase HTTP reason phrase (e.g., "OK")
         * @param contentType Content-Type header value
         * @param body response body bytes
         */
        public void setResponse(int statusCode, String reasonPhrase, String contentType, byte[] body) {
            if (responseSet) {
                log.warn("setResponse: response already set for {}", uri);
                return;
            }
            responseSet = true;
            setResourceResponse(eventArgs, statusCode, reasonPhrase, contentType, body);
        }
    }

    // ========== User Data Directory ==========

    private final Path userDataPath;
    private final boolean offline;

    /**
     * Read by WebView2Loader when the environment is created; the runtime appends the value to the
     * browser process command line. One browser process serves one user data folder, so every
     * DS_WebView2 sharing a folder must ask for the same arguments.
     */
    private static final String ADDITIONAL_ARGS_ENV = "WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS";

    /** SmartScreen reputation checks stall every navigation to an unknown host for about two seconds. */
    private static final String ONLINE_BROWSER_ARGS = "--disable-features=msSmartScreenProtection";

    /**
     * Offline: on top of the above, every host name resolves to NXDOMAIN, so nothing the browser
     * process itself does (preconnect, prefetch, update pings, telemetry) can reach the network.
     * Page requests are additionally refused by {@link #restrictToVirtualHost}.
     */
    private static final String OFFLINE_BROWSER_ARGS = ONLINE_BROWSER_ARGS
            + " --host-resolver-rules=\"MAP * ~NOTFOUND\" --no-proxy-server --disable-background-networking";

    // ========== Constructors ==========

    /**
     * Create a WebView2 control with a ready callback and user data directory.
     * The user data directory stores cookies, cache, and session data.
     * Different directories give independent sessions (separate logins, cookies, etc.).
     *
     * @param onReady callback invoked when WebView2 is ready (may be null)
     * @param userDataPath absolute directory for WebView2 user data (cookies, cache, sessions)
     */
    public DS_WebView2(Composite parent, int style, Runnable onReady, Path userDataPath) {
        this(parent, style, onReady, userDataPath, false);
    }

    /**
     * @param offline true for a WebView2 that must never reach the network: DNS is disabled for its
     *                browser process and the caller serves all content through
     *                {@link #restrictToVirtualHost}. Use a user data folder dedicated to offline views.
     */
    public DS_WebView2(Composite parent, int style, Runnable onReady, Path userDataPath, boolean offline) {
        super(parent, style);
        if (!userDataPath.isAbsolute()) {
            throw new IllegalArgumentException("userDataPath must be absolute: " + userDataPath);
        }
        this.arena = Arena.ofShared();
        this.userDataPath = userDataPath;
        this.offline = offline;

        addListener(SWT.Dispose, e -> releaseComObjects());
        addListener(SWT.Resize, e -> updateWebView2Bounds());

        if (onReady != null) {
            readyCallbacks.add(onReady);
        }

        // log.trace("[VW02] Constructor: handle=0x{}", Long.toHexString(handle));
        startWebView2Init();
    }

    @Override
    public void setBounds(int x, int y, int width, int height) {
        // log.trace("[VW02] setBounds: x={}, y={}, w={}, h={}", x, y, width, height);
        super.setBounds(x, y, width, height);
        updateWebView2Bounds();
    }

    // ========== Public API ==========

    /**
     * Register a callback to be invoked when WebView2 is ready.
     * If already ready, the callback runs immediately.
     * Multiple callbacks can be registered.
     * @param callback the callback to invoke
     */
    public void onReady(Runnable callback) {
        if (callback == null) return;
        if (webviewAddr != 0) {
            // Already ready — run immediately
            callback.run();
        } else {
            readyCallbacks.add(callback);
        }
    }

    // ========== Internal: Initialization ==========

    private void startWebView2Init() {
        // log.trace("[VW02] startWebView2Init: handle=0x{}", Long.toHexString(handle));

        if (handle == 0) {
            // log.trace("[VW02] startWebView2Init: HWND is 0, cannot proceed");
            return;
        }

        MemorySegment envHandler = createEnvironmentCompletedHandler();
        // log.trace("[VW02] startWebView2Init: envHandler=0x{}", Long.toHexString(envHandler.address()));

        MemorySegment userDataPathSeg = toWideString(userDataPath.toAbsolutePath().toString());
        // log.trace("startWebView2Init: userDataFolder={}", userDataFolder.toAbsolutePath());

        // The loader reads the variable inside the create call, so it is set only around that call.
        String browserArgs = offline ? OFFLINE_BROWSER_ARGS : ONLINE_BROWSER_ARGS;
        String previousArgs = Kernel32.GetEnvironmentVariable(ADDITIONAL_ARGS_ENV);
        Kernel32.SetEnvironmentVariable(ADDITIONAL_ARGS_ENV, browserArgs);
        int hr;
        try {
            hr = WebView2.CreateCoreWebView2EnvironmentWithOptions(
                    MemorySegment.NULL, userDataPathSeg, MemorySegment.NULL, envHandler);
        } finally {
            Kernel32.SetEnvironmentVariable(ADDITIONAL_ARGS_ENV, previousArgs);
        }
        log.debug("startWebView2Init: userDataFolder={}, offline={}, browserArgs={}, hr=0x{}",
                userDataPath, offline, browserArgs, Integer.toHexString(hr));

        if (hr != 0) {
            log.error("startWebView2Init: failed with hr=0x{}", Integer.toHexString(hr));
        }
    }

    public void navigate(String url) {
        navigate(url, null);
    }

    public void navigate(String url, Runnable onComplete) {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) {
            log.warn("navigate: webview not ready");
            if (onComplete != null) {
                getDisplay().asyncExec(onComplete);
            }
            return;
        }
        // log.trace("navigate: {}", url);

        MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);

        MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());

        if (onComplete != null) {
            registerNavigationCompletedHandler(wv, vtbl, onComplete);
        }

        MemorySegment fn = ICoreWebView2Vtbl.Navigate(vtbl);
        int hr = ICoreWebView2Vtbl.Navigate.invoke(fn, wv, toWideString(url));
        // log.trace("navigate: hr=0x{}", Integer.toHexString(hr));
    }

    /**
     * Navigate to HTML content directly.
     */
    public void navigateToString(String html) {
        navigateToString(html, null);
    }

    /**
     * Navigate to HTML content directly, with completion callback.
     * @param html HTML content to load
     * @param onComplete callback invoked when navigation completes (may be null)
     */
    public void navigateToString(String html, Runnable onComplete) {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) {
            log.warn("navigateToString: webview not ready");
            if (onComplete != null) {
                getDisplay().asyncExec(onComplete);
            }
            return;
        }
        // log.trace("navigateToString: {} chars", html.length());

        MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);

        MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());

        if (onComplete != null) {
            registerNavigationCompletedHandler(wv, vtbl, onComplete);
        }

        MemorySegment fn = ICoreWebView2Vtbl.NavigateToString(vtbl);
        int hr = ICoreWebView2Vtbl.NavigateToString.invoke(fn, wv, toWideString(html));
        // log.trace("navigateToString: hr=0x{}", Integer.toHexString(hr));
    }

    private void registerNavigationCompletedHandler(MemorySegment wv, MemorySegment vtbl, Runnable onComplete) {
        this.navigationCompletedCallback = onComplete;

        // Reuse WebMessageReceivedEventHandler layout - same structure (4 pointers)
        navigationCompletedHandlerVtbl = arena.allocate(ICoreWebView2WebMessageReceivedEventHandlerVtbl.layout());
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.QueryInterface(navigationCompletedHandlerVtbl, createQueryInterfaceStub());
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.AddRef(navigationCompletedHandlerVtbl, createAddRefStub(navigationCompletedHandlerRefCount));
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.Release(navigationCompletedHandlerVtbl, createReleaseStub(navigationCompletedHandlerRefCount));
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.Invoke(navigationCompletedHandlerVtbl, createNavigationCompletedInvokeStub());

        navigationCompletedHandlerInstance = arena.allocate(ICoreWebView2WebMessageReceivedEventHandler.layout());
        navigationCompletedHandlerInstance.set(ValueLayout.ADDRESS, 0, navigationCompletedHandlerVtbl);

        navigationCompletedToken = arena.allocate(EventRegistrationToken.layout());
        MemorySegment addFn = ICoreWebView2Vtbl.add_NavigationCompleted(vtbl);
        int hr = ICoreWebView2Vtbl.add_NavigationCompleted.invoke(addFn, wv, navigationCompletedHandlerInstance, navigationCompletedToken);
        // log.trace("registerNavigationCompletedHandler: hr=0x{}", Integer.toHexString(hr));
    }

    public void executeScript(String script, Consumer<String> onResult) {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) {
            log.warn("executeScript: webview not ready");
            if (onResult != null) onResult.accept(null);
            return;
        }
        // log.trace("executeScript: {}", script);

        MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);

        ScriptResultHolder result = new ScriptResultHolder("ExecuteScript", wvAddr, script.length(), onResult);
        MemorySegment handler = createExecuteScriptCompletedHandler(result);

        MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
        MemorySegment fn = ICoreWebView2Vtbl.ExecuteScript(vtbl);

        int hr = ICoreWebView2Vtbl.ExecuteScript.invoke(fn, wv, toWideString(script), handler);
        if (hr < 0) result.complete("dispatch", hr, MemorySegment.NULL);
    }

    public void addMessageListener(Consumer<String> listener) {
        messageListeners.add(listener);
    }

    /**
     * Register a listener for source (URL) changes.
     * <p>
     * Fires for both full document navigations and same-document history
     * changes (single-page navigation). The new URL is delivered on the SWT
     * UI thread. Only one listener is supported; a later call replaces it.
     * Pass null to stop receiving updates.
     *
     * @param onUrl callback receiving the new URL, or null to clear
     */
    public void setSourceChangedListener(Consumer<String> onUrl) {
        this.sourceChangedCallback = onUrl;
    }

    /**
     * Get the WebView's current source URL.
     * <p>
     * Synchronous COM getter; must be called on the UI thread.
     *
     * @return the current URL, or null if the WebView is not ready or has no source
     */
    public String getSource() {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) {
            return null;
        }

        MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);
        MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
        MemorySegment fn = ICoreWebView2Vtbl.get_Source(vtbl);

        MemorySegment urlOut = arena.allocate(ValueLayout.ADDRESS);
        int hr = ICoreWebView2Vtbl.get_Source.invoke(fn, wv, urlOut);
        if (hr != 0) {
            log.warn("getSource: hr=0x{}", Integer.toHexString(hr));
            return null;
        }

        MemorySegment urlPtr = urlOut.get(ValueLayout.ADDRESS, 0);
        if (urlPtr.address() == 0) {
            return null;
        }
        return fromWideString(urlPtr);
    }

    /**
     * Inject JavaScript that runs on every document created, before any page scripts.
     * @param script JavaScript code to inject
     * @param onScriptId callback receiving the script ID (can be used to remove later)
     */
    public void addScriptToExecuteOnDocumentCreated(String script, Consumer<String> onScriptId) {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) {
            log.warn("addScriptToExecuteOnDocumentCreated: webview not ready");
            if (onScriptId != null) onScriptId.accept(null);
            return;
        }
        // log.trace("addScriptToExecuteOnDocumentCreated: {}", script);

        MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);

        // Reuse ExecuteScriptCompletedHandler - same Invoke signature (errorCode, LPCWSTR)
        ScriptResultHolder result = new ScriptResultHolder("AddScriptToExecuteOnDocumentCreated",
                wvAddr, script.length(), onScriptId);
        MemorySegment handler = createExecuteScriptCompletedHandler(result);

        MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
        MemorySegment fn = ICoreWebView2Vtbl.AddScriptToExecuteOnDocumentCreated(vtbl);

        int hr = ICoreWebView2Vtbl.AddScriptToExecuteOnDocumentCreated.invoke(fn, wv, toWideString(script), handler);
        if (hr < 0) result.complete("dispatch", hr, MemorySegment.NULL);
    }

    /**
     * Call a Chrome DevTools Protocol method.
     * See https://chromedevtools.github.io/devtools-protocol/ for available methods.
     *
     * @param methodName CDP method name (e.g., "Page.captureScreenshot", "DOM.getDocument")
     * @param parametersAsJson JSON string of parameters (e.g., "{}" or "{\"format\":\"png\"}")
     * @param onResult callback receiving JSON result string
     */
    public void callDevToolsProtocolMethod(String methodName, String parametersAsJson, Consumer<String> onResult) {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) {
            log.warn("callDevToolsProtocolMethod: webview not ready");
            if (onResult != null) onResult.accept(null);
            return;
        }
        // log.trace("callDevToolsProtocolMethod: {} {}", methodName, parametersAsJson);

        MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);

        // Reuse ExecuteScriptCompletedHandler - same Invoke signature (HRESULT, LPCWSTR)
        ScriptResultHolder result = new ScriptResultHolder("CallDevToolsProtocolMethod",
                wvAddr, parametersAsJson.length(), onResult);
        MemorySegment handler = createDevToolsProtocolMethodCompletedHandler(result);

        MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
        MemorySegment fn = ICoreWebView2Vtbl.CallDevToolsProtocolMethod(vtbl);

        int hr = ICoreWebView2Vtbl.CallDevToolsProtocolMethod.invoke(fn, wv,
                toWideString(methodName), toWideString(parametersAsJson), handler);
        if (hr < 0) result.complete("dispatch", hr, MemorySegment.NULL);
    }

    /**
     * Add a filter for which web resource requests should be intercepted.
     * Must be called before addWebResourceRequested() for the filter to take effect.
     *
     * @param uriPattern URI pattern to match (e.g., "https://virtual.local/*" or "*" for all)
     * @param resourceContext resource context filter (0 = ALL, see COREWEBVIEW2_WEB_RESOURCE_CONTEXT_*)
     */
    public void addWebResourceRequestedFilter(String uriPattern, int resourceContext) {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) {
            log.warn("addWebResourceRequestedFilter: webview not ready");
            return;
        }
        // log.trace("addWebResourceRequestedFilter: uriPattern={}, context={}", uriPattern, resourceContext);

        MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);

        MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
        MemorySegment fn = ICoreWebView2Vtbl.AddWebResourceRequestedFilter(vtbl);

        int hr = ICoreWebView2Vtbl.AddWebResourceRequestedFilter.invoke(fn, wv, toWideString(uriPattern), resourceContext);
        // log.info("addWebResourceRequestedFilter: hr=0x{}", Integer.toHexString(hr));
    }

    /**
     * Intercept every request this WebView makes, in every resource context including documents,
     * scripts, fetch/XHR, images, fonts, media and websockets. Requests whose URI starts with
     * {@code allowedPrefix} go to {@code handler}; everything else is answered with 403 here and
     * never reaches the network. Call from the onReady callback, before the first navigate().
     */
    public void restrictToVirtualHost(String allowedPrefix, WebResourceRequestedHandler handler) {
        addWebResourceRequestedFilter("*", 0);
        addWebResourceRequested(request -> {
            String uri = request.getUri();
            if (uri.startsWith(allowedPrefix)) {
                handler.onRequest(request);
                return;
            }
            if (uri.endsWith("/favicon.ico")) {
                // Chromium asks for this on every document load; the page never did. Not worth a warning.
                log.trace("No favicon for {}", uri);
                request.setResponse(204, "No Content", "image/x-icon", new byte[0]);
                return;
            }
            log.warn("Blocked request outside {}: {} {}", allowedPrefix, request.getMethod(), uri);
            request.setResponse(403, "Blocked", "text/plain",
                    "This view is offline; only its own virtual host is served.".getBytes(StandardCharsets.UTF_8));
        });
    }

    /**
     * Register a handler for intercepted web resource requests.
     * Call addWebResourceRequestedFilter() first to specify which requests to intercept.
     *
     * @param handler callback invoked for each matching request
     */
    public void addWebResourceRequested(WebResourceRequestedHandler handler) {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) {
            log.warn("addWebResourceRequested: webview not ready");
            return;
        }
        this.resourceRequestedHandler = handler;
        // log.trace("addWebResourceRequested: registering handler");

        MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);

        MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());

        // Create handler
        webResourceRequestedHandlerVtbl = arena.allocate(ICoreWebView2WebResourceRequestedEventHandlerVtbl.layout());
        ICoreWebView2WebResourceRequestedEventHandlerVtbl.QueryInterface(webResourceRequestedHandlerVtbl, createQueryInterfaceStub());
        ICoreWebView2WebResourceRequestedEventHandlerVtbl.AddRef(webResourceRequestedHandlerVtbl, createAddRefStub(webResourceRequestedHandlerRefCount));
        ICoreWebView2WebResourceRequestedEventHandlerVtbl.Release(webResourceRequestedHandlerVtbl, createReleaseStub(webResourceRequestedHandlerRefCount));
        ICoreWebView2WebResourceRequestedEventHandlerVtbl.Invoke(webResourceRequestedHandlerVtbl, createWebResourceRequestedInvokeStub());

        webResourceRequestedHandlerInstance = arena.allocate(ICoreWebView2WebResourceRequestedEventHandler.layout());
        webResourceRequestedHandlerInstance.set(ValueLayout.ADDRESS, 0, webResourceRequestedHandlerVtbl);

        MemorySegment tokenOut = arena.allocate(EventRegistrationToken.layout());
        MemorySegment addFn = ICoreWebView2Vtbl.add_WebResourceRequested(vtbl);
        int hr = ICoreWebView2Vtbl.add_WebResourceRequested.invoke(addFn, wv, webResourceRequestedHandlerInstance, tokenOut);
        // log.info("addWebResourceRequested: hr=0x{}", Integer.toHexString(hr));
    }

    /**
     * Expose a Java object to JavaScript via the host object mechanism.
     * After calling this, JavaScript can access the object via:
     * <pre>
     *   const hostObj = await chrome.webview.hostObjects.objectName;
     *   const result = await hostObj.methodName(arg1, arg2);
     * </pre>
     *
     * @param name JavaScript name for the object (e.g., "myHost")
     * @param hostObject the DS_HostObject with registered methods
     */
    /**
     * Set filter for accelerator keys (Ctrl+*, Alt+*, F-keys).
     * By default all keys pass through. Use a filter to block specific keys.
     *
     * @param filter callback that returns true to ALLOW key, false to BLOCK
     */
    public void setAcceleratorKeyFilter(AcceleratorKeyFilter filter) {
        this.acceleratorKeyFilter = filter;
    }

    /**
     * Move OS focus into the embedded browser document.
     * Calls ICoreWebView2Controller::MoveFocus with reason=PROGRAMMATIC.
     * SWT's setFocus()/forceFocus() only set focus on the OLE host HWND;
     * this transfers focus into the WebView2 child HWND where the document lives.
     */
    public void setFocusInBrowser() {
        long ctrlAddr = this.controllerAddr;
        if (ctrlAddr == 0) return;

        MemorySegment ctrl = MemorySegment.ofAddress(ctrlAddr)
                .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);

        MemorySegment vtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
        MemorySegment fn = ICoreWebView2ControllerVtbl.MoveFocus(vtbl);
        ICoreWebView2ControllerVtbl.MoveFocus.invoke(fn, ctrl, 0);  // 0 = PROGRAMMATIC
    }

    // ========== Static: Modifier Key State ==========

    /**
     * Check if Ctrl key is currently pressed.
     * Call from within AcceleratorKeyHandler to check modifier state.
     */
    public static boolean isCtrlDown() {
        return getKeyState(0x11) < 0;  // VK_CONTROL
    }

    /**
     * Check if Shift key is currently pressed.
     */
    public static boolean isShiftDown() {
        return getKeyState(0x10) < 0;  // VK_SHIFT
    }

    /**
     * Check if Alt key is currently pressed.
     */
    public static boolean isAltDown() {
        return getKeyState(0x12) < 0;  // VK_MENU
    }

    public void addHostObjectToScript(String name, DS_HostObject hostObject) {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) {
            log.warn("addHostObjectToScript: webview not ready");
            return;
        }
        // log.info("addHostObjectToScript: registering '{}' to JavaScript", name);

        MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);

        // Create the IDispatch COM object
        MemorySegment dispatch = hostObject.createDispatch();

        // Create VARIANT with VT_DISPATCH
        MemorySegment variant = arena.allocate(tagVARIANT.layout());
        tagVARIANT.vt(variant, (short) 9);  // VT_DISPATCH = 9
        tagVARIANT.pdispVal(variant, dispatch);

        // Call AddHostObjectToScript
        MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
        MemorySegment fn = ICoreWebView2Vtbl.AddHostObjectToScript(vtbl);
        int hr = ICoreWebView2Vtbl.AddHostObjectToScript.invoke(fn, wv, toWideString(name), variant);
        // log.info("addHostObjectToScript: hr=0x{}", Integer.toHexString(hr));
    }

    // ========== Internal: Initialization Callbacks ==========

    private void onEnvironmentCreated(int errorCode, MemorySegment envRaw) {
        // log.trace("onEnvironmentCreated: errorCode=0x{}, env=0x{}",
        //         Integer.toHexString(errorCode), Long.toHexString(envRaw.address()));

        if (errorCode != 0) {
            log.error("onEnvironmentCreated: failed hr=0x{}", Integer.toHexString(errorCode));
            return;
        }

        this.environmentAddr = envRaw.address();

        MemorySegment env = MemorySegment.ofAddress(envRaw.address())
                .reinterpret(ICoreWebView2Environment.layout().byteSize(), arena, null);

        MemorySegment ctrlHandler = createControllerCompletedHandler();
        MemorySegment envVtblPtr = env.get(ValueLayout.ADDRESS, 0);
        MemorySegment envVtbl = envVtblPtr.reinterpret(ICoreWebView2EnvironmentVtbl.layout().byteSize());
        MemorySegment createFn = ICoreWebView2EnvironmentVtbl.CreateCoreWebView2Controller(envVtbl);

        // log.trace("onEnvironmentCreated: envVtblPtr=0x{}, createFn=0x{}",
        //         Long.toHexString(envVtblPtr.address()), Long.toHexString(createFn.address()));

        // log.trace("[VW02] onEnvironmentCreated: calling CreateCoreWebView2Controller with handle=0x{}", Long.toHexString(handle));
        int hr = ICoreWebView2EnvironmentVtbl.CreateCoreWebView2Controller.invoke(
                createFn, env, MemorySegment.ofAddress(handle), ctrlHandler);
        // log.trace("[VW02] onEnvironmentCreated: CreateCoreWebView2Controller hr=0x{}", Integer.toHexString(hr));

        if (hr != 0) {
            log.error("onEnvironmentCreated: CreateCoreWebView2Controller failed hr=0x{}", Integer.toHexString(hr));
        }
    }

    private void onControllerCreated(int errorCode, MemorySegment ctrlRaw) {
        // log.trace("onControllerCreated: errorCode=0x{}, ctrl=0x{}",
        //         Integer.toHexString(errorCode), Long.toHexString(ctrlRaw.address()));

        if (errorCode != 0) {
            log.error("onControllerCreated: failed hr=0x{}", Integer.toHexString(errorCode));
            return;
        }

        MemorySegment ctrl = MemorySegment.ofAddress(ctrlRaw.address())
                .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);

        // AddRef to prevent COM from releasing
        MemorySegment ctrlVtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
        MemorySegment ctrlVtbl = ctrlVtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
        MemorySegment addRefFn = ICoreWebView2ControllerVtbl.AddRef(ctrlVtbl);
        int refCount = ICoreWebView2ControllerVtbl.AddRef.invoke(addRefFn, ctrl);
        // log.info("onControllerCreated: ctrlAddr=0x{}, vtblPtr=0x{}, AddRef refCount={}",
        //         Long.toHexString(ctrl.address()), Long.toHexString(ctrlVtblPtr.address()), refCount);

        this.controllerAddr = ctrlRaw.address();

        // Get webview
        MemorySegment webviewPtr = arena.allocate(ValueLayout.ADDRESS);
        MemorySegment getFn = ICoreWebView2ControllerVtbl.get_CoreWebView2(ctrlVtbl);
        int hr = ICoreWebView2ControllerVtbl.get_CoreWebView2.invoke(getFn, ctrl, webviewPtr);
        // log.trace("onControllerCreated: get_CoreWebView2 hr=0x{}", Integer.toHexString(hr));

        if (hr != 0) {
            log.error("onControllerCreated: get_CoreWebView2 failed hr=0x{}", Integer.toHexString(hr));
            return;
        }

        // AddRef on webview too
        MemorySegment wv = MemorySegment.ofAddress(webviewPtr.get(ValueLayout.ADDRESS, 0).address())
                .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);
        MemorySegment wvVtblPtr = wv.get(ValueLayout.ADDRESS, 0);
        MemorySegment wvVtbl = wvVtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
        MemorySegment wvAddRefFn = ICoreWebView2Vtbl.AddRef(wvVtbl);
        int wvRefCount = ICoreWebView2Vtbl.AddRef.invoke(wvAddRefFn, wv);
        // log.info("onControllerCreated: webviewAddr=0x{}, AddRef refCount={}",
        //         Long.toHexString(wv.address()), wvRefCount);

        this.webviewAddr = wv.address();

        registerWebMessageHandler(wv, wvVtbl);
        registerSourceChangedHandler(wv, wvVtbl);
        registerAcceleratorKeyHandler(ctrl, ctrlVtbl);

        // log.trace("[VW02] onControllerCreated: about to call asyncExec, display={}, isDisposed={}", getDisplay(), isDisposed());
        getDisplay().asyncExec(this::onControllerReady);
        // log.trace("[VW02] onControllerCreated: asyncExec called");
    }

    private void registerWebMessageHandler(MemorySegment wv, MemorySegment wvVtbl) {
        webMessageHandlerVtbl = arena.allocate(ICoreWebView2WebMessageReceivedEventHandlerVtbl.layout());
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.QueryInterface(webMessageHandlerVtbl, createQueryInterfaceStub());
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.AddRef(webMessageHandlerVtbl, createAddRefStub(webMessageHandlerRefCount));
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.Release(webMessageHandlerVtbl, createReleaseStub(webMessageHandlerRefCount));
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.Invoke(webMessageHandlerVtbl, createWebMessageInvokeStub());

        webMessageHandlerInstance = arena.allocate(ICoreWebView2WebMessageReceivedEventHandler.layout());
        webMessageHandlerInstance.set(ValueLayout.ADDRESS, 0, webMessageHandlerVtbl);

        MemorySegment tokenOut = arena.allocate(EventRegistrationToken.layout());
        MemorySegment addFn = ICoreWebView2Vtbl.add_WebMessageReceived(wvVtbl);
        int hr = ICoreWebView2Vtbl.add_WebMessageReceived.invoke(addFn, wv, webMessageHandlerInstance, tokenOut);
        // log.info("registerWebMessageHandler: hr=0x{}", Integer.toHexString(hr));
    }

    private void registerSourceChangedHandler(MemorySegment wv, MemorySegment wvVtbl) {
        // Reuse WebMessageReceivedEventHandler layout - same structure (4 pointers:
        // QueryInterface, AddRef, Release, Invoke).
        sourceChangedHandlerVtbl = arena.allocate(ICoreWebView2WebMessageReceivedEventHandlerVtbl.layout());
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.QueryInterface(sourceChangedHandlerVtbl, createQueryInterfaceStub());
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.AddRef(sourceChangedHandlerVtbl, createAddRefStub(sourceChangedHandlerRefCount));
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.Release(sourceChangedHandlerVtbl, createReleaseStub(sourceChangedHandlerRefCount));
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.Invoke(sourceChangedHandlerVtbl, createSourceChangedInvokeStub());

        sourceChangedHandlerInstance = arena.allocate(ICoreWebView2WebMessageReceivedEventHandler.layout());
        sourceChangedHandlerInstance.set(ValueLayout.ADDRESS, 0, sourceChangedHandlerVtbl);

        sourceChangedToken = arena.allocate(EventRegistrationToken.layout());
        MemorySegment addFn = ICoreWebView2Vtbl.add_SourceChanged(wvVtbl);
        int hr = ICoreWebView2Vtbl.add_SourceChanged.invoke(addFn, wv, sourceChangedHandlerInstance, sourceChangedToken);
        log.debug("registerSourceChangedHandler: hr=0x{}", Integer.toHexString(hr));
    }

    private void registerAcceleratorKeyHandler(MemorySegment ctrl, MemorySegment ctrlVtbl) {
        // Always register - blocks all accelerators by default
        // Reuse WebMessageReceivedEventHandler layout - same structure (4 pointers)
        acceleratorKeyHandlerVtbl = arena.allocate(ICoreWebView2WebMessageReceivedEventHandlerVtbl.layout());
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.QueryInterface(acceleratorKeyHandlerVtbl, createQueryInterfaceStub());
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.AddRef(acceleratorKeyHandlerVtbl, createAddRefStub(acceleratorKeyHandlerRefCount));
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.Release(acceleratorKeyHandlerVtbl, createReleaseStub(acceleratorKeyHandlerRefCount));
        ICoreWebView2WebMessageReceivedEventHandlerVtbl.Invoke(acceleratorKeyHandlerVtbl, createAcceleratorKeyInvokeStub());

        acceleratorKeyHandlerInstance = arena.allocate(ICoreWebView2WebMessageReceivedEventHandler.layout());
        acceleratorKeyHandlerInstance.set(ValueLayout.ADDRESS, 0, acceleratorKeyHandlerVtbl);

        MemorySegment tokenOut = arena.allocate(EventRegistrationToken.layout());
        MemorySegment addFn = ICoreWebView2ControllerVtbl.add_AcceleratorKeyPressed(ctrlVtbl);
        int hr = ICoreWebView2ControllerVtbl.add_AcceleratorKeyPressed.invoke(addFn, ctrl, acceleratorKeyHandlerInstance, tokenOut);
        log.debug("registerAcceleratorKeyHandler: hr=0x{}", Integer.toHexString(hr));
    }

    private void onControllerReady() {
        // log.trace("[VW02] onControllerReady: ENTERED");
        try {
            if (isDisposed()) {
                // log.trace("[VW02] onControllerReady: control disposed, skipping");
                return;
            }

            long ctrlAddr = this.controllerAddr;
            if (ctrlAddr == 0) {
                log.error("onControllerReady: controllerAddr is 0!");
                return;
            }

            MemorySegment ctrl = MemorySegment.ofAddress(ctrlAddr)
                    .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);

            MemorySegment vtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
            // log.trace("[VW02] onControllerReady: ctrlAddr=0x{}, vtblPtr=0x{}",
            //         Long.toHexString(ctrlAddr), Long.toHexString(vtblPtr.address()));

            // log.trace("[VW02] onControllerReady: calling updateWebView2Bounds()");
            updateWebView2Bounds();
            setWebViewVisible(true);
            // log.trace("[VW02] onControllerReady: WebView2 ready!");

            // Run all registered callbacks
            for (Runnable callback : readyCallbacks) {
                try {
                    callback.run();
                } catch (Throwable e) {
                    log.error("onControllerReady: callback exception", e);
                }
            }
            readyCallbacks.clear();
        } catch (Throwable t) {
            log.error("onControllerReady: EXCEPTION", t);
        }
    }

    // ========== Internal: Bounds & Visibility ==========

    private void updateWebView2Bounds() {
        long ctrlAddr = this.controllerAddr;
        if (ctrlAddr == 0 || isDisposed()) {
            // log.trace("[VW02] updateWebView2Bounds: SKIP ctrlAddr={}, disposed={}", ctrlAddr, isDisposed());
            return;
        }

        MemorySegment ctrl = MemorySegment.ofAddress(ctrlAddr)
                .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);

        // Use Win32 GetClientRect for physical pixels (DPI-aware)
        RECT r = new RECT();
        OS.GetClientRect(handle, r);
        // log.trace("[VW02] updateWebView2Bounds: handle=0x{}, rect={}x{}", Long.toHexString(handle), r.right, r.bottom);

        MemorySegment rect = arena.allocate(tagRECT.layout());
        tagRECT.left(rect, r.left);
        tagRECT.top(rect, r.top);
        tagRECT.right(rect, r.right);
        tagRECT.bottom(rect, r.bottom);

        MemorySegment vtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
        MemorySegment fn = ICoreWebView2ControllerVtbl.put_Bounds(vtbl);

        int hr = ICoreWebView2ControllerVtbl.put_Bounds.invoke(fn, ctrl, rect);
        // log.trace("[VW02] updateWebView2Bounds: put_Bounds hr=0x{}", Integer.toHexString(hr));
    }

    private void setWebViewVisible(boolean visible) {
        long ctrlAddr = this.controllerAddr;
        if (ctrlAddr == 0) return;

        MemorySegment ctrl = MemorySegment.ofAddress(ctrlAddr)
                .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);

        MemorySegment vtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
        MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
        MemorySegment fn = ICoreWebView2ControllerVtbl.put_IsVisible(vtbl);
        ICoreWebView2ControllerVtbl.put_IsVisible.invoke(fn, ctrl, visible ? 1 : 0);
    }

    // ========== Internal: Cleanup ==========

    private void releaseComObjects() {
        // log.trace("releaseComObjects: releasing resources");

        // Release webview
        long wvAddr = this.webviewAddr;
        if (wvAddr != 0) {
            try {
                MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                        .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);
                MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
                MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
                MemorySegment fn = ICoreWebView2Vtbl.Release(vtbl);
                int refCount = ICoreWebView2Vtbl.Release.invoke(fn, wv);
                // log.trace("releaseComObjects: webview Release refCount={}", refCount);
            } catch (Throwable t) {
                log.error("releaseComObjects: webview Release EXCEPTION", t);
            }
        }

        // Close and Release controller
        long ctrlAddr = this.controllerAddr;
        if (ctrlAddr != 0) {
            try {
                MemorySegment ctrl = MemorySegment.ofAddress(ctrlAddr)
                        .reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);
                MemorySegment vtblPtr = ctrl.get(ValueLayout.ADDRESS, 0);
                MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());

                MemorySegment closeFn = ICoreWebView2ControllerVtbl.Close(vtbl);
                ICoreWebView2ControllerVtbl.Close.invoke(closeFn, ctrl);

                MemorySegment releaseFn = ICoreWebView2ControllerVtbl.Release(vtbl);
                int refCount = ICoreWebView2ControllerVtbl.Release.invoke(releaseFn, ctrl);
                // log.trace("releaseComObjects: controller Release refCount={}", refCount);
            } catch (Throwable t) {
                log.error("releaseComObjects: controller EXCEPTION", t);
            }
        }

        arena.close();
    }

    // ========== Internal: WebMessage Handling ==========

    private void onWebMessageReceived(String message) {
        // log.trace("onWebMessageReceived: {}", message);
        for (Consumer<String> listener : messageListeners) {
            try {
                listener.accept(message);
            } catch (Throwable t) {
                log.error("onWebMessageReceived: listener exception", t);
            }
        }
    }

    // ========== Internal: COM Handler Creation ==========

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

    private MemorySegment createExecuteScriptCompletedHandler(ScriptResultHolder result) {
        MemorySegment vtbl = arena.allocate(ICoreWebView2ExecuteScriptCompletedHandlerVtbl.layout());

        ICoreWebView2ExecuteScriptCompletedHandlerVtbl.QueryInterface(vtbl, createQueryInterfaceStub());
        AtomicInteger refCount = new AtomicInteger(1);
        ICoreWebView2ExecuteScriptCompletedHandlerVtbl.AddRef(vtbl, createAddRefStub(refCount));
        ICoreWebView2ExecuteScriptCompletedHandlerVtbl.Release(vtbl, createReleaseStub(refCount));
        ICoreWebView2ExecuteScriptCompletedHandlerVtbl.Invoke(vtbl, createScriptInvokeStub(result));

        MemorySegment instance = arena.allocate(ICoreWebView2ExecuteScriptCompletedHandler.layout());
        instance.set(ValueLayout.ADDRESS, 0, vtbl);
        return instance;
    }

    private MemorySegment createDevToolsProtocolMethodCompletedHandler(ScriptResultHolder result) {
        MemorySegment vtbl = arena.allocate(ICoreWebView2CallDevToolsProtocolMethodCompletedHandlerVtbl.layout());

        ICoreWebView2CallDevToolsProtocolMethodCompletedHandlerVtbl.QueryInterface(vtbl, createQueryInterfaceStub());
        AtomicInteger refCount = new AtomicInteger(1);
        ICoreWebView2CallDevToolsProtocolMethodCompletedHandlerVtbl.AddRef(vtbl, createAddRefStub(refCount));
        ICoreWebView2CallDevToolsProtocolMethodCompletedHandlerVtbl.Release(vtbl, createReleaseStub(refCount));
        ICoreWebView2CallDevToolsProtocolMethodCompletedHandlerVtbl.Invoke(vtbl, createDevToolsInvokeStub(result));

        MemorySegment instance = arena.allocate(ICoreWebView2CallDevToolsProtocolMethodCompletedHandler.layout());
        instance.set(ValueLayout.ADDRESS, 0, vtbl);
        return instance;
    }

    // ========== Internal: IUnknown Stubs ==========

    private MemorySegment createQueryInterfaceStub() {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findVirtual(this.getClass(), "queryInterface",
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
                    .findStatic(MethodHandles.lookup().lookupClass(), "addRef",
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
            log.error("addRef: EXCEPTION", t);
            return 1;
        }
    }

    private MemorySegment createReleaseStub(AtomicInteger refCount) {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findStatic(MethodHandles.lookup().lookupClass(), "release",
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
            log.error("release: EXCEPTION", t);
            return 0;
        }
    }

    // ========== Internal: Invoke Stubs ==========

    private MemorySegment createEnvInvokeStub() {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findVirtual(this.getClass(), "envInvoke",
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
            // log.info("envInvoke: errorCode=0x{}, env=0x{}", Integer.toHexString(errorCode), Long.toHexString(env.address()));
            onEnvironmentCreated(errorCode, env);
        } catch (Throwable t) {
            log.error("envInvoke: EXCEPTION", t);
        }
        return 0;
    }

    private MemorySegment createCtrlInvokeStub() {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findVirtual(this.getClass(), "ctrlInvoke",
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
            // log.info("ctrlInvoke: errorCode=0x{}, ctrl=0x{}", Integer.toHexString(errorCode), Long.toHexString(ctrl.address()));
            onControllerCreated(errorCode, ctrl);
        } catch (Throwable t) {
            log.error("ctrlInvoke: EXCEPTION", t);
        }
        return 0;
    }

    private MemorySegment createScriptInvokeStub(ScriptResultHolder holder) {
        try {
            scriptResultHolders.add(holder);

            MethodHandle mh = MethodHandles.lookup()
                    .findStatic(MethodHandles.lookup().lookupClass(), "scriptInvoke",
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
            holder.complete("completion", errorCode, resultPtr);
        } catch (Throwable t) {
            log.error("scriptInvoke: EXCEPTION", t);
        }
        return 0;
    }

    private MemorySegment createDevToolsInvokeStub(ScriptResultHolder holder) {
        try {
            scriptResultHolders.add(holder);

            MethodHandle mh = MethodHandles.lookup()
                    .findStatic(MethodHandles.lookup().lookupClass(), "devToolsInvoke",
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
    private static int devToolsInvoke(ScriptResultHolder holder, MemorySegment self, int errorCode, MemorySegment resultPtr) {
        try {
            holder.complete("completion", errorCode, resultPtr);
        } catch (Throwable t) {
            log.error("devToolsInvoke: EXCEPTION", t);
        }
        return 0;
    }

    private MemorySegment createWebMessageInvokeStub() {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findVirtual(this.getClass(), "webMessageInvoke",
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

    private MemorySegment createAcceleratorKeyInvokeStub() {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findVirtual(this.getClass(), "acceleratorKeyInvoke",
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

    /**
     * Invoke callback for AcceleratorKeyPressed event.
     * EventArgs vtable slots:
     *   3: get_KeyEventKind  -> int (0=KeyDown, 1=KeyUp, 2=SystemKeyDown, 3=SystemKeyUp)
     *   4: get_VirtualKey    -> int (Windows VK code)
     *   8: put_Handled       -> void (int handled)
     *
     * Default behavior: allow all keys through to the browser.
     * When a filter is set, the filter's return value is the final decision.
     */
    @SuppressWarnings("unused")
    private int acceleratorKeyInvoke(MemorySegment self, MemorySegment sender, MemorySegment argsRaw) {
        try {
            // Reinterpret args to access vtable
            MemorySegment args = argsRaw.reinterpret(8, arena, null);  // Just need vtbl pointer
            MemorySegment argsVtblPtr = args.get(ValueLayout.ADDRESS, 0);
            // Vtable has 9 function pointers (IUnknown + 6 methods)
            MemorySegment argsVtbl = argsVtblPtr.reinterpret(9 * 8, arena, null);

            // get_KeyEventKind (slot 3): HRESULT (*)(this, int* value)
            MemorySegment getKeyEventKindFn = argsVtbl.getAtIndex(ValueLayout.ADDRESS, 3);
            MemorySegment keyEventKindOut = arena.allocate(ValueLayout.JAVA_INT);
            invokeVtblMethod(getKeyEventKindFn, argsRaw, keyEventKindOut);
            int keyEventKind = keyEventKindOut.get(ValueLayout.JAVA_INT, 0);

            // Only process KeyDown events (0=KeyDown, 2=SystemKeyDown)
            boolean isKeyDown = (keyEventKind == 0 || keyEventKind == 2);
            if (!isKeyDown) {
                return 0;  // Don't block KeyUp events
            }

            // get_VirtualKey (slot 4): HRESULT (*)(this, int* value)
            MemorySegment getVirtualKeyFn = argsVtbl.getAtIndex(ValueLayout.ADDRESS, 4);
            MemorySegment virtualKeyOut = arena.allocate(ValueLayout.JAVA_INT);
            invokeVtblMethod(getVirtualKeyFn, argsRaw, virtualKeyOut);
            int virtualKey = virtualKeyOut.get(ValueLayout.JAVA_INT, 0);

            // Get modifier state
            boolean ctrl = isCtrlDown();
            boolean shift = isShiftDown();
            boolean alt = isAltDown();

            boolean allow = true;
            if (acceleratorKeyFilter != null) {
                allow = acceleratorKeyFilter.allowKey(virtualKey, ctrl, shift, alt);
            }

            if (!allow) {
                // Block the key - tell WebView2 we handled it
                MemorySegment putHandledFn = argsVtbl.getAtIndex(ValueLayout.ADDRESS, 8);
                invokeVtblMethodPutHandled(putHandledFn, argsRaw, 1);
            }

        } catch (Throwable t) {
            log.error("acceleratorKeyInvoke: EXCEPTION", t);
        }
        return 0;
    }

    // Helper to call vtable method: HRESULT method(this, int* outValue)
    private static final MethodHandle VTBL_GET_INT;
    static {
        try {
            VTBL_GET_INT = Linker.nativeLinker().downcallHandle(
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @SuppressWarnings("unused")
    private int invokeVtblMethod(MemorySegment fn, MemorySegment thisPtr, MemorySegment outPtr) {
        try {
            return (int) VTBL_GET_INT.invokeExact(fn, thisPtr, outPtr);
        } catch (Throwable t) {
            log.error("invokeVtblMethod: EXCEPTION", t);
            return -1;
        }
    }

    // Helper to call put_Handled: HRESULT method(this, int value)
    private static final MethodHandle VTBL_PUT_INT;
    static {
        try {
            VTBL_PUT_INT = Linker.nativeLinker().downcallHandle(
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    @SuppressWarnings("unused")
    private int invokeVtblMethodPutHandled(MemorySegment fn, MemorySegment thisPtr, int value) {
        try {
            return (int) VTBL_PUT_INT.invokeExact(fn, thisPtr, value);
        } catch (Throwable t) {
            log.error("invokeVtblMethodPutHandled: EXCEPTION", t);
            return -1;
        }
    }

    @SuppressWarnings("unused")
    private int webMessageInvoke(MemorySegment self, MemorySegment sender, MemorySegment argsRaw) {
        try {
            MemorySegment args = argsRaw.reinterpret(ICoreWebView2WebMessageReceivedEventArgs.layout().byteSize());
            MemorySegment argsVtblPtr = args.get(ValueLayout.ADDRESS, 0);
            MemorySegment argsVtbl = argsVtblPtr.reinterpret(ICoreWebView2WebMessageReceivedEventArgsVtbl.layout().byteSize());

            MemorySegment msgPtr = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment tryGetFn = ICoreWebView2WebMessageReceivedEventArgsVtbl.TryGetWebMessageAsString(argsVtbl);
            int hr = ICoreWebView2WebMessageReceivedEventArgsVtbl.TryGetWebMessageAsString.invoke(tryGetFn, args, msgPtr);

            String message = null;
            if (hr == 0 && msgPtr.get(ValueLayout.ADDRESS, 0).address() != 0) {
                message = fromWideString(msgPtr.get(ValueLayout.ADDRESS, 0));
            } else {
                MemorySegment jsonFn = ICoreWebView2WebMessageReceivedEventArgsVtbl.get_WebMessageAsJson(argsVtbl);
                hr = ICoreWebView2WebMessageReceivedEventArgsVtbl.get_WebMessageAsJson.invoke(jsonFn, args, msgPtr);
                if (hr == 0 && msgPtr.get(ValueLayout.ADDRESS, 0).address() != 0) {
                    message = fromWideString(msgPtr.get(ValueLayout.ADDRESS, 0));
                }
            }

            if (message != null) {
                final String msg = message;
                getDisplay().asyncExec(() -> onWebMessageReceived(msg));
            }
        } catch (Throwable t) {
            log.error("webMessageInvoke: EXCEPTION", t);
        }
        return 0;
    }

    private MemorySegment createWebResourceRequestedInvokeStub() {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findVirtual(this.getClass(), "webResourceRequestedInvoke",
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
    private int webResourceRequestedInvoke(MemorySegment self, MemorySegment sender, MemorySegment argsRaw) {
        try {
            if (resourceRequestedHandler == null) {
                // log.trace("webResourceRequestedInvoke: no handler registered");
                return 0;
            }

            MemorySegment args = argsRaw.reinterpret(ICoreWebView2WebResourceRequestedEventArgs.layout().byteSize());
            MemorySegment argsVtblPtr = args.get(ValueLayout.ADDRESS, 0);
            MemorySegment argsVtbl = argsVtblPtr.reinterpret(ICoreWebView2WebResourceRequestedEventArgsVtbl.layout().byteSize());

            // Get the request object
            MemorySegment requestPtr = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment getRequestFn = ICoreWebView2WebResourceRequestedEventArgsVtbl.get_Request(argsVtbl);
            int hr = ICoreWebView2WebResourceRequestedEventArgsVtbl.get_Request.invoke(getRequestFn, args, requestPtr);

            if (hr != 0 || requestPtr.get(ValueLayout.ADDRESS, 0).address() == 0) {
                log.error("webResourceRequestedInvoke: get_Request failed hr=0x{}", Integer.toHexString(hr));
                return 0;
            }

            MemorySegment request = requestPtr.get(ValueLayout.ADDRESS, 0)
                    .reinterpret(ICoreWebView2WebResourceRequest.layout().byteSize());
            MemorySegment requestVtblPtr = request.get(ValueLayout.ADDRESS, 0);
            MemorySegment requestVtbl = requestVtblPtr.reinterpret(ICoreWebView2WebResourceRequestVtbl.layout().byteSize());

            // Get URI
            MemorySegment uriPtr = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment getUriFn = ICoreWebView2WebResourceRequestVtbl.get_Uri(requestVtbl);
            ICoreWebView2WebResourceRequestVtbl.get_Uri.invoke(getUriFn, request, uriPtr);
            String uri = (uriPtr.get(ValueLayout.ADDRESS, 0).address() != 0)
                    ? fromWideString(uriPtr.get(ValueLayout.ADDRESS, 0)) : "";

            // Get Method
            MemorySegment methodPtr = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment getMethodFn = ICoreWebView2WebResourceRequestVtbl.get_Method(requestVtbl);
            ICoreWebView2WebResourceRequestVtbl.get_Method.invoke(getMethodFn, request, methodPtr);
            String method = (methodPtr.get(ValueLayout.ADDRESS, 0).address() != 0)
                    ? fromWideString(methodPtr.get(ValueLayout.ADDRESS, 0)) : "GET";

            // log.info("webResourceRequestedInvoke: {} {}", method, uri);

            WebResourceRequestInfo info = new WebResourceRequestInfo(uri, method, args);
            resourceRequestedHandler.onRequest(info);

        } catch (Throwable t) {
            log.error("webResourceRequestedInvoke: EXCEPTION", t);
        }
        return 0;
    }

    private MemorySegment createNavigationCompletedInvokeStub() {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findVirtual(this.getClass(), "navigationCompletedInvoke",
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
    private int navigationCompletedInvoke(MemorySegment self, MemorySegment sender, MemorySegment argsRaw) {
        try {
            // log.trace("navigationCompletedInvoke");

            // Unregister the handler
            long wvAddr = this.webviewAddr;
            if (wvAddr != 0 && navigationCompletedToken != null) {
                MemorySegment wv = MemorySegment.ofAddress(wvAddr)
                        .reinterpret(ICoreWebView2.layout().byteSize(), arena, null);
                MemorySegment vtblPtr = wv.get(ValueLayout.ADDRESS, 0);
                MemorySegment vtbl = vtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
                MemorySegment removeFn = ICoreWebView2Vtbl.remove_NavigationCompleted(vtbl);
                ICoreWebView2Vtbl.remove_NavigationCompleted.invoke(removeFn, wv, navigationCompletedToken);
            }

            // Run callback on UI thread
            Runnable callback = this.navigationCompletedCallback;
            this.navigationCompletedCallback = null;
            if (callback != null) {
                getDisplay().asyncExec(callback);
            }
        } catch (Throwable t) {
            log.error("navigationCompletedInvoke: EXCEPTION", t);
        }
        return 0;
    }

    private MemorySegment createSourceChangedInvokeStub() {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findVirtual(this.getClass(), "sourceChangedInvoke",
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
    private int sourceChangedInvoke(MemorySegment self, MemorySegment sender, MemorySegment argsRaw) {
        try {
            Consumer<String> callback = this.sourceChangedCallback;
            if (callback == null || isDisposed()) {
                return 0;
            }
            // Native callback runs on the UI thread (STA), so get_Source is safe here.
            String url = getSource();
            if (url != null) {
                getDisplay().asyncExec(() -> callback.accept(url));
            }
        } catch (Throwable t) {
            log.error("sourceChangedInvoke: EXCEPTION", t);
        }
        return 0;
    }

    private void setResourceResponse(MemorySegment eventArgs, int statusCode, String reasonPhrase,
                                     String contentType, byte[] body) {
        try {
            long envAddr = this.environmentAddr;
            if (envAddr == 0) {
                log.error("setResourceResponse: environment not available");
                return;
            }

            // Create IStream using CreateStreamOnHGlobal from ole32.dll
            MemorySegment streamPtr = arena.allocate(ValueLayout.ADDRESS);
            int hr = createStreamOnHGlobal(MemorySegment.NULL, 1, streamPtr);
            if (hr != 0) {
                log.error("setResourceResponse: CreateStreamOnHGlobal failed hr=0x{}", Integer.toHexString(hr));
                return;
            }

            MemorySegment stream = streamPtr.get(ValueLayout.ADDRESS, 0);
            if (stream.address() == 0) {
                log.error("setResourceResponse: CreateStreamOnHGlobal returned null stream");
                return;
            }

            // Write body to stream using IStream::Write
            MemorySegment streamObj = stream.reinterpret(IStream.layout().byteSize());
            MemorySegment streamVtblPtr = streamObj.get(ValueLayout.ADDRESS, 0);
            MemorySegment streamVtbl = streamVtblPtr.reinterpret(IStreamVtbl.layout().byteSize());

            MemorySegment bodyMem = arena.allocate(body.length);
            bodyMem.copyFrom(MemorySegment.ofArray(body));
            MemorySegment bytesWritten = arena.allocate(ValueLayout.JAVA_INT);

            MemorySegment writeFn = IStreamVtbl.Write(streamVtbl);
            hr = IStreamVtbl.Write.invoke(writeFn, streamObj, bodyMem, body.length, bytesWritten);
            if (hr != 0) {
                log.error("setResourceResponse: IStream::Write failed hr=0x{}", Integer.toHexString(hr));
                return;
            }

            // Seek back to start of stream for reading
            MemorySegment seekFn = IStreamVtbl.Seek(streamVtbl);
            MemorySegment zeroOffset = arena.allocate(_LARGE_INTEGER.layout());
            _LARGE_INTEGER.QuadPart(zeroOffset, 0L);
            IStreamVtbl.Seek.invoke(seekFn, streamObj, zeroOffset, 0, MemorySegment.NULL);

            // Create response using environment
            MemorySegment env = MemorySegment.ofAddress(envAddr)
                    .reinterpret(ICoreWebView2Environment.layout().byteSize(), arena, null);
            MemorySegment envVtblPtr = env.get(ValueLayout.ADDRESS, 0);
            MemorySegment envVtbl = envVtblPtr.reinterpret(ICoreWebView2EnvironmentVtbl.layout().byteSize());

            // Build headers string with CORS support
            String headers = "Content-Type: " + contentType + "\r\n" +
                    "Access-Control-Allow-Origin: *";

            MemorySegment responsePtr = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment createFn = ICoreWebView2EnvironmentVtbl.CreateWebResourceResponse(envVtbl);
            hr = ICoreWebView2EnvironmentVtbl.CreateWebResourceResponse.invoke(
                    createFn, env, stream, statusCode, toWideString(reasonPhrase), toWideString(headers), responsePtr);

            if (hr != 0) {
                log.error("setResourceResponse: CreateWebResourceResponse failed hr=0x{}", Integer.toHexString(hr));
                return;
            }

            MemorySegment response = responsePtr.get(ValueLayout.ADDRESS, 0);

            // Set response on event args
            MemorySegment argsVtblPtr = eventArgs.get(ValueLayout.ADDRESS, 0);
            MemorySegment argsVtbl = argsVtblPtr.reinterpret(ICoreWebView2WebResourceRequestedEventArgsVtbl.layout().byteSize());
            MemorySegment putResponseFn = ICoreWebView2WebResourceRequestedEventArgsVtbl.put_Response(argsVtbl);
            hr = ICoreWebView2WebResourceRequestedEventArgsVtbl.put_Response.invoke(putResponseFn, eventArgs, response);

            // log.info("setResourceResponse: put_Response hr=0x{}, statusCode={}, contentType={}",
            //         Integer.toHexString(hr), statusCode, contentType);

        } catch (Throwable t) {
            log.error("setResourceResponse: EXCEPTION", t);
        }
    }

    // ========== Internal: Utilities ==========

    private MemorySegment toWideString(String s) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_16LE);
        MemorySegment seg = arena.allocate(bytes.length + 2);
        seg.copyFrom(MemorySegment.ofArray(bytes));
        seg.set(ValueLayout.JAVA_SHORT, bytes.length, (short) 0);
        return seg;
    }

    private static String fromWideString(MemorySegment seg) {
        MemorySegment unbounded = seg.reinterpret(Long.MAX_VALUE);
        int len = 0;
        while (unbounded.get(ValueLayout.JAVA_SHORT, len * 2) != 0) {
            len++;
        }
        byte[] bytes = new byte[len * 2];
        MemorySegment.copy(unbounded, ValueLayout.JAVA_BYTE, 0, bytes, 0, bytes.length);
        return new String(bytes, StandardCharsets.UTF_16LE);
    }

    // ========== Internal: ole32.dll CreateStreamOnHGlobal (lazy loaded) ==========

    private static volatile MethodHandle createStreamOnHGlobalHandle;

    private static MethodHandle getCreateStreamOnHGlobalHandle() {
        MethodHandle h = createStreamOnHGlobalHandle;
        if (h == null) {
            synchronized (DS_WebView2.class) {
                h = createStreamOnHGlobalHandle;
                if (h == null) {
                    SymbolLookup ole32 = SymbolLookup.libraryLookup("ole32.dll", Arena.global());
                    MemorySegment addr = ole32.findOrThrow("CreateStreamOnHGlobal");
                    h = Linker.nativeLinker().downcallHandle(addr,
                            FunctionDescriptor.of(ValueLayout.JAVA_INT,
                                    ValueLayout.ADDRESS,  // HGLOBAL hGlobal
                                    ValueLayout.JAVA_INT, // BOOL fDeleteOnRelease
                                    ValueLayout.ADDRESS   // LPSTREAM *ppstm
                            ));
                    createStreamOnHGlobalHandle = h;
                    // log.trace("Loaded CreateStreamOnHGlobal from ole32.dll");
                }
            }
        }
        return h;
    }

    private static int createStreamOnHGlobal(MemorySegment hGlobal, int fDeleteOnRelease, MemorySegment ppstm) {
        try {
            return (int) getCreateStreamOnHGlobalHandle().invokeExact(hGlobal, fDeleteOnRelease, ppstm);
        } catch (Throwable t) {
            log.error("createStreamOnHGlobal: EXCEPTION", t);
            return -1;
        }
    }

    // ========== Internal: user32.dll GetKeyState (lazy loaded) ==========

    private static volatile MethodHandle getKeyStateHandle;

    private static MethodHandle getGetKeyStateHandle() {
        MethodHandle h = getKeyStateHandle;
        if (h == null) {
            synchronized (DS_WebView2.class) {
                h = getKeyStateHandle;
                if (h == null) {
                    SymbolLookup user32 = SymbolLookup.libraryLookup("user32.dll", Arena.global());
                    MemorySegment addr = user32.findOrThrow("GetKeyState");
                    h = Linker.nativeLinker().downcallHandle(addr,
                            FunctionDescriptor.of(ValueLayout.JAVA_SHORT,  // returns SHORT
                                    ValueLayout.JAVA_INT   // int nVirtKey
                            ));
                    getKeyStateHandle = h;
                }
            }
        }
        return h;
    }

    private static short getKeyState(int nVirtKey) {
        try {
            return (short) getGetKeyStateHandle().invokeExact(nVirtKey);
        } catch (Throwable t) {
            log.error("getKeyState: EXCEPTION", t);
            return 0;
        }
    }
}
