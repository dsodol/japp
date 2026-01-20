package com.sodol.japp.subapps.sputnik_ide;

import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.invoke.MethodHandles;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * LogWatcherFrame - Monitor log files under logs/ directory.
 *
 * Features:
 * - Tree view of log files (recursive)
 * - Log content viewer with level coloring
 * - Level filtering (ALL, ERROR, WARN, INFO, DEBUG, TRACE)
 * - Text search filtering
 * - Auto-scroll (tail mode)
 * - Directory watching for new/deleted files
 * - Content tailing for selected file
 *
 * All background activity (watchers) runs ONLY when frame is in foreground.
 */
public class LogWatcherFrame extends SingletonFrame implements DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String[] LOG_LEVELS = {"ALL", "ERROR", "WARN", "INFO", "DEBUG", "TRACE"};

    // Persistence
    @DS_ORM protected String selectedFilePath = "";
    @DS_ORM protected int[] sashWeights = {25, 75};
    @DS_ORM protected boolean autoScroll = true;
    @DS_ORM protected String levelFilter = "ALL";
    @DS_ORM protected String searchText = "";
    @DS_ORM protected boolean wordWrap = false;

    // UI Components
    private SashForm sashForm;
    private Tree fileTree;
    private Composite rightPanel;
    private Combo levelCombo;
    private Text searchField;
    private Button autoScrollCheck;
    private Button wordWrapCheck;
    private StyledText logViewer;

    // Colors for log levels
    private Color errorColor;
    private Color warnColor;
    private Color debugColor;
    private Color traceColor;

    // State
    private Path logsDir;
    private Path currentFile;
    private long currentFilePosition = 0;
    private List<String> allLines = new ArrayList<>();
    private List<String> filteredLines = new ArrayList<>();

    // Watchers
    private WatchService directoryWatchService;
    private Thread directoryWatchThread;
    private Thread contentWatchThread;
    private final AtomicBoolean watchersRunning = new AtomicBoolean(false);

    public LogWatcherFrame(Subapp owner) {
        super(owner);
        logsDir = owner.getApp().getWorkingDirectory().resolve("logs");
    }

    @Override
    public String getTitle() {
        return "Log Watcher";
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
        loadCfg();

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        setLayout(layout);

        // Create colors
        createColors();

        // SashForm: tree (left) | right panel
        sashForm = new SashForm(this, SWT.HORIZONTAL);
        sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Left: File tree
        createFileTree(sashForm);

        // Right: Toolbar + Log viewer
        createRightPanel(sashForm);

        // Apply sash weights
        sashForm.setWeights(sashWeights);

        // Populate tree
        refreshFileTree();

        // Restore selected file
        if (selectedFilePath != null && !selectedFilePath.isEmpty()) {
            Path path = Path.of(selectedFilePath);
            if (Files.exists(path)) {
                selectFileInTree(path);
                loadFile(path);
            }
        }

        // Dispose listener for colors
        addDisposeListener(e -> disposeColors());

        log.debug("LogWatcherFrame created");
    }

    private void createColors() {
        Display display = getDisplay();
        errorColor = new Color(display, 220, 50, 50);    // Red
        warnColor = new Color(display, 200, 130, 0);     // Orange
        debugColor = new Color(display, 80, 80, 80);     // Dark gray
        traceColor = new Color(display, 110, 110, 110);  // Medium gray
    }

    private void disposeColors() {
        if (errorColor != null && !errorColor.isDisposed()) errorColor.dispose();
        if (warnColor != null && !warnColor.isDisposed()) warnColor.dispose();
        if (debugColor != null && !debugColor.isDisposed()) debugColor.dispose();
        if (traceColor != null && !traceColor.isDisposed()) traceColor.dispose();
    }

    // =========================================================================
    // File Tree
    // =========================================================================

    private void createFileTree(Composite parent) {
        fileTree = new Tree(parent, SWT.BORDER | SWT.SINGLE);

        fileTree.addListener(SWT.Selection, e -> {
            TreeItem[] selection = fileTree.getSelection();
            if (selection.length > 0) {
                Object data = selection[0].getData();
                if (data instanceof Path path && Files.isRegularFile(path)) {
                    loadFile(path);
                }
            }
        });
    }

    private void refreshFileTree() {
        if (fileTree == null || fileTree.isDisposed()) return;

        getDisplay().asyncExec(() -> {
            if (fileTree.isDisposed()) return;

            fileTree.removeAll();

            if (!Files.exists(logsDir)) {
                TreeItem item = new TreeItem(fileTree, SWT.NONE);
                item.setText("logs/ not found");
                return;
            }

            TreeItem root = new TreeItem(fileTree, SWT.NONE);
            root.setText("logs");
            root.setData(logsDir);

            try {
                populateTreeItem(root, logsDir);
                root.setExpanded(true);
            } catch (IOException e) {
                log.error("Error reading logs directory", e);
            }
        });
    }

    private void populateTreeItem(TreeItem parent, Path dir) throws IOException {
        List<Path> entries = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path entry : stream) {
                entries.add(entry);
            }
        }

        // Sort: directories first, then files, alphabetically
        entries.sort((a, b) -> {
            boolean aDir = Files.isDirectory(a);
            boolean bDir = Files.isDirectory(b);
            if (aDir != bDir) return aDir ? -1 : 1;
            return a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString());
        });

        for (Path entry : entries) {
            TreeItem item = new TreeItem(parent, SWT.NONE);
            item.setText(entry.getFileName().toString());
            item.setData(entry);

            if (Files.isDirectory(entry)) {
                populateTreeItem(item, entry);
                item.setExpanded(true);
            }
        }
    }

    private void selectFileInTree(Path path) {
        selectFileInTree(fileTree.getItems(), path);
    }

    private boolean selectFileInTree(TreeItem[] items, Path path) {
        for (TreeItem item : items) {
            Object data = item.getData();
            if (data instanceof Path itemPath && itemPath.equals(path)) {
                fileTree.setSelection(item);
                return true;
            }
            if (selectFileInTree(item.getItems(), path)) {
                return true;
            }
        }
        return false;
    }

    // =========================================================================
    // Right Panel (Toolbar + Viewer)
    // =========================================================================

    private void createRightPanel(Composite parent) {
        rightPanel = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        rightPanel.setLayout(layout);

        createToolbar(rightPanel);
        createLogViewer(rightPanel);
    }

    private void createToolbar(Composite parent) {
        Composite toolbar = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(6, false);
        layout.marginWidth = 5;
        layout.marginHeight = 3;
        toolbar.setLayout(layout);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Level filter
        Label levelLabel = new Label(toolbar, SWT.NONE);
        levelLabel.setText("Level:");

        levelCombo = new Combo(toolbar, SWT.READ_ONLY);
        levelCombo.setItems(LOG_LEVELS);
        levelCombo.select(getLevelIndex(levelFilter));
        levelCombo.addListener(SWT.Selection, e -> {
            levelFilter = levelCombo.getText();
            applyFilters();
        });

        // Search
        Label searchLabel = new Label(toolbar, SWT.NONE);
        searchLabel.setText("Search:");

        searchField = new Text(toolbar, SWT.BORDER | SWT.SEARCH);
        GridData searchData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        searchData.minimumWidth = 150;
        searchField.setLayoutData(searchData);
        searchField.setText(searchText);
        searchField.addListener(SWT.Modify, e -> {
            searchText = searchField.getText();
            applyFilters();
        });

        // Clear search button
        Button clearBtn = new Button(toolbar, SWT.PUSH);
        clearBtn.setText("\u00D7"); // ×
        clearBtn.setToolTipText("Clear search");
        clearBtn.addListener(SWT.Selection, e -> searchField.setText(""));

        // Auto-scroll
        autoScrollCheck = new Button(toolbar, SWT.CHECK);
        autoScrollCheck.setText("Auto-scroll");
        autoScrollCheck.setSelection(autoScroll);
        autoScrollCheck.addListener(SWT.Selection, e -> {
            autoScroll = autoScrollCheck.getSelection();
            if (autoScroll && logViewer != null && !logViewer.isDisposed()) {
                logViewer.setTopIndex(logViewer.getLineCount() - 1);
            }
        });

        // Word wrap
        wordWrapCheck = new Button(toolbar, SWT.CHECK);
        wordWrapCheck.setText("Word wrap");
        wordWrapCheck.setSelection(wordWrap);
        wordWrapCheck.addListener(SWT.Selection, e -> {
            wordWrap = wordWrapCheck.getSelection();
            if (logViewer != null && !logViewer.isDisposed()) {
                logViewer.setWordWrap(wordWrap);
            }
        });
    }

    private void createLogViewer(Composite parent) {
        logViewer = new StyledText(parent, SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL | SWT.READ_ONLY);
        logViewer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Monospace font
        logViewer.setFont(getApp().createFont(getDisplay(), "Consolas", 10, SWT.NORMAL));

        // Apply word wrap setting
        logViewer.setWordWrap(wordWrap);
    }

    private int getLevelIndex(String level) {
        for (int i = 0; i < LOG_LEVELS.length; i++) {
            if (LOG_LEVELS[i].equals(level)) return i;
        }
        return 0; // ALL
    }

    // =========================================================================
    // File Loading and Filtering
    // =========================================================================

    private void loadFile(Path path) {
        currentFile = path;
        selectedFilePath = path.toString();
        currentFilePosition = 0;
        allLines.clear();

        try {
            allLines.addAll(Files.readAllLines(path));
            currentFilePosition = Files.size(path);
        } catch (IOException e) {
            log.error("Error loading file: {}", path, e);
            allLines.add("Error loading file: " + e.getMessage());
        }

        applyFilters();
    }

    private void applyFilters() {
        filteredLines.clear();

        String levelFilterUpper = levelFilter.toUpperCase();
        String searchLower = searchText.toLowerCase();

        for (String line : allLines) {
            if (passesLevelFilter(line, levelFilterUpper) && passesSearchFilter(line, searchLower)) {
                filteredLines.add(line);
            }
        }

        renderLog();
    }

    private boolean passesLevelFilter(String line, String levelFilterUpper) {
        if ("ALL".equals(levelFilterUpper)) return true;

        // Check for level markers in the line
        String lineUpper = line.toUpperCase();

        // Level hierarchy: ERROR > WARN > INFO > DEBUG > TRACE
        // If filter is INFO, show INFO, WARN, ERROR
        return switch (levelFilterUpper) {
            case "ERROR" -> lineUpper.contains("[ERROR]");
            case "WARN" -> lineUpper.contains("[ERROR]") || lineUpper.contains("[WARN]");
            case "INFO" -> lineUpper.contains("[ERROR]") || lineUpper.contains("[WARN]") || lineUpper.contains("[INFO]");
            case "DEBUG" -> lineUpper.contains("[ERROR]") || lineUpper.contains("[WARN]") || lineUpper.contains("[INFO]") || lineUpper.contains("[DEBUG]");
            case "TRACE" -> true; // Show all
            default -> true;
        };
    }

    private boolean passesSearchFilter(String line, String searchLower) {
        if (searchLower.isEmpty()) return true;
        return line.toLowerCase().contains(searchLower);
    }

    private void renderLog() {
        if (logViewer == null || logViewer.isDisposed()) return;

        StringBuilder sb = new StringBuilder();
        List<StyleRange> styles = new ArrayList<>();

        for (String line : filteredLines) {
            int start = sb.length();
            sb.append(line).append("\n");

            // Determine color based on level
            Color color = getColorForLine(line);
            if (color != null) {
                StyleRange style = new StyleRange();
                style.start = start;
                style.length = line.length() + 1;
                style.foreground = color;
                styles.add(style);
            }
        }

        logViewer.setText(sb.toString());
        if (!styles.isEmpty()) {
            logViewer.setStyleRanges(styles.toArray(new StyleRange[0]));
        }

        if (autoScroll) {
            logViewer.setTopIndex(logViewer.getLineCount() - 1);
        }
    }

    private Color getColorForLine(String line) {
        String lineUpper = line.toUpperCase();
        if (lineUpper.contains("[ERROR]")) return errorColor;
        if (lineUpper.contains("[WARN]")) return warnColor;
        if (lineUpper.contains("[DEBUG]")) return debugColor;
        if (lineUpper.contains("[TRACE]")) return traceColor;
        return null; // INFO = default color
    }

    // =========================================================================
    // Lifecycle - Start/Stop Watchers on Foreground State
    // =========================================================================

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        boolean inForeground = (newState == FrameState.ROUTED_FOREGROUND || newState == FrameState.ACTIVE_FOCUS);
        boolean wasForeground = (oldState == FrameState.ROUTED_FOREGROUND || oldState == FrameState.ACTIVE_FOCUS);

        if (inForeground && !wasForeground) {
            log.trace("LogWatcherFrame entering foreground, starting watchers");
            startWatchers();
        }
        if (!inForeground && wasForeground) {
            log.trace("LogWatcherFrame leaving foreground, stopping watchers");
            stopWatchers();
        }
    }

    private void startWatchers() {
        if (watchersRunning.getAndSet(true)) return;

        startDirectoryWatcher();
        startContentWatcher();
    }

    public void stopWatchers() {
        if (!watchersRunning.getAndSet(false)) return;

        stopDirectoryWatcher();
        stopContentWatcher();
    }

    // =========================================================================
    // Directory Watcher
    // =========================================================================

    private void startDirectoryWatcher() {
        try {
            directoryWatchService = FileSystems.getDefault().newWatchService();

            // Register logs/ and all subdirectories
            if (Files.exists(logsDir)) {
                Files.walkFileTree(logsDir, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                        dir.register(directoryWatchService, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_DELETE);
                        return FileVisitResult.CONTINUE;
                    }
                });
            }

            directoryWatchThread = new Thread(() -> {
                while (watchersRunning.get()) {
                    try {
                        WatchKey key = directoryWatchService.poll(500, java.util.concurrent.TimeUnit.MILLISECONDS);
                        if (key != null) {
                            for (WatchEvent<?> event : key.pollEvents()) {
                                log.trace("Directory event: {} - {}", event.kind(), event.context());
                            }
                            key.reset();

                            // Refresh tree on any change
                            refreshFileTree();
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    } catch (ClosedWatchServiceException e) {
                        break;
                    }
                }
            }, "LogWatcher-DirWatch");
            directoryWatchThread.setDaemon(true);
            directoryWatchThread.start();

        } catch (IOException e) {
            log.error("Failed to start directory watcher", e);
        }
    }

    private void stopDirectoryWatcher() {
        if (directoryWatchService != null) {
            try {
                directoryWatchService.close();
            } catch (IOException e) {
                log.trace("Error closing directory watch service", e);
            }
            directoryWatchService = null;
        }

        if (directoryWatchThread != null) {
            directoryWatchThread.interrupt();
            directoryWatchThread = null;
        }
    }

    // =========================================================================
    // Content Watcher (Tailing)
    // =========================================================================

    private void startContentWatcher() {
        contentWatchThread = new Thread(() -> {
            while (watchersRunning.get()) {
                try {
                    Thread.sleep(500); // Poll every 500ms

                    if (currentFile != null && Files.exists(currentFile)) {
                        long fileSize = Files.size(currentFile);
                        if (fileSize > currentFilePosition) {
                            // File grew - read new content
                            List<String> newLines = readNewLines(currentFile, currentFilePosition);
                            currentFilePosition = fileSize;

                            if (!newLines.isEmpty()) {
                                getDisplay().asyncExec(() -> {
                                    if (isDisposed()) return;
                                    allLines.addAll(newLines);
                                    applyFilters();
                                });
                            }
                        } else if (fileSize < currentFilePosition) {
                            // File was truncated - reload
                            getDisplay().asyncExec(() -> {
                                if (isDisposed()) return;
                                loadFile(currentFile);
                            });
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (IOException e) {
                    log.trace("Error in content watcher", e);
                }
            }
        }, "LogWatcher-ContentWatch");
        contentWatchThread.setDaemon(true);
        contentWatchThread.start();
    }

    private void stopContentWatcher() {
        if (contentWatchThread != null) {
            contentWatchThread.interrupt();
            contentWatchThread = null;
        }
    }

    private List<String> readNewLines(Path file, long fromPosition) throws IOException {
        List<String> lines = new ArrayList<>();

        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            raf.seek(fromPosition);
            String line;
            while ((line = raf.readLine()) != null) {
                // Handle encoding (readLine returns ISO-8859-1)
                lines.add(new String(line.getBytes("ISO-8859-1"), "UTF-8"));
            }
        }

        return lines;
    }

    // =========================================================================
    // Persistence
    // =========================================================================

    @Override
    public void saveInnerUISettings() {
        // Save sash weights
        if (sashForm != null && !sashForm.isDisposed()) {
            sashWeights = sashForm.getWeights();
        }
        saveCfg();
    }
}
