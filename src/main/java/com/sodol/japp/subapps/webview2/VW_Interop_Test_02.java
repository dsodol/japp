package com.sodol.japp.subapps.webview2;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * VW_Interop_Test_02 - Resource Interception Test
 * Tests AddWebResourceRequestedFilter and resource interception functionality.
 */
public class VW_Interop_Test_02 extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String VIRTUAL_URL = "https://virtual.local/data.json";

    private static final String VIRTUAL_RESPONSE = """
            {"message": "Hello from Java!", "source": "DS_WebView2 Resource Interception"}
            """;

    private static final String TEST_HTML = """
            <!DOCTYPE html>
            <html>
            <body style="background: #f5f5f5; margin: 20px; font-family: sans-serif;">
                <h1>Resource Interception Test Page</h1>
                <p>Fetching: <code>%s</code></p>
                <p>Result: <strong id="result" style="color: blue;">Loading...</strong></p>
                <script>
                    fetch('%s')
                        .then(r => r.json())
                        .then(data => {
                            document.getElementById('result').textContent = JSON.stringify(data);
                            window.fetchResult = data;
                        })
                        .catch(err => {
                            document.getElementById('result').textContent = 'ERROR: ' + err;
                            window.fetchResult = {error: err.toString()};
                        });
                </script>
            </body>
            </html>
            """.formatted(VIRTUAL_URL, VIRTUAL_URL);

    private DS_WebView2 webView;
    private Text resultText;
    private boolean webViewReady = false;
    private boolean filterAdded = false;
    private boolean handlerRegistered = false;
    private int interceptCount = 0;

    public VW_Interop_Test_02(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "Interop 02: Resource Interception";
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
        ToolBar toolbar = new ToolBar(this, SWT.BORDER);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        ToolItem filterBtn = new ToolItem(toolbar, SWT.PUSH);
        filterBtn.setText("1. Add Filter");
        filterBtn.addListener(SWT.Selection, e -> onAddFilter());

        ToolItem handlerBtn = new ToolItem(toolbar, SWT.PUSH);
        handlerBtn.setText("2. Add Handler");
        handlerBtn.addListener(SWT.Selection, e -> onAddHandler());

        ToolItem loadBtn = new ToolItem(toolbar, SWT.PUSH);
        loadBtn.setText("3. Load Page");
        loadBtn.addListener(SWT.Selection, e -> onLoadPage());

        ToolItem verifyBtn = new ToolItem(toolbar, SWT.PUSH);
        verifyBtn.setText("4. Verify");
        verifyBtn.addListener(SWT.Selection, e -> onVerify());

        new ToolItem(toolbar, SWT.SEPARATOR);

        ToolItem resetBtn = new ToolItem(toolbar, SWT.PUSH);
        resetBtn.setText("Reset");
        resetBtn.addListener(SWT.Selection, e -> onReset());

        // Description panel
        Composite descPanel = new Composite(this, SWT.BORDER);
        descPanel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        descPanel.setLayout(new GridLayout(2, false));
        descPanel.setBackground(getDisplay().getSystemColor(SWT.COLOR_INFO_BACKGROUND));

        Label descLabel = new Label(descPanel, SWT.WRAP);
        descLabel.setBackground(descPanel.getBackground());
        descLabel.setText("""
            RESOURCE INTERCEPTION TEST

            This test verifies that Java can intercept HTTP requests
            and provide custom responses (virtual files).

            Steps:
            1. Click [Add Filter] - register URL pattern to intercept
            2. Click [Add Handler] - register callback for requests
            3. Click [Load Page] - loads HTML that fetches virtual URL
            4. Click [Verify] - confirms response came from Java

            Expected: Result shows JSON from Java handler
            """);
        GridData descData = new GridData(SWT.FILL, SWT.TOP, true, false);
        descData.widthHint = 400;
        descLabel.setLayoutData(descData);

        // Result row
        Composite resultRow = new Composite(descPanel, SWT.NONE);
        resultRow.setLayout(new GridLayout(2, false));
        resultRow.setBackground(descPanel.getBackground());
        resultRow.setLayoutData(new GridData(SWT.FILL, SWT.BOTTOM, true, false));

        Label resultLabel = new Label(resultRow, SWT.NONE);
        resultLabel.setText("Result:");
        resultLabel.setBackground(resultRow.getBackground());

        resultText = new Text(resultRow, SWT.BORDER | SWT.READ_ONLY);
        resultText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        resultText.setText("(not yet tested)");

        // WebView2 container
        Composite container = new Composite(this, SWT.NONE);
        GridLayout containerLayout = new GridLayout(1, false);
        containerLayout.marginWidth = 5;
        containerLayout.marginHeight = 5;
        container.setLayout(containerLayout);
        container.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        Path userDataPath = getApp().getWorkingDirectory().resolve("data_runtime/webview2_userdata");
        webView = new DS_WebView2(container, SWT.BORDER, null, userDataPath);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        log.debug("VW_Interop_Test_02 created");

        // Auto-initialize WebView2
        getDisplay().asyncExec(() -> {
            log.info("Initializing DS_WebView2...");
            webView.onReady(() -> {
                log.info("DS_WebView2 ready");
                webViewReady = true;
                getDisplay().asyncExec(() -> resultText.setText("WebView2 ready. Click [1. Add Filter]"));
            });
        });
    }

    private void onAddFilter() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }
        if (filterAdded) {
            resultText.setText("Filter already added. Click [2. Add Handler]");
            return;
        }

        log.info("Adding resource filter for: {}*", "https://virtual.local/");
        // Use context 0 = ALL resources
        webView.addWebResourceRequestedFilter("https://virtual.local/*", 0);
        filterAdded = true;
        resultText.setText("Filter added. Click [2. Add Handler]");
    }

    private void onAddHandler() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }
        if (!filterAdded) {
            resultText.setText("WARNING: Add filter first! Click [1. Add Filter]");
            return;
        }
        if (handlerRegistered) {
            resultText.setText("Handler already registered. Click [3. Load Page]");
            return;
        }

        log.info("Registering resource request handler...");
        webView.addWebResourceRequested(request -> {
            log.info("INTERCEPTED: {} {}", request.getMethod(), request.getUri());
            interceptCount++;

            if (request.getUri().startsWith("https://virtual.local/")) {
                byte[] body = VIRTUAL_RESPONSE.getBytes(StandardCharsets.UTF_8);
                request.setResponse(200, "OK", "application/json", body);
                log.info("Responded with virtual JSON ({} bytes)", body.length);

                getDisplay().asyncExec(() ->
                    resultText.setText("Intercepted! (" + interceptCount + " requests). Click [4. Verify]"));
            }
        });

        handlerRegistered = true;
        resultText.setText("Handler registered. Click [3. Load Page]");
    }

    private void onLoadPage() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }
        if (!handlerRegistered) {
            resultText.setText("WARNING: Register handler first! Click [2. Add Handler]");
        }

        log.info("Loading test page...");
        resultText.setText("Loading page (will fetch virtual URL)...");
        webView.navigateToString(TEST_HTML);
    }

    private void onVerify() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }

        log.info("Verifying fetch result...");
        resultText.setText("Checking...");
        webView.executeScript("JSON.stringify(window.fetchResult)", result -> {
            log.info("Verification result: {}", result);
            getDisplay().asyncExec(() -> {
                if (result == null) {
                    resultText.setText("FAIL: Could not read result (null)");
                } else if (result.contains("Hello from Java")) {
                    resultText.setText("SUCCESS: " + result);
                } else if (result.contains("error")) {
                    resultText.setText("FAIL (fetch error): " + result);
                } else {
                    resultText.setText("UNEXPECTED: " + result);
                }
            });
        });
    }

    private void onReset() {
        filterAdded = false;
        handlerRegistered = false;
        interceptCount = 0;
        resultText.setText("Reset. Note: Filter/handler persist until WebView recreated.");
    }
}
