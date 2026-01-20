package com.sodol.dscw.subapps.md_editor;

import com.sodol.dscw.ContentFrame;
import com.sodol.dscw.FrameId;
import com.sodol.dscw.FrameState;
import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.AppSettings2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.browser.ProgressEvent;
import org.eclipse.swt.browser.ProgressListener;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Markdown Editor frame using Toast UI Editor in SWT Browser (WebView2/Edge).
 *
 * Rich text/markdown editing for .md files. Uses self-hosted Toast UI Editor 3.x.
 * Managed by MD_EditorSubapp for multi-instance support.
 *
 * Supports dual editing modes: Markdown source view and WYSIWYG view.
 */
public class MD_EditorFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final MD_EditorSubapp subapp;
    private Path filePath;  // null for new unsaved documents
    private String newDocumentId;  // ID suffix for new documents

    private Browser browser;
    private Label titleLabel;
    private boolean editorReady = false;
    private boolean dirty = false;
    private String pendingContent;  // content to load when editor becomes ready

    // UI state
    private String currentPreviewStyle = "vertical";  // "vertical" or "tab"
    private Combo previewStyleCombo;
    private Button spellCheckButton;
    private Button readOnlyButton;
    private boolean spellCheckEnabled = true;
    private boolean readOnly = false;

    // Font size
    private static final int[] FONT_SIZES = {10, 12, 13, 14, 16, 18, 20, 24};
    private MD_EditorFrameSettings settings;
    private Combo fontSizeCombo;

    /**
     * Create a new MD_EditorFrame.
     *
     * @param subapp Owner subapp
     * @param filePath Path to file, or null for new untitled document
     */
    public MD_EditorFrame(MD_EditorSubapp subapp, Path filePath) {
        super(subapp);
        this.subapp = subapp;
        this.filePath = filePath;
    }

    // =========================================================================
    // ContentFrame implementation
    // =========================================================================

    @Override
    public FrameId getId() {
        String suffix;
        if (filePath != null) {
            suffix = filePath.toString();
        } else {
            suffix = "new:" + (newDocumentId != null ? newDocumentId : "0");
        }
        return FrameId.of(MD_EditorSubapp.class, MD_EditorFrame.class, suffix);
    }

    @Override
    public String getTitle() {
        String name;
        if (filePath != null) {
            name = filePath.getFileName().toString();
        } else {
            name = "Untitled.md";
        }
        return dirty ? "*" + name : name;
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        log.info("Creating Markdown Editor: {}", getId());

        // Load per-instance settings
        settings = new MD_EditorFrameSettings();
        settings.setInstanceId(getId().toString());
        AppSettings2.load(settings);

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        // Title/path label
        titleLabel = new Label(this, SWT.NONE);
        titleLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        updateTitleLabel();

        // Toolbar row
        Composite toolbarRow = new Composite(this, SWT.NONE);
        GridLayout toolbarLayout = new GridLayout(7, false);
        toolbarLayout.marginWidth = 5;
        toolbarLayout.marginHeight = 2;
        toolbarRow.setLayout(toolbarLayout);
        toolbarRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Preview style label and combo
        Label previewLabel = new Label(toolbarRow, SWT.NONE);
        previewLabel.setText("Preview:");

        previewStyleCombo = new Combo(toolbarRow, SWT.DROP_DOWN | SWT.READ_ONLY);
        previewStyleCombo.setItems("Split View", "Tabs Only");
        previewStyleCombo.select(0);
        previewStyleCombo.addListener(SWT.Selection, e -> onPreviewStyleChanged());

        // Spell check checkbox
        spellCheckButton = new Button(toolbarRow, SWT.CHECK);
        spellCheckButton.setText("Spell Check");
        spellCheckButton.setSelection(true);
        spellCheckButton.addListener(SWT.Selection, e -> onSpellCheckChanged());

        // Read-only toggle
        readOnlyButton = new Button(toolbarRow, SWT.CHECK);
        readOnlyButton.setText("Read-Only");
        readOnlyButton.setSelection(false);
        readOnlyButton.addListener(SWT.Selection, e -> onReadOnlyChanged());

        // Font size label and combo
        Label fontSizeLabel = new Label(toolbarRow, SWT.NONE);
        fontSizeLabel.setText("Font:");

        fontSizeCombo = new Combo(toolbarRow, SWT.DROP_DOWN | SWT.READ_ONLY);
        String[] fontSizeItems = Arrays.stream(FONT_SIZES).mapToObj(String::valueOf).toArray(String[]::new);
        fontSizeCombo.setItems(fontSizeItems);
        // Select saved font size, default to index 3 (14px)
        int savedSize = settings.getFontSize();
        int fontSizeIndex = Arrays.binarySearch(FONT_SIZES, savedSize);
        fontSizeCombo.select(fontSizeIndex >= 0 ? fontSizeIndex : 3);
        fontSizeCombo.addListener(SWT.Selection, e -> onFontSizeChanged());

        // Save button
        Button saveBtn = new Button(toolbarRow, SWT.PUSH);
        saveBtn.setText("Save");
        saveBtn.addListener(SWT.Selection, e -> save());

        // Browser
        try {
            browser = new Browser(this, SWT.EDGE);
            browser.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        } catch (org.eclipse.swt.SWTError e) {
            log.error("Failed to create WebView2 browser: {}", e.getMessage());
            throw e;
        }

        // Register JavaScript -> Java callbacks
        registerCallbacks();

        // Load editor.html
        Path workingDirectory = getApp().getWorkingDirectory();
        Path editorPath = workingDirectory.resolve("data/toastui/editor.html");
        String editorUrl = editorPath.toUri().toString();
        log.info("Loading Toast UI Editor from: {}", editorUrl);

        browser.addProgressListener(new ProgressListener() {
            @Override
            public void changed(ProgressEvent event) {}

            @Override
            public void completed(ProgressEvent event) {
                log.debug("Page load completed");
                try {
                    // Check if JS editor is ready
                    Object isReady = browser.evaluate("return typeof editorReady !== 'undefined' && editorReady;");
                    log.debug("JS editorReady={}, Java editorReady={}", isReady, editorReady);

                    // Check for initialization error
                    Object lastError = browser.evaluate(
                        "try { return window._initError || 'none'; } catch(e) { return e.message; }");
                    if (lastError != null && !"none".equals(lastError.toString())) {
                        log.error("Toast UI Editor init error: {}", lastError);
                    }

                    // Fallback: if JS is ready but callback didn't fire, initialize manually
                    if (Boolean.TRUE.equals(isReady) && !editorReady) {
                        log.info("JS editor ready but callback missed - initializing manually");
                        editorReady = true;
                        if (pendingContent != null) {
                            // Recreate editor with initialValue to avoid undo pollution
                            final String content = pendingContent;
                            pendingContent = null;
                            String escaped = escapeJs(content);
                            browser.evaluate(
                                "editor.destroy(); editor = null; " +
                                "document.querySelector('#editor').innerHTML = ''; " +
                                "createEditor('" + escaped + "');"
                            );
                        }
                    }
                } catch (Exception e) {
                    log.error("Page load check failed: {}", e.getMessage());
                }
            }
        });

        browser.setUrl(editorUrl);

        // If we have a file path, queue content to load when editor is ready
        if (filePath != null && Files.exists(filePath)) {
            try {
                pendingContent = Files.readString(filePath, StandardCharsets.UTF_8);
                log.debug("Queued content from: {} ({} bytes)", filePath, pendingContent.length());
            } catch (IOException e) {
                log.error("Failed to read file: {}", filePath, e);
            }
        }
    }

    private void updateTitleLabel() {
        if (titleLabel == null || titleLabel.isDisposed()) return;
        String text;
        if (filePath == null) {
            text = "Untitled.md" + (dirty ? " *" : "");
        } else {
            text = filePath.toString() + (dirty ? " *" : "");
        }
        titleLabel.setText(text);
    }

    // =========================================================================
    // Frame State (controls shared menu items)
    // =========================================================================

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        super.onFrameStateChanged(oldState, newState);

        if (newState == FrameState.ROUTED_VISIBLE) {
            // Gaining focus — take control of Save menu
            getApp().getMenu().setSaveHandler(this::save);
            getApp().getMenu().setSaveAsHandler(this::saveAs);
        } else if (oldState == FrameState.ROUTED_VISIBLE) {
            // Losing focus — release control
            getApp().getMenu().setSaveHandler(null);
            getApp().getMenu().setSaveAsHandler(null);
        }
    }

    // =========================================================================
    // Close Handling
    // =========================================================================

    @Override
    public boolean canClose() {
        return promptSaveIfDirty();
    }

    @Override
    public void handleCloseRequest() {
        subapp.onFrameClosed(this);
        dispose();
    }

    /**
     * Check if there are unsaved changes and prompt user.
     * @return true if close should proceed, false if cancelled
     */
    private boolean promptSaveIfDirty() {
        if (!dirty) return true;

        String filename = filePath != null ? filePath.getFileName().toString() : "Untitled.md";
        MessageBox box = new MessageBox(getShell(),
            SWT.ICON_QUESTION | SWT.YES | SWT.NO | SWT.CANCEL);
        box.setText("Save Changes");
        box.setMessage("Save changes to \"" + filename + "\"?");

        int result = box.open();
        if (result == SWT.YES) {
            save();
            return !dirty;  // proceed only if save succeeded
        } else if (result == SWT.NO) {
            return true;  // discard changes, proceed
        } else {
            return false;  // cancel
        }
    }

    // =========================================================================
    // File Operations
    // =========================================================================

    /**
     * Save to current path, or prompt if new.
     */
    public void save() {
        if (filePath == null) {
            saveAs();
            return;
        }
        saveToPath(filePath);
    }

    /**
     * Prompt for path and save.
     */
    public void saveAs() {
        FileDialog dialog = new FileDialog(getShell(), SWT.SAVE);
        dialog.setText("Save Markdown File");
        dialog.setFilterExtensions(new String[]{"*.md", "*.markdown", "*.*"});
        dialog.setFilterNames(new String[]{"Markdown Files (*.md)", "Markdown Files (*.markdown)", "All Files (*.*)"});
        dialog.setOverwrite(true);

        if (filePath != null) {
            dialog.setFilterPath(filePath.getParent().toString());
            dialog.setFileName(filePath.getFileName().toString());
        } else {
            dialog.setFileName("Untitled.md");
        }

        String selected = dialog.open();
        if (selected == null) return;  // cancelled

        Path newPath = Path.of(selected);
        saveToPath(newPath);
    }

    private void saveToPath(Path path) {
        if (!editorReady) {
            showError("Editor not ready");
            return;
        }

        String content = getMarkdown();
        try {
            Files.writeString(path, content, StandardCharsets.UTF_8);
            log.debug("Saved file: {} ({} bytes)", path, content.length());

            Path oldPath = filePath;
            boolean pathChanged = (filePath == null || !filePath.equals(path));

            filePath = path;
            dirty = false;
            clearDirtyFlag();

            // Notify subapp if path changed
            if (pathChanged) {
                subapp.onFramePathChanged(this, oldPath, path);
                log.info("Path changed: {} -> {}", oldPath, path);
            }

            updateTitleLabel();
            updateTabText();
        } catch (IOException e) {
            log.error("Failed to save file: {}", path, e);
            showError("Failed to save file: " + e.getMessage());
        }
    }

    // =========================================================================
    // Toast UI Editor Integration
    // =========================================================================

    private void registerCallbacks() {
        // Called when Toast UI Editor is fully initialized
        new BrowserFunction(browser, "onEditorReady") {
            @Override
            public Object function(Object[] arguments) {
                log.debug("Toast UI Editor ready");
                editorReady = true;

                // Load pending content if any - recreate editor with initialValue to avoid undo pollution
                if (pendingContent != null) {
                    final String content = pendingContent;
                    pendingContent = null;
                    // Defer to avoid re-entrancy issues with browser.evaluate inside BrowserFunction
                    browser.getDisplay().asyncExec(() -> {
                        if (browser.isDisposed()) return;
                        String escaped = escapeJs(content);
                        browser.evaluate(
                            "editor.destroy(); editor = null; " +
                            "document.querySelector('#editor').innerHTML = ''; " +
                            "createEditor('" + escaped + "');"
                        );
                        // Apply saved font size after editor recreation
                        applyInitialFontSize();
                    });
                } else {
                    // No pending content, apply font size immediately
                    browser.getDisplay().asyncExec(() -> applyInitialFontSize());
                }
                return null;
            }
        };

        // Called on content change
        new BrowserFunction(browser, "onContentChanged") {
            @Override
            public Object function(Object[] arguments) {
                log.trace("Content changed");
                dirty = true;
                browser.getDisplay().asyncExec(() -> {
                    updateTitleLabel();
                    updateTabText();
                });
                return null;
            }
        };
    }

    /**
     * Get current Markdown content from Toast UI Editor.
     */
    public String getMarkdown() {
        if (!editorReady || browser == null || browser.isDisposed()) {
            return "";
        }
        try {
            Object result = browser.evaluate("return getMarkdown();");
            return result != null ? result.toString() : "";
        } catch (Exception e) {
            log.error("Failed to get markdown: {}", e.getMessage());
            return "";
        }
    }

    /**
     * Set Markdown content in Toast UI Editor.
     */
    public void setMarkdown(String md) {
        if (!editorReady || browser == null || browser.isDisposed()) {
            log.warn("Cannot set content - editor not ready");
            return;
        }
        try {
            String escaped = escapeJs(md);
            browser.evaluate("setMarkdown('" + escaped + "');");
        } catch (Exception e) {
            log.error("Failed to set markdown: {}", e.getMessage());
        }
    }

    /**
     * Handle preview style combo selection change.
     */
    private void onPreviewStyleChanged() {
        int index = previewStyleCombo.getSelectionIndex();
        String newStyle = (index == 0) ? "vertical" : "tab";
        setPreviewStyle(newStyle);
    }

    /**
     * Set preview style.
     * @param style "vertical" (split) or "tab" (hidden preview)
     */
    public void setPreviewStyle(String style) {
        if (!editorReady || browser == null || browser.isDisposed()) {
            log.warn("Cannot set preview style - editor not ready");
            return;
        }
        if (!"vertical".equals(style) && !"tab".equals(style)) {
            log.warn("Invalid preview style: {}", style);
            return;
        }
        try {
            browser.evaluate("setPreviewStyle('" + style + "');");
            currentPreviewStyle = style;
            log.debug("Preview style changed to: {}", style);
        } catch (Exception e) {
            log.error("Failed to set preview style: {}", e.getMessage());
        }
    }

    /**
     * Handle spell check checkbox change.
     */
    private void onSpellCheckChanged() {
        spellCheckEnabled = spellCheckButton.getSelection();
        setSpellCheck(spellCheckEnabled);
    }

    /**
     * Set browser spell check enabled/disabled.
     */
    public void setSpellCheck(boolean enabled) {
        if (!editorReady || browser == null || browser.isDisposed()) {
            log.warn("Cannot set spell check - editor not ready");
            return;
        }
        try {
            browser.evaluate("setSpellCheck(" + enabled + ");");
            spellCheckEnabled = enabled;
            log.debug("Spell check changed to: {}", enabled);
        } catch (Exception e) {
            log.error("Failed to set spell check: {}", e.getMessage());
        }
    }

    /**
     * Handle read-only toggle button click.
     */
    private void onReadOnlyChanged() {
        readOnly = readOnlyButton.getSelection();
        setReadOnly(readOnly);
    }

    /**
     * Set read-only mode (switches between Editor and Viewer).
     */
    public void setReadOnly(boolean readonly) {
        if (!editorReady || browser == null || browser.isDisposed()) {
            log.warn("Cannot set read-only - editor not ready");
            return;
        }
        try {
            browser.evaluate("setReadOnly(" + readonly + ");");
            this.readOnly = readonly;
            log.debug("Read-only mode changed to: {}", readonly);
        } catch (Exception e) {
            log.error("Failed to set read-only mode: {}", e.getMessage());
        }
    }

    /**
     * Handle font size combo selection change.
     */
    private void onFontSizeChanged() {
        int size = FONT_SIZES[fontSizeCombo.getSelectionIndex()];
        setEditorFontSize(size);
    }

    /**
     * Set editor font size in pixels.
     */
    public void setEditorFontSize(int sizePx) {
        if (!editorReady || browser == null || browser.isDisposed()) {
            log.warn("Cannot set font size - editor not ready");
            return;
        }
        try {
            browser.evaluate("setFontSize(" + sizePx + ");");
            log.debug("Font size changed to: {}px", sizePx);
        } catch (Exception e) {
            log.error("Failed to set font size: {}", e.getMessage());
        }
    }

    /**
     * Apply the saved font size from settings when editor becomes ready.
     */
    private void applyInitialFontSize() {
        if (browser == null || browser.isDisposed()) return;
        int savedSize = settings.getFontSize();
        try {
            browser.evaluate("setFontSize(" + savedSize + ");");
            log.debug("Applied initial font size: {}px", savedSize);
        } catch (Exception e) {
            log.error("Failed to apply initial font size: {}", e.getMessage());
        }
    }

    private void clearDirtyFlag() {
        dirty = false;
        if (!editorReady || browser == null || browser.isDisposed()) return;
        try {
            browser.evaluate("clearDirty();");
        } catch (Exception e) {
            log.error("Failed to clear dirty flag: {}", e.getMessage());
        }
    }

    // =========================================================================
    // Settings Persistence
    // =========================================================================

    @Override
    public void saveInnerUISettings() {
        if (settings != null && fontSizeCombo != null && !fontSizeCombo.isDisposed()) {
            int selectedSize = FONT_SIZES[fontSizeCombo.getSelectionIndex()];
            settings.setFontSize(selectedSize);
            AppSettings2.save(settings);
            log.debug("Saved font size setting: {}px", selectedSize);
        }
    }

    // =========================================================================
    // Accessors
    // =========================================================================

    public Path getFilePath() {
        return filePath;
    }

    public void setNewDocumentId(String id) {
        this.newDocumentId = id;
    }

    public boolean isDirty() {
        return dirty;
    }

    // =========================================================================
    // Utilities
    // =========================================================================

    private String escapeJs(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }

    private void showError(String message) {
        MessageBox box = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
        box.setText("Error");
        box.setMessage(message);
        box.open();
    }
}
