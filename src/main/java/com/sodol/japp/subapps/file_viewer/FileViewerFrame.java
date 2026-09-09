package com.sodol.japp.subapps.file_viewer;

import com.sodol.japp.renderers.*;
import com.sodol.infra.FileEncodingUtils;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.FrameStateTransition;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.subapps.default_subapp.TOCFrame;
import com.sodol.japp.ui.*;
import com.sodol.japp.ui.FileChangeWatcher;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Desktop;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Multi-instance file viewer frame.
 *
 * Displays file content using appropriate renderer based on file type:
 * - TextRenderer for plain text files
 * - HtmlRenderer for .html/.htm files
 * - MarkdownRenderer for .md files
 * - ImageRenderer for image files
 *
 * Frame ID pattern: FileViewerSubapp:C:/path/to/file.txt
 */
public class FileViewerFrame extends ContentFrame implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private FileViewerFrameSettings settings;
    @DS_ORM
    private Path filePath;

    private Composite headerBar;
    private FileStatusHeader statusHeader;
    private FileChangeWatcher fileWatcher;
    private Control currentRenderer;

    // Header bar components
    private Label iconLabel;
    private Label filenameLabel;
    private Button backButton;
    private Combo viewModeCombo;
    private Button zoomInButton;
    private Button zoomOutButton;
    private Button fitButton;
    private Button actualSizeButton;
    private Button externalButton;
    private Image currentIcon;
    private boolean showingSource;

    // Find bar components
    private Composite findBar;
    private Text findText;
    private Label findStatus;
    private boolean findBarVisible = false;

    public FileViewerFrame(Subapp owner, Path filePath) {
        super(owner);
        this.filePath = filePath;
        updateTabText();
    }

    /**
     * Get the file path this frame is viewing.
     */
    public Path getFilePath() {
        return filePath;
    }

    // =========================================================================
    // ContentFrame Interface
    // =========================================================================

    @Override
    public String getTitle() {
        if (filePath == null) {
            return "(no file)";
        }
        return filePath.getFileName().toString();
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void handleCloseRequest() {
        // Notify subapp before removing
        FileViewerSubapp subapp = (FileViewerSubapp) this.ownerSubapp;
        if (subapp != null) {
            subapp.onFrameClosed(this);
        }
        this.getApp().removeFrame(this);
    }

    @Override
    public void createContent() {
        settings = new FileViewerFrameSettings();
        settings.setInstanceId(filePath.toString());
        //AppSettings2.load(settings);

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        // Create header bar with icon, filename, controls
        createHeaderBar(this);

        // Create status header (timestamp + reload indicator)
        statusHeader = new FileStatusHeader(this);
        statusHeader.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Create find bar (hidden by default)
        createFindBar(this);

        // Create file watcher
        fileWatcher = new FileChangeWatcher(getDisplay(), this::onFileChanged);

        // Configure header controls based on file type
        configureHeaderForFileType();

        renderFile();

        // Start watching and update status
        if (fileWatcher != null && filePath != null) {
            fileWatcher.watchFile(filePath);
        }
        if (statusHeader != null) {
            statusHeader.updateTimestamp(filePath);
        }

        // Restore scroll position after layout
        getDisplay().asyncExec(this::restoreScrollPosition);

        addDisposeListener(e -> {
            if (fileWatcher != null) {
                fileWatcher.dispose();
            }
            disposeIcon();
            log.debug("FileViewerFrame disposed: {}", filePath.getFileName());
        });

        // Ctrl+F key listener (on the frame itself)
        addListener(SWT.KeyDown, e -> {
            if ((e.stateMask & SWT.CTRL) != 0 && e.keyCode == 'f') {
                if (currentRenderer instanceof MarkdownRenderer) {
                    showFindBar();
                    e.doit = false;
                }
            }
        });
    }

    private void createHeaderBar(Composite parent) {
        headerBar = new Composite(parent, SWT.NONE);
        headerBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        GridLayout layout = new GridLayout(9, false);
        layout.marginWidth = 8;
        layout.marginHeight = 4;
        headerBar.setLayout(layout);

        // Icon
        iconLabel = new Label(headerBar, SWT.NONE);
        GridData iconGd = new GridData(SWT.CENTER, SWT.CENTER, false, false);
        iconGd.widthHint = 16;
        iconGd.heightHint = 16;
        iconLabel.setLayoutData(iconGd);

        // Load icon
        String extension = getExtension(filePath);
        if (!extension.isEmpty()) {
            Program program = Program.findProgram(extension);
            if (program != null) {
                var imageData = program.getImageData();
                if (imageData != null) {
                    currentIcon = new Image(parent.getDisplay(), imageData);
                    iconLabel.setImage(currentIcon);
                }
            }
        }

        // Filename
        filenameLabel = new Label(headerBar, SWT.NONE);
        filenameLabel.setText(filePath.getFileName().toString());
        filenameLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Back button - only visible for HTML/Markdown in rendered mode
        backButton = new Button(headerBar, SWT.PUSH);
        backButton.setText("\u2190"); // ← symbol
        backButton.setToolTipText("Go back");
        backButton.addListener(SWT.Selection, e -> onBackClicked());
        setBackButtonVisible(false);

        // View mode combo (Rendered/Source) - only visible for HTML/Markdown
        viewModeCombo = new Combo(headerBar, SWT.DROP_DOWN | SWT.READ_ONLY);
        viewModeCombo.setItems("Rendered", "Source");
        viewModeCombo.select(0);
        viewModeCombo.addListener(SWT.Selection, e -> onViewModeChanged());
        setViewModeComboVisible(false);

        // Zoom controls - only visible for images
        zoomInButton = new Button(headerBar, SWT.PUSH);
        zoomInButton.setText("+");
        zoomInButton.setToolTipText("Zoom in");
        zoomInButton.addListener(SWT.Selection, e -> onZoomIn());

        zoomOutButton = new Button(headerBar, SWT.PUSH);
        zoomOutButton.setText("-");
        zoomOutButton.setToolTipText("Zoom out");
        zoomOutButton.addListener(SWT.Selection, e -> onZoomOut());

        fitButton = new Button(headerBar, SWT.PUSH);
        fitButton.setText("Fit");
        fitButton.setToolTipText("Fit to window");
        fitButton.addListener(SWT.Selection, e -> onFitToWindow());

        actualSizeButton = new Button(headerBar, SWT.PUSH);
        actualSizeButton.setText("100%");
        actualSizeButton.setToolTipText("Actual size");
        actualSizeButton.addListener(SWT.Selection, e -> onActualSize());

        setZoomControlsVisible(false);

        // External button (opens in system app)
        externalButton = new Button(headerBar, SWT.PUSH);
        externalButton.setText("\u2197"); // ↗ symbol
        externalButton.setToolTipText("Open in system application");
        externalButton.addListener(SWT.Selection, e -> openInSystemApp());
    }

    private void createFindBar(Composite parent) {
        findBar = new Composite(parent, SWT.NONE);
        GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        gd.exclude = true;  // Hidden by default
        findBar.setLayoutData(gd);
        findBar.setVisible(false);

        GridLayout layout = new GridLayout(5, false);
        layout.marginWidth = 8;
        layout.marginHeight = 4;
        findBar.setLayout(layout);

        // Find label
        Label findLabel = new Label(findBar, SWT.NONE);
        findLabel.setText("Find:");

        // Find text field
        findText = new Text(findBar, SWT.BORDER | SWT.SINGLE);
        findText.setLayoutData(new GridData(200, SWT.DEFAULT));

        // Next button
        Button nextBtn = new Button(findBar, SWT.PUSH);
        nextBtn.setText("\u25BC"); // ▼ down arrow
        nextBtn.setToolTipText("Find next (F3)");
        nextBtn.addListener(SWT.Selection, e -> findNext());

        // Previous button
        Button prevBtn = new Button(findBar, SWT.PUSH);
        prevBtn.setText("\u25B2"); // ▲ up arrow
        prevBtn.setToolTipText("Find previous (Shift+F3)");
        prevBtn.addListener(SWT.Selection, e -> findPrevious());

        // Status label
        findStatus = new Label(findBar, SWT.NONE);
        findStatus.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Key handlers on find text
        findText.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.ESC) {
                hideFindBar();
                e.doit = false;
            } else if (e.keyCode == SWT.CR || e.keyCode == SWT.KEYPAD_CR) {
                if ((e.stateMask & SWT.SHIFT) != 0) {
                    findPrevious();
                } else {
                    findNext();
                }
                e.doit = false;
            }
        });

        // F3 in find text
        findText.addListener(SWT.KeyDown, e -> {
            if (e.keyCode == SWT.F3) {
                if ((e.stateMask & SWT.SHIFT) != 0) {
                    findPrevious();
                } else {
                    findNext();
                }
                e.doit = false;
            }
        });
    }

    private void showFindBar() {
        if (findBar == null || findBar.isDisposed()) return;
        if (findBarVisible) {
            findText.setFocus();
            findText.selectAll();
            return;
        }

        findBarVisible = true;
        GridData gd = (GridData) findBar.getLayoutData();
        gd.exclude = false;
        findBar.setVisible(true);
        layout(true);
        findText.setFocus();
        findText.selectAll();
    }

    private void hideFindBar() {
        if (findBar == null || findBar.isDisposed() || !findBarVisible) return;

        findBarVisible = false;
        GridData gd = (GridData) findBar.getLayoutData();
        gd.exclude = true;
        findBar.setVisible(false);
        layout(true);

        // Clear selection in renderer
        if (currentRenderer instanceof MarkdownRenderer mr && !mr.isDisposed()) {
            mr.clearSelection();
        }
    }

    private void findNext() {
        if (currentRenderer instanceof MarkdownRenderer mr && !mr.isDisposed()) {
            String text = findText.getText();
            if (text.isEmpty()) {
                findStatus.setText("");
                return;
            }
            mr.find(text, false, false, found -> {
                if (!findStatus.isDisposed()) {
                    findStatus.setText(found ? "" : "Not found");
                }
            });
        }
    }

    private void findPrevious() {
        if (currentRenderer instanceof MarkdownRenderer mr && !mr.isDisposed()) {
            String text = findText.getText();
            if (text.isEmpty()) {
                findStatus.setText("");
                return;
            }
            mr.find(text, false, true, found -> {
                if (!findStatus.isDisposed()) {
                    findStatus.setText(found ? "" : "Not found");
                }
            });
        }
    }

    private void configureHeaderForFileType() {
        String extension = getExtension(filePath);

        if (isImage(extension)) {
            // Images: show zoom controls, hide view mode/back
            setViewModeComboVisible(false);
            setBackButtonVisible(false);
            setZoomControlsVisible(true);
            showingSource = false;
        } else if (hasRenderedView(extension)) {
            // HTML/Markdown: show view mode combo, hide zoom
            setViewModeComboVisible(true);
            setZoomControlsVisible(false);

            // Restore view mode from settings
            showingSource = settings.isShowingSource();
            viewModeCombo.select(showingSource ? 1 : 0);

            // Back button only visible in rendered mode
            setBackButtonVisible(!showingSource);
        } else {
            // Plain text: hide all special controls
            setViewModeComboVisible(false);
            setBackButtonVisible(false);
            setZoomControlsVisible(false);
            showingSource = false;
        }
    }

    private boolean hasRenderedView(String extension) {
        return isHtml(extension) || isMarkdown(extension);
    }

    // =========================================================================
    // Header Bar Controls
    // =========================================================================

    private void setBackButtonVisible(boolean visible) {
        GridData gd = (GridData) backButton.getLayoutData();
        if (gd == null) {
            gd = new GridData(SWT.CENTER, SWT.CENTER, false, false);
            backButton.setLayoutData(gd);
        }
        gd.exclude = !visible;
        backButton.setVisible(visible);
        headerBar.layout(true);
    }

    private void setViewModeComboVisible(boolean visible) {
        GridData gd = (GridData) viewModeCombo.getLayoutData();
        if (gd == null) {
            gd = new GridData(SWT.CENTER, SWT.CENTER, false, false);
            viewModeCombo.setLayoutData(gd);
        }
        gd.exclude = !visible;
        viewModeCombo.setVisible(visible);
        headerBar.layout(true);
    }

    private void setZoomControlsVisible(boolean visible) {
        for (Button btn : new Button[]{zoomInButton, zoomOutButton, fitButton, actualSizeButton}) {
            GridData gd = (GridData) btn.getLayoutData();
            if (gd == null) {
                gd = new GridData(SWT.CENTER, SWT.CENTER, false, false);
                btn.setLayoutData(gd);
            }
            gd.exclude = !visible;
            btn.setVisible(visible);
        }
        headerBar.layout(true);
    }

    private void onBackClicked() {
        if (currentRenderer instanceof HtmlRenderer hr && !hr.isDisposed()) {
            hr.back();
        } else if (currentRenderer instanceof MarkdownRenderer mr && !mr.isDisposed()) {
            mr.back();
        }
    }

    private void onViewModeChanged() {
        showingSource = viewModeCombo.getSelectionIndex() == 1;

        // Back button only visible in rendered mode
        setBackButtonVisible(!showingSource);

        // Save view mode
        settings.setShowingSource(showingSource);

        // Re-render with new mode
        disposeCurrentRenderer();
        renderFile();
    }

    private void onZoomIn() {
        if (currentRenderer instanceof ImageRenderer ir && !ir.isDisposed()) {
            ir.zoomIn();
            saveZoomLevel();
        }
    }

    private void onZoomOut() {
        if (currentRenderer instanceof ImageRenderer ir && !ir.isDisposed()) {
            ir.zoomOut();
            saveZoomLevel();
        }
    }

    private void onFitToWindow() {
        if (currentRenderer instanceof ImageRenderer ir && !ir.isDisposed()) {
            ir.fitToWindow();
            saveZoomLevel();
        }
    }

    private void onActualSize() {
        if (currentRenderer instanceof ImageRenderer ir && !ir.isDisposed()) {
            ir.actualSize();
            saveZoomLevel();
        }
    }

    private void saveZoomLevel() {
        if (currentRenderer instanceof ImageRenderer ir && !ir.isDisposed()) {
            settings.setImageZoomMode(String.valueOf(ir.getZoom()));
        }
    }

    private void openInSystemApp() {
        if (filePath == null || !Files.exists(filePath)) {
            return;
        }

        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(filePath.toFile());
                log.debug("Opened in system app: {}", filePath);
            }
        } catch (IOException e) {
            log.error("Failed to open file in system app: {}", e.getMessage());
        }
    }

    private void disposeIcon() {
        if (currentIcon != null && !currentIcon.isDisposed()) {
            currentIcon.dispose();
            currentIcon = null;
        }
    }

    private void disposeCurrentRenderer() {
        if (currentRenderer != null && !currentRenderer.isDisposed()) {
            currentRenderer.dispose();
            currentRenderer = null;
        }
    }

    // =========================================================================
    // File Rendering
    // =========================================================================

    /**
     * Render the file using the appropriate renderer.
     * Respects showingSource flag for HTML/Markdown files.
     */
    private void renderFile() {
        if (!Files.exists(filePath)) {
            showError("File not found: " + filePath);
            return;
        }

        String extension = getExtension(filePath);

        if (isImage(extension)) {
            showImageContent();
        } else if (!showingSource && isHtml(extension)) {
            showHtmlContent();
        } else if (!showingSource && isMarkdown(extension)) {
            showMarkdownContent();
        } else if (isJava(extension)) {
            showJavaContent();
        } else {
            // Plain text or source view of HTML/Markdown
            showTextContent();
        }
    }

    private void showTextContent() {
        try {
            String content = FileEncodingUtils.readWithDetection(filePath);
            TextRenderer tr = new TextRenderer(this, this.getApp());
            tr.setText(content);
            tr.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
            currentRenderer = tr;
            layout(true);
            log.trace("Showing text: {}", filePath.getFileName());
        } catch (IOException e) {
            showError("Cannot read file: " + e.getMessage());
        }
    }

    private void showJavaContent() {
        try {
            String content = FileEncodingUtils.readWithDetection(filePath);
            JavaRenderer jr = new JavaRenderer(this, this.getApp());
            jr.setText(content);
            jr.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
            currentRenderer = jr;
            layout(true);
            log.trace("Showing Java: {}", filePath.getFileName());
        } catch (IOException e) {
            showError("Cannot read file: " + e.getMessage());
        }
    }

    private void showHtmlContent() {
        try {
            HtmlRenderer hr = new HtmlRenderer(this, filePath);
            hr.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
            currentRenderer = hr;
            layout(true);
            log.trace("Showing HTML: {}", filePath.getFileName());
        } catch (Exception e) {
            log.error("Failed to show HTML: {}", filePath.getFileName(), e);
            showError("Cannot display file: " + e.getMessage());
        }
    }

    private void showMarkdownContent() {
        try {
            Path webView2DataPath = getApp().getWorkingDirectory().resolve("data_runtime/webview2_userdata");
            MarkdownRenderer mr = new MarkdownRenderer(this, filePath, webView2DataPath);
            mr.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

            // Set up Ctrl+Click sync to TOC
            mr.setHeadingSyncListener(headingId -> {
                TOCFrame tocFrame = this.getApp().getdefaultSubapp().getTocFrame();
                tocFrame.selectHeading(headingId);
            });

            // Enable Ctrl+F find bar
            mr.setOnCtrlF(this::showFindBar);

            currentRenderer = mr;
            layout(true);
            log.trace("Showing Markdown: {}", filePath.getFileName());
        } catch (Exception e) {
            log.error("Failed to show markdown: {}", filePath.getFileName(), e);
            showError("Cannot display file: " + e.getMessage());
        }
    }

    private void showImageContent() {
        try {
            ImageRenderer ir = new ImageRenderer(this, filePath);
            ir.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
            currentRenderer = ir;

            // Restore zoom level
            String zoomMode = settings.getImageZoomMode();
            if ("FIT".equals(zoomMode)) {
                ir.fitToWindow();
            } else {
                try {
                    int zoom = Integer.parseInt(zoomMode);
                    ir.setZoom(zoom);
                } catch (NumberFormatException e) {
                    ir.fitToWindow();  // Default to fit
                }
            }

            layout(true);
            log.trace("Showing image: {}", filePath.getFileName());
        } catch (Exception e) {
            log.error("Failed to show image: {}", filePath.getFileName(), e);
            showError("Cannot display file: " + e.getMessage());
        }
    }

    private void showError(String message) {
        Label label = new Label(this, SWT.CENTER);
        label.setText(message);
        label.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, true));
        currentRenderer = label;
        layout(true);
    }

    // =========================================================================
    // File Type Detection
    // =========================================================================

    private String getExtension(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot).toLowerCase() : "";
    }

    private boolean isImage(String ext) {
        return ext.equals(".png") || ext.equals(".jpg") || ext.equals(".jpeg") ||
               ext.equals(".gif") || ext.equals(".bmp") || ext.equals(".ico") ||
               ext.equals(".webp");
    }

    private boolean isHtml(String ext) {
        return ext.equals(".html") || ext.equals(".htm");
    }

    private boolean isMarkdown(String ext) {
        return ext.equals(".md");
    }

    private boolean isJava(String ext) {
        return ext.equals(".java");
    }

    // =========================================================================
    // State Persistence
    // =========================================================================

    private void saveScrollPosition() {
        // Persistence removed - no-op
    }

    private void restoreScrollPosition() {
        // Persistence removed - no-op
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        if (t.becameVisible()) {
            log.trace("FileViewerFrame became visible: {}", filePath.getFileName());
            if (fileWatcher != null) {
                fileWatcher.start();
                fileWatcher.checkNow();  // Check immediately on activation
            }

            // Push TOC to TOCFrame
            TOCFrame tocFrame = this.getApp().getdefaultSubapp().getTocFrame();
            if (currentRenderer instanceof MarkdownRenderer mr && !mr.isDisposed()) {
                tocFrame.showTOC(mr.getHeadings(), this);
            } else {
                tocFrame.clearTOC();
            }
        }

        if (t.becameHidden()) {
            saveScrollPosition();
            if (fileWatcher != null) {
                fileWatcher.stop();
            }
            log.trace("FileViewerFrame became hidden: {}", filePath.getFileName());
        }
    }

    /**
     * Called when file change is detected by FileChangeWatcher.
     */
    private void onFileChanged() {
        if (isDisposed()) return;
        log.info("File changed, reloading: {}", filePath.getFileName());

        // Save scroll position before reload (async for MarkdownRenderer)
        if (currentRenderer instanceof MarkdownRenderer mr && !mr.isDisposed()) {
            mr.getScrollPosition(savedScroll -> {
                Display display = Display.getCurrent();
                if (display != null && !display.isDisposed()) {
                    display.asyncExec(() -> reloadWithScroll(savedScroll));
                }
            });
        } else {
            int savedScroll = 0;
            if (currentRenderer instanceof TextRenderer tr && !tr.isDisposed()) {
                savedScroll = tr.getScrollPosition();
            } else if (currentRenderer instanceof HtmlRenderer hr && !hr.isDisposed()) {
                savedScroll = hr.getScrollPosition();
            }
            reloadWithScroll(savedScroll);
        }
    }

    /**
     * Performs the actual reload and restores scroll position.
     */
    private void reloadWithScroll(int scrollToRestore) {
        if (isDisposed()) {
            log.debug("reloadWithScroll: frame disposed, skipping reload");
            return;
        }

        disposeCurrentRenderer();

        try {
            renderFile();
        } catch (Exception e) {
            log.error("reloadWithScroll: renderFile failed for {}", filePath.getFileName(), e);
            showError("Reload failed: " + e.getMessage());
        }

        // Restore scroll position after reload
        if (scrollToRestore > 0) {
            if (currentRenderer instanceof MarkdownRenderer mr && !mr.isDisposed()) {
                // MarkdownRenderer loads async via WebView2 — defer scroll to navigation complete
                mr.setScrollPositionOnLoad(scrollToRestore);
            } else {
                Display display = Display.getCurrent();
                if (display != null && !display.isDisposed()) {
                    display.asyncExec(() -> {
                        if (isDisposed()) return;
                        if (currentRenderer instanceof TextRenderer tr && !tr.isDisposed()) {
                            int maxLine = Math.max(0, tr.getLineCount() - 1);
                            tr.setScrollPosition(Math.min(scrollToRestore, maxLine));
                        } else if (currentRenderer instanceof HtmlRenderer hr && !hr.isDisposed()) {
                            hr.setScrollPosition(scrollToRestore);
                        }
                    });
                }
            }
        }

        if (statusHeader != null && !statusHeader.isDisposed()) {
            statusHeader.updateTimestamp(filePath);
            statusHeader.flashReloadIndicator();
        }
    }

    @Override
    public void onAppConfigChanged() {
        Font font = getApp().createFont();
        if (font == null || font.isDisposed()) {
            return;
        }
        if (currentRenderer instanceof TextRenderer tr && !tr.isDisposed()) {
            tr.setFont(font);
        }
    }

    /** Reveal a 1-based source line, switching rendered HTML/Markdown to source when needed. */
    public void goToLine(int line) {
        if (line < 1 || isDisposed()) return;
        if (hasRenderedView(getExtension(filePath)) && !showingSource) {
            viewModeCombo.select(1);
            onViewModeChanged();
        }
        // Opening/activating a frame lays out its renderer before the queued reveal.
        getDisplay().asyncExec(() -> {
            if (!isDisposed() && currentRenderer instanceof TextRenderer text && !text.isDisposed()) {
                text.showLine(line);
            }
        });
    }

    /** Called by TOCFrame when a heading is clicked. */
    public void scrollToHeading(String headingId) {
        if (currentRenderer instanceof MarkdownRenderer mr && !mr.isDisposed()) {
            mr.scrollToHeading(headingId);
            log.trace("Scrolled to heading: {}", headingId);
        }
    }
}
