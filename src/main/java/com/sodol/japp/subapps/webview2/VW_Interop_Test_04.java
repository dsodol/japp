package com.sodol.japp.subapps.webview2;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.webview2.DS_HostObject;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * VW_Interop_Test_04 - Host Objects Test (Phase 4)
 *
 * Tests exposing Java objects to JavaScript via AddHostObjectToScript.
 * This completes the bidirectional communication story for WebView2.
 *
 * <h2>Test Scenario</h2>
 * <ol>
 *   <li>Click "Register Host Object" in Java toolbar - creates DS_HostObject</li>
 *   <li>Click test buttons IN THE HTML PAGE to call Java methods from JavaScript</li>
 *   <li>Verify return values are correctly passed back to JavaScript</li>
 * </ol>
 *
 * <h2>Technical Background</h2>
 * The host object mechanism uses COM IDispatch interface for late-binding:
 * <ul>
 *   <li>GetIDsOfNames("add") → returns DISPID (method identifier)</li>
 *   <li>Invoke(dispid, args) → calls the Java handler, returns VARIANT result</li>
 * </ul>
 *
 * <h2>Expected Results</h2>
 * <ul>
 *   <li>add(2, 3) → 5 (integer addition)</li>
 *   <li>greet("World") → "Hello, World! (from Java)" (string return)</li>
 *   <li>multiply(3.5, 2.0) → 7.0 (double multiplication)</li>
 * </ul>
 */
