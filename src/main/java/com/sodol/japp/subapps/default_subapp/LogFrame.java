package com.sodol.japp.subapps.default_subapp;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.DS_LoggingLevel;
import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.FrameStateTransition;
import com.sodol.japp.core.LogFrameViewClassLevelRowCfg;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.AppCfgJson;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.dstable.DSColumn;
import com.sodol.japp.ui.dstable.DSColumnType;
import com.sodol.japp.ui.dstable.DSTable;
import com.sodol.japp.ui.dstable.DSTableModel;
import com.sodol.japp.ui.options.OptionsDlg;
import com.sodol.infra.UIAppender;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Log viewer content frame with ILoggingEvent storage and view filtering.
 * Shows logs in real-time using DSTable with configurable display settings.
 * Connects to AppLogger via UIAppender listener.
 *
 * Uses UIAppender's ring buffer as the authoritative source of log history.
 * When opened, queries UIAppender for existing events and renders them.
 */
public class LogFrame extends SingletonFrame implements UIAppender.LogListener, DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Column IDs
    private enum LogCol { TIME, LEVEL, SOURCE, MESSAGE }

    // UI components
    private Composite toolbar;
    private Text filterText;
    private Button clearFilterButton;
    private Button settingsButton;
    private LogTable logTable;
    private Font logFont;
    private Color errorColor;
    private Color continuationColor;
    private MenuItem autoScrollItem;

    // Event storage
    private final List<ILoggingEvent> events = new ArrayList<>();
    private final List<ILoggingEvent> filteredEvents = new ArrayList<>();
    private final List<LogDisplayRow> displayRows = new ArrayList<>();
    private final Object eventsLock = new Object();

    // View settings (persisted via DS_SingleRowCfg)
    @DS_ORM protected boolean showTimestamp = true;
    @DS_ORM protected boolean showLevel = true;
    @DS_ORM protected boolean showClass = true;
    @DS_ORM protected boolean showMethod = true;
    @DS_ORM protected boolean showLine = true;
    @DS_ORM protected boolean useFullClass = false;
    @DS_ORM protected String levelFilter = "TRACE";
    @DS_ORM protected String textFilter = "";
    private static final int BUFFER_LIMIT_DEFAULT = 10000;
    @DS_ORM protected int maxRecords = BUFFER_LIMIT_DEFAULT;
    @DS_ORM protected boolean autoScroll = true;
    @DS_ORM protected String fontFamily = "Consolas";
    @DS_ORM protected int fontSize = 10;
    @DS_ORM protected int fontStyle = 0;
    @DS_ORM protected int timeColWidth = 180;
    @DS_ORM protected int levelColWidth = 60;
    @DS_ORM protected int sourceColWidth = 250;

    // Runtime-only state (not persisted)
    private Level levelFilterParsed = Level.TRACE;

    // Status bar section
    private Label statusLabel;

    // Direct Map instead of wrapper class
    private Map<String, LogFrameViewClassLevelRowCfg> classLevels = new LinkedHashMap<>();

    public LogFrame(Subapp owner) {
        super(owner);
        createContent();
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
    public void createContent() {
        // Load settings directly into this frame (implements DS_SingleRowCfg)
        loadCfg();

        // Parse level filter string to Level object
        levelFilterParsed = Level.toLevel(levelFilter, Level.TRACE);

        // Load per-class view levels
        classLevels = new LinkedHashMap<>();
        AppCfgJson.load(classLevels, LogFrameViewClassLevelRowCfg.class);

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 2;
        setLayout(layout);

        // Create toolbar
        createToolbar();

        // Create color for ERROR level messages
        errorColor = new Color(getDisplay(), 220, 50, 50);
        continuationColor = new Color(getDisplay(), 140, 140, 140);

        // Create log table
        logTable = new LogTable(this, SWT.BORDER | SWT.FULL_SELECTION | SWT.VIRTUAL);
        logTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        logTable.addColumn(new DSColumn(LogCol.TIME, "Time", DSColumnType.TEXT, timeColWidth, false, null, null));
        logTable.addColumn(new DSColumn(LogCol.LEVEL, "Level", DSColumnType.TEXT, levelColWidth, false, null, null));
        logTable.addColumn(new DSColumn(LogCol.SOURCE, "Source", DSColumnType.TEXT, sourceColWidth, false, null, null));
        logTable.addColumn(new DSColumn(LogCol.MESSAGE, "Message", DSColumnType.TEXT, 100, false, null, null, true));

        logTable.setModel(new LogTableModel());

        // Context menu
        createContextMenu();

        // Keyboard shortcuts
        logTable.getTable().addListener(SWT.KeyDown, e -> {
            if ((e.stateMask & SWT.CTRL) != 0 && e.keyCode == 'f') {
                openFindDialog();
            }
        });

        // Double-click a row to inspect the full log record
        logTable.getTable().addListener(SWT.MouseDoubleClick, e -> {
            LogDisplayRow row = logTable.getSelection();
            if (row != null) {
                openMessageDetails(row.getEvent());
            }
        });

        // Load log font from settings
        loadLogFont();

        // Dispose resources when table is disposed
        logTable.addDisposeListener(e -> {
            if (logFont != null && !logFont.isDisposed()) {
                logFont.dispose();
            }
            if (errorColor != null && !errorColor.isDisposed()) {
                errorColor.dispose();
            }
            if (continuationColor != null && !continuationColor.isDisposed()) {
                continuationColor.dispose();
            }
            UIAppender.removeUIListener(this);
        });

        // Load history from UIAppender's buffer
        loadHistoryFromUIAppender();

        // Register as log listener for future events
        UIAppender.addUIListener(this);
        log.debug("LogFrame created and listening for log events");

        // Create status bar section
        var statusSection = getApp().getStatusBar().addLeftSection();
        statusLabel = new Label(statusSection.getComposite(), SWT.NONE);
        statusLabel.setText("");
        updateStatusBar();
    }

    /**
     * Load existing events from UIAppender's ring buffer.
     * Called once during createContent() to populate history.
     */
    private void loadHistoryFromUIAppender() {
        UIAppender appender = UIAppender.getInstance();
        if (appender == null) {
            return;
        }

        List<ILoggingEvent> history = appender.getEvents();
        synchronized (eventsLock) {
            events.addAll(history);
            trimBuffer();
            rebuildFilteredEvents();
        }

        refreshTable();
    }

    private void createToolbar() {
        toolbar = new Composite(this, SWT.NONE);
        GridLayout toolbarLayout = new GridLayout(4, false);
        toolbarLayout.marginWidth = 5;
        toolbarLayout.marginHeight = 3;
        toolbarLayout.horizontalSpacing = 5;
        toolbar.setLayout(toolbarLayout);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Text filter
        Label filterLabel = new Label(toolbar, SWT.NONE);
        filterLabel.setText("Filter:");

        filterText = new Text(toolbar, SWT.BORDER | SWT.SEARCH);
        GridData textFilterData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        textFilterData.minimumWidth = 150;
        filterText.setLayoutData(textFilterData);
        filterText.setMessage("Filter...");
        filterText.setText(textFilter);
        filterText.addListener(SWT.Modify, e -> {
            textFilter = filterText.getText();
            rerenderLog();
        });

        // Clear filter button
        clearFilterButton = new Button(toolbar, SWT.PUSH);
        clearFilterButton.setText("\u00D7"); // ×
        clearFilterButton.setToolTipText("Clear filter");
        clearFilterButton.addListener(SWT.Selection, e -> filterText.setText(""));

        // Settings button
        settingsButton = new Button(toolbar, SWT.PUSH);
        settingsButton.setText("\u2699"); // ⚙
        settingsButton.setToolTipText("View Settings...");
        settingsButton.addListener(SWT.Selection, e -> openViewSettingsDialog());
    }

    public void setTextFilter(String filter) {
        if (filterText != null && !filterText.isDisposed()) {
            filterText.setText(filter != null ? filter : "");
            // Do exactly what the Modify listener does
            textFilter = filterText.getText();
            rerenderLog();
        }
    }

    private void createContextMenu() {
        Menu contextMenu = new Menu(logTable.getTable());
        logTable.getTable().setMenu(contextMenu);

        MenuItem detailsItem = new MenuItem(contextMenu, SWT.PUSH);
        detailsItem.setText("Details...");
        detailsItem.addListener(SWT.Selection, e -> {
            LogDisplayRow row = logTable.getSelection();
            if (row != null) {
                openMessageDetails(row.getEvent());
            }
        });

        MenuItem findItem = new MenuItem(contextMenu, SWT.PUSH);
        findItem.setText("Find...\tCtrl+F");
        findItem.addListener(SWT.Selection, e -> openFindDialog());

        new MenuItem(contextMenu, SWT.SEPARATOR);

        MenuItem copyItem = new MenuItem(contextMenu, SWT.PUSH);
        copyItem.setText("Copy\tCtrl+C");
        copyItem.addListener(SWT.Selection, e -> copySelectedRow());

        MenuItem copyClassMethodItem = new MenuItem(contextMenu, SWT.PUSH);
        copyClassMethodItem.setText("Copy Class.Method");
        copyClassMethodItem.addListener(SWT.Selection, e -> copyClassAndMethod());

        new MenuItem(contextMenu, SWT.SEPARATOR);

        autoScrollItem = new MenuItem(contextMenu, SWT.CHECK);
        autoScrollItem.setText("Auto-scroll");
        autoScrollItem.setSelection(autoScroll);
        autoScrollItem.addListener(SWT.Selection, e -> {
            autoScroll = autoScrollItem.getSelection();
            if (autoScroll) {
                scrollToBottom();
            }
            updateStatusBar();
        });

        // Sync checkbox state every time the menu opens
        contextMenu.addListener(SWT.Show, e -> autoScrollItem.setSelection(autoScroll));

        new MenuItem(contextMenu, SWT.SEPARATOR);

        // Set Log Level for the class that produced the right-clicked row
        MenuItem setLogLevelItem = new MenuItem(contextMenu, SWT.PUSH);
        setLogLevelItem.setText("Set Log Level...");
        setLogLevelItem.addListener(SWT.Selection, e -> openLoggingOptionsForSelectedRow());

        MenuItem configureLoggingItem = new MenuItem(contextMenu, SWT.PUSH);
        configureLoggingItem.setText("Configure Logging...");
        configureLoggingItem.addListener(SWT.Selection, e -> getApp().openLoggingOptions(null));
    }

    /**
     * Build a full, settings-independent dump of every field of a log record.
     */
    private String formatEventDetails(ILoggingEvent event) {
        StringBuilder sb = new StringBuilder();
        sb.append("Time    : ").append(formatTimestamp(event)).append('\n');
        sb.append("Level   : ").append(event.getLevel()).append('\n');
        sb.append("Logger  : ").append(event.getLoggerName()).append('\n');
        sb.append("Thread  : ").append(event.getThreadName()).append('\n');
        sb.append("Source  : ").append(getClassName(event)).append('.')
                .append(getMethodName(event)).append(':').append(getLineNumber(event)).append('\n');

        var markers = event.getMarkerList();
        sb.append("Markers : ").append(markers == null || markers.isEmpty() ? "(none)" : markers.toString()).append('\n');

        Map<String, String> mdc = event.getMDCPropertyMap();
        if (mdc == null || mdc.isEmpty()) {
            sb.append("MDC     : (none)\n");
        } else {
            StringBuilder m = new StringBuilder();
            for (Map.Entry<String, String> en : mdc.entrySet()) {
                if (m.length() > 0) m.append(", ");
                m.append(en.getKey()).append('=').append(en.getValue());
            }
            sb.append("MDC     : ").append(m).append('\n');
        }

        sb.append('\n').append("Message:\n").append(event.getFormattedMessage()).append('\n');

        IThrowableProxy throwableProxy = event.getThrowableProxy();
        sb.append('\n').append("Stack trace:\n");
        sb.append(throwableProxy != null ? formatThrowable(throwableProxy) : "(none)");

        return sb.toString();
    }

    /**
     * Open a modal dialog showing every field of a single log record.
     */
    private void openMessageDetails(ILoggingEvent event) {
        if (event == null) return;

        Shell shell = new Shell(getShell(), SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText("Log Message");
        shell.setLayout(new GridLayout(1, false));

        Text details = new Text(shell, SWT.BORDER | SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.H_SCROLL);
        details.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        details.setText(formatEventDetails(event));
        if (logFont != null && !logFont.isDisposed()) {
            details.setFont(logFont);
        }

        Composite buttons = new Composite(shell, SWT.NONE);
        buttons.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        buttons.setLayout(new GridLayout(2, true));

        Button copyBtn = new Button(buttons, SWT.PUSH);
        copyBtn.setText("Copy");
        copyBtn.setLayoutData(new GridData(80, SWT.DEFAULT));
        copyBtn.addListener(SWT.Selection, e -> {
            Clipboard clipboard = new Clipboard(getDisplay());
            clipboard.setContents(
                    new Object[]{details.getText()},
                    new Transfer[]{TextTransfer.getInstance()});
            clipboard.dispose();
        });

        Button closeBtn = new Button(buttons, SWT.PUSH);
        closeBtn.setText("Close");
        closeBtn.setLayoutData(new GridData(80, SWT.DEFAULT));
        closeBtn.addListener(SWT.Selection, e -> shell.close());

        shell.setDefaultButton(closeBtn);
        shell.pack();
        shell.setSize(Math.max(600, shell.getSize().x), Math.max(400, shell.getSize().y));

        var pb = getShell().getBounds();
        var ds = shell.getSize();
        shell.setLocation(pb.x + (pb.width - ds.x) / 2, pb.y + (pb.height - ds.y) / 2);

        shell.open();
        Display display = getShell().getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) display.sleep();
        }
    }

    /**
     * Open logging options dialog pre-filtered to the class of the selected row.
     */
    private void openLoggingOptionsForSelectedRow() {
        LogDisplayRow row = logTable.getSelection();
        if (row == null) {
            getApp().openLoggingOptions(null);
            return;
        }
        String className = getClassName(row.getEvent());
        getApp().openLoggingOptions(className);
    }

    /**
     * Copy the selected row's formatted text to clipboard.
     */
    private void copySelectedRow() {
        LogDisplayRow row = logTable.getSelection();
        if (row == null) return;

        String formatted = formatEventFullLine(row.getEvent());
        Clipboard clipboard = new Clipboard(getDisplay());
        clipboard.setContents(
                new Object[]{formatted},
                new Transfer[]{TextTransfer.getInstance()});
        clipboard.dispose();
    }

    private void copyClassAndMethod() {
        LogDisplayRow row = logTable.getSelection();
        if (row == null) return;

        ILoggingEvent event = row.getEvent();
        String className = getSimpleClassName(getClassName(event));
        String methodName = getMethodName(event);
        String text = className + "." + methodName;

        Clipboard clipboard = new Clipboard(getDisplay());
        clipboard.setContents(
                new Object[]{text},
                new Transfer[]{TextTransfer.getInstance()});
        clipboard.dispose();
    }

    private void loadLogFont() {
        logFont = new Font(getDisplay(), fontFamily, fontSize, fontStyle);
        logTable.getTable().setFont(logFont);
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
     * Reload view and re-render log display.
     */
    public void reloadViewLevelSettings() {
        levelFilterParsed = Level.toLevel(levelFilter, Level.TRACE);
        rerenderLog();
    }

    /**
     * Apply new view settings from the settings dialog.
     * Fields are persisted directly (this class implements DS_SingleRowCfg).
     */
    public void applyViewSettings(boolean showTimestamp, boolean showLevel, boolean showClass,
                                   boolean showMethod, boolean showLine, boolean useFullClass,
                                   int bufferLimit) {
        this.showTimestamp = showTimestamp;
        this.showLevel = showLevel;
        this.showClass = showClass;
        this.showMethod = showMethod;
        this.showLine = showLine;
        this.useFullClass = useFullClass;
        this.maxRecords = bufferLimit;

        // Trim buffer if needed and re-render
        trimBuffer();
        rerenderLog();
    }

    // ======================== ILoggingEvent Handling ========================

    /**
     * Receives log events from UIAppender.
     */
    @Override
    public void onLoggingEvent(ILoggingEvent event) {
        if (logTable == null || logTable.isDisposed()) {
            return;
        }

        synchronized (eventsLock) {
            events.add(event);
            trimBuffer();

            if (passesFilter(event)) {
                filteredEvents.add(event);
            }
        }

        // Only render if frame is visible - otherwise just buffer
        FrameState state = getFrameState();
        if (state != FrameState.ROUTED_FOREGROUND && state != FrameState.ACTIVE_FOCUS) {
            return;
        }

        if (passesFilter(event)) {
            logTable.getDisplay().asyncExec(() -> {
                if (logTable.isDisposed()) return;
                appendEvent(event);
            });
        }
    }

    /**
     * Extract class name from ILoggingEvent's caller data.
     */
    private String getClassName(ILoggingEvent event) {
        StackTraceElement[] callerData = event.getCallerData();
        if (callerData != null && callerData.length > 0) {
            return callerData[0].getClassName();
        }
        return event.getLoggerName(); // Fallback to logger name
    }

    /**
     * Extract method name from ILoggingEvent's caller data.
     */
    private String getMethodName(ILoggingEvent event) {
        StackTraceElement[] callerData = event.getCallerData();
        if (callerData != null && callerData.length > 0) {
            return callerData[0].getMethodName();
        }
        return "";
    }

    /**
     * Extract line number from ILoggingEvent's caller data.
     */
    private int getLineNumber(ILoggingEvent event) {
        StackTraceElement[] callerData = event.getCallerData();
        if (callerData != null && callerData.length > 0) {
            return callerData[0].getLineNumber();
        }
        return 0;
    }

    /**
     * Get simple class name (last part after the last dot).
     */
    private String getSimpleClassName(String fullClassName) {
        if (fullClassName == null) return "";
        int dot = fullClassName.lastIndexOf('.');
        return dot >= 0 ? fullClassName.substring(dot + 1) : fullClassName;
    }

    private boolean passesFilter(ILoggingEvent event) {
        String className = getClassName(event);
        Level eventLevel = event.getLevel();

        // Check per-class view level threshold
        Level classThreshold = getClassViewLevel(className);
        if (classThreshold != null) {
            // Check if event meets per-class threshold
            if (!eventLevel.isGreaterOrEqual(classThreshold)) {
                return false;
            }
        }

        // Toolbar level filter
        if (!eventLevel.isGreaterOrEqual(levelFilterParsed)) {
            return false;
        }

        // Text filter — matches against class, method, message, level
        if (textFilter != null && !textFilter.isEmpty()) {
            String lower = textFilter.toLowerCase();
            String message = event.getFormattedMessage();
            String methodName = getMethodName(event);
            String level = eventLevel.toString();
            String source = formatSource(event);
            boolean matches = (className != null && className.toLowerCase().contains(lower))
                    || (source != null && source.toLowerCase().contains(lower))
                    || (methodName != null && methodName.toLowerCase().contains(lower))
                    || (message != null && message.toLowerCase().contains(lower))
                    || level.toLowerCase().contains(lower);
            if (!matches) {
                return false;
            }
        }

        return true;
    }

    /**
     * Get the effective view level for a class (checks inheritance).
     */
    private Level getClassViewLevel(String className) {
        // Check direct class setting
        LogFrameViewClassLevelRowCfg row = classLevels.get(className);
        if (row != null && row.getLoggingLevel() != DS_LoggingLevel.DEFAULT) {
            return dsLevelToLogback(row.getLoggingLevel());
        }

        // Check parent packages for inherited setting
        String parentPath = className;
        while (parentPath != null && parentPath.contains(".")) {
            parentPath = parentPath.substring(0, parentPath.lastIndexOf('.'));
            LogFrameViewClassLevelRowCfg parentRow = classLevels.get(parentPath);
            if (parentRow != null && parentRow.getLoggingLevel() != DS_LoggingLevel.DEFAULT) {
                return dsLevelToLogback(parentRow.getLoggingLevel());
            }
        }

        return null; // No explicit setting - use default (show all)
    }

    // ======================== Formatting ========================

    /**
     * Format timestamp for the Time column.
     */
    private String formatTimestamp(ILoggingEvent event) {
        Instant instant = Instant.ofEpochMilli(event.getTimeStamp());
        ZonedDateTime zdt = instant.atZone(ZoneId.systemDefault());
        return String.format("%04d-%02d-%02d %02d:%02d:%02d.%03d",
                zdt.getYear(), zdt.getMonthValue(), zdt.getDayOfMonth(),
                zdt.getHour(), zdt.getMinute(), zdt.getSecond(),
                zdt.getNano() / 1_000_000);
    }

    /**
     * Format source info (class.method:line) for the Source column.
     */
    private String formatSource(ILoggingEvent event) {
        StringBuilder sb = new StringBuilder();
        String className = getClassName(event);
        String methodName = getMethodName(event);
        int lineNumber = getLineNumber(event);

        if (showClass) {
            sb.append(useFullClass ? className : getSimpleClassName(className));
        }

        if (showMethod && methodName != null && !methodName.isEmpty()) {
            if (showClass) sb.append(".");
            sb.append(methodName);
        }

        if (showLine && lineNumber > 0) {
            sb.append(":").append(lineNumber);
        }

        return sb.toString();
    }

    /**
     * Format message for the Message column.
     * Includes exception class and message (first line) if present.
     */
    private String formatMessage(ILoggingEvent event) {
        String message = event.getFormattedMessage();
        IThrowableProxy throwableProxy = event.getThrowableProxy();
        if (throwableProxy != null) {
            String exMessage = throwableProxy.getMessage();
            if (exMessage != null) {
                message += " | " + throwableProxy.getClassName() + ": " + exMessage;
            } else {
                message += " | " + throwableProxy.getClassName();
            }
        }
        return message;
    }

    /**
     * Format a full single-line representation of an event (for clipboard copy).
     */
    private String formatEventFullLine(ILoggingEvent event) {
        StringBuilder sb = new StringBuilder();

        if (showTimestamp) {
            sb.append("[").append(formatTimestamp(event)).append("]");
        }

        if (showLevel) {
            if (sb.length() > 0) sb.append(" ");
            sb.append("[").append(event.getLevel().toString()).append("]");
        }

        String source = formatSource(event);
        if (!source.isEmpty()) {
            if (sb.length() > 0) sb.append(" ");
            sb.append("[").append(source).append("]");
        }

        if (sb.length() > 0) sb.append(" ");
        sb.append(event.getFormattedMessage());

        IThrowableProxy throwableProxy = event.getThrowableProxy();
        if (throwableProxy != null) {
            sb.append("\n").append(formatThrowable(throwableProxy));
        }

        return sb.toString();
    }

    /**
     * Format a throwable proxy to a string with stack trace.
     */
    private String formatThrowable(IThrowableProxy throwableProxy) {
        StringBuilder sb = new StringBuilder();
        formatThrowableRecursive(sb, throwableProxy, "");
        return sb.toString();
    }

    /**
     * Recursively format throwable and its causes.
     */
    private void formatThrowableRecursive(StringBuilder sb, IThrowableProxy proxy, String prefix) {
        sb.append(prefix).append(proxy.getClassName());
        if (proxy.getMessage() != null) {
            sb.append(": ").append(proxy.getMessage());
        }
        sb.append("\n");

        StackTraceElementProxy[] stackTrace = proxy.getStackTraceElementProxyArray();
        if (stackTrace != null) {
            for (StackTraceElementProxy step : stackTrace) {
                sb.append(prefix).append("\tat ").append(step.getSTEAsString()).append("\n");
            }
        }

        IThrowableProxy[] suppressed = proxy.getSuppressed();
        if (suppressed != null) {
            for (IThrowableProxy sup : suppressed) {
                sb.append(prefix).append("Suppressed: ");
                formatThrowableRecursive(sb, sup, prefix + "\t");
            }
        }

        IThrowableProxy cause = proxy.getCause();
        if (cause != null) {
            sb.append(prefix).append("Caused by: ");
            formatThrowableRecursive(sb, cause, prefix);
        }
    }

    // ======================== Display Row Splitting ========================

    /**
     * Build one or more display rows from a single logging event.
     * Multi-line messages and stack traces produce continuation rows.
     */
    private List<LogDisplayRow> buildDisplayRows(ILoggingEvent event) {
        List<LogDisplayRow> rows = new ArrayList<>();

        String message = event.getFormattedMessage();
        String[] lines = message.split("\n");

        // First line is the primary row
        rows.add(new LogDisplayRow(event, lines[0], true));

        // Remaining message lines are continuation rows
        for (int i = 1; i < lines.length; i++) {
            rows.add(new LogDisplayRow(event, "  " + lines[i], false));
        }

        // Stack trace lines as continuation rows
        IThrowableProxy throwableProxy = event.getThrowableProxy();
        if (throwableProxy != null) {
            String stackTrace = formatThrowable(throwableProxy);
            for (String line : stackTrace.split("\n")) {
                if (!line.isEmpty()) {
                    rows.add(new LogDisplayRow(event, "  " + line, false));
                }
            }
        }

        return rows;
    }

    // ======================== Scrolling ========================

    /**
     * Scroll the log table to the bottom.
     */
    private void scrollToBottom() {
        Table swtTable = logTable.getTable();
        int count = swtTable.getItemCount();
        if (count > 0) {
            swtTable.showItem(swtTable.getItem(count - 1));
        }
    }

    // ======================== Append single event ========================

    /**
     * Append a single event as a new row. No rebuild.
     */
    private void appendEvent(ILoggingEvent event) {
        List<LogDisplayRow> rows = buildDisplayRows(event);
        synchronized (eventsLock) {
            displayRows.addAll(rows);
        }
        for (LogDisplayRow row : rows) {
            logTable.addRow(row);
        }

        if (autoScroll) {
            Table swtTable = logTable.getTable();
            int count = swtTable.getItemCount();
            if (count > 0) {
                // Scroll to the primary row (event header), not the last continuation line
                swtTable.showItem(swtTable.getItem(count - rows.size()));
            }
        }

        updateStatusBar();
    }

    // ======================== Table refresh (full rebuild) ========================

    /**
     * Rebuild filtered events list from the full events list.
     * Must be called under eventsLock.
     */
    private void rebuildFilteredEvents() {
        filteredEvents.clear();
        displayRows.clear();
        for (ILoggingEvent event : events) {
            if (passesFilter(event)) {
                filteredEvents.add(event);
                displayRows.addAll(buildDisplayRows(event));
            }
        }
    }

    private void refreshTable() {
        if (logTable == null || logTable.isDisposed()) return;

        Table swtTable = logTable.getTable();
        int topIndex = swtTable.getTopIndex();

        logTable.refresh();

        if (autoScroll) {
            int count = swtTable.getItemCount();
            if (count > 0) {
                // Find the last primary row (event header) to scroll to
                int target = count - 1;
                for (int i = count - 1; i >= 0; i--) {
                    LogDisplayRow row = (LogDisplayRow) swtTable.getItem(i).getData();
                    if (row.isPrimary()) {
                        target = i;
                        break;
                    }
                }
                swtTable.showItem(swtTable.getItem(target));
            }
        } else {
            // Restore scroll position — refresh() calls removeAll() which resets to top
            swtTable.setTopIndex(topIndex);
        }

        updateStatusBar();
    }

    private void rerenderLog() {
        if (logTable == null || logTable.isDisposed()) return;

        synchronized (eventsLock) {
            rebuildFilteredEvents();
        }

        logTable.getDisplay().asyncExec(() -> {
            if (logTable.isDisposed()) return;
            refreshTable();
        });
    }

    private void trimBuffer() {
        synchronized (eventsLock) {
            if (maxRecords > 0 && events.size() > maxRecords) {
                int toRemove = events.size() - maxRecords;
                for (int i = 0; i < toRemove; i++) {
                    events.remove(0);
                }
            }
        }
    }

    // ======================== Buffer Stats ========================

    /**
     * Get current event count.
     */
    public int getRecordCount() {
        synchronized (eventsLock) {
            return events.size();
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
     * Get the class levels map.
     */
    public Map<String, LogFrameViewClassLevelRowCfg> getClassLevels() {
        return classLevels;
    }

    /**
     * Apply per-class view levels.
     */
    public void applyClassViewLevels(Map<String, DS_LoggingLevel> newLevels) {
        classLevels.clear();
        for (Map.Entry<String, DS_LoggingLevel> entry : newLevels.entrySet()) {
            if (entry.getValue() != DS_LoggingLevel.DEFAULT) {
                classLevels.put(entry.getKey(), new LogFrameViewClassLevelRowCfg(entry.getKey(), entry.getValue()));
            }
        }
    }

    // ======================== Dialogs ========================

    private void openViewSettingsDialog() {
        DefaultSubapp subapp = (DefaultSubapp) getOwnerSubapp();
        LogViewTabProducer producer = subapp.getLogViewTabProducer();
        OptionsDlg dialog = new OptionsDlg(getShell(), producer);
        dialog.open();
    }

    private void openFindDialog() {
        new FindDialog(getShell()).open();
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        // Became visible (tab selected): render buffered log events
        if (t.becameVisible()) {
            log.trace("LogFrame became visible");
            rerenderLog();
            updateStatusBar();
        }
    }

    @Override
    public void loadPersistenceSuffix(ObjectNode suffix) {
        super.loadPersistenceSuffix(suffix);
        if (filterText != null && !filterText.isDisposed()) {
            filterText.setText(textFilter != null ? textFilter : "");
        }
        levelFilterParsed = Level.toLevel(levelFilter, Level.TRACE);
        applyColumnWidths();
        rerenderLog();
        updateStatusBar();
    }

    private void captureColumnWidths() {
        if (logTable == null || logTable.isDisposed()) return;
        TableColumn[] cols = logTable.getTable().getColumns();
        if (cols.length >= 3) {
            timeColWidth = cols[0].getWidth();
            levelColWidth = cols[1].getWidth();
            sourceColWidth = cols[2].getWidth();
        }
    }

    private void applyColumnWidths() {
        if (logTable == null || logTable.isDisposed()) return;
        TableColumn[] cols = logTable.getTable().getColumns();
        if (cols.length >= 3) {
            cols[0].setWidth(timeColWidth);
            cols[1].setWidth(levelColWidth);
            cols[2].setWidth(sourceColWidth);
        }
    }

    @Override
    public ObjectNode getPersistenceSuffix() {
        captureColumnWidths();
        return super.getPersistenceSuffix();
    }

    @Override
    public void saveInnerUISettings() {
        captureColumnWidths();

        // Save this frame's settings (implements DS_SingleRowCfg)
        saveCfg();

        // Save per-class view levels
        AppCfgJson.save(classLevels, LogFrameViewClassLevelRowCfg.class);
    }

    private void updateStatusBar() {
        if (statusLabel == null || statusLabel.isDisposed()) return;
        String status = autoScroll ? "Auto-scroll: ON" : "Auto-scroll: OFF";
        status += " | Records: " + getRecordCount();
        statusLabel.setText(status);
        statusLabel.getParent().requestLayout();
    }

    // ======================== Log Table (DSTable subclass) ========================

    /**
     * DSTable subclass that colors ERROR rows red.
     */
    private class LogTable extends DSTable<LogDisplayRow> {

        public LogTable(Composite parent, int style) {
            super(parent, style);
        }

        @Override
        protected void updateTableItem(TableItem tableItem, LogDisplayRow row) {
            super.updateTableItem(tableItem, row);
            if (!row.isPrimary()) {
                tableItem.setForeground(continuationColor);
            } else if (row.getEvent().getLevel() == Level.ERROR) {
                tableItem.setForeground(errorColor);
            }
        }
    }

    // ======================== Table Model ========================

    private class LogTableModel implements DSTableModel<LogDisplayRow> {

        @Override
        public List<LogDisplayRow> getItems() {
            synchronized (eventsLock) {
                return new ArrayList<>(displayRows);
            }
        }

        @Override
        public Object getValue(LogDisplayRow row, Enum<?> columnId) {
            if (!row.isPrimary()) {
                return columnId == LogCol.MESSAGE ? row.getMessageLine() : "";
            }
            ILoggingEvent event = row.getEvent();
            return switch ((LogCol) columnId) {
                case TIME -> formatTimestamp(event);
                case LEVEL -> event.getLevel().toString();
                case SOURCE -> formatSource(event);
                case MESSAGE -> row.getMessageLine();
            };
        }

        @Override
        public void setValue(LogDisplayRow row, Enum<?> columnId, Object value) {
            // Read-only table
        }
    }

    // ======================== Find Dialog ========================

    private class FindDialog extends Dialog {
        private String lastSearchTerm = "";
        private int lastRowIndex = -1;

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
            findNextBtn.addListener(SWT.Selection, e -> findNext(searchText.getText(), caseSensitive.getSelection()));

            Button findPrevBtn = new Button(buttons, SWT.PUSH);
            findPrevBtn.setText("Find Prev");
            findPrevBtn.setLayoutData(new GridData(80, SWT.DEFAULT));
            findPrevBtn.addListener(SWT.Selection, e -> findPrevious(searchText.getText(), caseSensitive.getSelection()));

            Button closeBtn = new Button(buttons, SWT.PUSH);
            closeBtn.setText("Close");
            closeBtn.setLayoutData(new GridData(80, SWT.DEFAULT));
            closeBtn.addListener(SWT.Selection, e -> shell.close());

            searchText.addListener(SWT.DefaultSelection, e -> findNext(searchText.getText(), caseSensitive.getSelection()));

            shell.pack();
            shell.open();

            Display display = parent.getDisplay();
            while (!shell.isDisposed()) {
                if (!display.readAndDispatch()) {
                    display.sleep();
                }
            }
        }

        private boolean rowMatchesTerm(int rowIndex, String term, boolean caseSensitiveFlag) {
            Table swtTable = logTable.getTable();
            if (rowIndex < 0 || rowIndex >= swtTable.getItemCount()) return false;

            TableItem item = swtTable.getItem(rowIndex);
            for (int col = 0; col < swtTable.getColumnCount(); col++) {
                String cellText = item.getText(col);
                if (!caseSensitiveFlag) {
                    cellText = cellText.toLowerCase();
                }
                if (cellText.contains(term)) {
                    return true;
                }
            }
            return false;
        }

        private void findNext(String searchTerm, boolean caseSensitiveFlag) {
            if (searchTerm.isEmpty()) return;
            lastSearchTerm = searchTerm;
            String term = caseSensitiveFlag ? searchTerm : searchTerm.toLowerCase();

            Table swtTable = logTable.getTable();
            int count = swtTable.getItemCount();
            if (count == 0) return;

            int startRow = lastRowIndex + 1;
            for (int i = 0; i < count; i++) {
                int rowIndex = (startRow + i) % count;
                if (rowMatchesTerm(rowIndex, term, caseSensitiveFlag)) {
                    lastRowIndex = rowIndex;
                    swtTable.setSelection(rowIndex);
                    swtTable.showSelection();
                    return;
                }
            }

            log.debug("Find: not found: {}", searchTerm);
        }

        private void findPrevious(String searchTerm, boolean caseSensitiveFlag) {
            if (searchTerm.isEmpty()) return;
            lastSearchTerm = searchTerm;
            String term = caseSensitiveFlag ? searchTerm : searchTerm.toLowerCase();

            Table swtTable = logTable.getTable();
            int count = swtTable.getItemCount();
            if (count == 0) return;

            int startRow = lastRowIndex - 1;
            if (startRow < 0) startRow = count - 1;
            for (int i = 0; i < count; i++) {
                int rowIndex = (startRow - i + count) % count;
                if (rowMatchesTerm(rowIndex, term, caseSensitiveFlag)) {
                    lastRowIndex = rowIndex;
                    swtTable.setSelection(rowIndex);
                    swtTable.showSelection();
                    return;
                }
            }

            log.debug("Find: not found: {}", searchTerm);
        }
    }
}
