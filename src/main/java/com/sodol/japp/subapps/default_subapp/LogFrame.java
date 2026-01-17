package com.sodol.japp.subapps.default_subapp;

import ch.qos.logback.classic.Level;
import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.AppCfgJson;
import com.sodol.japp.ui.options.OptionsDialog;
import com.sodol.infra.LogRecord;
import com.sodol.infra.UIAppender;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.KeyAdapter;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Log viewer content frame with structured record storage and view filtering.
 * Shows logs in real-time with configurable display settings.
 * Connects to AppLogger via UIAppender listener.
 */
public class LogFrame extends SingletonFrame implements UIAppender.LogListener {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String[] LOG_LEVEL_NAMES = {"TRACE", "DEBUG", "INFO", "WARN", "ERROR"};
    private static final Level[] LOG_LEVELS = {Level.TRACE, Level.DEBUG, Level.INFO, Level.WARN, Level.ERROR};

    // Pattern to extract class name from log line (for right-click -> Configure Logging)
    private static final Pattern CLASS_NAME_PATTERN = Pattern.compile("\\] \\[([\\w.]+)");

    // UI components
    private Composite toolbar;
    private Combo levelFilterCombo;
    private Text classFilterText;
    private Button clearFilterButton;
    private Button settingsButton;
    private StyledText text;
    private Font logFont;
    private Color errorColor;

    // Structured log storage
    private final List<LogRecord> records = new ArrayList<>();
    private long bufferBytes = 0;
    private final Object recordsLock = new Object();

    // View settings
    private boolean showTimestamp = true;
    private boolean showLevel = true;
    private boolean showClass = true;
    private boolean showMethod = true;
    private boolean showLine = true;
    private boolean useFullClass = false;
    private Level levelFilter = Level.TRACE;
    private String classFilter = "";
    private static final int BUFFER_LIMIT_DEFAULT = 10000;
    private int maxRecords = BUFFER_LIMIT_DEFAULT;

    // Per-class view level settings
    // Key: fully-qualified class name, Value: minimum level to display
    private final Map<String, Level> classViewLevels = new HashMap<>();

    // UI state
    private boolean autoScroll = true;
    private int contextMenuLineIndex = -1;

    // Status bar section
    private Label statusLabel;

    // Frame settings
    private LogFrameViewCfg viewCfg;
    
    // Direct Map instead of wrapper class
    private Map<String, LogFrameViewClassLevelRowCfg> classLevels = new LinkedHashMap<>();

    public LogFrame(Subapp owner) {
        super(owner);
    }

    @Override
    public String getTitle() {
        return "Log";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.BOTTOM;
    }

    @Override
    public boolean getDefaultPinned() {
        return true;
    }