public class VW_Interop_Test_04 extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private DS_WebView2 webView;
    private Text resultText;
    private boolean webViewReady = false;
    private boolean hostRegistered = false;

    public VW_Interop_Test_04(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "Interop 04: Host Objects";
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

        // Toolbar - only Java-side operations
        ToolBar toolbar = new ToolBar(this, SWT.BORDER);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        ToolItem registerBtn = new ToolItem(toolbar, SWT.PUSH);
        registerBtn.setText("Register Host Object (Java side)");
        registerBtn.addListener(SWT.Selection, e -> registerHostObject());

        // Status text
        resultText = new Text(this, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.WRAP | SWT.READ_ONLY);
        GridData resultGd = new GridData(SWT.FILL, SWT.TOP, true, false);
        resultGd.heightHint = 60;
        resultText.setLayoutData(resultGd);
        resultText.setText("Click 'Register Host Object' first, then use buttons in the HTML page to test.\n");

        // WebView
        Path userDataPath = getApp().getWorkingDirectory().resolve("data_runtime/webview2_userdata");
        webView = new DS_WebView2(this, SWT.BORDER, null, userDataPath);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        webView.onReady(() -> {
            webViewReady = true;
            appendResult("WebView initialized. Loading test page...");
            log.info("WebView2 initialized");
            webView.navigateToString(getTestHtml());
        });
    }

    private void registerHostObject() {
        if (!webViewReady) {
            appendResult("WebView not ready");
            return;
        }

        if (hostRegistered) {
            appendResult("Host object already registered.");
            return;
        }

        appendResult("Registering host object 'testHost'...");
        log.info("Registering host object 'testHost'");

        DS_HostObject hostObject = new DS_HostObject("testHost");

        // Register "add" method: adds two integers
        hostObject.addMethod("add", args -> {
            log.info("add() called with args: {}", java.util.Arrays.toString(args));
            if (args.length >= 2) {
                int a = ((Number) args[0]).intValue();
                int b = ((Number) args[1]).intValue();
                int result = a + b;
                log.info("add({}, {}) = {}", a, b, result);
                return result;
            }
            return 0;
        });

        // Register "greet" method: returns a greeting string
        hostObject.addMethod("greet", args -> {
            log.info("greet() called with args: {}", java.util.Arrays.toString(args));
            String name = args.length > 0 && args[0] != null ? args[0].toString() : "Guest";
            String greeting = "Hello, " + name + "! (from Java)";
            log.info("greet('{}') = '{}'", name, greeting);
            return greeting;
        });

        // Register "multiply" method: multiplies two numbers
        hostObject.addMethod("multiply", args -> {
            log.info("multiply() called with args: {}", java.util.Arrays.toString(args));
            if (args.length >= 2) {
                double a = ((Number) args[0]).doubleValue();
                double b = ((Number) args[1]).doubleValue();
                double result = a * b;
                log.info("multiply({}, {}) = {}", a, b, result);
                return result;
            }
            return 0.0;
        });

        webView.addHostObjectToScript("testHost", hostObject);
        hostRegistered = true;
        appendResult("Host object registered! Now use buttons in the HTML page.");

        // Notify the page that host is ready
        webView.executeScript("if(window.onHostReady) onHostReady();", r -> {});
    }

    private void appendResult(String text) {
        if (resultText != null && !resultText.isDisposed()) {
            resultText.append(text + "\n");
        }
    }

    private String getTestHtml() {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="UTF-8">
                <title>Host Object Test - Phase 4</title>
                <style>
                    body {
                        font-family: 'Segoe UI', sans-serif;
                        padding: 20px;
                        background: #1e1e1e;
                        color: #d4d4d4;
                    }
                    h1 { color: #569cd6; margin-bottom: 5px; }
                    h2 { color: #4ec9b0; margin-top: 15px; margin-bottom: 10px; }
                    .scenario {
                        background: #252526;
                        padding: 15px;
                        border-radius: 8px;
                        margin-bottom: 15px;
                        border-left: 4px solid #569cd6;
                    }
                    .buttons {
                        display: flex;
                        flex-wrap: wrap;
                        gap: 10px;
                        margin: 15px 0;
                    }
                    button {
                        padding: 10px 20px;
                        font-size: 14px;
                        cursor: pointer;
                        border: none;
                        border-radius: 4px;
                        background: #0e639c;
                        color: white;
                    }
                    button:hover { background: #1177bb; }
                    button:disabled { background: #3c3c3c; color: #808080; cursor: not-allowed; }
                    .success {
                        color: #4ec9b0;
                        padding: 8px 12px;
                        margin: 5px 0;
                        background: #1e3a1e;
                        border-radius: 4px;
                    }
                    .error {
                        color: #f14c4c;
                        padding: 8px 12px;
                        margin: 5px 0;
                        background: #3a1e1e;
                        border-radius: 4px;
                    }
                    .info {
                        color: #569cd6;
                        padding: 8px 12px;
                        margin: 5px 0;
                        background: #1e2a3a;
                        border-radius: 4px;
                    }
                    #result {
                        margin-top: 15px;
                        padding: 15px;
                        background: #252526;
                        border-radius: 8px;
                        min-height: 150px;
                        max-height: 400px;
                        overflow-y: auto;
                    }
                    code {
                        background: #3c3c3c;
                        padding: 2px 6px;
                        border-radius: 3px;
                        font-family: 'Consolas', monospace;
                    }
                    #status {
                        padding: 10px;
                        border-radius: 4px;
                        margin-bottom: 15px;
                        font-weight: bold;
                    }
                    .status-waiting { background: #3a3a1e; color: #cca700; }
                    .status-ready { background: #1e3a1e; color: #4ec9b0; }
                </style>
            </head>
            <body>
                <h1>Host Objects Test (Phase 4)</h1>
                <h2>JavaScript → Java Communication</h2>

                <div class="scenario">
                    <strong>Test Scenario:</strong>
                    <ol>
                        <li>Click "Register Host Object" button in the <em>Java toolbar above</em></li>
                        <li>Click test buttons below to call Java methods from this page</li>
                        <li>Results show return values from Java handlers</li>
                    </ol>
                </div>

                <div id="status" class="status-waiting">
                    ⏳ Waiting for host object registration...
                </div>

                <div class="buttons">
                    <button id="btnAdd" onclick="testAdd()" disabled>Test add(2, 3)</button>
                    <button id="btnGreet" onclick="testGreet()" disabled>Test greet("World")</button>
                    <button id="btnMultiply" onclick="testMultiply()" disabled>Test multiply(3.5, 2.0)</button>
                    <button id="btnRunAll" onclick="runAllTests()" disabled>Run All Tests</button>
                </div>

                <div id="result">
                    <div class="info">Test results will appear here after you register the host object and click a test button.</div>
                </div>

                <script>
                    const resultDiv = document.getElementById('result');
                    const statusDiv = document.getElementById('status');

                    function log(msg, type = 'info') {
                        const div = document.createElement('div');
                        div.className = type;
                        div.textContent = msg;
                        resultDiv.appendChild(div);
                        resultDiv.scrollTop = resultDiv.scrollHeight;
                    }

                    function clearResults() {
                        resultDiv.innerHTML = '';
                    }

                    // Called by Java when host is registered
                    window.onHostReady = function() {
                        statusDiv.className = 'status-ready';
                        statusDiv.textContent = '✓ Host object registered! Ready to test.';
                        document.getElementById('btnAdd').disabled = false;
                        document.getElementById('btnGreet').disabled = false;
                        document.getElementById('btnMultiply').disabled = false;
                        document.getElementById('btnRunAll').disabled = false;
                        log('Host object "testHost" is now available.', 'success');
                    };

                    function testAdd() {
                        log('Calling testHost.add(2, 3)...', 'info');
                        try {
                            const host = chrome.webview.hostObjects.sync.testHost;
                            const result = host.add(2, 3);
                            log('add(2, 3) = ' + result + (result === 5 ? ' ✓' : ' ✗'), result === 5 ? 'success' : 'error');
                        } catch (e) {
                            log('ERROR: ' + e.message, 'error');
                        }
                    }

                    function testGreet() {
                        log('Calling testHost.greet("World")...', 'info');
                        try {
                            const host = chrome.webview.hostObjects.sync.testHost;
                            const result = host.greet('World');
                            log('greet("World") = "' + result + '"', 'success');
                        } catch (e) {
                            log('ERROR: ' + e.message, 'error');
                        }
                    }

                    function testMultiply() {
                        log('Calling testHost.multiply(3.5, 2.0)...', 'info');
                        try {
                            const host = chrome.webview.hostObjects.sync.testHost;
                            const result = host.multiply(3.5, 2.0);
                            log('multiply(3.5, 2.0) = ' + result + (result === 7.0 ? ' ✓' : ' ✗'), result === 7.0 ? 'success' : 'error');
                        } catch (e) {
                            log('ERROR: ' + e.message, 'error');
                        }
                    }

                    function runAllTests() {
                        clearResults();
                        log('=== Running All Tests ===', 'info');

                        try {
                            const host = chrome.webview.hostObjects.sync.testHost;

                            // Test 1: add
                            log('Test 1: add(10, 25)...', 'info');
                            const r1 = host.add(10, 25);
                            log('  Result: ' + r1 + (r1 === 35 ? ' ✓ PASS' : ' ✗ FAIL (expected 35)'), r1 === 35 ? 'success' : 'error');

                            // Test 2: greet
                            log('Test 2: greet("Phase 4")...', 'info');
                            const r2 = host.greet('Phase 4');
                            const greetOk = r2 && r2.includes('Phase 4');
                            log('  Result: "' + r2 + '"' + (greetOk ? ' ✓ PASS' : ' ✗ FAIL'), greetOk ? 'success' : 'error');

                            // Test 3: multiply
                            log('Test 3: multiply(3.5, 2.0)...', 'info');
                            const r3 = host.multiply(3.5, 2.0);
                            log('  Result: ' + r3 + (r3 === 7.0 ? ' ✓ PASS' : ' ✗ FAIL (expected 7.0)'), r3 === 7.0 ? 'success' : 'error');

                            // Test 4: chained
                            log('Test 4: add(5, 5) then multiply result by 2...', 'info');
                            const a = host.add(5, 5);
                            const b = host.multiply(a, 2);
                            log('  add(5, 5) = ' + a, 'info');
                            log('  multiply(' + a + ', 2) = ' + b + (b === 20 ? ' ✓ PASS' : ' ✗ FAIL (expected 20)'), b === 20 ? 'success' : 'error');

                            log('=== All Tests Complete ===', 'info');
                        } catch (e) {
                            log('TEST ERROR: ' + e.message, 'error');
                            log('Stack: ' + (e.stack || 'N/A'), 'error');
                        }
                    }
                </script>
            </body>
            </html>
            """;
    }
}
