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

import java.io.ByteArrayOutputStream;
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

    // ========== Downloads and new windows (setDownloadHandler, setNewWindowHandler) ==========
    // The events are subscribed on first use; the handler fields are read on each event.
    private volatile DownloadHandler downloadHandler;
    private boolean downloadStartingRegistered;
    /** Downloads between DownloadStarting and their end; each holds a reference on its operation. */
    private final List<PendingDownload> pendingDownloads = new ArrayList<>();
    private volatile Consumer<String> newWindowHandler;
    private boolean newWindowRequestedRegistered;

    // ========== Page events for a browser UI (setPageListener) ==========
    private volatile PageListener pageListener;
    private boolean pageEventsRegistered;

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
    private final boolean browserExtensions;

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
        this(parent, style, onReady, userDataPath, offline, false);
    }

    /**
     * @param browserExtensions true to create the environment with AreBrowserExtensionsEnabled, so
     *                          {@link #addBrowserExtension} works. One browser process serves one user
     *                          data folder and keeps the setting it started with: every DS_WebView2 on
     *                          the folder must pass the same value, so give extension views their own folder.
     */
    public DS_WebView2(Composite parent, int style, Runnable onReady, Path userDataPath, boolean offline,
                       boolean browserExtensions) {
        super(parent, style);
        if (!userDataPath.isAbsolute()) {
            throw new IllegalArgumentException("userDataPath must be absolute: " + userDataPath);
        }
        this.arena = Arena.ofShared();
        this.userDataPath = userDataPath;
        this.offline = offline;
        this.browserExtensions = browserExtensions;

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
        // NULL options means the SDK defaults; extensions need an options object that says so.
        MemorySegment options = browserExtensions
                ? new WebView2EnvironmentOptions(arena, browserArgs, true).pointer()
                : MemorySegment.NULL;
        int hr;
        try {
            hr = WebView2.CreateCoreWebView2EnvironmentWithOptions(
                    MemorySegment.NULL, userDataPathSeg, options, envHandler);
        } finally {
            Kernel32.SetEnvironmentVariable(ADDITIONAL_ARGS_ENV, previousArgs);
        }
        log.debug("startWebView2Init: userDataFolder={}, offline={}, browserExtensions={}, browserArgs={}, hr=0x{}",
                userDataPath, offline, browserExtensions, browserArgs, Integer.toHexString(hr));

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

    // ========== Browser Extensions ==========
    // Need a view created with browserExtensions = true. Call on the UI thread; callbacks run there too.
    // ICoreWebView2_13, ICoreWebView2Profile7 and the extension interfaces have no generated binding
    // class: they are called by vtable slot, see ComSupport.

    /** An extension installed in this view's profile. */
    public record BrowserExtension(String id, String name, boolean enabled) {}

    /** Completion of a browser extension call: HRESULT >= 0 and the value, or the failing HRESULT and null. */
    @FunctionalInterface
    public interface BrowserExtensionCallback<T> {
        void done(int hresult, T value);
    }

    // Vtable slots, from the <Interface>Vtbl structs of WebView2.h (SDK 1.0.2210.55).
    private static final int SLOT_WEBVIEW13_GET_PROFILE = 105;
    private static final int SLOT_PROFILE7_ADD_BROWSER_EXTENSION = 22;
    private static final int SLOT_PROFILE7_GET_BROWSER_EXTENSIONS = 23;
    private static final int SLOT_EXTENSION_GET_ID = 3;
    private static final int SLOT_EXTENSION_GET_NAME = 4;
    private static final int SLOT_EXTENSION_REMOVE = 5;
    private static final int SLOT_EXTENSION_GET_IS_ENABLED = 6;
    private static final int SLOT_EXTENSION_LIST_GET_COUNT = 3;
    private static final int SLOT_EXTENSION_LIST_GET_VALUE_AT_INDEX = 4;

    /** The WebView2 runtime version, e.g. "130.0.2849.68"; null before the environment exists. */
    public String getBrowserVersion() {
        long envAddr = this.environmentAddr;
        if (envAddr == 0) {
            return null;
        }
        MemorySegment env = MemorySegment.ofAddress(envAddr)
                .reinterpret(ICoreWebView2Environment.layout().byteSize(), arena, null);
        MemorySegment vtbl = env.get(ValueLayout.ADDRESS, 0)
                .reinterpret(ICoreWebView2EnvironmentVtbl.layout().byteSize());
        MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
        int hr = ICoreWebView2EnvironmentVtbl.get_BrowserVersionString.invoke(
                ICoreWebView2EnvironmentVtbl.get_BrowserVersionString(vtbl), env, out);
        if (hr != 0) {
            log.warn("getBrowserVersion: hr=0x{}", Integer.toHexString(hr));
            return null;
        }
        return ComSupport.takeCoTaskMemString(out.get(ValueLayout.ADDRESS, 0));
    }

    /**
     * Install the unpacked extension in {@code extensionFolder} (the folder holding manifest.json) into
     * this view's profile. WebView2 does not copy the files: they must stay unchanged, or the profile
     * drops the extension. Installing the same extension id again replaces the earlier install.
     */
    public void addBrowserExtension(Path extensionFolder, BrowserExtensionCallback<BrowserExtension> onDone) {
        MemorySegment profile = profile7();
        if (profile.address() == 0) {
            deliver(onDone, ComSupport.E_NOINTERFACE, null);
            return;
        }
        String folder = extensionFolder.toAbsolutePath().toString();
        log.info("addBrowserExtension: {}", folder);
        CompletionCall completion = new CompletionCall("AddBrowserExtension " + folder,
                (errorCode, extension) -> deliver(onDone, errorCode, errorCode >= 0 ? readExtension(extension) : null));
        int hr = ComSupport.call(profile, SLOT_PROFILE7_ADD_BROWSER_EXTENSION, toWideString(folder),
                createComHandler(createCompletionInvokeStub(completion)));
        ComSupport.release(profile);
        if (hr < 0) completion.complete(hr, MemorySegment.NULL);
    }

    /** The extensions installed in this view's profile. */
    public void listBrowserExtensions(BrowserExtensionCallback<List<BrowserExtension>> onDone) {
        withExtensionList("GetBrowserExtensions", (errorCode, list) -> {
            if (errorCode < 0) {
                deliver(onDone, errorCode, null);
                return;
            }
            List<BrowserExtension> result = new ArrayList<>();
            forEachExtension(list, extension -> result.add(readExtension(extension)));
            deliver(onDone, errorCode, result);
        });
    }

    /** Uninstall the extension with this id from this view's profile. */
    public void removeBrowserExtension(String id, BrowserExtensionCallback<Void> onDone) {
        withExtensionList("GetBrowserExtensions to remove " + id, (errorCode, list) -> {
            if (errorCode < 0) {
                deliver(onDone, errorCode, null);
                return;
            }
            boolean[] found = {false};
            forEachExtension(list, extension -> {
                if (found[0] || !id.equals(readExtension(extension).id())) return;
                found[0] = true;
                CompletionCall removal = new CompletionCall("Remove " + id,
                        (removeError, unused) -> deliver(onDone, removeError, null));
                int hr = ComSupport.call(extension, SLOT_EXTENSION_REMOVE,
                        createComHandler(createErrorCompletionInvokeStub(removal)));
                if (hr < 0) removal.complete(hr, MemorySegment.NULL);
            });
            if (!found[0]) {
                log.warn("removeBrowserExtension: {} is not installed", id);
                deliver(onDone, ComSupport.E_NOT_FOUND, null);
            }
        });
    }

    /** This view's profile as ICoreWebView2Profile7, AddRef'd (caller releases); NULL when unavailable. */
    private MemorySegment profile7() {
        if (!browserExtensions) {
            throw new IllegalStateException("This DS_WebView2 was created without browserExtensions");
        }
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) {
            log.warn("browser extensions: webview not ready");
            return MemorySegment.NULL;
        }
        MemorySegment webview13 = ComSupport.queryInterface(MemorySegment.ofAddress(wvAddr),
                ComSupport.IID_ICoreWebView2_13, arena);
        if (webview13.address() == 0) {
            log.warn("browser extensions: the WebView2 runtime has no ICoreWebView2_13");
            return MemorySegment.NULL;
        }
        MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
        int hr = ComSupport.call(webview13, SLOT_WEBVIEW13_GET_PROFILE, out);
        ComSupport.release(webview13);
        if (hr < 0) {
            log.warn("browser extensions: get_Profile hr=0x{}", Integer.toHexString(hr));
            return MemorySegment.NULL;
        }
        MemorySegment profile = out.get(ValueLayout.ADDRESS, 0);
        MemorySegment profile7 = ComSupport.queryInterface(profile, ComSupport.IID_ICoreWebView2Profile7, arena);
        ComSupport.release(profile);
        if (profile7.address() == 0) {
            log.warn("browser extensions: the WebView2 runtime has no ICoreWebView2Profile7 (older than 120?)");
        }
        return profile7;
    }

    /** GetBrowserExtensions; {@code onList} gets the list pointer, which is valid only during that call. */
    private void withExtensionList(String operation, ComResultHandler onList) {
        MemorySegment profile = profile7();
        if (profile.address() == 0) {
            onList.invoke(ComSupport.E_NOINTERFACE, MemorySegment.NULL);
            return;
        }
        CompletionCall completion = new CompletionCall(operation, onList);
        int hr = ComSupport.call(profile, SLOT_PROFILE7_GET_BROWSER_EXTENSIONS,
                createComHandler(createCompletionInvokeStub(completion)));
        ComSupport.release(profile);
        if (hr < 0) completion.complete(hr, MemorySegment.NULL);
    }

    /** Calls {@code action} with each ICoreWebView2BrowserExtension of the list, releasing each afterwards. */
    private void forEachExtension(MemorySegment list, Consumer<MemorySegment> action) {
        MemorySegment count = arena.allocate(ValueLayout.JAVA_INT);
        int hr = ComSupport.call(list, SLOT_EXTENSION_LIST_GET_COUNT, count);
        if (hr < 0) {
            log.warn("browser extensions: get_Count hr=0x{}", Integer.toHexString(hr));
            return;
        }
        int n = count.get(ValueLayout.JAVA_INT, 0);
        for (int i = 0; i < n; i++) {
            MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
            hr = ComSupport.call(list, SLOT_EXTENSION_LIST_GET_VALUE_AT_INDEX, i, out);
            if (hr < 0) {
                log.warn("browser extensions: GetValueAtIndex({}) hr=0x{}", i, Integer.toHexString(hr));
                continue;
            }
            MemorySegment extension = out.get(ValueLayout.ADDRESS, 0);
            try {
                action.accept(extension);
            } finally {
                ComSupport.release(extension);
            }
        }
    }

    /** Reads the extension's properties; the pointer is only valid during the COM call that supplied it. */
    private BrowserExtension readExtension(MemorySegment extension) {
        MemorySegment enabled = arena.allocate(ValueLayout.JAVA_INT);
        int hr = ComSupport.call(extension, SLOT_EXTENSION_GET_IS_ENABLED, enabled);
        if (hr < 0) log.warn("browser extensions: get_IsEnabled hr=0x{}", Integer.toHexString(hr));
        return new BrowserExtension(comString(extension, SLOT_EXTENSION_GET_ID),
                comString(extension, SLOT_EXTENSION_GET_NAME), enabled.get(ValueLayout.JAVA_INT, 0) != 0);
    }

    /** A string property getter, get_X(LPWSTR*), by vtable slot; null when it fails or returns NULL. */
    private String comString(MemorySegment comObject, int slot) {
        MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
        int hr = ComSupport.call(comObject, slot, out);
        if (hr < 0) {
            log.warn("string property in vtable slot {}: hr=0x{}", slot, Integer.toHexString(hr));
            return null;
        }
        return ComSupport.takeCoTaskMemString(out.get(ValueLayout.ADDRESS, 0));
    }

    /** Runs the callback on the UI thread after the COM call has returned, unless the view is gone by then. */
    private <T> void deliver(BrowserExtensionCallback<T> onDone, int hresult, T value) {
        if (isDisposed()) return;
        getDisplay().asyncExec(() -> {
            if (!isDisposed()) onDone.done(hresult, value);
        });
    }

    /** Body of a completion handler's Invoke(errorCode, result); {@code result} is valid only during the call. */
    @FunctionalInterface
    private interface ComResultHandler {
        void invoke(int errorCode, MemorySegment result);
    }

    /** One pending asynchronous COM call. The native stub lives until disposal; the handler runs at most once. */
    private static final class CompletionCall {
        private final String operation;
        private final AtomicReference<ComResultHandler> handler;

        CompletionCall(String operation, ComResultHandler handler) {
            this.operation = operation;
            this.handler = new AtomicReference<>(handler);
        }

        void complete(int errorCode, MemorySegment result) {
            ComResultHandler h = handler.getAndSet(null);
            if (h == null) return;
            if (errorCode < 0) {
                log.warn("{} failed: hr=0x{}", operation, Integer.toHexString(errorCode));
            } else {
                log.debug("{} completed", operation);
            }
            h.invoke(errorCode, result);
        }
    }

    /** A COM callback object (QueryInterface, AddRef, Release, Invoke) around {@code invokeStub}: completion and event handlers. */
    private MemorySegment createComHandler(MemorySegment invokeStub) {
        MemorySegment vtbl = arena.allocate(ValueLayout.ADDRESS.byteSize() * 4, ValueLayout.ADDRESS.byteAlignment());
        AtomicInteger refCount = new AtomicInteger(1);
        vtbl.setAtIndex(ValueLayout.ADDRESS, 0, createQueryInterfaceStub());
        vtbl.setAtIndex(ValueLayout.ADDRESS, 1, createAddRefStub(refCount));
        vtbl.setAtIndex(ValueLayout.ADDRESS, 2, createReleaseStub(refCount));
        vtbl.setAtIndex(ValueLayout.ADDRESS, 3, invokeStub);
        MemorySegment instance = arena.allocate(ValueLayout.ADDRESS);
        instance.set(ValueLayout.ADDRESS, 0, vtbl);
        return instance;
    }

    /** Invoke(this, HRESULT errorCode, Interface* result): extension add and list, favicon. */
    private MemorySegment createCompletionInvokeStub(CompletionCall completion) {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findStatic(DS_WebView2.class, "completionInvoke", MethodType.methodType(int.class,
                            CompletionCall.class, MemorySegment.class, int.class, MemorySegment.class))
                    .bindTo(completion);
            return Linker.nativeLinker().upcallStub(mh, FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS), arena);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unused")
    private static int completionInvoke(CompletionCall completion, MemorySegment self, int errorCode, MemorySegment result) {
        try {
            completion.complete(errorCode, result);
        } catch (Throwable t) {
            log.error("completionInvoke: EXCEPTION", t);
        }
        return 0;
    }

    /** Invoke(this, HRESULT errorCode): extension removal. */
    private MemorySegment createErrorCompletionInvokeStub(CompletionCall completion) {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findStatic(DS_WebView2.class, "errorCompletionInvoke", MethodType.methodType(int.class,
                            CompletionCall.class, MemorySegment.class, int.class))
                    .bindTo(completion);
            return Linker.nativeLinker().upcallStub(mh, FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT), arena);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unused")
    private static int errorCompletionInvoke(CompletionCall completion, MemorySegment self, int errorCode) {
        try {
            completion.complete(errorCode, MemorySegment.NULL);
        } catch (Throwable t) {
            log.error("errorCompletionInvoke: EXCEPTION", t);
        }
        return 0;
    }

    // ========== Navigation and Page Events ==========
    // For browser UIs. The base ICoreWebView2 calls use the generated binding; the status bar text
    // (ICoreWebView2_12) and favicon (ICoreWebView2_15) calls go by vtable slot.

    /** Page events for a browser UI; every method has a no-op default. All run on the UI thread. */
    public interface PageListener {
        /** A main-document navigation began (not a same-document history change). */
        default void navigationStarting(String uri) {}

        /** @param webErrorStatus a COREWEBVIEW2_WEB_ERROR_STATUS; meaningful when {@code success} is false */
        default void navigationCompleted(boolean success, int webErrorStatus) {}

        /** Back/forward availability may have changed. */
        default void historyChanged() {}

        default void documentTitleChanged(String title) {}

        /** The text a browser shows at the bottom while the mouse is over a link; empty when none. */
        default void statusBarTextChanged(String text) {}

        /** @param png the page's favicon as PNG bytes, or null when the page has none */
        default void faviconChanged(byte[] png) {}
    }

    // Vtable slots, from the <Interface>Vtbl structs of WebView2.h (SDK 1.0.2210.55).
    private static final int SLOT_WEBVIEW12_ADD_STATUS_BAR_TEXT_CHANGED = 102;
    private static final int SLOT_WEBVIEW12_GET_STATUS_BAR_TEXT = 104;
    private static final int SLOT_WEBVIEW15_ADD_FAVICON_CHANGED = 109;
    private static final int SLOT_WEBVIEW15_GET_FAVICON_URI = 111;
    private static final int SLOT_WEBVIEW15_GET_FAVICON = 112;
    private static final int SLOT_NAVIGATION_STARTING_ARGS_GET_URI = 3;
    private static final int SLOT_NAVIGATION_COMPLETED_ARGS_GET_IS_SUCCESS = 3;
    private static final int SLOT_NAVIGATION_COMPLETED_ARGS_GET_WEB_ERROR_STATUS = 4;
    /** COREWEBVIEW2_FAVICON_IMAGE_FORMAT_PNG. */
    private static final int FAVICON_FORMAT_PNG = 0;

    /**
     * Receive this view's page events; null stops them. Call once the view is ready. Events of the
     * newer interfaces (status bar text, favicon) are skipped, with a log line, on runtimes without them.
     */
    public void setPageListener(PageListener listener) {
        this.pageListener = listener;
        if (listener == null || pageEventsRegistered) return;
        requireWebView("setPageListener");
        MemorySegment wv = coreWebView();
        MemorySegment vtbl = vtblOf(wv);
        MemorySegment token = arena.allocate(EventRegistrationToken.layout());
        checkHr("add_NavigationStarting", ICoreWebView2Vtbl.add_NavigationStarting.invoke(
                ICoreWebView2Vtbl.add_NavigationStarting(vtbl), wv,
                createComHandler(createEventInvokeStub("pageNavigationStartingInvoke")), token));
        checkHr("add_NavigationCompleted", ICoreWebView2Vtbl.add_NavigationCompleted.invoke(
                ICoreWebView2Vtbl.add_NavigationCompleted(vtbl), wv,
                createComHandler(createEventInvokeStub("pageNavigationCompletedInvoke")), token));
        checkHr("add_HistoryChanged", ICoreWebView2Vtbl.add_HistoryChanged.invoke(
                ICoreWebView2Vtbl.add_HistoryChanged(vtbl), wv,
                createComHandler(createEventInvokeStub("historyChangedInvoke")), token));
        checkHr("add_DocumentTitleChanged", ICoreWebView2Vtbl.add_DocumentTitleChanged.invoke(
                ICoreWebView2Vtbl.add_DocumentTitleChanged(vtbl), wv,
                createComHandler(createEventInvokeStub("documentTitleChangedInvoke")), token));
        subscribeNewerEvent(ComSupport.IID_ICoreWebView2_12, SLOT_WEBVIEW12_ADD_STATUS_BAR_TEXT_CHANGED,
                "statusBarTextChangedInvoke", "StatusBarTextChanged", token);
        subscribeNewerEvent(ComSupport.IID_ICoreWebView2_15, SLOT_WEBVIEW15_ADD_FAVICON_CHANGED,
                "faviconChangedInvoke", "FaviconChanged", token);
        pageEventsRegistered = true;
        log.debug("setPageListener: page events subscribed");
    }

    public boolean canGoBack() {
        MemorySegment wv = coreWebView();
        if (wv == null) return false;
        MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
        ICoreWebView2Vtbl.get_CanGoBack.invoke(ICoreWebView2Vtbl.get_CanGoBack(vtblOf(wv)), wv, out);
        return out.get(ValueLayout.JAVA_INT, 0) != 0;
    }

    public boolean canGoForward() {
        MemorySegment wv = coreWebView();
        if (wv == null) return false;
        MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
        ICoreWebView2Vtbl.get_CanGoForward.invoke(ICoreWebView2Vtbl.get_CanGoForward(vtblOf(wv)), wv, out);
        return out.get(ValueLayout.JAVA_INT, 0) != 0;
    }

    public void goBack() {
        MemorySegment wv = coreWebView();
        if (wv != null) ICoreWebView2Vtbl.GoBack.invoke(ICoreWebView2Vtbl.GoBack(vtblOf(wv)), wv);
    }

    public void goForward() {
        MemorySegment wv = coreWebView();
        if (wv != null) ICoreWebView2Vtbl.GoForward.invoke(ICoreWebView2Vtbl.GoForward(vtblOf(wv)), wv);
    }

    public void reload() {
        MemorySegment wv = coreWebView();
        if (wv != null) ICoreWebView2Vtbl.Reload.invoke(ICoreWebView2Vtbl.Reload(vtblOf(wv)), wv);
    }

    public void stop() {
        MemorySegment wv = coreWebView();
        if (wv != null) ICoreWebView2Vtbl.Stop.invoke(ICoreWebView2Vtbl.Stop(vtblOf(wv)), wv);
    }

    public void openDevTools() {
        MemorySegment wv = coreWebView();
        if (wv != null) ICoreWebView2Vtbl.OpenDevToolsWindow.invoke(ICoreWebView2Vtbl.OpenDevToolsWindow(vtblOf(wv)), wv);
    }

    /** The current document's title; null before the view is ready. */
    public String getDocumentTitle() {
        MemorySegment wv = coreWebView();
        if (wv == null) return null;
        MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
        int hr = ICoreWebView2Vtbl.get_DocumentTitle.invoke(ICoreWebView2Vtbl.get_DocumentTitle(vtblOf(wv)), wv, out);
        if (hr != 0) {
            log.warn("getDocumentTitle: hr=0x{}", Integer.toHexString(hr));
            return null;
        }
        return ComSupport.takeCoTaskMemString(out.get(ValueLayout.ADDRESS, 0));
    }

    /** This view's ICoreWebView2 sized to its layout; null before the controller exists. */
    private MemorySegment coreWebView() {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) return null;
        return MemorySegment.ofAddress(wvAddr).reinterpret(ICoreWebView2.layout().byteSize(), arena, null);
    }

    private static MemorySegment vtblOf(MemorySegment coreWebView) {
        return coreWebView.get(ValueLayout.ADDRESS, 0).reinterpret(ICoreWebView2Vtbl.layout().byteSize());
    }

    private static void checkHr(String operation, int hr) {
        if (hr < 0) throw new IllegalStateException(operation + " failed: hr=0x" + Integer.toHexString(hr));
    }

    /** add_X(handler, token) on a newer ICoreWebView2_N; logs and skips when the runtime does not have it. */
    private void subscribeNewerEvent(MemorySegment iid, int addSlot, String invokeMethod, String event, MemorySegment token) {
        MemorySegment newer = ComSupport.queryInterface(MemorySegment.ofAddress(webviewAddr), iid, arena);
        if (newer.address() == 0) {
            log.info("{} not available in this WebView2 runtime ({})", event, ComSupport.guidString(iid));
            return;
        }
        int hr = ComSupport.call(newer, addSlot, createComHandler(createEventInvokeStub(invokeMethod)), token);
        ComSupport.release(newer);
        if (hr < 0) log.warn("add_{} failed: hr=0x{}", event, Integer.toHexString(hr));
    }

    /** Hands a page event to the listener later on the UI thread, if there is one and the view still exists. */
    private void notifyPage(Consumer<PageListener> event) {
        PageListener listener = this.pageListener;
        if (listener == null || isDisposed()) return;
        getDisplay().asyncExec(() -> {
            if (!isDisposed()) event.accept(listener);
        });
    }

    @SuppressWarnings("unused")
    private int pageNavigationStartingInvoke(MemorySegment self, MemorySegment sender, MemorySegment args) {
        try {
            if (pageListener == null) return 0;
            String uri = comString(args, SLOT_NAVIGATION_STARTING_ARGS_GET_URI);
            log.debug("Navigation starting: {}", uri);
            notifyPage(l -> l.navigationStarting(uri));
        } catch (Throwable t) {
            log.error("pageNavigationStartingInvoke: EXCEPTION", t);
        }
        return 0;
    }

    @SuppressWarnings("unused")
    private int pageNavigationCompletedInvoke(MemorySegment self, MemorySegment sender, MemorySegment args) {
        try {
            if (pageListener == null) return 0;
            MemorySegment value = arena.allocate(ValueLayout.JAVA_INT);
            ComSupport.call(args, SLOT_NAVIGATION_COMPLETED_ARGS_GET_IS_SUCCESS, value);
            boolean success = value.get(ValueLayout.JAVA_INT, 0) != 0;
            ComSupport.call(args, SLOT_NAVIGATION_COMPLETED_ARGS_GET_WEB_ERROR_STATUS, value);
            int webErrorStatus = value.get(ValueLayout.JAVA_INT, 0);
            log.debug("Navigation completed: success={}, webErrorStatus={}", success, webErrorStatus);
            notifyPage(l -> l.navigationCompleted(success, webErrorStatus));
        } catch (Throwable t) {
            log.error("pageNavigationCompletedInvoke: EXCEPTION", t);
        }
        return 0;
    }

    @SuppressWarnings("unused")
    private int historyChangedInvoke(MemorySegment self, MemorySegment sender, MemorySegment args) {
        try {
            notifyPage(PageListener::historyChanged);
        } catch (Throwable t) {
            log.error("historyChangedInvoke: EXCEPTION", t);
        }
        return 0;
    }

    @SuppressWarnings("unused")
    private int documentTitleChangedInvoke(MemorySegment self, MemorySegment sender, MemorySegment args) {
        try {
            if (pageListener == null) return 0;
            String title = getDocumentTitle();
            notifyPage(l -> l.documentTitleChanged(title == null ? "" : title));
        } catch (Throwable t) {
            log.error("documentTitleChangedInvoke: EXCEPTION", t);
        }
        return 0;
    }

    /** StatusBarTextChanged(sender = the ICoreWebView2, args = NULL). */
    @SuppressWarnings("unused")
    private int statusBarTextChangedInvoke(MemorySegment self, MemorySegment sender, MemorySegment args) {
        try {
            if (pageListener == null) return 0;
            MemorySegment webview12 = ComSupport.queryInterface(sender, ComSupport.IID_ICoreWebView2_12, arena);
            if (webview12.address() == 0) return 0;
            String text = comString(webview12, SLOT_WEBVIEW12_GET_STATUS_BAR_TEXT);
            ComSupport.release(webview12);
            notifyPage(l -> l.statusBarTextChanged(text == null ? "" : text));
        } catch (Throwable t) {
            log.error("statusBarTextChangedInvoke: EXCEPTION", t);
        }
        return 0;
    }

    /** FaviconChanged: an empty favicon URI means none; otherwise GetFavicon as PNG and read its IStream. */
    @SuppressWarnings("unused")
    private int faviconChangedInvoke(MemorySegment self, MemorySegment sender, MemorySegment args) {
        try {
            if (pageListener == null) return 0;
            MemorySegment webview15 = ComSupport.queryInterface(sender, ComSupport.IID_ICoreWebView2_15, arena);
            if (webview15.address() == 0) return 0;
            String uri = comString(webview15, SLOT_WEBVIEW15_GET_FAVICON_URI);
            if (uri == null || uri.isEmpty()) {
                ComSupport.release(webview15);
                notifyPage(l -> l.faviconChanged(null));
                return 0;
            }
            CompletionCall call = new CompletionCall("GetFavicon " + uri, (errorCode, stream) -> {
                byte[] png = errorCode >= 0 && stream.address() != 0 ? readStream(stream) : null;
                log.trace("Favicon {}: {} bytes", uri, png == null ? 0 : png.length);
                notifyPage(l -> l.faviconChanged(png == null || png.length == 0 ? null : png));
            });
            int hr = ComSupport.call(webview15, SLOT_WEBVIEW15_GET_FAVICON, FAVICON_FORMAT_PNG,
                    createComHandler(createCompletionInvokeStub(call)));
            ComSupport.release(webview15);
            if (hr < 0) call.complete(hr, MemorySegment.NULL);
        } catch (Throwable t) {
            log.error("faviconChangedInvoke: EXCEPTION", t);
        }
        return 0;
    }

    /** All bytes of an IStream from its start; the stream belongs to the caller. */
    private static byte[] readStream(MemorySegment streamPointer) {
        MemorySegment stream = streamPointer.reinterpret(IStream.layout().byteSize());
        MemorySegment vtbl = stream.get(ValueLayout.ADDRESS, 0).reinterpret(IStreamVtbl.layout().byteSize());
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (Arena local = Arena.ofConfined()) {
            MemorySegment start = local.allocate(_LARGE_INTEGER.layout());
            _LARGE_INTEGER.QuadPart(start, 0L);
            IStreamVtbl.Seek.invoke(IStreamVtbl.Seek(vtbl), stream, start, 0, MemorySegment.NULL);
            MemorySegment buffer = local.allocate(8192);
            MemorySegment read = local.allocate(ValueLayout.JAVA_INT);
            while (true) {
                int hr = IStreamVtbl.Read.invoke(IStreamVtbl.Read(vtbl), stream, buffer, (int) buffer.byteSize(), read);
                int n = read.get(ValueLayout.JAVA_INT, 0);
                if (n > 0) bytes.write(buffer.asSlice(0, n).toArray(ValueLayout.JAVA_BYTE), 0, n);
                // S_FALSE (1) or a short read means the end of the stream.
                if (hr != 0 || n < buffer.byteSize()) break;
            }
        }
        return bytes.toByteArray();
    }

    // ========== Downloads and New Windows ==========
    // ICoreWebView2_4 (DownloadStarting), its event args, ICoreWebView2DownloadOperation and the
    // NewWindowRequested event args have no generated binding class: they are called by vtable slot.

    /**
     * A download WebView2 is done with. {@code completed} false means interrupted, and
     * {@code interruptReason} names the COREWEBVIEW2_DOWNLOAD_INTERRUPT_REASON (empty when completed).
     */
    public record DownloadResult(String uri, String mimeType, Path file, boolean completed, String interruptReason) {}

    /** Decides where this view's downloads go and hears how they end. Both run on the UI thread. */
    public interface DownloadHandler {
        /**
         * @param suggestedPath where WebView2 would save it: the profile's download folder plus the server's file name
         * @return the path to save to, or null to keep {@code suggestedPath}
         */
        Path downloadStarting(String uri, String mimeType, Path suggestedPath);

        void downloadFinished(DownloadResult result);
    }

    // Vtable slots, from the <Interface>Vtbl structs of WebView2.h (SDK 1.0.2210.55).
    private static final int SLOT_WEBVIEW4_ADD_DOWNLOAD_STARTING = 75;
    private static final int SLOT_DOWNLOAD_ARGS_GET_DOWNLOAD_OPERATION = 3;
    private static final int SLOT_DOWNLOAD_ARGS_GET_RESULT_FILE_PATH = 6;
    private static final int SLOT_DOWNLOAD_ARGS_PUT_RESULT_FILE_PATH = 7;
    private static final int SLOT_DOWNLOAD_ADD_STATE_CHANGED = 7;
    private static final int SLOT_DOWNLOAD_REMOVE_STATE_CHANGED = 8;
    private static final int SLOT_DOWNLOAD_GET_URI = 9;
    private static final int SLOT_DOWNLOAD_GET_MIME_TYPE = 11;
    private static final int SLOT_DOWNLOAD_GET_RESULT_FILE_PATH = 15;
    private static final int SLOT_DOWNLOAD_GET_STATE = 16;
    private static final int SLOT_DOWNLOAD_GET_INTERRUPT_REASON = 17;
    private static final int SLOT_NEW_WINDOW_ARGS_GET_URI = 3;
    private static final int SLOT_NEW_WINDOW_ARGS_PUT_HANDLED = 6;

    // COREWEBVIEW2_DOWNLOAD_STATE
    private static final int DOWNLOAD_STATE_IN_PROGRESS = 0;
    private static final int DOWNLOAD_STATE_COMPLETED = 2;
    /** COREWEBVIEW2_DOWNLOAD_INTERRUPT_REASON_USER_PAUSED: interrupted, but resumable. */
    private static final int DOWNLOAD_INTERRUPT_USER_PAUSED = 28;
    /** COREWEBVIEW2_DOWNLOAD_INTERRUPT_REASON values 0..29, without the common prefix. */
    private static final String[] DOWNLOAD_INTERRUPT_REASONS = {
            "NONE", "FILE_FAILED", "FILE_ACCESS_DENIED", "FILE_NO_SPACE", "FILE_NAME_TOO_LONG", "FILE_TOO_LARGE",
            "FILE_MALICIOUS", "FILE_TRANSIENT_ERROR", "FILE_BLOCKED_BY_POLICY", "FILE_SECURITY_CHECK_FAILED",
            "FILE_TOO_SHORT", "FILE_HASH_MISMATCH", "NETWORK_FAILED", "NETWORK_TIMEOUT", "NETWORK_DISCONNECTED",
            "NETWORK_SERVER_DOWN", "NETWORK_INVALID_REQUEST", "SERVER_FAILED", "SERVER_NO_RANGE",
            "SERVER_BAD_CONTENT", "SERVER_UNAUTHORIZED", "SERVER_CERTIFICATE_PROBLEM", "SERVER_FORBIDDEN",
            "SERVER_UNEXPECTED_RESPONSE", "SERVER_CONTENT_LENGTH_MISMATCH", "SERVER_CROSS_ORIGIN_REDIRECT",
            "USER_CANCELED", "USER_SHUTDOWN", "USER_PAUSED", "DOWNLOAD_PROCESS_CRASHED"};

    /**
     * Take over this view's downloads; null gives them back to WebView2's defaults. Call once the view
     * is ready. Downloads started in windows this view did not create do not reach the handler; see
     * {@link #setNewWindowHandler}.
     */
    public void setDownloadHandler(DownloadHandler handler) {
        this.downloadHandler = handler;
        if (handler == null || downloadStartingRegistered) return;
        long wvAddr = requireWebView("setDownloadHandler");
        MemorySegment webview4 = ComSupport.queryInterface(MemorySegment.ofAddress(wvAddr),
                ComSupport.IID_ICoreWebView2_4, arena);
        if (webview4.address() == 0) {
            throw new IllegalStateException("The WebView2 runtime has no ICoreWebView2_4 (downloads)");
        }
        MemorySegment token = arena.allocate(EventRegistrationToken.layout());
        int hr = ComSupport.call(webview4, SLOT_WEBVIEW4_ADD_DOWNLOAD_STARTING,
                createComHandler(createEventInvokeStub("downloadStartingInvoke")), token);
        ComSupport.release(webview4);
        if (hr < 0) throw new IllegalStateException("add_DownloadStarting failed: hr=0x" + Integer.toHexString(hr));
        downloadStartingRegistered = true;
        log.debug("setDownloadHandler: DownloadStarting subscribed");
    }

    /**
     * When set, a new window this page asks for (window.open, target="_blank") is not opened; its URL
     * goes to the handler, on the UI thread, which can open it in a view of its own. Null gives new
     * windows back to WebView2, which opens them as separate top-level windows. Call once the view is ready.
     */
    public void setNewWindowHandler(Consumer<String> handler) {
        this.newWindowHandler = handler;
        if (handler == null || newWindowRequestedRegistered) return;
        long wvAddr = requireWebView("setNewWindowHandler");
        MemorySegment wv = MemorySegment.ofAddress(wvAddr).reinterpret(ICoreWebView2.layout().byteSize(), arena, null);
        MemorySegment vtbl = wv.get(ValueLayout.ADDRESS, 0).reinterpret(ICoreWebView2Vtbl.layout().byteSize());
        MemorySegment token = arena.allocate(EventRegistrationToken.layout());
        int hr = ICoreWebView2Vtbl.add_NewWindowRequested.invoke(ICoreWebView2Vtbl.add_NewWindowRequested(vtbl), wv,
                createComHandler(createEventInvokeStub("newWindowRequestedInvoke")), token);
        if (hr < 0) throw new IllegalStateException("add_NewWindowRequested failed: hr=0x" + Integer.toHexString(hr));
        newWindowRequestedRegistered = true;
        log.debug("setNewWindowHandler: NewWindowRequested subscribed");
    }

    private long requireWebView(String operation) {
        long wvAddr = this.webviewAddr;
        if (wvAddr == 0) throw new IllegalStateException(operation + ": the WebView2 is not ready yet");
        return wvAddr;
    }

    /** DownloadStarting: ask the handler for the path, then follow the operation until it ends. */
    @SuppressWarnings("unused")
    private int downloadStartingInvoke(MemorySegment self, MemorySegment sender, MemorySegment args) {
        try {
            DownloadHandler handler = this.downloadHandler;
            if (handler == null || isDisposed()) return 0;
            MemorySegment operationOut = arena.allocate(ValueLayout.ADDRESS);
            int hr = ComSupport.call(args, SLOT_DOWNLOAD_ARGS_GET_DOWNLOAD_OPERATION, operationOut);
            if (hr < 0) {
                log.warn("DownloadStarting: get_DownloadOperation hr=0x{}", Integer.toHexString(hr));
                return 0;
            }
            // The [out] reference is ours; PendingDownload releases it when the download ends.
            MemorySegment operation = operationOut.get(ValueLayout.ADDRESS, 0);
            String uri = comString(operation, SLOT_DOWNLOAD_GET_URI);
            String mimeType = comString(operation, SLOT_DOWNLOAD_GET_MIME_TYPE);
            String suggested = comString(args, SLOT_DOWNLOAD_ARGS_GET_RESULT_FILE_PATH);
            log.info("Download starting: {} ({}) -> {}", uri, mimeType, suggested);

            Path chosen = null;
            try {
                chosen = handler.downloadStarting(uri, mimeType, suggested == null ? null : Path.of(suggested));
            } catch (RuntimeException e) {
                log.error("Download handler failed; WebView2 keeps its own path for {}", uri, e);
            }
            if (chosen != null) {
                hr = ComSupport.call(args, SLOT_DOWNLOAD_ARGS_PUT_RESULT_FILE_PATH, toWideString(chosen.toString()));
                if (hr < 0) log.warn("DownloadStarting: put_ResultFilePath({}) hr=0x{}", chosen, Integer.toHexString(hr));
                else log.info("Download of {} goes to {}", uri, chosen);
            }

            PendingDownload pending = new PendingDownload(operation, uri, mimeType);
            hr = ComSupport.call(operation, SLOT_DOWNLOAD_ADD_STATE_CHANGED,
                    createComHandler(pending.createStateChangedStub()), pending.token);
            if (hr < 0) {
                log.warn("DownloadStarting: add_StateChanged hr=0x{}; the end of {} will not be reported",
                        Integer.toHexString(hr), uri);
                ComSupport.release(operation);
                return 0;
            }
            pendingDownloads.add(pending);
        } catch (Throwable t) {
            log.error("downloadStartingInvoke: EXCEPTION", t);
        }
        return 0;
    }

    /** NewWindowRequested: with a handler set, mark it handled (no window opens) and pass the URL on. */
    @SuppressWarnings("unused")
    private int newWindowRequestedInvoke(MemorySegment self, MemorySegment sender, MemorySegment args) {
        try {
            Consumer<String> handler = this.newWindowHandler;
            if (handler == null || isDisposed()) return 0;
            String uri = comString(args, SLOT_NEW_WINDOW_ARGS_GET_URI);
            int hr = ComSupport.call(args, SLOT_NEW_WINDOW_ARGS_PUT_HANDLED, 1);
            if (hr < 0) {
                log.warn("NewWindowRequested: put_Handled hr=0x{}; WebView2 opens {} itself", Integer.toHexString(hr), uri);
                return 0;
            }
            log.info("New window requested: {}", uri);
            if (uri != null) {
                getDisplay().asyncExec(() -> {
                    if (!isDisposed()) handler.accept(uri);
                });
            }
        } catch (Throwable t) {
            log.error("newWindowRequestedInvoke: EXCEPTION", t);
        }
        return 0;
    }

    /** Upcall stub for an event handler's Invoke(this, sender, args): instance method {@code method}. */
    private MemorySegment createEventInvokeStub(String method) {
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findVirtual(DS_WebView2.class, method, MethodType.methodType(int.class,
                            MemorySegment.class, MemorySegment.class, MemorySegment.class))
                    .bindTo(this);
            return Linker.nativeLinker().upcallStub(mh, FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS), arena);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    /** One download from DownloadStarting to its end; holds a reference on the operation until then. */
    private final class PendingDownload {
        private final MemorySegment operation;
        private final String uri;
        private final String mimeType;
        /** EventRegistrationToken of our StateChanged subscription, for removal at dispose. */
        private final MemorySegment token = arena.allocate(EventRegistrationToken.layout());

        PendingDownload(MemorySegment operation, String uri, String mimeType) {
            this.operation = operation;
            this.uri = uri;
            this.mimeType = mimeType;
        }

        MemorySegment createStateChangedStub() {
            try {
                MethodHandle mh = MethodHandles.lookup()
                        .findVirtual(PendingDownload.class, "stateChanged", MethodType.methodType(int.class,
                                MemorySegment.class, MemorySegment.class, MemorySegment.class))
                        .bindTo(this);
                return Linker.nativeLinker().upcallStub(mh, FunctionDescriptor.of(ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS), arena);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        }

        /** StateChanged(sender = the operation, args = NULL): report completed or interrupted, once. */
        @SuppressWarnings("unused")
        private int stateChanged(MemorySegment self, MemorySegment sender, MemorySegment args) {
            try {
                if (!pendingDownloads.contains(this)) return 0;
                MemorySegment value = arena.allocate(ValueLayout.JAVA_INT);
                ComSupport.call(operation, SLOT_DOWNLOAD_GET_STATE, value);
                int state = value.get(ValueLayout.JAVA_INT, 0);
                if (state == DOWNLOAD_STATE_IN_PROGRESS) return 0;
                String reason = "";
                if (state != DOWNLOAD_STATE_COMPLETED) {
                    ComSupport.call(operation, SLOT_DOWNLOAD_GET_INTERRUPT_REASON, value);
                    int code = value.get(ValueLayout.JAVA_INT, 0);
                    if (code == DOWNLOAD_INTERRUPT_USER_PAUSED) {
                        log.info("Download paused: {}", uri);
                        return 0;
                    }
                    reason = code >= 0 && code < DOWNLOAD_INTERRUPT_REASONS.length
                            ? DOWNLOAD_INTERRUPT_REASONS[code] : String.valueOf(code);
                }
                String file = comString(operation, SLOT_DOWNLOAD_GET_RESULT_FILE_PATH);
                pendingDownloads.remove(this);
                ComSupport.release(operation);
                DownloadResult result = new DownloadResult(uri, mimeType, file == null ? null : Path.of(file),
                        state == DOWNLOAD_STATE_COMPLETED, reason);
                log.info("Download {}: {} -> {}", result.completed() ? "completed" : "interrupted (" + reason + ")",
                        uri, file);
                DownloadHandler handler = downloadHandler;
                if (handler != null && !isDisposed()) {
                    getDisplay().asyncExec(() -> {
                        if (!isDisposed()) handler.downloadFinished(result);
                    });
                }
            } catch (Throwable t) {
                log.error("download stateChanged: EXCEPTION", t);
            }
            return 0;
        }

        /** At dispose: the stubs die with the arena, so the operation must stop calling them first. */
        void abandon() {
            int hr = ComSupport.callWithToken(operation, SLOT_DOWNLOAD_REMOVE_STATE_CHANGED,
                    token.get(ValueLayout.JAVA_LONG, 0));
            if (hr < 0) log.warn("remove_StateChanged for {}: hr=0x{}", uri, Integer.toHexString(hr));
            ComSupport.release(operation);
            log.info("Download still running at dispose, no longer followed: {}", uri);
        }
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

        // A download can outlive its view, and its StateChanged stub lives in the arena closed below.
        // Unsubscribe first, so closing the controller cannot call back into a control being disposed.
        for (PendingDownload pending : new ArrayList<>(pendingDownloads)) {
            try {
                pending.abandon();
            } catch (Throwable t) {
                log.error("releaseComObjects: download EXCEPTION", t);
            }
        }
        pendingDownloads.clear();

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