    @Override
    public void createContent() {
        // Load settings
        viewCfg = new LogFrameViewCfg();
        viewCfg.loadCfg();
        
        // Load directly using row class
        classLevels = AppCfgJson.loadMap(LogFrameViewClassLevelRowCfg.class);

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 2;
        setLayout(layout);

        // Load view settings from persisted settings
        loadViewSettings();

        // Create toolbar
        createToolbar();

        // Create log text area
        text = new StyledText(this, SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL | SWT.READ_ONLY);
        text.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Context menu
        createContextMenu();

        // Keyboard shortcuts
        text.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if ((e.stateMask & SWT.CTRL) != 0 && e.keyCode == 'f') {
                    openFindDialog();
                }
            }
        });

        // Load log font from settings
        loadLogFont();

        // Create color for ERROR level messages
        errorColor = new Color(getDisplay(), 220, 50, 50);

        // Dispose resources when text is disposed
        text.addDisposeListener(e -> {
            if (logFont != null && !logFont.isDisposed()) {
                logFont.dispose();
            }
            if (errorColor != null && !errorColor.isDisposed()) {
                errorColor.dispose();
            }
            UIAppender.removeUIListener(this);
        });

        // Register as log listener
        UIAppender.addUIListener(this);
        log.debug("LogFrame created and listening for log events");

        // Create status bar section
        Composite statusSection = getApp().getStatusBar().addLeftSection();
        statusLabel = new Label(statusSection, SWT.NONE);
        statusLabel.setText("");
        updateStatusBar();
    }

    private void createToolbar() {
        toolbar = new Composite(this, SWT.NONE);
        GridLayout toolbarLayout = new GridLayout(6, false);
        toolbarLayout.marginWidth = 5;
        toolbarLayout.marginHeight = 3;
        toolbarLayout.horizontalSpacing = 5;
        toolbar.setLayout(toolbarLayout);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Level filter
        Label levelLabel = new Label(toolbar, SWT.NONE);
        levelLabel.setText("Level:");

        levelFilterCombo = new Combo(toolbar, SWT.READ_ONLY);
        levelFilterCombo.setItems(LOG_LEVEL_NAMES);
        levelFilterCombo.select(getLevelIndex(levelFilter));
        levelFilterCombo.addListener(SWT.Selection, e -> {
            int idx = levelFilterCombo.getSelectionIndex();
            if (idx >= 0 && idx < LOG_LEVELS.length) {
                levelFilter = LOG_LEVELS[idx];
                saveViewSettings();
                rerenderLog();
            }
        });

        // Class filter
        Label classLabel = new Label(toolbar, SWT.NONE);
        classLabel.setText("Class:");

        classFilterText = new Text(toolbar, SWT.BORDER | SWT.SEARCH);
        GridData classFilterData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        classFilterData.minimumWidth = 150;
        classFilterText.setLayoutData(classFilterData);
        classFilterText.setMessage("Filter by class...");
        classFilterText.setText(classFilter);
        classFilterText.addListener(SWT.Modify, e -> {
            classFilter = classFilterText.getText();
            saveViewSettings();
            rerenderLog();
        });

        // Clear filter button
        clearFilterButton = new Button(toolbar, SWT.PUSH);
        clearFilterButton.setText("\u00D7"); // ×
        clearFilterButton.setToolTipText("Clear class filter");
        clearFilterButton.addListener(SWT.Selection, e -> {
            classFilterText.setText("");
        });

        // Settings button
        settingsButton = new Button(toolbar, SWT.PUSH);
        settingsButton.setText("\u2699"); // ⚙
        settingsButton.setToolTipText("View Settings...");
        settingsButton.addListener(SWT.Selection, e -> openViewSettingsDialog());
    }

    private void createContextMenu() {
        Menu contextMenu = new Menu(text);
        text.setMenu(contextMenu);

        // Capture line at mouse position
        text.addListener(SWT.MenuDetect, e -> {
            org.eclipse.swt.graphics.Point widgetPoint = text.toControl(e.x, e.y);
            try {
                int offset = text.getOffsetAtPoint(widgetPoint);
                contextMenuLineIndex = text.getLineAtOffset(offset);
            } catch (IllegalArgumentException ex) {
                contextMenuLineIndex = -1;
            }
        });

        MenuItem findItem = new MenuItem(contextMenu, SWT.PUSH);
        findItem.setText("Find...\tCtrl+F");
        findItem.addListener(SWT.Selection, e -> openFindDialog());

        new MenuItem(contextMenu, SWT.SEPARATOR);

        MenuItem copyItem = new MenuItem(contextMenu, SWT.PUSH);
        copyItem.setText("Copy\tCtrl+C");
        copyItem.addListener(SWT.Selection, e -> text.copy());

        MenuItem selectAllItem = new MenuItem(contextMenu, SWT.PUSH);
        selectAllItem.setText("Select All\tCtrl+A");
        selectAllItem.addListener(SWT.Selection, e -> text.selectAll());

        new MenuItem(contextMenu, SWT.SEPARATOR);

        MenuItem autoScrollItem = new MenuItem(contextMenu, SWT.CHECK);
        autoScrollItem.setText("Auto-scroll");
        autoScrollItem.setSelection(autoScroll);
        autoScrollItem.addListener(SWT.Selection, e -> {
            autoScroll = autoScrollItem.getSelection();
            viewCfg.setAutoScroll(autoScroll);
            updateStatusBar();
        });

        new MenuItem(contextMenu, SWT.SEPARATOR);

        MenuItem configureLoggingItem = new MenuItem(contextMenu, SWT.PUSH);
        configureLoggingItem.setText("Configure Logging...");
        configureLoggingItem.addListener(SWT.Selection, e -> openLoggingOptions());
    }

    private void loadLogFont() {
        // Create font from persisted settings
        logFont = new Font(getDisplay(),
            viewCfg.getFontFamily(), viewCfg.getFontSize(), viewCfg.getFontStyle());
        text.setFont(logFont);
    }

    /**
     * Load view settings from persisted settings.
     */
    private void loadViewSettings() {
        showTimestamp = viewCfg.isShowTimestamp();
        showLevel = viewCfg.isShowLevel();
        showClass = viewCfg.isShowClass();
        showMethod = viewCfg.isShowMethod();
        showLine = viewCfg.isShowLine();
        useFullClass = viewCfg.isUseFullClass();
        levelFilter = Level.toLevel(viewCfg.getLevelFilter(), Level.TRACE);
        classFilter = viewCfg.getClassFilter();
        maxRecords = viewCfg.getMaxRecords();
        autoScroll = viewCfg.isAutoScroll();

        // Load per-class view levels
        classViewLevels.clear();
        for (LogFrameViewClassLevelRowCfg row : classLevels.values()) {
            DS_LoggingLevel level = row.getViewLevel();
            if (level != DS_LoggingLevel.DEFAULT) {
                classViewLevels.put(row.getClassName(), dsLevelToLogback(level));
            }
        }
    }

    private Level dsLevelToLogback(DS_LoggingLevel level) {
        return switch (level) {
            case TRACE -> Level.TRACE;
            case DEBUG -> Level.DEBUG;
            case INFO -> Level.INFO;
            case WARN -> Level.WARN;
            case ERROR -> Level.ERROR;
            default -> Level.TRACE;
        };
    }

    /**
     * Reload all view settings after dialog changes.
     */
    public void reloadViewLevelSettings() {
        loadViewSettings();
        rerenderLog();
    }

    /**
     * Save quick filter changes to settings.
     */
    private void saveViewSettings() {
        viewCfg.setLevelFilter(levelFilter.toString());
        viewCfg.setClassFilter(classFilter);
        // Note: full save happens on app exit via saveInnerUISettings()
    }

    /**
     * Apply new view settings from the settings dialog.
     * Updates both local state and settings object.
     */
    public void applyViewSettings(boolean showTimestamp, boolean showLevel, boolean showClass,
                                   boolean showMethod, boolean showLine, boolean useFullClass,
                                   int bufferLimit) {
        // Update local state
        this.showTimestamp = showTimestamp;
        this.showLevel = showLevel;
        this.showClass = showClass;
        this.showMethod = showMethod;
        this.showLine = showLine;
        this.useFullClass = useFullClass;
        this.maxRecords = bufferLimit;

        // Update settings object
        viewCfg.setShowTimestamp(showTimestamp);
        viewCfg.setShowLevel(showLevel);
        viewCfg.setShowClass(showClass);
        viewCfg.setShowMethod(showMethod);
        viewCfg.setShowLine(showLine);
        viewCfg.setUseFullClass(useFullClass);
        viewCfg.setMaxRecords(bufferLimit);

        // Trim buffer if needed and re-render
        trimBuffer();
        rerenderLog();
    }

    // ======================== Structured Record Handling ========================

    /**
     * Receives structured log records from UIAppender.
     */
    @Override
    public void onLogRecord(LogRecord record) {
        if (text == null || text.isDisposed()) {
            return;
        }

        synchronized (recordsLock) {
            records.add(record);
            bufferBytes += record.estimatedBytes();
            trimBuffer();
        }

        // Check if record passes current filter before rendering
        if (!passesFilter(record)) {
            return;
        }

        text.getDisplay().asyncExec(() -> {
            if (text.isDisposed()) return;
            appendRecordToDisplay(record);
        });
    }

    /**
     * Legacy method - no longer used for display, but kept for interface.
     */
    @Override
    public void onLogMessage(String formattedMessage) {
        // No-op - we use onLogRecord for structured data
    }

    @Override
    public void onLogMessage(String formattedMessage, Level level) {
        // No-op - we use onLogRecord for structured data
    }

    private boolean passesFilter(LogRecord record) {
        String className = record.className();
        Level recordLevel = record.level();

        // Check per-class view level threshold
        Level classThreshold = getClassViewLevel(className);
        if (classThreshold != null) {
            // Check if record meets per-class threshold
            if (!recordLevel.isGreaterOrEqual(classThreshold)) {
                return false;
            }
        }

        // Toolbar level filter
        if (!record.meetsLevelThreshold(levelFilter)) {
            return false;
        }

        // Class text filter
        if (!record.matchesClassFilter(classFilter)) {
            return false;
        }

        return true;
    }

    /**
     * Get the effective view level for a class (checks inheritance).
     */
    private Level getClassViewLevel(String className) {
        // Check direct class setting
        Level level = classViewLevels.get(className);
        if (level != null) {
            return level;
        }

        // Check parent packages for inherited setting
        String parentPath = className;
        while (parentPath.contains(".")) {
            parentPath = parentPath.substring(0, parentPath.lastIndexOf('.'));
            Level parentLevel = classViewLevels.get(parentPath);
            if (parentLevel != null) {
                return parentLevel;
            }
        }

        return null; // No explicit setting - use default (show all)
    }

    private void appendRecordToDisplay(LogRecord record) {
        String formatted = record.format(showTimestamp, showLevel, showClass, showMethod, showLine, useFullClass);
        formatted += "\n";

        int startOffset = text.getCharCount();
        text.append(formatted);

        // Apply red color for ERROR level
        if (record.level() == Level.ERROR && errorColor != null && !errorColor.isDisposed()) {
            StyleRange style = new StyleRange();
            style.start = startOffset;
            style.length = formatted.length();
            style.foreground = errorColor;
            text.setStyleRange(style);
        }

        if (autoScroll) {
            text.setTopIndex(text.getLineCount() - 1);
        }
    }

    private void trimBuffer() {
        synchronized (recordsLock) {
            if (maxRecords > 0 && records.size() > maxRecords) {
                int toRemove = records.size() - maxRecords;
                for (int i = 0; i < toRemove; i++) {
                    bufferBytes -= records.get(0).estimatedBytes();
                    records.remove(0);
                }
            }
        }
    }

    private void rerenderLog() {
        if (text == null || text.isDisposed()) return;

        text.getDisplay().asyncExec(() -> {
            if (text.isDisposed()) return;

            // Build content in memory first to avoid visible "replay"
            StringBuilder sb = new StringBuilder();
            List<StyleRange> styles = new ArrayList<>();

            synchronized (recordsLock) {
                for (LogRecord record : records) {
                    if (passesFilter(record)) {
                        int start = sb.length();
                        String formatted = record.format(showTimestamp, showLevel, showClass,
                            showMethod, showLine, useFullClass) + "\n";
                        sb.append(formatted);

                        // Collect ERROR styles for batch application
                        if (record.level() == Level.ERROR && errorColor != null && !errorColor.isDisposed()) {
                            StyleRange style = new StyleRange();
                            style.start = start;
                            style.length = formatted.length();
                            style.foreground = errorColor;
                            styles.add(style);
                        }
                    }
                }
            }

            // Set all at once - single redraw
            text.setText(sb.toString());
            if (!styles.isEmpty()) {
                text.setStyleRanges(styles.toArray(new StyleRange[0]));
            }

            if (autoScroll) {
                text.setTopIndex(text.getLineCount() - 1);
            }
        });
    }

    // ======================== Buffer Stats ========================

    /**
     * Get current record count.
     */
    public int getRecordCount() {
        synchronized (recordsLock) {
            return records.size();
        }
    }

    /**
     * Get estimated buffer memory usage in bytes.
     */
    public long getBufferBytes() {
        synchronized (recordsLock) {
            return bufferBytes;
        }
    }

    /**
     * Get current view settings.
     */
    public boolean isShowTimestamp() { return showTimestamp; }
    public boolean isShowLevel() { return showLevel; }
    public boolean isShowClass() { return showClass; }
    public boolean isShowMethod() { return showMethod; }
    public boolean isShowLine() { return showLine; }
    public boolean isUseFullClass() { return useFullClass; }
    public int getMaxRecords() { return maxRecords; }

    /**
     * Get the view config object.
     */
    public LogFrameViewCfg getViewCfg() {
        return viewCfg;
    }

    /**
     * Get the class levels map.
     */
    public Map<String, LogFrameViewClassLevelRowCfg> getClassLevels() {
        return classLevels;
    }

    /**
     * Apply per-class view levels.
     */
    public void applyClassViewLevels(Map<String, DS_LoggingLevel> newLevels) {
        // Update config
        classLevels.clear();
        for (Map.Entry<String, DS_LoggingLevel> entry : newLevels.entrySet()) {
            if (entry.getValue() != DS_LoggingLevel.DEFAULT) {
                classLevels.put(entry.getKey(), new LogFrameViewClassLevelRowCfg(entry.getKey(), entry.getValue()));
            }
        }

        // Update in-memory map
        classViewLevels.clear();
        for (Map.Entry<String, DS_LoggingLevel> entry : newLevels.entrySet()) {
            if (entry.getValue() != DS_LoggingLevel.DEFAULT) {
                classViewLevels.put(entry.getKey(), dsLevelToLogback(entry.getValue()));
            }
        }
    }

    // ======================== Dialogs ========================

    private void openViewSettingsDialog() {
        DefaultSubapp subapp = (DefaultSubapp) getOwnerSubapp();
        LogViewTabProducer producer = subapp.getLogViewTabProducer();
        OptionsDialog dialog = new OptionsDialog(getShell(), producer);
        dialog.open();
    }

    private void openLoggingOptions() {
        // Open the Options dialog to the Logging tab
        // TODO: Implement options dialog navigation
        log.info("Configure Logging - would open Options dialog to Logging tab");
    }

    private void openFindDialog() {
        new FindDialog(getShell()).open();
    }

    private int getLevelIndex(Level level) {
        for (int i = 0; i < LOG_LEVELS.length; i++) {
            if (LOG_LEVELS[i].equals(level)) return i;
        }
        return 0;
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ROUTED_VISIBLE) {
            log.trace("LogFrame activated");
            updateStatusBar();
        } else if (oldState == FrameState.ROUTED_VISIBLE) {
            log.trace("LogFrame deactivated");
        }
    }

    @Override
    public void saveInnerUISettings() {
        // Update settings from current state before saving
        viewCfg.setAutoScroll(autoScroll);
        viewCfg.saveCfg();
        
        // Save directly using row class
        AppCfgJson.saveMap(classLevels, LogFrameViewClassLevelRowCfg.class);
    }

    private void updateStatusBar() {
        if (statusLabel == null || statusLabel.isDisposed()) return;
        String status = autoScroll ? "Auto-scroll: ON" : "Auto-scroll: OFF";
        status += " | Records: " + getRecordCount();
        statusLabel.setText(status);
        statusLabel.getParent().requestLayout();
    }

    // ======================== Find Dialog ========================

    private class FindDialog extends Dialog {
        private String lastSearchTerm = "";
        private int lastPosition = 0;

        public FindDialog(Shell parent) {
            super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        }

        public void open() {
            Shell parent = getParent();
            Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
            shell.setText("Find");
            shell.setLayout(new GridLayout(2, false));

            new Label(shell, SWT.NONE).setText("Find:");
            Text searchText = new Text(shell, SWT.BORDER);
            searchText.setLayoutData(new GridData(200, SWT.DEFAULT));
            searchText.setText(lastSearchTerm);
            searchText.selectAll();

            Button caseSensitive = new Button(shell, SWT.CHECK);
            caseSensitive.setText("Case sensitive");
            GridData csData = new GridData();
            csData.horizontalSpan = 2;
            caseSensitive.setLayoutData(csData);

            Composite buttons = new Composite(shell, SWT.NONE);
            GridData buttonsData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
            buttonsData.horizontalSpan = 2;
            buttons.setLayoutData(buttonsData);
            buttons.setLayout(new GridLayout(3, true));

            Button findNextBtn = new Button(buttons, SWT.PUSH);
            findNextBtn.setText("Find Next");
            findNextBtn.setLayoutData(new GridData(80, SWT.DEFAULT));
            findNextBtn.addListener(SWT.Selection, e -> {
                findNext(searchText.getText(), caseSensitive.getSelection());
            });

            Button findPrevBtn = new Button(buttons, SWT.PUSH);
            findPrevBtn.setText("Find Prev");
            findPrevBtn.setLayoutData(new GridData(80, SWT.DEFAULT));
            findPrevBtn.addListener(SWT.Selection, e -> {
                findPrevious(searchText.getText(), caseSensitive.getSelection());
            });

            Button closeBtn = new Button(buttons, SWT.PUSH);
            closeBtn.setText("Close");
            closeBtn.setLayoutData(new GridData(80, SWT.DEFAULT));
            closeBtn.addListener(SWT.Selection, e -> shell.close());

            searchText.addListener(SWT.DefaultSelection, e -> {
                findNext(searchText.getText(), caseSensitive.getSelection());
            });

            shell.pack();
            shell.open();

            Display display = parent.getDisplay();
            while (!shell.isDisposed()) {
                if (!display.readAndDispatch()) {
                    display.sleep();
                }
            }
        }

        private void findNext(String searchTerm, boolean caseSensitive) {
            if (searchTerm.isEmpty()) return;
            lastSearchTerm = searchTerm;

            String content = text.getText();
            String term = searchTerm;

            if (!caseSensitive) {
                content = content.toLowerCase();
                term = term.toLowerCase();
            }

            int pos = content.indexOf(term, lastPosition + 1);
            if (pos == -1) {
                pos = content.indexOf(term, 0);
            }

            if (pos >= 0) {
                lastPosition = pos;
                text.setSelection(pos, pos + searchTerm.length());
                text.showSelection();
            } else {
                log.debug("Find: not found: {}", searchTerm);
            }
        }

        private void findPrevious(String searchTerm, boolean caseSensitive) {
            if (searchTerm.isEmpty()) return;
            lastSearchTerm = searchTerm;

            String content = text.getText();
            String term = searchTerm;

            if (!caseSensitive) {
                content = content.toLowerCase();
                term = term.toLowerCase();
            }

            int searchFrom = lastPosition > 0 ? lastPosition - 1 : content.length();
            int pos = content.lastIndexOf(term, searchFrom);
            if (pos == -1) {
                pos = content.lastIndexOf(term, content.length());
            }

            if (pos >= 0) {
                lastPosition = pos;
                text.setSelection(pos, pos + searchTerm.length());
                text.showSelection();
            } else {
                log.debug("Find: not found: {}", searchTerm);
            }
        }
    }
}
