/*
 * Copyright (c) 2025 Sodol
 * 
 * WebView2 FFM Integration - Proof of Concept
 */
package com.sodol.poc.webview2;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.ControlListener;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * SWT Composite that hosts a WebView2 browser control.
 * 
 * <p>This class provides seamless integration between SWT and WebView2,
 * handling initialization, resizing, and lifecycle management.</p>
 * 
 * <h2>Usage Example</h2>
 * <pre>{@code
 * Shell shell = new Shell(display);
 * shell.setLayout(new FillLayout());
 * 
 * WebView2Panel panel = new WebView2Panel(shell, SWT.NONE);
 * panel.initialize()
 *     .thenRun(() -> panel.navigate("https://www.google.com"));
 * 
 * shell.open();
 * while (!shell.isDisposed()) {
 *     if (!display.readAndDispatch()) display.sleep();
 * }
 * }</pre>
 * 
 * <h2>Thread Safety</h2>
 * <p>All public methods must be called from the SWT UI thread unless
 * otherwise noted.</p>
 * 
 * @author Sodol POC
 * @since 1.0
 */
public class WebView2Panel extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** The underlying browser instance */
    private WebView2Browser browser;
    
    /** Initialization state */
    private volatile boolean browserReady = false;
    
    /** Pending URL to navigate after initialization */
    private String pendingUrl;
    
    /** Error message if initialization failed */
    private String errorMessage;
    
    /** Navigation listener */
    private Consumer<String> navigationListener;
    
    /**
     * Creates a new WebView2 panel.
     * 
     * @param parent the parent composite
     * @param style  SWT style bits (currently unused, pass SWT.NONE)
     */
    public WebView2Panel(Composite parent, int style) {
        super(parent, style);
        setLayout(new FillLayout());
        log.trace("Created WebView2Panel");

        // Handle resize
        addControlListener(ControlListener.controlResizedAdapter(e -> {
            log.trace("controlResized event, calling updateBounds");
            updateBounds();
        }));

        // Handle disposal
        addDisposeListener(e -> {
            log.trace("disposeListener: disposing browser");
            if (browser != null) {
                browser.close();
                browser = null;
            }
        });
    }
    
    /**
     * Initializes the WebView2 browser.
     * 
     * <p>Must be called after the shell is opened and visible.</p>
     * 
     * @return a future that completes when the browser is ready
     */
    public CompletableFuture<Void> initialize() {
        CompletableFuture<Void> future = new CompletableFuture<>();
        log.trace("initialize: starting...");

        // Get HWND from this composite
        long hwnd = this.handle;
        log.trace("initialize: hwnd=0x{}", Long.toHexString(hwnd));

        if (hwnd == 0) {
            log.trace("initialize: hwnd is 0, failing");
            future.completeExceptionally(new IllegalStateException(
                "Cannot get HWND - ensure panel is visible"));
            return future;
        }

        browser = new WebView2Browser(hwnd);
        log.trace("initialize: created WebView2Browser, calling browser.initialize()");

        browser.initialize()
            .thenRun(() -> {
                log.trace("initialize: browser.initialize() completed successfully");
                browserReady = true;

                // Run on SWT thread
                Display display = getDisplay();
                if (!isDisposed() && display != null) {
                    display.asyncExec(() -> {
                        if (!isDisposed()) {
                            log.trace("initialize: asyncExec - calling updateBounds and setVisible");
                            updateBounds();
                            browser.setVisible(true);

                            // Navigate to pending URL if set
                            if (pendingUrl != null) {
                                log.trace("initialize: asyncExec - navigating to pendingUrl={}", pendingUrl);
                                browser.navigate(pendingUrl);
                                pendingUrl = null;
                            }
                        }
                    });
                }

                future.complete(null);
            })
            .exceptionally(ex -> {
                log.trace("initialize: browser.initialize() failed", ex);
                errorMessage = ex.getMessage();
                browserReady = false;

                Display display = getDisplay();
                if (!isDisposed() && display != null) {
                    display.asyncExec(() -> {
                        if (!isDisposed()) {
                            redraw();
                        }
                    });
                }

                future.completeExceptionally(ex);
                return null;
            });

        return future;
    }
    
    /**
     * Checks if the browser is initialized and ready.
     * 
     * @return true if ready for navigation
     */
    public boolean isReady() {
        return browserReady && browser != null;
    }
    
    /**
     * Navigates to the specified URL.
     * 
     * <p>If the browser is not yet ready, the URL is queued and
     * will be loaded when initialization completes.</p>
     * 
     * @param url the URL to navigate to
     */
    public void navigate(String url) {
        if (browserReady && browser != null) {
            browser.navigate(url);
        } else {
            pendingUrl = url;
        }
    }
    
    /**
     * Navigates to HTML content.
     * 
     * @param html the HTML to display
     */
    public void setHtml(String html) {
        if (browserReady && browser != null) {
            browser.navigateToString(html);
        }
    }
    
    /**
     * Navigates back in history.
     */
    public void goBack() {
        if (browser != null) browser.goBack();
    }
    
    /**
     * Navigates forward in history.
     */
    public void goForward() {
        if (browser != null) browser.goForward();
    }
    
    /**
     * Reloads the current page.
     */
    public void reload() {
        if (browser != null) browser.reload();
    }
    
    /**
     * Stops loading the current page.
     */
    public void stop() {
        if (browser != null) browser.stop();
    }
    
    /**
     * Returns the current URL.
     * 
     * @return the URL or empty string
     */
    public String getUrl() {
        return browser != null ? browser.getCurrentUrl() : "";
    }
    
    /**
     * Returns the underlying browser instance.
     * 
     * @return the browser, or null if not initialized
     */
    public WebView2Browser getBrowser() {
        return browser;
    }
    
    /**
     * Returns any error message from initialization.
     * 
     * @return the error message, or null if no error
     */
    public String getErrorMessage() {
        return errorMessage;
    }
    
    /**
     * Sets a listener for navigation events.
     * 
     * @param listener called when navigation completes
     */
    public void setNavigationListener(Consumer<String> listener) {
        this.navigationListener = listener;
        if (browser != null) {
            browser.setNavigationListener(listener);
        }
    }
    
    /**
     * Updates the browser bounds to match this composite's size.
     */
    private void updateBounds() {
        if (browser != null && !isDisposed()) {
            Rectangle bounds = getClientArea();
            log.trace("updateBounds: bounds.width={}, bounds.height={}", bounds.width, bounds.height);
            browser.setBounds(0, 0, bounds.width, bounds.height);
        } else {
            log.trace("updateBounds: skipped (browser={}, isDisposed={})", browser, isDisposed());
        }
    }
    
    @Override
    public void setBounds(int x, int y, int width, int height) {
        super.setBounds(x, y, width, height);
        updateBounds();
    }
    
    @Override
    public void setSize(int width, int height) {
        super.setSize(width, height);
        updateBounds();
    }
}
