/*
 * Copyright (c) 2025 Sodol
 * 
 * WebView2 FFM Integration - Proof of Concept
 */
package com.sodol.poc.webview2;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import dev.webview2.ffi.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * High-level wrapper for Microsoft WebView2 browser control.
 * 
 * <p>This class provides a simplified Java API for embedding the WebView2
 * browser control in a Windows application. It handles the asynchronous
 * initialization sequence and provides methods for common operations.</p>
 * 
 * <h2>Initialization Sequence</h2>
 * <p>WebView2 initialization is asynchronous and follows this sequence:</p>
 * <pre>
 * 1. CreateCoreWebView2EnvironmentWithOptions()
 *    └──▶ EnvironmentCompletedHandler.Invoke()
 *         │
 * 2.      └──▶ ICoreWebView2Environment::CreateCoreWebView2Controller(hwnd)
 *              └──▶ ControllerCompletedHandler.Invoke()
 *                   │
 * 3.                └──▶ ICoreWebView2Controller::get_CoreWebView2()
 *                        └──▶ Ready! Can call Navigate(), etc.
 * </pre>
 * 
 * <h2>Usage Example</h2>
 * <pre>{@code
 * // Get HWND from your windowing toolkit (SWT, JavaFX, etc.)
 * long hwnd = shell.handle;  // SWT example
 * 
 * WebView2Browser browser = new WebView2Browser(hwnd);
 * browser.initialize()
 *     .thenRun(() -> {
 *         browser.navigate("https://www.example.com");
 *     })
 *     .exceptionally(ex -> {
 *         System.err.println("Failed: " + ex.getMessage());
 *         return null;
 *     });
 * }</pre>
 * 
 * <h2>Thread Safety</h2>
 * <p>WebView2 operations must be called from the thread that owns the HWND
 * (typically the UI thread). The completion callbacks may be invoked on
 * different threads, so use appropriate synchronization when updating UI.</p>
 * 
 * <h2>Resource Management</h2>
 * <p>Call {@link #close()} when done to release resources. The browser
 * uses an Arena for native memory management.</p>
 * 
 * @author Sodol POC
 * @since 1.0
 * @see WebView2Panel
 */
public class WebView2Browser implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** The Arena managing native memory for this browser instance */
    private final Arena arena;
    
    /** The window handle where WebView2 will render */
    private final long hwnd;
    
    /** The WebView2 environment (manages browser processes) */
    private final AtomicReference<MemorySegment> environment = new AtomicReference<>();
    
    /** The WebView2 controller (manages the view within a window) */
    private final AtomicReference<MemorySegment> controller = new AtomicReference<>();
    
    /** The core WebView2 interface (navigation, scripting, etc.) */
    private final AtomicReference<MemorySegment> webview = new AtomicReference<>();
    
    /** Listener for navigation events */
    private Consumer<String> navigationListener;
    
    /** Current URL (best effort tracking) */
    private volatile String currentUrl = "";
    
    /** Initialization state */
    private volatile boolean initialized = false;
    
    /**
     * Creates a new WebView2 browser instance.
     * 
     * <p>The browser is not usable until {@link #initialize()} completes.</p>
     * 
     * @param hwnd the native window handle (HWND) where the browser will render
     * @throws IllegalArgumentException if hwnd is 0
     */
    public WebView2Browser(long hwnd) {
        if (hwnd == 0) {
            throw new IllegalArgumentException("HWND cannot be 0");
        }
        this.hwnd = hwnd;
        this.arena = Arena.ofShared();
        log.trace("Created for hwnd=0x{}", Long.toHexString(hwnd));
    }
    
    /**
     * Initializes the WebView2 browser asynchronously.
     * 
     * <p>This method starts the initialization sequence. The returned
     * CompletableFuture completes when the browser is ready for use.</p>
     * 
     * @return a future that completes when initialization is done
     */
    public CompletableFuture<Void> initialize() {
        CompletableFuture<Void> future = new CompletableFuture<>();
        log.trace("initialize: starting...");

        // Step 1: Create environment
        EnvironmentCompletedHandler envHandler = new EnvironmentCompletedHandler(arena,
            (hr, env) -> onEnvironmentCreated(hr, env, future));
        log.trace("initialize: envHandler.pointer=0x{}", Long.toHexString(envHandler.getPointer().address()));

        int hr = WebView2.CreateCoreWebView2EnvironmentWithOptions(
            MemorySegment.NULL,  // browserExecutableFolder - use default
            MemorySegment.NULL,  // userDataFolder - use default
            MemorySegment.NULL,  // environmentOptions - use defaults
            envHandler.getPointer()
        );
        log.trace("initialize: CreateCoreWebView2EnvironmentWithOptions returned hr=0x{}", Integer.toHexString(hr));

        if (hr != 0) {
            future.completeExceptionally(new WebView2Exception(
                "CreateCoreWebView2EnvironmentWithOptions failed", hr));
        }

        return future;
    }
    
    /**
     * Handles environment creation completion.
     */
    private void onEnvironmentCreated(int hr, MemorySegment env, CompletableFuture<Void> future) {
        log.trace("onEnvironmentCreated: hr=0x{}, env.address=0x{}", Integer.toHexString(hr), Long.toHexString(env.address()));
        if (hr != 0) {
            future.completeExceptionally(new WebView2Exception(
                "Environment creation failed", hr));
            return;
        }

        // Reinterpret with arena to create stable reference that outlives the callback
        MemorySegment envStored = env.reinterpret(ICoreWebView2Environment.layout().byteSize(), arena, null);
        log.trace("onEnvironmentCreated: stored env.address=0x{}, size={}", Long.toHexString(envStored.address()), envStored.byteSize());
        this.environment.set(envStored);

        // Step 2: Create controller
        createController(future);
    }
    
    /**
     * Creates the WebView2 controller.
     */
    private void createController(CompletableFuture<Void> future) {
        MemorySegment env = environment.get();
        log.trace("createController: env.address=0x{}", Long.toHexString(env.address()));

        // Get vtbl
        MemorySegment envReinterpreted = env.reinterpret(ICoreWebView2Environment.layout().byteSize());
        MemorySegment envVtblPtr = ICoreWebView2Environment.lpVtbl(envReinterpreted);
        log.trace("createController: envVtblPtr.address=0x{}", Long.toHexString(envVtblPtr.address()));
        MemorySegment envVtbl = envVtblPtr.reinterpret(ICoreWebView2EnvironmentVtbl.layout().byteSize());
        log.trace("createController: envVtbl.address=0x{}, size={}", Long.toHexString(envVtbl.address()), envVtbl.byteSize());

        // Create handler
        ControllerCompletedHandler ctrlHandler = new ControllerCompletedHandler(arena,
            (hr, ctrl) -> onControllerCreated(hr, ctrl, future));
        log.trace("createController: ctrlHandler.pointer=0x{}", Long.toHexString(ctrlHandler.getPointer().address()));

        // Call CreateCoreWebView2Controller
        MemorySegment createFn = ICoreWebView2EnvironmentVtbl.CreateCoreWebView2Controller(envVtbl);
        log.trace("createController: createFn.address=0x{}", Long.toHexString(createFn.address()));
        MemorySegment hwndSeg = MemorySegment.ofAddress(hwnd);

        int hr = ICoreWebView2EnvironmentVtbl.CreateCoreWebView2Controller.invoke(
            createFn, envReinterpreted, hwndSeg, ctrlHandler.getPointer());
        log.trace("createController: CreateCoreWebView2Controller returned hr=0x{}", Integer.toHexString(hr));

        if (hr != 0) {
            future.completeExceptionally(new WebView2Exception(
                "CreateCoreWebView2Controller call failed", hr));
        }
    }
    
    /**
     * Handles controller creation completion.
     */
    private void onControllerCreated(int hr, MemorySegment ctrl, CompletableFuture<Void> future) {
        log.trace("onControllerCreated: hr=0x{}, ctrl.address=0x{}", Integer.toHexString(hr), Long.toHexString(ctrl.address()));
        if (hr != 0) {
            future.completeExceptionally(new WebView2Exception(
                "Controller creation failed", hr));
            return;
        }

        // Reinterpret with arena to create stable reference that outlives the callback
        MemorySegment ctrlStored = ctrl.reinterpret(ICoreWebView2Controller.layout().byteSize(), arena, null);
        log.trace("onControllerCreated: ctrlStored.address=0x{}, size={}", Long.toHexString(ctrlStored.address()), ctrlStored.byteSize());
        this.controller.set(ctrlStored);

        log.trace("onControllerCreated: extracting webview...");

        // Step 3: Get WebView
        try {
            extractWebView();
            initialized = true;
            log.trace("onControllerCreated: initialization complete");
            future.complete(null);
        } catch (Exception e) {
            log.trace("onControllerCreated: extractWebView failed", e);
            future.completeExceptionally(e);
        }
    }
    
    /**
     * Extracts the ICoreWebView2 interface from the controller.
     */
    private void extractWebView() {
        MemorySegment ctrl = controller.get();
        log.trace("extractWebView: ctrl.address=0x{}", Long.toHexString(ctrl.address()));

        // Get vtbl
        MemorySegment ctrlReinterpreted = ctrl.reinterpret(ICoreWebView2Controller.layout().byteSize());
        MemorySegment ctrlVtblPtr = ICoreWebView2Controller.lpVtbl(ctrlReinterpreted);
        log.trace("extractWebView: ctrlVtblPtr.address=0x{}", Long.toHexString(ctrlVtblPtr.address()));
        MemorySegment ctrlVtbl = ctrlVtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
        log.trace("extractWebView: ctrlVtbl.address=0x{}, size={}", Long.toHexString(ctrlVtbl.address()), ctrlVtbl.byteSize());

        // Allocate output pointer
        MemorySegment webviewPtr = arena.allocate(ValueLayout.ADDRESS);
        log.trace("extractWebView: webviewPtr.address=0x{}", Long.toHexString(webviewPtr.address()));

        // Call get_CoreWebView2
        MemorySegment getFn = ICoreWebView2ControllerVtbl.get_CoreWebView2(ctrlVtbl);
        log.trace("extractWebView: getFn.address=0x{}", Long.toHexString(getFn.address()));
        int hr = ICoreWebView2ControllerVtbl.get_CoreWebView2.invoke(getFn, ctrlReinterpreted, webviewPtr);
        log.trace("extractWebView: get_CoreWebView2 returned hr=0x{}", Integer.toHexString(hr));

        if (hr != 0) {
            throw new WebView2Exception("get_CoreWebView2 failed", hr);
        }

        // Reinterpret with arena to create stable reference
        MemorySegment wv = webviewPtr.get(ValueLayout.ADDRESS, 0);
        log.trace("extractWebView: wv.address=0x{}", Long.toHexString(wv.address()));
        MemorySegment wvStored = wv.reinterpret(ICoreWebView2.layout().byteSize(), arena, null);
        log.trace("extractWebView: wvStored.address=0x{}, size={}", Long.toHexString(wvStored.address()), wvStored.byteSize());
        this.webview.set(wvStored);
    }
    
    /**
     * Checks if the browser is initialized and ready for use.
     * 
     * @return true if initialization is complete
     */
    public boolean isInitialized() {
        return initialized;
    }
    
    /**
     * Navigates to the specified URL.
     * 
     * @param url the URL to navigate to
     * @throws IllegalStateException if browser is not initialized
     * @throws WebView2Exception if navigation fails
     */
    public void navigate(String url) {
        Objects.requireNonNull(url, "URL cannot be null");
        ensureInitialized();
        log.trace("navigate: url={}", url);

        MemorySegment wv = webview.get();
        log.trace("navigate: wv.address=0x{}", Long.toHexString(wv.address()));
        MemorySegment wvReinterpreted = wv.reinterpret(ICoreWebView2.layout().byteSize());
        MemorySegment wvVtblPtr = ICoreWebView2.lpVtbl(wvReinterpreted);
        log.trace("navigate: wvVtblPtr.address=0x{}", Long.toHexString(wvVtblPtr.address()));
        MemorySegment wvVtbl = wvVtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());

        MemorySegment urlWstr = toWideString(url);
        MemorySegment navigateFn = ICoreWebView2Vtbl.Navigate(wvVtbl);
        log.trace("navigate: navigateFn.address=0x{}", Long.toHexString(navigateFn.address()));

        int hr = ICoreWebView2Vtbl.Navigate.invoke(navigateFn, wvReinterpreted, urlWstr);
        log.trace("navigate: Navigate returned hr=0x{}", Integer.toHexString(hr));

        if (hr != 0) {
            throw new WebView2Exception("Navigate failed", hr);
        }

        currentUrl = url;
    }
    
    /**
     * Navigates to HTML content directly.
     * 
     * @param html the HTML content to display
     * @throws IllegalStateException if browser is not initialized
     * @throws WebView2Exception if navigation fails
     */
    public void navigateToString(String html) {
        Objects.requireNonNull(html, "HTML cannot be null");
        ensureInitialized();
        
        MemorySegment wv = webview.get();
        MemorySegment wvReinterpreted = wv.reinterpret(ICoreWebView2.layout().byteSize());
        MemorySegment wvVtblPtr = ICoreWebView2.lpVtbl(wvReinterpreted);
        MemorySegment wvVtbl = wvVtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
        
        MemorySegment htmlWstr = toWideString(html);
        MemorySegment navFn = ICoreWebView2Vtbl.NavigateToString(wvVtbl);
        
        int hr = ICoreWebView2Vtbl.NavigateToString.invoke(navFn, wvReinterpreted, htmlWstr);
        
        if (hr != 0) {
            throw new WebView2Exception("NavigateToString failed", hr);
        }
        
        currentUrl = "about:blank";
    }
    
    /**
     * Sets the bounds (position and size) of the WebView2 control.
     * 
     * @param x      left coordinate relative to parent window
     * @param y      top coordinate relative to parent window
     * @param width  width in pixels
     * @param height height in pixels
     */
    public void setBounds(int x, int y, int width, int height) {
        MemorySegment ctrl = controller.get();
        if (ctrl == null) {
            log.trace("setBounds: controller is null, skipping");
            return;
        }

        log.trace("setBounds: x={}, y={}, width={}, height={}", x, y, width, height);
        log.trace("setBounds: ctrl.address=0x{}, ctrl.byteSize={}", Long.toHexString(ctrl.address()), ctrl.byteSize());

        // Create RECT
        MemorySegment rect = arena.allocate(tagRECT.layout());
        tagRECT.left(rect, x);
        tagRECT.top(rect, y);
        tagRECT.right(rect, x + width);
        tagRECT.bottom(rect, y + height);
        log.trace("setBounds: rect.address=0x{}, left={}, top={}, right={}, bottom={}",
            Long.toHexString(rect.address()), x, y, x + width, y + height);

        // Get vtbl and call put_Bounds
        MemorySegment ctrlReinterpreted = ctrl.reinterpret(ICoreWebView2Controller.layout().byteSize());
        MemorySegment ctrlVtblPtr = ICoreWebView2Controller.lpVtbl(ctrlReinterpreted);
        log.trace("setBounds: ctrlVtblPtr.address=0x{}", Long.toHexString(ctrlVtblPtr.address()));
        MemorySegment ctrlVtbl = ctrlVtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
        log.trace("setBounds: ctrlVtbl.address=0x{}, size={}", Long.toHexString(ctrlVtbl.address()), ctrlVtbl.byteSize());

        MemorySegment putBoundsFn = ICoreWebView2ControllerVtbl.put_Bounds(ctrlVtbl);
        log.trace("setBounds: putBoundsFn.address=0x{}", Long.toHexString(putBoundsFn.address()));
        int hr = ICoreWebView2ControllerVtbl.put_Bounds.invoke(putBoundsFn, ctrlReinterpreted, rect);
        log.trace("setBounds: put_Bounds returned hr=0x{}", Integer.toHexString(hr));
    }
    
    /**
     * Sets the visibility of the WebView2 control.
     * 
     * @param visible true to show, false to hide
     */
    public void setVisible(boolean visible) {
        MemorySegment ctrl = controller.get();
        if (ctrl == null) return;
        
        MemorySegment ctrlReinterpreted = ctrl.reinterpret(ICoreWebView2Controller.layout().byteSize());
        MemorySegment ctrlVtblPtr = ICoreWebView2Controller.lpVtbl(ctrlReinterpreted);
        MemorySegment ctrlVtbl = ctrlVtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());
        
        MemorySegment fn = ICoreWebView2ControllerVtbl.put_IsVisible(ctrlVtbl);
        ICoreWebView2ControllerVtbl.put_IsVisible.invoke(fn, ctrlReinterpreted, visible ? 1 : 0);
    }
    
    /**
     * Navigates back in the browser history.
     */
    public void goBack() {
        if (!initialized) return;
        invokeSimpleWebViewMethod(wvVtbl -> ICoreWebView2Vtbl.GoBack(wvVtbl), "GoBack");
    }
    
    /**
     * Navigates forward in the browser history.
     */
    public void goForward() {
        if (!initialized) return;
        invokeSimpleWebViewMethod(wvVtbl -> ICoreWebView2Vtbl.GoForward(wvVtbl), "GoForward");
    }
    
    /**
     * Reloads the current page.
     */
    public void reload() {
        if (!initialized) return;
        invokeSimpleWebViewMethod(wvVtbl -> ICoreWebView2Vtbl.Reload(wvVtbl), "Reload");
    }
    
    /**
     * Stops the current navigation or download.
     */
    public void stop() {
        if (!initialized) return;
        invokeSimpleWebViewMethod(wvVtbl -> ICoreWebView2Vtbl.Stop(wvVtbl), "Stop");
    }
    
    /**
     * Helper to invoke simple no-arg WebView methods.
     */
    private void invokeSimpleWebViewMethod(
            java.util.function.Function<MemorySegment, MemorySegment> fnGetter, 
            String methodName) {
        MemorySegment wv = webview.get();
        MemorySegment wvReinterpreted = wv.reinterpret(ICoreWebView2.layout().byteSize());
        MemorySegment wvVtblPtr = ICoreWebView2.lpVtbl(wvReinterpreted);
        MemorySegment wvVtbl = wvVtblPtr.reinterpret(ICoreWebView2Vtbl.layout().byteSize());
        
        MemorySegment fn = fnGetter.apply(wvVtbl);
        
        // These methods have signature: HRESULT Method(ICoreWebView2* self)
        try {
            var mh = Linker.nativeLinker().downcallHandle(
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            mh.invokeExact(fn, wvReinterpreted);
        } catch (Throwable t) {
            throw new RuntimeException(methodName + " failed", t);
        }
    }
    
    /**
     * Returns the current URL (best effort).
     * 
     * @return the URL of the current page, or empty string if unknown
     */
    public String getCurrentUrl() {
        return currentUrl;
    }
    
    /**
     * Sets a listener for navigation events.
     * 
     * @param listener called with the URL when navigation completes
     */
    public void setNavigationListener(Consumer<String> listener) {
        this.navigationListener = listener;
    }
    
    /**
     * Converts a Java String to a Windows wide string (LPWSTR).
     */
    private MemorySegment toWideString(String s) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_16LE);
        MemorySegment segment = arena.allocate(bytes.length + 2);
        segment.copyFrom(MemorySegment.ofArray(bytes));
        segment.set(ValueLayout.JAVA_SHORT, bytes.length, (short) 0);
        return segment;
    }
    
    /**
     * Ensures the browser is initialized.
     */
    private void ensureInitialized() {
        if (!initialized) {
            throw new IllegalStateException("WebView2 is not initialized. Call initialize() first.");
        }
    }
    
    /**
     * Releases all resources.
     */
    @Override
    public void close() {
        log.trace("close: starting...");

        // Close controller
        MemorySegment ctrl = controller.get();
        if (ctrl != null) {
            try {
                log.trace("close: ctrl.address=0x{}", Long.toHexString(ctrl.address()));
                MemorySegment ctrlReinterpreted = ctrl.reinterpret(ICoreWebView2Controller.layout().byteSize());
                MemorySegment ctrlVtblPtr = ICoreWebView2Controller.lpVtbl(ctrlReinterpreted);
                MemorySegment ctrlVtbl = ctrlVtblPtr.reinterpret(ICoreWebView2ControllerVtbl.layout().byteSize());

                MemorySegment closeFn = ICoreWebView2ControllerVtbl.Close(ctrlVtbl);
                log.trace("close: closeFn.address=0x{}", Long.toHexString(closeFn.address()));
                int hr = ICoreWebView2ControllerVtbl.Close.invoke(closeFn, ctrlReinterpreted);
                log.trace("close: Close returned hr=0x{}", Integer.toHexString(hr));
            } catch (Exception e) {
                log.trace("close: error closing controller", e);
            }
        }

        arena.close();
        initialized = false;
        log.trace("close: done");
    }
    
    /**
     * Exception for WebView2 errors with HRESULT codes.
     */
    public static class WebView2Exception extends RuntimeException {
        private final int hresult;
        
        public WebView2Exception(String message, int hresult) {
            super(String.format("%s (HRESULT: 0x%08X)", message, hresult));
            this.hresult = hresult;
        }
        
        /**
         * Returns the Windows HRESULT error code.
         */
        public int getHResult() {
            return hresult;
        }
    }
}
