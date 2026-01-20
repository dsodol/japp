package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.FileSelectionListener;
import com.sodol.dscw.FrameId;
import com.sodol.dscw.FrameState;
import com.sodol.dscw.Globals;
import com.sodol.dscw.PanelName;
import com.sodol.dscw.SingletonFrame;
import com.sodol.dscw.Subapp;
import com.sodol.dscw.renderers.HtmlRenderer;
import com.sodol.dscw.renderers.JavaRenderer;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.renderers.ImageRenderer;
import com.sodol.dscw.renderers.MarkdownRenderer;
import com.sodol.dscw.renderers.TextRenderer;
import com.sodol.dscw.ui.FileChangeWatcher;
import com.sodol.dscw.ui.FileStatusHeader;
// FrameInstanceSettings removed
import com.sodol.infra.FileEncodingUtils;
import org.eclipse.swt.SWT;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Quick View content frame for file preview.
 *
 * Single-instance frame that provides instant preview of files.
 * Reactive - updates automatically when files are selected in FileBrowser2.
 *
 * Features:
 * - Header bar with file icon, filename, and external open button
 * - Text display with line numbers (via TextRenderer)
 * - Empty states for no selection, unreadable files, etc.
 */
public class QuickViewFrame extends SingletonFrame implements FileSelectionListener {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // UI components
    private Composite headerBar;
    private FileStatusHeader statusHeader;
    private Label iconLabel;
    private Label filenameLabel;
    private Button backButton;
    private Combo viewModeCombo;
    private Button externalButton;
    private Composite contentArea;
    private TextRenderer textRenderer;
    private JavaRenderer javaRenderer;
    private HtmlRenderer htmlRenderer;
    private MarkdownRenderer markdownRenderer;
    private ImageRenderer imageRenderer;
    private Label emptyStateLabel;

    // File watching
    private FileChangeWatcher fileWatcher;

    // Zoom controls (for images)
    private Button zoomInButton;
    private Button zoomOutButton;
    private Button fitButton;
    private Button actualSizeButton;

    // State
    private Path currentFile;
    private Image currentIcon;
    private boolean showingSource;  // true = source view, false = rendered view
    private QuickViewFrameSettings settings;

    public QuickViewFrame(Subapp owner) {
        super(owner);
    }

    @Override
    public FrameId getId() {
        return FrameId.of(DefaultSubapp.class, QuickViewFrame.class, "singleton");
    }

    @Override
    public String getTitle() {
        return "Quick View";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void saveInnerUISettings() {
        settings.setShowingSource(showingSource);
        // Image zoom mode could be persisted here if ImageRenderer exposes it
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = AppSettings2.load(new QuickViewFrameSettings());

        // Initialize state from settings
        showingSource = settings.isShowingSource();

        GridLayout mainLayout = new GridLayout(1, false);
        mainLayout.marginWidth = 0;
        mainLayout.marginHeight = 0;
        mainLayout.verticalSpacing = 0;
        setLayout(mainLayout);

        // Create header bar
        createHeaderBar(this);

        // Create status header (shows timestamp and reload indicator)
        statusHeader = new FileStatusHeader(this);
        statusHeader.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Create file watcher
        fileWatcher = new FileChangeWatcher(getDisplay(), this::onFileChanged);

        // Create content area (holds either TextRenderer or empty state label)
        contentArea = new Composite(this, SWT.NONE);
        contentArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        GridLayout contentLayout = new GridLayout(1, false);
        contentLayout.marginWidth = 0;
        contentLayout.marginHeight = 0;
        contentArea.setLayout(contentLayout);

        // Start with empty state
        showEmptyState("Select a file to preview");

        // Dispose listener
        addDisposeListener(e -> {
            if (fileWatcher != null) {
                fileWatcher.dispose();
            }
            disposeIcon();
            log.debug("QuickViewFrame disposed");
        });

        log.debug("QuickViewFrame created");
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
        GridData iconData = new GridData(SWT.CENTER, SWT.CENTER, false, false);
        iconData.widthHint = 16;
        iconData.heightHint = 16;
        iconLabel.setLayoutData(iconData);

        // Filename
        filenameLabel = new Label(headerBar, SWT.NONE);
        filenameLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        filenameLabel.setText("");

        // Back button - only visible for HTML/Markdown in rendered mode
        backButton = new Button(headerBar, SWT.PUSH);
        backButton.setText("\u2190"); // ← symbol
        backButton.setToolTipText("Go back");
        backButton.addListener(SWT.Selection, e -> onBackClicked());
        setBackButtonVisible(false);  // Initially hidden

        // View mode combo (Rendered/Source) - only visible for HTML/Markdown
        viewModeCombo = new Combo(headerBar, SWT.DROP_DOWN | SWT.READ_ONLY);
        viewModeCombo.setItems("Rendered", "Source");
        viewModeCombo.select(0);  // Default to Rendered
        viewModeCombo.addListener(SWT.Selection, e -> onViewModeChanged());
        setViewModeComboVisible(false);  // Initially hidden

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

        setZoomControlsVisible(false);  // Initially hidden

        // External button (opens in system app)
        externalButton = new Button(headerBar, SWT.PUSH);
        externalButton.setText("\u2197"); // ↗ symbol
        externalButton.setToolTipText("Open in system application");
        externalButton.setEnabled(false);
        externalButton.addListener(SWT.Selection, e -> openInSystemApp());

        // Initially hide header bar (no file loaded)
        setHeaderVisible(false);
    }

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

    private void onBackClicked() {
        if (htmlRenderer != null && !htmlRenderer.isDisposed()) {
            htmlRenderer.back();
        } else if (markdownRenderer != null && !markdownRenderer.isDisposed()) {
            markdownRenderer.back();
        }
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

    private void onZoomIn() {
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            imageRenderer.zoomIn();
            saveZoomLevel();
        }
    }

    private void onZoomOut() {
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            imageRenderer.zoomOut();
            saveZoomLevel();
        }
    }

