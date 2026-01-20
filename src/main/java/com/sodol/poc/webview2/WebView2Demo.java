/*
 * Copyright (c) 2025 Sodol
 * 
 * WebView2 FFM Integration - Proof of Concept
 */
package com.sodol.poc.webview2;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.events.*;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.*;

/**
 * Demonstration application for WebView2 FFM integration with SWT.
 * 
 * <p>This application creates a shell with resizable panels:</p>
 * <ul>
 *   <li>Left panel - Navigation/bookmarks sidebar</li>
 *   <li>Center panel - WebView2 browser with toolbar</li>
 *   <li>Right panel - Developer tools / info panel</li>
 * </ul>
 * 
 * <h2>Features Demonstrated</h2>
 * <ul>
 *   <li>WebView2 initialization via FFM</li>
 *   <li>URL navigation</li>
 *   <li>Back/Forward/Reload controls</li>
 *   <li>HTML content loading</li>
 *   <li>Resizable SashForm panels</li>
 * </ul>
 * 
 * <h2>Running</h2>
 * <pre>{@code
 * java --enable-native-access=ALL-UNNAMED \
 *      -Djava.library.path=lib \
 *      -cp out;lib/swt.jar \
 *      com.sodol.poc.webview2.WebView2Demo
 * }</pre>
 * 
 * @author Sodol POC
 * @since 1.0
 */
public class WebView2Demo {
    
    // UI Components
    private Display display;
    private Shell shell;
    private WebView2Panel browserPanel;
    private Text urlBar;
    private Label statusLabel;
    private Text logText;
    
    // Bookmarks
    private static final String[][] BOOKMARKS = {
        {"Google", "https://www.google.com"},
        {"GitHub", "https://github.com"},
        {"Stack Overflow", "https://stackoverflow.com"},
        {"Wikipedia", "https://wikipedia.org"},
        {"Java Docs", "https://docs.oracle.com/en/java/"},
    };
    
    /**
     * Application entry point.
     * 
     * @param args command line arguments (unused)
     */
    public static void main(String[] args) {
        System.out.println("╔════════════════════════════════════════════════════════╗");
        System.out.println("║     WebView2 FFM + SWT Proof of Concept                ║");
        System.out.println("║     Package: com.sodol.poc.webview2                    ║");
        System.out.println("╚════════════════════════════════════════════════════════╝");
        System.out.println();
        
        new WebView2Demo().run();
    }
    
    /**
     * Runs the application.
     */
    public void run() {
        display = new Display();
        
        createShell();
        createContent();
        
        shell.open();
        
        // Initialize WebView2 after shell is visible
        display.asyncExec(this::initializeBrowser);
        
        // SWT event loop
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
        
        display.dispose();
    }
    
    /**
     * Creates the main shell.
     */
    private void createShell() {
        shell = new Shell(display);
        shell.setText("WebView2 FFM Demo - com.sodol.poc.webview2");
        shell.setSize(1280, 800);
        shell.setLayout(new GridLayout(1, false));
        
        // Center on screen
        Monitor primary = display.getPrimaryMonitor();
        Rectangle bounds = primary.getBounds();
        Rectangle rect = shell.getBounds();
        int x = bounds.x + (bounds.width - rect.width) / 2;
        int y = bounds.y + (bounds.height - rect.height) / 2;
        shell.setLocation(x, y);
        
        // Handle close
        shell.addDisposeListener(e -> log("Application closing..."));
    }
    
    /**
     * Creates the main content with resizable panels.
     */
    private void createContent() {
        // Main horizontal sash (left | center+right)
        SashForm mainSash = new SashForm(shell, SWT.HORIZONTAL);
        mainSash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        
        // Left panel - Sidebar
        createLeftPanel(mainSash);
        
        // Center+Right sash
        SashForm centerRightSash = new SashForm(mainSash, SWT.HORIZONTAL);
        
        // Center panel - Browser
        createCenterPanel(centerRightSash);
        
        // Right panel - Info/Dev tools
        createRightPanel(centerRightSash);
        
        // Set sash weights
        mainSash.setWeights(new int[] {15, 85});
        centerRightSash.setWeights(new int[] {75, 25});
        
        // Status bar at bottom
        createStatusBar();
    }
    
