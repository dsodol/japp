package com.sodol.japp.subapps.md_toast_editor;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.ui.dialogs.UnsavedChangesDialog;
import com.sodol.japp.webview2.DS_HostObject;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Markdown Editor frame using Toast UI Editor via DS_WebView2.
 *
 * JS↔Java communication:
 * - JS→Java: DS_HostObject (chrome.webview.hostObjects.sync.toastEditor.*)
 * - Java→JS: executeScript() with callback
 */
public class MD_Toast_Editor_Frame extends ContentFrame implements DS_Cfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final MD_Toast_Editor_Subapp subapp;

    @DS_ORM
    private Path filePath;

    @DS_ORM
    protected int fontSizeCfg = 13;

    private DS_WebView2 webView;
    private DS_HostObject hostObject;

    private boolean editorReady = false;
    private boolean dirty = false;
    private String pendingContent = null;  // Content to load when editor becomes ready

    // Toolbar controls
    private Combo previewStyleCombo;
    private Button spellCheckButton;
    private Combo fontSizeCombo;

    // Backup feature
    private static final int BACKUP_INTERVAL_MS = 10_000;  // 10 seconds
    private static final int BACKUP_BLINK_MS = 500;        // Icon blink duration
    private static final Path BACKUP_DIR = Path.of("data_runtime/md_toast_backup");
    private String lastBackupContent = null;
    private Label backupIndicator;
    private Image greyCircle;
    private Image redCircle;

    public MD_Toast_Editor_Frame(MD_Toast_Editor_Subapp subapp, Path filePath) {
        super(subapp);
        this.subapp = subapp;
        this.filePath = filePath;
    }

    @Override
    public String getTitle() {
        String prefix = dirty ? "*" : "";
        if (filePath != null) {
            return prefix + filePath.getFileName().toString();
        }
        return prefix + "Untitled.md";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        log.info("Creating MD_Toast_Editor_Frame: {}", getTitle());

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        createToolbar();
        createWebView();
    }

    private void createToolbar() {
        SectionedBar3 toolbar = new SectionedBar3(this, getApp().getAppFontDataCfg().toFontData());

        // Left section: Preview style
        Composite left = toolbar.getSectionLeft();
        Label previewLabel = new Label(left, SWT.NONE);
        previewLabel.setText("Preview:");

        previewStyleCombo = new Combo(left, SWT.DROP_DOWN | SWT.READ_ONLY);
        previewStyleCombo.setItems("Split", "Tabs");
        previewStyleCombo.select(0);
        previewStyleCombo.addListener(SWT.Selection, e -> {
            String style = previewStyleCombo.getSelectionIndex() == 0 ? "vertical" : "tab";
            executeScript("setPreviewStyle('" + style + "')");
        });

        // Center section: Spell check
        Composite center = toolbar.getSectionCenter();
        spellCheckButton = new Button(center, SWT.CHECK);
        spellCheckButton.setText("Spell Check");
        spellCheckButton.setSelection(false);
        spellCheckButton.addListener(SWT.Selection, e -> {
            boolean enabled = spellCheckButton.getSelection();
            executeScript("setSpellCheck(" + enabled + ")");
        });

        // Right section: Font size
        Composite right = toolbar.getSectionRight();
        Label fontLabel = new Label(right, SWT.NONE);
        fontLabel.setText("Font:");

        fontSizeCombo = new Combo(right, SWT.DROP_DOWN | SWT.READ_ONLY);
        fontSizeCombo.setItems("11", "12", "13", "14", "15", "16", "18", "20");
        fontSizeCombo.select(findFontSizeIndex(fontSizeCfg));
        fontSizeCombo.addListener(SWT.Selection, e -> {
            String size = fontSizeCombo.getText();
            executeScript("setFontSize(" + size + ")");
        });

        // Backup indicator
        createBackupIndicatorImages();
        backupIndicator = new Label(right, SWT.NONE);
        backupIndicator.setImage(greyCircle);
        backupIndicator.setToolTipText("Auto-backup status");

        toolbar.requestLayout();
    }

    private void createWebView() {
        webView = new DS_WebView2(this, SWT.NONE, this::onWebViewReady);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Set up accelerator filter - let normal typing through, block shell accelerators
        webView.setAcceleratorKeyFilter(this::filterAcceleratorKey);
    }

    private void onWebViewReady() {
        log.info("WebView ready, setting up HostObject for: {}", getTitle());

        // Create host object for JS→Java calls
        hostObject = new DS_HostObject("toastEditor");

        hostObject.addMethod("editorReady", args -> {
            log.debug("Editor ready callback received");
            getDisplay().asyncExec(this::onEditorReady);
            return null;
        });

        hostObject.addMethod("dirtyStateChanged", args -> {
            boolean isDirty = args.length > 0 && Boolean.parseBoolean(String.valueOf(args[0]));
            getDisplay().asyncExec(() -> onDirtyStateChanged(isDirty));
            return null;
        });

        hostObject.addMethod("saveRequested", args -> {
            log.debug("Save requested from JS (Ctrl+S)");
            getDisplay().asyncExec(this::save);
            return null;
        });

        // Register host object
        webView.addHostObjectToScript("toastEditor", hostObject);

        // Load editor HTML, then initialize with content
        Path editorPath = getApp().getWorkingDirectory().resolve("data/toastui/editor.html");
        log.debug("Loading editor from: {}", editorPath);
        webView.navigate(editorPath.toUri().toString(), this::onNavigationComplete);
    }

    /**
     * Called when editor.html has finished loading.
     * Initializes the editor with file content (via initialValue = no dirty flag).
     */
    private void onNavigationComplete() {
        log.debug("Navigation complete, initializing editor for: {}", getTitle());

        String content = "";
        if (filePath != null && Files.exists(filePath)) {
            try {
                content = Files.readString(filePath, StandardCharsets.UTF_8);
            } catch (IOException e) {
                log.error("Failed to read file: {}", filePath, e);
            }
        } else if (pendingContent != null) {
            content = pendingContent;
            pendingContent = null;
        }
        String escaped = escapeJsString(content);
        executeScript("initEditor('" + escaped + "')");
    }

    /**
     * Called when Toast UI Editor signals it's ready.
     * Content is already loaded via initEditor() in onWebViewReady().
     */
    private void onEditorReady() {
        editorReady = true;
        log.info("Toast UI Editor ready for: {}", getTitle());

        // Initialize spell check to off (match UI default)
        executeScript("setSpellCheck(false)");

        // Start backup timer if frame already has focus
        if (getFrameState() == FrameState.ACTIVE_FOCUS) {
            scheduleBackup();
        }
    }

    /**
     * Called when editor dirty state changes (from JS doc.eq() comparison).
     */
    private void onDirtyStateChanged(boolean isDirty) {
        if (dirty != isDirty) {
            dirty = isDirty;
            updateTitle();

            if (this.frameState == FrameState.ACTIVE_FOCUS) {
                getApp().setSaveHandler(dirty ? this::save : null);
            }
        }
    }

    /**
     * Load content from file into editor.
     */
    private void loadFileContent() {
        if (filePath == null || !Files.exists(filePath)) return;

        try {
            String content = Files.readString(filePath, StandardCharsets.UTF_8);
            setMarkdown(content);
            dirty = false;
            updateTitle();
        } catch (IOException e) {
            log.error("Failed to load file: {}", filePath, e);
        }
    }

    /**
     * Set markdown content in editor.
     */
    public void setMarkdown(String content) {
        if (!editorReady) {
            pendingContent = content;
            return;
        }

        // Escape content for JavaScript string
        String escaped = escapeJsString(content);
        executeScript("loadMarkdown('" + escaped + "'); markSaved();");
        dirty = false;
    }

    /**
     * Get markdown content from editor (async).
     */
    public void getMarkdown(Consumer<String> callback) {
        if (!editorReady) {
            callback.accept("");
            return;
        }

        webView.executeScript("getMarkdown()", result -> {
            // Result is JSON-escaped string with quotes
            String md = unescapeJsResult(result);
            callback.accept(md);
        });
    }

    /**
     * Save the current content.
     */
    public void save() {
        if (filePath == null) {
            saveAs();
            return;
        }

        getMarkdown(content -> {
            try {
                Files.writeString(filePath, content, StandardCharsets.UTF_8);
                dirty = false;
                getApp().setSaveHandler(null);  // Disable save button
                executeScript("markSaved()");
                updateTitle();
                log.info("Saved: {}", filePath);
            } catch (IOException e) {
                log.error("Failed to save: {}", filePath, e);
                MessageBox mb = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
                mb.setText("Save Error");
                mb.setMessage("Failed to save file:\n" + e.getMessage());
                mb.open();
            }
        });
    }

    /**
     * Save As dialog.
     */
    public void saveAs() {
        FileDialog dialog = new FileDialog(getShell(), SWT.SAVE);
        dialog.setText("Save Markdown File");
        dialog.setFilterExtensions(new String[]{"*.md", "*.*"});
        dialog.setFilterNames(new String[]{"Markdown Files (*.md)", "All Files (*.*)"});

        if (filePath != null) {
            dialog.setFileName(filePath.getFileName().toString());
            dialog.setFilterPath(filePath.getParent().toString());
        }

        String result = dialog.open();
        if (result != null) {
            filePath = Path.of(result);
            save();
        }
    }

    /**
     * Save with callback notification when complete.
     * Used for saves during app exit.
     */
    public void saveWithCallback(Runnable onComplete) {
        if (filePath == null) {
            // Show Save As dialog inline
            FileDialog dialog = new FileDialog(getShell(), SWT.SAVE);
            dialog.setText("Save Markdown File");
            dialog.setFilterExtensions(new String[]{"*.md", "*.*"});
            dialog.setFilterNames(new String[]{"Markdown Files (*.md)", "All Files (*.*)"});

            String result = dialog.open();
            if (result == null) {
                // User cancelled Save As — still allow exit (matches "No" behavior)
                onComplete.run();
                return;
            }
            filePath = Path.of(result);
            // Fall through to save with new path
        }

        getMarkdown(content -> {
            try {
                Files.writeString(filePath, content, StandardCharsets.UTF_8);
                dirty = false;
                getApp().setSaveHandler(null);  // Disable save button
                executeScript("markSaved()");
                updateTitle();
                log.info("Saved: {}", filePath);
            } catch (IOException e) {
                log.error("Failed to save: {}", filePath, e);
            }
            onComplete.run();
        });
    }

    /**
     * Filter accelerator keys from WebView2.
     * Returns true to ALLOW key through to browser, false to BLOCK.
     */
    private boolean filterAcceleratorKey(int virtualKey, boolean ctrl, boolean shift, boolean alt) {
        // Ctrl+S handled by JS (calls saveRequested), but also block here
        if (ctrl && !shift && !alt && virtualKey == 'S') {
            return false;  // Block - JS handles it via hostObject
        }

        // Block F5 (refresh) - don't want browser refresh
        if (!ctrl && !shift && !alt && virtualKey == 0x74) {
            return false;
        }

        // Allow Ctrl+Z, Ctrl+Y, Ctrl+X, Ctrl+C, Ctrl+V through to editor
        if (ctrl && !shift && !alt) {
            if (virtualKey == 'Z' || virtualKey == 'Y' ||
                virtualKey == 'X' || virtualKey == 'C' || virtualKey == 'V') {
                return true;  // Let editor handle undo/redo/cut/copy/paste
            }
        }

        // Block other accelerators to prevent shell conflicts
        if (ctrl || alt) {
            return false;
        }

        // Allow normal typing
        return true;
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ACTIVE_FOCUS) {
            // Take Save menu ownership (only enable if dirty)
            if (dirty) {
                getApp().setSaveHandler(this::save);
            }
            // Start backup timer
            if (editorReady) {
                scheduleBackup();
            }
        } else if (oldState == FrameState.ACTIVE_FOCUS) {
            // Release Save menu
            getApp().setSaveHandler(null);
            // Backup timer stops naturally (performBackup won't reschedule)
        }
    }

    @Override
    public void prepareForExit(Consumer<Boolean> callback) {
        if (!dirty) {
            callback.accept(true);
            return;
        }

        UnsavedChangesDialog dialog = new UnsavedChangesDialog(
            getShell(),
            getTitle().replace("*", "")
        );

        UnsavedChangesDialog.Result result = dialog.open();

        switch (result) {
            case CANCEL -> callback.accept(false);
            case DISCARD -> {
                close();              // Close immediately — user's decision is final
                callback.accept(true);     // Continue to next frame
            }
            case SAVE -> saveWithCallback(() -> callback.accept(true));
        }
    }

    @Override
    public void handleCloseRequest() {
        if (dirty) {
            MessageBox mb = new MessageBox(getShell(), SWT.ICON_QUESTION | SWT.YES | SWT.NO | SWT.CANCEL);
            mb.setText("Save Changes?");
            mb.setMessage("Save changes to " + getTitle().replace("*", "") + "?");
            int result = mb.open();

            if (result == SWT.CANCEL) {
                return;  // Don't close
            }
            if (result == SWT.YES) {
                // Save first, then close on success
                getMarkdown(content -> {
                    if (filePath == null) {
                        saveAs();
                        if (filePath == null) return;  // User cancelled
                    }
                    try {
                        Files.writeString(filePath, content, StandardCharsets.UTF_8);
                        close();
                    } catch (IOException e) {
                        log.error("Failed to save on close: {}", e.getMessage());
                    }
                });
                return;
            }
            // SWT.NO - fall through to close without saving
        }
        close();
    }

    private void updateTitle() {
        updateTabText();
    }

    private void executeScript(String script) {
        if (webView != null && !webView.isDisposed()) {
            webView.executeScript(script, null);
        }
    }

    /**
     * Escape string for JavaScript single-quoted string literal.
     */
    private String escapeJsString(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    /**
     * Unescape JSON-encoded string result from executeScript.
     * Result comes as "\"content\"" - need to strip quotes and unescape.
     */
    private String unescapeJsResult(String result) {
        if (result == null || result.equals("null")) return "";

        // Strip surrounding quotes if present
        if (result.startsWith("\"") && result.endsWith("\"")) {
            result = result.substring(1, result.length() - 1);
        }

        // Unescape JSON escapes
        return result.replace("\\n", "\n")
                     .replace("\\r", "\r")
                     .replace("\\t", "\t")
                     .replace("\\\"", "\"")
                     .replace("\\\\", "\\");
    }

    public Path getFilePath() {
        return filePath;
    }

    public boolean isDirty() {
        return dirty;
    }

    @Override
    public ObjectNode getPersistenceSuffix() {
        fontSizeCfg = Integer.parseInt(fontSizeCombo.getText());
        return super.getPersistenceSuffix();
    }

    @Override
    public void loadPersistenceSuffix(ObjectNode suffix) {
        super.loadPersistenceSuffix(suffix);
        fontSizeCombo.select(findFontSizeIndex(fontSizeCfg));
        if (editorReady) {
            executeScript("setFontSize(" + fontSizeCfg + ")");
        }
    }

    private int findFontSizeIndex(int size) {
        String[] items = fontSizeCombo.getItems();
        for (int i = 0; i < items.length; i++) {
            if (Integer.parseInt(items[i]) == size) return i;
        }
        return 2;  // Default to 13px (index 2)
    }

    // =========================================================================
    // Backup Feature
    // =========================================================================

    private void createBackupIndicatorImages() {
        int size = 8;

        // Grey circle
        greyCircle = new Image(getDisplay(), size, size);
        GC gc = new GC(greyCircle);
        gc.setAntialias(SWT.ON);
        gc.setBackground(new Color(180, 180, 180));
        gc.fillOval(0, 0, size, size);
        gc.dispose();

        // Red circle
        redCircle = new Image(getDisplay(), size, size);
        gc = new GC(redCircle);
        gc.setAntialias(SWT.ON);
        gc.setBackground(new Color(220, 60, 60));
        gc.fillOval(0, 0, size, size);
        gc.dispose();
    }

    private void scheduleBackup() {
        if (isDisposed()) return;
        getDisplay().timerExec(BACKUP_INTERVAL_MS, this::performBackup);
    }

    private void performBackup() {
        if (isDisposed()) return;
        if (getFrameState() != FrameState.ACTIVE_FOCUS) return;  // Stop, don't reschedule

        getMarkdown(content -> {
            // Skip if content unchanged since last backup
            if (content.equals(lastBackupContent)) {
                if (getFrameState() == FrameState.ACTIVE_FOCUS) {
                    scheduleBackup();
                }
                return;
            }

            // Capture values for async operation
            String name = getBackupName();
            String timestamp = LocalDateTime.now().format(Globals.FILENAME_TIMESTAMP_FORMAT);

            // File I/O on background thread
            CompletableFuture.runAsync(() -> {
                try {
                    Files.createDirectories(BACKUP_DIR);
                    Path backupFile = BACKUP_DIR.resolve(name + "_" + timestamp + ".md");
                    Files.writeString(backupFile, content, StandardCharsets.UTF_8);
                    lastBackupContent = content;
                    log.trace("Backup saved: {}", backupFile);
                } catch (IOException e) {
                    log.warn("Backup failed: {}", e.getMessage());
                }
            }).whenComplete((v, ex) -> {
                if (!isDisposed()) {
                    getDisplay().asyncExec(() -> {
                        blinkBackupIndicator();
                        if (getFrameState() == FrameState.ACTIVE_FOCUS) {
                            scheduleBackup();
                        }
                    });
                }
            });
        });
    }

    private void blinkBackupIndicator() {
        if (backupIndicator == null || backupIndicator.isDisposed()) return;

        backupIndicator.setImage(redCircle);

        getDisplay().timerExec(BACKUP_BLINK_MS, () -> {
            if (!backupIndicator.isDisposed()) {
                backupIndicator.setImage(greyCircle);
            }
        });
    }

    private String getBackupName() {
        if (filePath != null) {
            String name = filePath.getFileName().toString();
            int dot = name.lastIndexOf('.');
            return dot > 0 ? name.substring(0, dot) : name;
        }
        return "Untitled";
    }

    @Override
    public void close() {
        if (greyCircle != null && !greyCircle.isDisposed()) greyCircle.dispose();
        if (redCircle != null && !redCircle.isDisposed()) redCircle.dispose();
        super.close();
    }

    @Override
    protected void setFrameState(FrameState newState) {
        log.trace("frame state: "+this.frameState);
        super.setFrameState(newState);
    }
}
