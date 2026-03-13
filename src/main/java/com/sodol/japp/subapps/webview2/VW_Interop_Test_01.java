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
import java.nio.file.Path;

/**
 * VW_Interop_Test_01 - Script Injection Test
 * Tests AddScriptToExecuteOnDocumentCreated functionality.
 */
public class VW_Interop_Test_01 extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String TEST_HTML = """
            <!DOCTYPE html>
            <html>
            <body style="background: #f5f5f5; margin: 20px; font-family: sans-serif;">
                <h1>Script Injection Test Page</h1>
                <p>Injected value: <strong id="val" style="color: blue;"></strong></p>
                <script>
                    document.getElementById('val').textContent =
                        window.injectedValue || 'NOT FOUND (injection failed)';
                </script>
            </body>
            </html>
            """;

    private static final String INJECT_SCRIPT = "window.injectedValue = 'INJECTED_BY_JAVA';";

    private DS_WebView2 webView;
    private Text resultText;
    private boolean webViewReady = false;
    private boolean scriptInjected = false;

    public VW_Interop_Test_01(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "Interop 01: Script Injection";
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

        ToolItem injectBtn = new ToolItem(toolbar, SWT.PUSH);
        injectBtn.setText("1. Inject Script");
        injectBtn.addListener(SWT.Selection, e -> onInjectScript());

        ToolItem loadBtn = new ToolItem(toolbar, SWT.PUSH);
        loadBtn.setText("2. Load Page");
        loadBtn.addListener(SWT.Selection, e -> onLoadPage());

        ToolItem verifyBtn = new ToolItem(toolbar, SWT.PUSH);
        verifyBtn.setText("3. Verify");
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
            SCRIPT INJECTION TEST

            This test verifies that JavaScript injected via
            AddScriptToExecuteOnDocumentCreated runs BEFORE
            any page scripts execute.

            Steps:
            1. Click [Inject Script] - registers JS that sets window.injectedValue
            2. Click [Load Page] - loads test HTML that reads window.injectedValue
            3. Click [Verify] - confirms the value was set correctly

            Expected: Result shows "INJECTED_BY_JAVA"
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

        log.debug("VW_Interop_Test_01 created");

        // Auto-initialize WebView2
        getDisplay().asyncExec(() -> {
            log.info("Initializing DS_WebView2...");
            webView.onReady(() -> {
                log.info("DS_WebView2 ready");
                webViewReady = true;
                getDisplay().asyncExec(() -> resultText.setText("WebView2 ready. Click [1. Inject Script]"));
            });
        });
    }

    private void onInjectScript() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }
        if (scriptInjected) {
            resultText.setText("Script already injected. Click [2. Load Page]");
            return;
        }

        log.info("Injecting script: {}", INJECT_SCRIPT);
        webView.addScriptToExecuteOnDocumentCreated(INJECT_SCRIPT, scriptId -> {
            log.info("Script injected, ID: {}", scriptId);
            scriptInjected = true;
            getDisplay().asyncExec(() -> {
                resultText.setText("Script injected (ID: " + scriptId + "). Click [2. Load Page]");
            });
        });
    }

    private void onLoadPage() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }
        if (!scriptInjected) {
            resultText.setText("WARNING: Script not injected. Click [1. Inject Script] first!");
        }

        log.info("Loading test page...");
        resultText.setText("Loading page...");
        webView.navigateToString(TEST_HTML);
        getDisplay().asyncExec(() -> {
            resultText.setText("Page loaded. Click [3. Verify]");
        });
    }

    private void onVerify() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }

        log.info("Verifying injected value...");
        resultText.setText("Checking...");
        webView.executeScript("window.injectedValue", result -> {
            log.info("Verification result: {}", result);
            getDisplay().asyncExec(() -> {
                if (result == null) {
                    resultText.setText("FAIL: Could not read value (null)");
                } else if (result.contains("INJECTED_BY_JAVA")) {
                    resultText.setText("SUCCESS: " + result);
                } else {
                    resultText.setText("FAIL: " + result);
                }
            });
        });
    }

    private void onReset() {
        scriptInjected = false;
        resultText.setText("Reset. Click [1. Inject Script] to start again.");
        // Note: Can't remove injected scripts without RemoveScriptToExecuteOnDocumentCreated
        // For full reset, would need to recreate WebView2
    }
}