    private void onFitToWindow() {
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            imageRenderer.fitToWindow();
            saveZoomLevel();
        }
    }

    private void onActualSize() {
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            imageRenderer.actualSize();
            saveZoomLevel();
        }
    }

    private void saveZoomLevel() {
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            settings.setImageZoomMode(String.valueOf(imageRenderer.getZoom()));
        }
    }

    private void onViewModeChanged() {
        showingSource = viewModeCombo.getSelectionIndex() == 1;

        // Back button only visible in rendered mode
        setBackButtonVisible(!showingSource);

        // Persistence removed

        // Re-render current file with new mode
        if (currentFile != null) {
            renderCurrentFile();
        }
    }

    private boolean isHtml(String extension) {
        return extension.equalsIgnoreCase(".html") || extension.equalsIgnoreCase(".htm");
    }

    private boolean isMarkdown(String extension) {
        return extension.equalsIgnoreCase(".md");
    }

    private boolean isJava(String extension) {
        return extension.equalsIgnoreCase(".java");
    }

    private boolean hasRenderedView(String extension) {
        return isHtml(extension) || isMarkdown(extension);
    }

    private boolean isImage(String extension) {
        String ext = extension.toLowerCase();
        return ext.equals(".png") || ext.equals(".jpg") || ext.equals(".jpeg") ||
               ext.equals(".gif") || ext.equals(".bmp") || ext.equals(".ico") ||
               ext.equals(".webp");
    }

    /**
     * Render the current file based on file type and view mode.
     * Called when file is loaded or view mode changes.
     */
    private void renderCurrentFile() {
        if (currentFile == null) return;

        String extension = getExtension(currentFile);

        // Images always show as images (no source view)
        if (isImage(extension)) {
            showImageContent(currentFile);
            return;
        }

        if (!showingSource) {
            // Rendered view for HTML/Markdown
            if (isHtml(extension)) {
                showHtmlContent(currentFile);
                return;
            } else if (isMarkdown(extension)) {
                showMarkdownContent(currentFile);
                return;
            }
        }

        // Source view (text with line numbers)
        try {
            String content = FileEncodingUtils.readWithDetection(currentFile);
            if (isJava(extension)) {
                showJavaContent(content);
            } else {
                showTextContent(content);
            }
        } catch (IOException e) {
            showEmptyState("Cannot read file: " + e.getMessage());
        }
    }

    private void setHeaderVisible(boolean visible) {
        GridData gd = (GridData) headerBar.getLayoutData();
        gd.exclude = !visible;
        headerBar.setVisible(visible);
        layout(true);
    }

    /**
     * Preview a file.
     * Called by FileSelectionListener or explicitly via Ctrl+Q.
     */
    public void preview(Path file) {
        log.trace("preview() called with: {}", file);
        if (isDisposed()) return;

        // Ignore directories
        if (file != null && Files.isDirectory(file)) {
            log.trace("Ignoring directory: {}", file);
            return;
        }

        currentFile = file;

        if (file == null) {
            showEmptyState("Select a file to preview");
            setHeaderVisible(false);
            return;
        }

        if (!Files.exists(file)) {
            showEmptyState("File no longer exists: " + file.getFileName());
            setHeaderVisible(false);
            return;
        }

        if (!Files.isReadable(file)) {
            showEmptyState("Cannot read file: " + file.getFileName());
            setHeaderVisible(false);
            return;
        }

        // Update header
        updateHeader(file);
        setHeaderVisible(true);

        // Start watching file and update status
        if (fileWatcher != null) {
            fileWatcher.watchFile(file);
        }
        if (statusHeader != null && !statusHeader.isDisposed()) {
            statusHeader.updateTimestamp(file);
        }

        // Configure header controls based on file type
        String extension = getExtension(file);

        if (isImage(extension)) {
            // Images: show zoom controls, hide view mode combo/back button
            setViewModeComboVisible(false);
            setBackButtonVisible(false);
            setZoomControlsVisible(true);
            showingSource = false;
        } else if (hasRenderedView(extension)) {
            // HTML/Markdown: show view mode combo, hide zoom controls
            setViewModeComboVisible(true);
            setZoomControlsVisible(false);

            // Use persisted view mode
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

        // Render the file content
        renderCurrentFile();
        log.trace("Previewing: {}", file.getFileName());
    }

    private void updateHeader(Path file) {
        // Update filename
        filenameLabel.setText(file.getFileName().toString());

        // Update icon
        disposeIcon();
        String extension = getExtension(file);
        if (extension != null && !extension.isEmpty()) {
            Program program = Program.findProgram(extension);
            if (program != null) {
                var imageData = program.getImageData();
                if (imageData != null) {
                    currentIcon = new Image(getDisplay(), imageData);
                    iconLabel.setImage(currentIcon);
                }
            }
        }

        // Enable external button
        externalButton.setEnabled(true);
    }

    private void showEmptyState(String message) {
        // Hide text renderer if exists
        if (textRenderer != null && !textRenderer.isDisposed()) {
            textRenderer.dispose();
            textRenderer = null;
        }

        // Hide java renderer if exists
        if (javaRenderer != null && !javaRenderer.isDisposed()) {
            javaRenderer.dispose();
            javaRenderer = null;
        }

        // Hide html renderer if exists
        if (htmlRenderer != null && !htmlRenderer.isDisposed()) {
            htmlRenderer.dispose();
            htmlRenderer = null;
        }

        // Hide markdown renderer if exists
        if (markdownRenderer != null && !markdownRenderer.isDisposed()) {
            markdownRenderer.dispose();
            markdownRenderer = null;
        }

        // Hide image renderer if exists
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            imageRenderer.dispose();
            imageRenderer = null;
        }

        // Show or update empty state label
        if (emptyStateLabel == null || emptyStateLabel.isDisposed()) {
            emptyStateLabel = new Label(contentArea, SWT.CENTER);
            emptyStateLabel.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, true));
        }
        emptyStateLabel.setText(message);

        externalButton.setEnabled(false);
        contentArea.layout(true);
    }

    private void showTextContent(String content) {
        // Hide empty state if exists
        if (emptyStateLabel != null && !emptyStateLabel.isDisposed()) {
            emptyStateLabel.dispose();
            emptyStateLabel = null;
        }

        // Hide java renderer if exists
        if (javaRenderer != null && !javaRenderer.isDisposed()) {
            javaRenderer.dispose();
            javaRenderer = null;
        }

        // Hide html renderer if exists
        if (htmlRenderer != null && !htmlRenderer.isDisposed()) {
            htmlRenderer.dispose();
            htmlRenderer = null;
        }

        // Hide markdown renderer if exists
        if (markdownRenderer != null && !markdownRenderer.isDisposed()) {
            markdownRenderer.dispose();
            markdownRenderer = null;
        }

        // Hide image renderer if exists
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            imageRenderer.dispose();
            imageRenderer = null;
        }

        // Show or update text renderer
        if (textRenderer == null || textRenderer.isDisposed()) {
            textRenderer = new TextRenderer(contentArea, this.getApp());
            textRenderer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        }
        textRenderer.setText(content);

        contentArea.layout(true);
    }

    private void showJavaContent(String content) {
        // Hide empty state if exists
        if (emptyStateLabel != null && !emptyStateLabel.isDisposed()) {
            emptyStateLabel.dispose();
            emptyStateLabel = null;
        }

        // Hide text renderer if exists
        if (textRenderer != null && !textRenderer.isDisposed()) {
            textRenderer.dispose();
            textRenderer = null;
        }

        // Hide html renderer if exists
        if (htmlRenderer != null && !htmlRenderer.isDisposed()) {
            htmlRenderer.dispose();
            htmlRenderer = null;
        }

        // Hide markdown renderer if exists
        if (markdownRenderer != null && !markdownRenderer.isDisposed()) {
            markdownRenderer.dispose();
            markdownRenderer = null;
        }

        // Hide image renderer if exists
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            imageRenderer.dispose();
            imageRenderer = null;
        }

        // Show or update java renderer
        if (javaRenderer == null || javaRenderer.isDisposed()) {
            javaRenderer = new JavaRenderer(contentArea, this.getApp());
            javaRenderer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        }
        javaRenderer.setText(content);

        contentArea.layout(true);
    }

    private void showHtmlContent(Path file) {
        // Hide empty state if exists
        if (emptyStateLabel != null && !emptyStateLabel.isDisposed()) {
            emptyStateLabel.dispose();
            emptyStateLabel = null;
        }

        // Hide text renderer if exists
        if (textRenderer != null && !textRenderer.isDisposed()) {
            textRenderer.dispose();
            textRenderer = null;
        }

        // Hide java renderer if exists
        if (javaRenderer != null && !javaRenderer.isDisposed()) {
            javaRenderer.dispose();
            javaRenderer = null;
        }

        // Hide markdown renderer if exists
        if (markdownRenderer != null && !markdownRenderer.isDisposed()) {
            markdownRenderer.dispose();
            markdownRenderer = null;
        }

        // Hide image renderer if exists
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            imageRenderer.dispose();
            imageRenderer = null;
        }

        // Create html renderer (always recreate since file changed)
        if (htmlRenderer != null && !htmlRenderer.isDisposed()) {
            htmlRenderer.dispose();
        }
        htmlRenderer = new HtmlRenderer(contentArea, file);
        htmlRenderer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        contentArea.layout(true);
        log.trace("Showing HTML rendered: {}", file.getFileName());
    }

    private void showMarkdownContent(Path file) {
        // Hide empty state if exists
        if (emptyStateLabel != null && !emptyStateLabel.isDisposed()) {
            emptyStateLabel.dispose();
            emptyStateLabel = null;
        }

        // Hide text renderer if exists
        if (textRenderer != null && !textRenderer.isDisposed()) {
            textRenderer.dispose();
            textRenderer = null;
        }

        // Hide java renderer if exists
        if (javaRenderer != null && !javaRenderer.isDisposed()) {
            javaRenderer.dispose();
            javaRenderer = null;
        }

        // Hide html renderer if exists
        if (htmlRenderer != null && !htmlRenderer.isDisposed()) {
            htmlRenderer.dispose();
            htmlRenderer = null;
        }

        // Hide image renderer if exists
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            imageRenderer.dispose();
            imageRenderer = null;
        }

        // Create markdown renderer (always recreate since file changed)
        if (markdownRenderer != null && !markdownRenderer.isDisposed()) {
            markdownRenderer.dispose();
        }
        markdownRenderer = new MarkdownRenderer(contentArea, file);
        markdownRenderer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        contentArea.layout(true);
        log.trace("Showing Markdown rendered: {}", file.getFileName());
    }

    private void showImageContent(Path file) {
        // Hide empty state if exists
        if (emptyStateLabel != null && !emptyStateLabel.isDisposed()) {
            emptyStateLabel.dispose();
            emptyStateLabel = null;
        }

        // Hide text renderer if exists
        if (textRenderer != null && !textRenderer.isDisposed()) {
            textRenderer.dispose();
            textRenderer = null;
        }

        // Hide java renderer if exists
        if (javaRenderer != null && !javaRenderer.isDisposed()) {
            javaRenderer.dispose();
            javaRenderer = null;
        }

        // Hide html renderer if exists
        if (htmlRenderer != null && !htmlRenderer.isDisposed()) {
            htmlRenderer.dispose();
            htmlRenderer = null;
        }

        // Hide markdown renderer if exists
        if (markdownRenderer != null && !markdownRenderer.isDisposed()) {
            markdownRenderer.dispose();
            markdownRenderer = null;
        }

        // Create image renderer (always recreate since file changed)
        if (imageRenderer != null && !imageRenderer.isDisposed()) {
            imageRenderer.dispose();
        }
        imageRenderer = new ImageRenderer(contentArea, file);
        imageRenderer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Restore zoom level
        String zoomMode = settings.getImageZoomMode();
        if ("FIT".equals(zoomMode)) {
            imageRenderer.fitToWindow();
        } else {
            try {
                int zoom = Integer.parseInt(zoomMode);
                imageRenderer.setZoom(zoom);
            } catch (NumberFormatException e) {
                imageRenderer.fitToWindow();  // Default to fit
            }
        }

        contentArea.layout(true);
        log.trace("Showing image: {}", file.getFileName());
    }

    private void openInSystemApp() {
        if (currentFile == null || !Files.exists(currentFile)) {
            return;
        }

        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(currentFile.toFile());
                log.debug("Opened in system app: {}", currentFile);
            }
        } catch (IOException e) {
            log.error("Failed to open file in system app: {}", e.getMessage());
        }
    }

    private String getExtension(Path file) {
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot) : "";
    }

    private void disposeIcon() {
        if (currentIcon != null && !currentIcon.isDisposed()) {
            currentIcon.dispose();
            currentIcon = null;
        }
        if (iconLabel != null && !iconLabel.isDisposed()) {
            iconLabel.setImage(null);
        }
    }

    // =========================================================================
    // FileSelectionListener
    // =========================================================================

    @Override
    public void onFileSelectionChanged(Path path) {
        log.trace("onFileSelectionChanged: {}", path);
        if (isDisposed()) return;

        // Run on UI thread
        getDisplay().asyncExec(() -> {
            if (!isDisposed()) {
                preview(path);
            }
        });
    }

    // =========================================================================
    // ContentFrame Lifecycle
    // =========================================================================

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ROUTED_VISIBLE) {
            log.trace("QuickViewFrame activated");
            // Register for file selection events
            getApp().getFrameManager().addFileSelectionListener(this);
            if (fileWatcher != null) {
                fileWatcher.start();
                fileWatcher.checkNow();  // Check immediately on activation
            }
        } else if (oldState == FrameState.ROUTED_VISIBLE) {
            log.trace("QuickViewFrame deactivated");
            // Unregister from file selection events
            getApp().getFrameManager().removeFileSelectionListener(this);
            if (fileWatcher != null) {
                fileWatcher.stop();
            }
        }
    }

    /**
     * Called when file change is detected by FileChangeWatcher.
     */
    private void onFileChanged() {
        log.info("File changed, reloading: {}", currentFile);

        // Save scroll position before reload
        int savedScroll = 0;
        if (textRenderer != null && !textRenderer.isDisposed()) {
            savedScroll = textRenderer.getScrollPosition();
        } else if (htmlRenderer != null && !htmlRenderer.isDisposed()) {
            savedScroll = htmlRenderer.getScrollPosition();
        } else if (markdownRenderer != null && !markdownRenderer.isDisposed()) {
            savedScroll = markdownRenderer.getScrollPosition();
        }

        renderCurrentFile();

        // Restore scroll position after reload
        final int scrollToRestore = savedScroll;
        Display.getCurrent().asyncExec(() -> {
            if (textRenderer != null && !textRenderer.isDisposed()) {
                int maxLine = Math.max(0, textRenderer.getLineCount() - 1);
                textRenderer.setScrollPosition(Math.min(scrollToRestore, maxLine));
            } else if (htmlRenderer != null && !htmlRenderer.isDisposed()) {
                htmlRenderer.setScrollPosition(scrollToRestore);
            } else if (markdownRenderer != null && !markdownRenderer.isDisposed()) {
                markdownRenderer.setScrollPosition(scrollToRestore);
            }
        });

        if (statusHeader != null && !statusHeader.isDisposed()) {
            statusHeader.updateTimestamp(currentFile);
            statusHeader.flashReloadIndicator();
        }
    }
}
