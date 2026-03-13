package com.sodol.japp.subapps.webview2;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * VW_03_Frame - Test frame for DS_WebView2 control with local FFI bindings.
 *
 * <p>Layout:</p>
 * <pre>
 * ┌─────────────────────────────────────┐
 * │ [Show]                              │ ← Toolbar with border
 * ├─────────────────────────────────────┤
 * │  ┌─────────────────────────────┐    │
 * │  │                             │    │
 * │  │   DS_WebView2 (borderless)  │    │ ← 10px margin all sides
 * │  │                             │    │
 * │  └─────────────────────────────┘    │
 * └─────────────────────────────────────┘
 * </pre>
 */
public class VW_03_Frame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String TEST_HTML = """
            <!DOCTYPE html>
            <html>
            <body style="background: white; margin: 20px; font-family: sans-serif;">
                <h1>DS_WebView2 Test</h1>
                <p>This is a test of the DS_WebView2 control.</p>
                <p>The control extends DS_CustomControl (SWT Control subclass).</p>
                <p>Using local FFI bindings (com.sodol.japp.webview2.ffi).</p>
            </body>
            </html>
            """;

    private DS_WebView2 webView;
    private boolean initialized = false;

    public VW_03_Frame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "VW_03";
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

        // Toolbar with border
        ToolBar toolbar = new ToolBar(this, SWT.BORDER);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        ToolItem showButton = new ToolItem(toolbar, SWT.PUSH);
        showButton.setText("Show");
        showButton.addListener(SWT.Selection, e -> onShowClicked());

        // Separator line below toolbar (3px black)
        Composite separator = new Composite(this, SWT.NONE);
        separator.setBackground(getDisplay().getSystemColor(SWT.COLOR_BLACK));
        GridData sepData = new GridData(SWT.FILL, SWT.TOP, true, false);
        sepData.heightHint = 3;
        separator.setLayoutData(sepData);

        // Container with 10px margin for DS_WebView2
        Composite container = new Composite(this, SWT.NONE);
        GridLayout containerLayout = new GridLayout(1, false);
        containerLayout.marginWidth = 10;
        containerLayout.marginHeight = 10;
        container.setLayout(containerLayout);
        container.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // DS_WebView2 control (borderless)
        Path userDataPath = getApp().getWorkingDirectory().resolve("data_runtime/webview2_userdata");
        webView = new DS_WebView2(container, SWT.NONE, null, userDataPath);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        log.debug("VW_03_Frame created");
    }

    private void onShowClicked() {
        if (initialized) {
            log.info("DS_WebView2 already initialized");
            return;
        }
        initialized = true;

        log.info("Initializing DS_WebView2...");
        webView.onReady(() -> {
            log.info("DS_WebView2 initialized, loading test HTML");
            getDisplay().asyncExec(() -> webView.navigateToString(TEST_HTML));
        });
    }
}
