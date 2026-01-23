package com.sodol.japp.subapps.md_toast_editor;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * Markdown Editor frame using DS_WebView2.
 *
 * Phase 1: Skeleton with toolbar, focusing on accelerator key handling.
 * Phase 2: Full Toast UI Editor integration.
 */
public class MD_Toast_Editor_Frame extends ContentFrame implements DS_Cfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final MD_Toast_Editor_Subapp subapp;

    @DS_ORM
    private Path filePath;

    private DS_WebView2 webView;
    private Label keyStatusLabel;
    private int keyCount = 0;

    public MD_Toast_Editor_Frame(MD_Toast_Editor_Subapp subapp, Path filePath) {
        super(subapp);
        this.subapp = subapp;
        this.filePath = filePath;
    }

    @Override
    public String getTitle() {
        if (filePath != null) {
            return filePath.getFileName().toString();
        }
        return "Untitled.md";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public boolean getDefaultPinned() {
        return true;
    }

    @Override
    public void createContent() {
        log.info("Creating MD_Toast_Editor_Frame: {}", getTitle());

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        // Toolbar row
        Composite toolbar = new Composite(this, SWT.NONE);
        GridLayout toolbarLayout = new GridLayout(3, false);
        toolbarLayout.marginWidth = 8;
        toolbarLayout.marginHeight = 4;
        toolbar.setLayout(toolbarLayout);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label titleLabel = new Label(toolbar, SWT.NONE);
        titleLabel.setText("Accelerator Key Test");

        Label separator = new Label(toolbar, SWT.SEPARATOR | SWT.VERTICAL);
        separator.setLayoutData(new GridData(SWT.CENTER, SWT.FILL, false, false));

        keyStatusLabel = new Label(toolbar, SWT.NONE);
        keyStatusLabel.setText("Press Ctrl+S, Ctrl+Z, Ctrl+Y, or F5...");
        keyStatusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // WebView2 - all accelerators blocked by default
        webView = new DS_WebView2(this, SWT.NONE, this::onWebViewReady);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        webView.setAcceleratorKeyFilter(this::filterAcceleratorKey);
    }

    private void onWebViewReady() {
        log.info("WebView ready for: {}", getTitle());

        // Load minimal empty page - no key logging in browser
        String html = """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="UTF-8">
                <style>
                    body {
                        font-family: system-ui, sans-serif;
                        display: flex;
                        align-items: center;
                        justify-content: center;
                        height: 100vh;
                        margin: 0;
                        background: #fafafa;
                        color: #999;
                    }
                </style>
            </head>
            <body>
                <p>WebView2 content area</p>
            </body>
            </html>
            """;

        webView.navigateToString(html);
    }

    /**
     * Filter accelerator keys from WebView2.
     * ALL keys are BLOCKED by default. Return true to ALLOW a key through.
     *
     * @param virtualKey Windows VK code
     * @param ctrl true if Ctrl held
     * @param shift true if Shift held
     * @param alt true if Alt held
     * @return true to ALLOW key through to browser, false to BLOCK
     */
    private boolean filterAcceleratorKey(int virtualKey, boolean ctrl, boolean shift, boolean alt) {
        String keyName = null;

        // Ctrl+S = Save
        if (ctrl && !shift && !alt && virtualKey == 'S') {
            keyName = "Ctrl+S (Save)";
            // Handle save action here
        }
        // Ctrl+Z = Undo
        else if (ctrl && !shift && !alt && virtualKey == 'Z') {
            keyName = "Ctrl+Z (Undo)";
        }
        // Ctrl+Y = Redo
        else if (ctrl && !shift && !alt && virtualKey == 'Y') {
            keyName = "Ctrl+Y (Redo)";
        }
        // F5 = Refresh
        else if (!ctrl && !shift && !alt && virtualKey == 0x74) {  // VK_F5
            keyName = "F5 (Refresh)";
        }
        // Any other accelerator - show it
        else {
            keyName = formatKeyName(virtualKey, ctrl, shift, alt);
        }

        keyCount++;
        final String displayText = "#" + keyCount + ": " + keyName + " - BLOCKED";
        log.info("Key blocked: {}", keyName);

        // Update toolbar label on UI thread
        getDisplay().asyncExec(() -> {
            if (!keyStatusLabel.isDisposed()) {
                keyStatusLabel.setText(displayText);
            }
        });

        return false;  // BLOCK all keys (default)
    }

    private String formatKeyName(int vk, boolean ctrl, boolean shift, boolean alt) {
        StringBuilder sb = new StringBuilder();
        if (ctrl) sb.append("Ctrl+");
        if (shift) sb.append("Shift+");
        if (alt) sb.append("Alt+");

        // Common VK codes
        if (vk >= 'A' && vk <= 'Z') {
            sb.append((char) vk);
        } else if (vk >= 0x70 && vk <= 0x7B) {  // F1-F12
            sb.append("F").append(vk - 0x70 + 1);
        } else {
            sb.append("0x").append(Integer.toHexString(vk).toUpperCase());
        }
        return sb.toString();
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ACTIVE_FOCUS) {
            // Take Save menu ownership
            getApp().getMenu().setSaveHandler(this::save);
        } else if (oldState == FrameState.ACTIVE_FOCUS) {
            // Release Save menu
            getApp().getMenu().setSaveHandler(null);
        }
    }

    public void save() {
        log.info("Save requested for: {}", getTitle());
        // TODO: Phase 2 - actual save implementation
    }

    @Override
    public void handleCloseRequest() {
        subapp.onFrameClosed(this);
        dispose();
    }

    public Path getFilePath() {
        return filePath;
    }
}
