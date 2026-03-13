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
 * VW_Interop_Test_03 - DevTools Protocol Test
 * Tests CallDevToolsProtocolMethod functionality.
 *
 * The Chrome DevTools Protocol (CDP) provides access to browser internals:
 * - DOM inspection and manipulation
 * - Network monitoring
 * - Performance profiling
 * - Screenshot capture
 *
 * See: https://chromedevtools.github.io/devtools-protocol/
 */
public class VW_Interop_Test_03 extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String TEST_HTML = """
            <!DOCTYPE html>
            <html>
            <head><title>CDP Test Page</title></head>
            <body style="background: #e8f5e9; margin: 20px; font-family: sans-serif;">
                <h1 id="heading">DevTools Protocol Test Page</h1>
                <p id="paragraph">This page is used to test CDP methods.</p>
                <ul id="list">
                    <li>Item 1</li>
                    <li>Item 2</li>
                    <li>Item 3</li>
                </ul>
            </body>
            </html>
            """;

    private DS_WebView2 webView;
    private Text resultText;
    private boolean webViewReady = false;

    public VW_Interop_Test_03(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "Interop 03: DevTools Protocol";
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

        ToolItem loadBtn = new ToolItem(toolbar, SWT.PUSH);
        loadBtn.setText("1. Load Page");
        loadBtn.addListener(SWT.Selection, e -> onLoadPage());

        new ToolItem(toolbar, SWT.SEPARATOR);

        ToolItem versionBtn = new ToolItem(toolbar, SWT.PUSH);
        versionBtn.setText("Browser.getVersion");
        versionBtn.addListener(SWT.Selection, e -> onGetVersion());

        ToolItem domBtn = new ToolItem(toolbar, SWT.PUSH);
        domBtn.setText("DOM.getDocument");
        domBtn.addListener(SWT.Selection, e -> onGetDocument());

        ToolItem titleBtn = new ToolItem(toolbar, SWT.PUSH);
        titleBtn.setText("Page.getFrameTree");
        titleBtn.addListener(SWT.Selection, e -> onGetFrameTree());

        // Description panel
        Composite descPanel = new Composite(this, SWT.BORDER);
        descPanel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        descPanel.setLayout(new GridLayout(1, false));
        descPanel.setBackground(getDisplay().getSystemColor(SWT.COLOR_INFO_BACKGROUND));

        Label descLabel = new Label(descPanel, SWT.WRAP);
        descLabel.setBackground(descPanel.getBackground());
        descLabel.setText("""
            DEVTOOLS PROTOCOL TEST

            This test verifies CallDevToolsProtocolMethod functionality.
            CDP provides direct access to browser internals via JSON-RPC.

            Steps:
            1. Click [Load Page] - loads test HTML
            2. Click any CDP method button to invoke it

            Available tests:
            - Browser.getVersion: Returns browser/V8 version info
            - DOM.getDocument: Returns DOM tree root node
            - Page.getFrameTree: Returns frame/iframe hierarchy
            """);
        GridData descData = new GridData(SWT.FILL, SWT.TOP, true, false);
        descData.widthHint = 500;
        descLabel.setLayoutData(descData);

        // Result area
        Composite resultPanel = new Composite(this, SWT.NONE);
        resultPanel.setLayout(new GridLayout(1, false));
        resultPanel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Label resultLabel = new Label(resultPanel, SWT.NONE);
        resultLabel.setText("CDP Result (JSON):");

        resultText = new Text(resultPanel, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL | SWT.READ_ONLY);
        GridData resultData = new GridData(SWT.FILL, SWT.TOP, true, false);
        resultData.heightHint = 120;
        resultText.setLayoutData(resultData);
        resultText.setText("(not yet tested)");
        resultText.setFont(new org.eclipse.swt.graphics.Font(getDisplay(), "Consolas", 9, SWT.NORMAL));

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

        log.debug("VW_Interop_Test_03 created");

        // Auto-initialize WebView2
        getDisplay().asyncExec(() -> {
            log.info("Initializing DS_WebView2...");
            webView.onReady(() -> {
                log.info("DS_WebView2 ready");
                webViewReady = true;
                getDisplay().asyncExec(() -> resultText.setText("WebView2 ready. Click [1. Load Page]"));
            });
        });
    }

    private void onLoadPage() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }

        log.info("Loading test page...");
        resultText.setText("Loading page...");
        webView.navigateToString(TEST_HTML);
        getDisplay().timerExec(500, () -> {
            resultText.setText("Page loaded. Click a CDP method button to test.");
        });
    }

    private void onGetVersion() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }

        log.info("Calling Browser.getVersion...");
        resultText.setText("Calling Browser.getVersion...");

        webView.callDevToolsProtocolMethod("Browser.getVersion", "{}", result -> {
            log.info("Browser.getVersion result: {}", result);
            getDisplay().asyncExec(() -> {
                if (result == null) {
                    resultText.setText("ERROR: CDP call failed (null result)");
                } else {
                    resultText.setText(formatJson(result));
                }
            });
        });
    }

    private void onGetDocument() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }

        log.info("Calling DOM.getDocument...");
        resultText.setText("Calling DOM.getDocument...");

        webView.callDevToolsProtocolMethod("DOM.getDocument", "{}", result -> {
            log.info("DOM.getDocument result length: {}", result != null ? result.length() : 0);
            getDisplay().asyncExec(() -> {
                if (result == null) {
                    resultText.setText("ERROR: CDP call failed (null result)");
                } else {
                    // Truncate if too long
                    String display = result.length() > 2000
                            ? result.substring(0, 2000) + "\n... (truncated, total " + result.length() + " chars)"
                            : result;
                    resultText.setText(formatJson(display));
                }
            });
        });
    }

    private void onGetFrameTree() {
        if (!webViewReady) {
            resultText.setText("ERROR: WebView2 not ready yet");
            return;
        }

        log.info("Calling Page.getFrameTree...");
        resultText.setText("Calling Page.getFrameTree...");

        webView.callDevToolsProtocolMethod("Page.getFrameTree", "{}", result -> {
            log.info("Page.getFrameTree result: {}", result);
            getDisplay().asyncExec(() -> {
                if (result == null) {
                    resultText.setText("ERROR: CDP call failed (null result)");
                } else {
                    resultText.setText(formatJson(result));
                }
            });
        });
    }

    /**
     * Simple JSON formatter for readability.
     */
    private String formatJson(String json) {
        if (json == null) return "null";

        StringBuilder sb = new StringBuilder();
        int indent = 0;
        boolean inString = false;

        for (int i = 0; i < json.length(); i++) {
            char c = json.charAt(i);

            if (c == '"' && (i == 0 || json.charAt(i - 1) != '\\')) {
                inString = !inString;
            }

            if (inString) {
                sb.append(c);
            } else {
                switch (c) {
                    case '{', '[' -> {
                        sb.append(c).append("\n");
                        indent++;
                        sb.append("  ".repeat(indent));
                    }
                    case '}', ']' -> {
                        sb.append("\n");
                        indent--;
                        sb.append("  ".repeat(indent)).append(c);
                    }
                    case ',' -> sb.append(",\n").append("  ".repeat(indent));
                    case ':' -> sb.append(": ");
                    case ' ', '\n', '\r', '\t' -> {} // skip whitespace
                    default -> sb.append(c);
                }
            }
        }

        return sb.toString();
    }
}