    /**
     * Creates the left sidebar panel.
     */
    private void createLeftPanel(Composite parent) {
        Composite leftPanel = new Composite(parent, SWT.BORDER);
        leftPanel.setLayout(new GridLayout(1, false));
        leftPanel.setBackground(display.getSystemColor(SWT.COLOR_WHITE));
        
        // Title
        Label title = new Label(leftPanel, SWT.NONE);
        title.setText("📑 Bookmarks");
        title.setFont(new Font(display, "Segoe UI", 11, SWT.BOLD));
        title.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        
        new Label(leftPanel, SWT.SEPARATOR | SWT.HORIZONTAL)
            .setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        
        // Bookmark buttons
        for (String[] bookmark : BOOKMARKS) {
            Button btn = new Button(leftPanel, SWT.PUSH | SWT.FLAT);
            btn.setText(bookmark[0]);
            btn.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            btn.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
                navigateTo(bookmark[1]);
            }));
        }
        
        // Spacer
        Label spacer = new Label(leftPanel, SWT.NONE);
        spacer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        
        // Demo button
        new Label(leftPanel, SWT.SEPARATOR | SWT.HORIZONTAL)
            .setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        
        Button demoBtn = new Button(leftPanel, SWT.PUSH);
        demoBtn.setText("🎨 Demo Page");
        demoBtn.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        demoBtn.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
            showDemoPage();
        }));
    }
    
    /**
     * Creates the center browser panel with toolbar.
     */
    private void createCenterPanel(Composite parent) {
        Composite centerPanel = new Composite(parent, SWT.NONE);
        centerPanel.setLayout(new GridLayout(1, false));
        
        // Toolbar
        createToolbar(centerPanel);
        
        // Browser panel
        browserPanel = new WebView2Panel(centerPanel, SWT.BORDER);
        browserPanel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
    }
    
    /**
     * Creates the browser toolbar.
     */
    private void createToolbar(Composite parent) {
        Composite toolbar = new Composite(parent, SWT.NONE);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        toolbar.setLayout(new GridLayout(7, false));
        
        // Back button
        Button backBtn = new Button(toolbar, SWT.PUSH);
        backBtn.setText("◀");
        backBtn.setToolTipText("Go Back (Alt+Left)");
        backBtn.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
            browserPanel.goBack();
        }));
        
        // Forward button
        Button fwdBtn = new Button(toolbar, SWT.PUSH);
        fwdBtn.setText("▶");
        fwdBtn.setToolTipText("Go Forward (Alt+Right)");
        fwdBtn.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
            browserPanel.goForward();
        }));
        
        // Reload button
        Button reloadBtn = new Button(toolbar, SWT.PUSH);
        reloadBtn.setText("↻");
        reloadBtn.setToolTipText("Reload (F5)");
        reloadBtn.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
            browserPanel.reload();
        }));
        
        // Stop button
        Button stopBtn = new Button(toolbar, SWT.PUSH);
        stopBtn.setText("✕");
        stopBtn.setToolTipText("Stop Loading (Esc)");
        stopBtn.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
            browserPanel.stop();
        }));
        
        // URL bar
        urlBar = new Text(toolbar, SWT.BORDER | SWT.SINGLE);
        urlBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        urlBar.setText("https://www.google.com");
        urlBar.addKeyListener(KeyListener.keyPressedAdapter(e -> {
            if (e.keyCode == SWT.CR || e.keyCode == SWT.KEYPAD_CR) {
                navigateTo(urlBar.getText());
            }
        }));
        
        // Go button
        Button goBtn = new Button(toolbar, SWT.PUSH);
        goBtn.setText("Go");
        goBtn.setToolTipText("Navigate to URL");
        goBtn.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
            navigateTo(urlBar.getText());
        }));
        
        // Home button
        Button homeBtn = new Button(toolbar, SWT.PUSH);
        homeBtn.setText("🏠");
        homeBtn.setToolTipText("Home");
        homeBtn.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
            navigateTo("https://www.google.com");
        }));
    }
    
    /**
     * Creates the right info panel.
     */
    private void createRightPanel(Composite parent) {
        Composite rightPanel = new Composite(parent, SWT.BORDER);
        rightPanel.setLayout(new GridLayout(1, false));
        rightPanel.setBackground(display.getSystemColor(SWT.COLOR_WIDGET_BACKGROUND));
        
        // Title
        Label title = new Label(rightPanel, SWT.NONE);
        title.setText("📋 Log");
        title.setFont(new Font(display, "Segoe UI", 11, SWT.BOLD));
        
        // Log text area
        logText = new Text(rightPanel, SWT.MULTI | SWT.BORDER | SWT.V_SCROLL | SWT.READ_ONLY);
        logText.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        logText.setFont(new Font(display, "Consolas", 9, SWT.NORMAL));
        
        log("WebView2 FFM Demo started");
        log("Java: " + System.getProperty("java.version"));
        log("OS: " + System.getProperty("os.name"));
        
        // Clear button
        Button clearBtn = new Button(rightPanel, SWT.PUSH);
        clearBtn.setText("Clear Log");
        clearBtn.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        clearBtn.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> {
            logText.setText("");
        }));
    }
    
    /**
     * Creates the status bar.
     */
    private void createStatusBar() {
        Composite statusBar = new Composite(shell, SWT.NONE);
        statusBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        statusBar.setLayout(new GridLayout(2, false));
        
        statusLabel = new Label(statusBar, SWT.NONE);
        statusLabel.setText("Initializing WebView2...");
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        
        Label versionLabel = new Label(statusBar, SWT.NONE);
        versionLabel.setText("com.sodol.poc.webview2 v1.0");
    }
    
    /**
     * Initializes the WebView2 browser.
     */
    private void initializeBrowser() {
        log("Initializing WebView2...");
        setStatus("Initializing WebView2...");
        
        browserPanel.initialize()
            .thenRun(() -> {
                display.asyncExec(() -> {
                    log("WebView2 initialized successfully!");
                    setStatus("Ready");
                    navigateTo("https://www.google.com");
                });
            })
            .exceptionally(ex -> {
                display.asyncExec(() -> {
                    String error = ex.getMessage();
                    log("ERROR: " + error);
                    setStatus("Error: " + error);
                    
                    showErrorDialog(error);
                });
                return null;
            });
    }
    
    /**
     * Navigates to a URL.
     */
    private void navigateTo(String url) {
        String normalizedUrl = url.trim();
        if (!normalizedUrl.contains("://")) {
            normalizedUrl = "https://" + normalizedUrl;
        }
        
        urlBar.setText(normalizedUrl);
        log("Navigating to: " + normalizedUrl);
        setStatus("Loading: " + normalizedUrl);
        
        browserPanel.navigate(normalizedUrl);
    }
    
    /**
     * Shows the demo HTML page.
     */
    private void showDemoPage() {
        log("Loading demo page...");
        urlBar.setText("about:demo");
        
        String html = """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="UTF-8">
                <title>WebView2 FFM Demo</title>
                <style>
                    * { box-sizing: border-box; margin: 0; padding: 0; }
                    body {
                        font-family: 'Segoe UI', system-ui, sans-serif;
                        background: linear-gradient(135deg, #1a1a2e 0%, #16213e 50%, #0f3460 100%);
                        min-height: 100vh;
                        color: #eee;
                        padding: 40px;
                    }
                    .container {
                        max-width: 800px;
                        margin: 0 auto;
                    }
                    header {
                        text-align: center;
                        margin-bottom: 40px;
                    }
                    h1 {
                        font-size: 2.5em;
                        margin-bottom: 10px;
                        background: linear-gradient(90deg, #e94560, #ffd460);
                        -webkit-background-clip: text;
                        -webkit-text-fill-color: transparent;
                    }
                    .subtitle {
                        color: #aaa;
                        font-size: 1.1em;
                    }
                    .card {
                        background: rgba(255,255,255,0.05);
                        border: 1px solid rgba(255,255,255,0.1);
                        border-radius: 16px;
                        padding: 24px;
                        margin-bottom: 20px;
                        backdrop-filter: blur(10px);
                    }
                    .card h2 {
                        color: #e94560;
                        margin-bottom: 16px;
                        font-size: 1.3em;
                    }
                    .feature-grid {
                        display: grid;
                        grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
                        gap: 16px;
                    }
                    .feature {
                        background: rgba(233,69,96,0.1);
                        border-radius: 12px;
                        padding: 16px;
                        text-align: center;
                    }
                    .feature-icon {
                        font-size: 2em;
                        margin-bottom: 8px;
                    }
                    .feature-title {
                        font-weight: 600;
                        margin-bottom: 4px;
                    }
                    .feature-desc {
                        font-size: 0.85em;
                        color: #aaa;
                    }
                    .code-block {
                        background: #0a0a15;
                        border-radius: 8px;
                        padding: 16px;
                        font-family: 'Cascadia Code', 'Fira Code', monospace;
                        font-size: 0.9em;
                        overflow-x: auto;
                        color: #7dd3fc;
                    }
                    .interactive {
                        margin-top: 20px;
                        text-align: center;
                    }
                    button {
                        background: linear-gradient(90deg, #e94560, #ff6b6b);
                        color: white;
                        border: none;
                        padding: 12px 32px;
                        border-radius: 8px;
                        font-size: 1em;
                        cursor: pointer;
                        transition: transform 0.2s, box-shadow 0.2s;
                    }
                    button:hover {
                        transform: translateY(-2px);
                        box-shadow: 0 8px 20px rgba(233,69,96,0.4);
                    }
                    #counter {
                        font-size: 3em;
                        font-weight: bold;
                        margin: 20px 0;
                        color: #ffd460;
                    }
                </style>
            </head>
            <body>
                <div class="container">
                    <header>
                        <h1>🚀 WebView2 + Java FFM</h1>
                        <p class="subtitle">Proof of Concept - com.sodol.poc.webview2</p>
                    </header>
                    
                    <div class="card">
                        <h2>✨ Technology Stack</h2>
                        <div class="feature-grid">
                            <div class="feature">
                                <div class="feature-icon">☕</div>
                                <div class="feature-title">Java 25</div>
                                <div class="feature-desc">Foreign Function & Memory API</div>
                            </div>
                            <div class="feature">
                                <div class="feature-icon">🌐</div>
                                <div class="feature-title">WebView2</div>
                                <div class="feature-desc">Microsoft Edge Engine</div>
                            </div>
                            <div class="feature">
                                <div class="feature-icon">🖼️</div>
                                <div class="feature-title">SWT</div>
                                <div class="feature-desc">Native Windows UI</div>
                            </div>
                            <div class="feature">
                                <div class="feature-icon">⚡</div>
                                <div class="feature-title">No JNI</div>
                                <div class="feature-desc">Pure Java Bindings</div>
                            </div>
                        </div>
                    </div>
                    
                    <div class="card">
                        <h2>📦 Package Structure</h2>
                        <div class="code-block">
com.sodol.poc.webview2
├── ComCallback.java           // IUnknown base
├── EnvironmentCompletedHandler.java
├── ControllerCompletedHandler.java
├── WebView2Browser.java       // High-level API
├── WebView2Panel.java         // SWT integration
└── WebView2Demo.java          // This demo!
                        </div>
                    </div>
                    
                    <div class="card">
                        <h2>🎮 Interactive Test</h2>
                        <div class="interactive">
                            <div id="counter">0</div>
                            <button onclick="increment()">Click Me!</button>
                            <p style="margin-top: 16px; color: #aaa;">
                                JavaScript running in WebView2, controlled from Java!
                            </p>
                        </div>
                    </div>
                </div>
                
                <script>
                    let count = 0;
                    function increment() {
                        count++;
                        document.getElementById('counter').textContent = count;
                    }
                </script>
            </body>
            </html>
            """;
        
        browserPanel.setHtml(html);
        setStatus("Demo page loaded");
    }
    
    /**
     * Shows an error dialog.
     */
    private void showErrorDialog(String error) {
        MessageBox mb = new MessageBox(shell, SWT.ICON_ERROR | SWT.OK);
        mb.setText("WebView2 Error");
        mb.setMessage("Failed to initialize WebView2:\n\n" + error + 
            "\n\nMake sure:\n" +
            "• WebView2 Runtime is installed\n" +
            "• WebView2Loader.dll is in java.library.path\n" +
            "• Running on Windows 10/11 x64");
        mb.open();
    }
    
    /**
     * Logs a message to the log panel.
     */
    private void log(String message) {
        if (logText != null && !logText.isDisposed()) {
            String timestamp = java.time.LocalTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"));
            logText.append("[" + timestamp + "] " + message + "\n");
            // Scroll to bottom
            logText.setTopIndex(logText.getLineCount() - 1);
        }
        System.out.println(message);
    }
    
    /**
     * Sets the status bar text.
     */
    private void setStatus(String status) {
        if (statusLabel != null && !statusLabel.isDisposed()) {
            statusLabel.setText(status);
        }
    }
}
