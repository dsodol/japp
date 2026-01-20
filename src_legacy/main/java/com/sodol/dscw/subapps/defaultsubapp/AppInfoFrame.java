package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.ui.dstable.DSColumn;
import com.sodol.dscw.ui.dstable.DSColumnType;
import com.sodol.dscw.ui.dstable.DSTable;
import com.sodol.dscw.ui.dstable.DSTableModel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.MonitorInfo;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Displays application information with two tabs:
 * <ul>
 *   <li><b>Threads:</b> Thread table with stack trace viewer (auto-refresh)</li>
 *   <li><b>Settings:</b> Raw SQLite database browser for settings2.db</li>
 * </ul>
 */
public class AppInfoFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int AUTO_REFRESH_INTERVAL_MS = 1000;
    private static final int TAB_THREADS = 0;
    private static final int TAB_SETTINGS = 1;

    private AppInfoFrameSettings settings;

    // Tab folder
    private CTabFolder tabFolder;

    // =========================================================================
    // Threads tab
    // =========================================================================

    private enum Col {
        ID, NAME, OWNER_SUBAPP, OWNER_FRAME, STATE, DAEMON, PRI, BLOCKED_COUNT, BLOCKED_TIME,
        WAITED_COUNT, WAITED_TIME, LOCK, LOCK_OWNER_ID, LOCK_OWNER,
        IN_NATIVE, SUSPENDED
    }

    private final ThreadMXBean threadMXBean;
    private final List<ThreadInfo> threadInfoList = new ArrayList<>();

    private DSTable<ThreadInfo> threadTable;
    private Text stackTraceText;
    private Button autoRefreshCheckbox;

    // Auto-refresh state
    private Runnable autoRefreshRunnable;
    private boolean autoRefreshActive = false;

    // Dispose queue display
    private Label disposeQueueLabel;

    // =========================================================================
    // Settings tab
    // =========================================================================

    /** Data holder for table list (master view). */
    private record DbTableInfo(String name, int rowCount) {}

    /** Column enum for master table list. */
    private enum DbTableCol { NAME, ROW_COUNT }

    /** Column enum for dynamic detail table (30 columns max). */
    private enum DynCol {
        C0, C1, C2, C3, C4, C5, C6, C7, C8, C9,
        C10, C11, C12, C13, C14, C15, C16, C17, C18, C19,
        C20, C21, C22, C23, C24, C25, C26, C27, C28, C29
    }

    private DSTable<DbTableInfo> dbTableList;           // Master: list of database tables
    private final List<DbTableInfo> dbTableInfoList = new ArrayList<>();

    private Composite dbDetailContainer;                // Container for detail DSTable
    private DSTable<String[]> dbTableContents;          // Detail: contents of selected table (recreated per selection)
    private List<String[]> dbTableRows = new ArrayList<>();
    private String selectedTableName;                   // Currently selected table

    public AppInfoFrame(Subapp owner) {
        super(owner);
        threadMXBean = ManagementFactory.getThreadMXBean();
    }

    @Override
    public FrameId getId() {
        return FrameId.of(DefaultSubapp.class, AppInfoFrame.class, "singleton");
    }

    @Override
    public String getTitle() {
        return "App Info";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public boolean getDefaultPinned() {
        return false;
    }

    @Override
    public void saveInnerUISettings() {
        settings.setAutoRefreshEnabled(autoRefreshCheckbox.getSelection());
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = AppSettings2.load(new AppInfoFrameSettings());

        setLayout(new FillLayout());

        // Create tab folder (tabs at top)
        tabFolder = new CTabFolder(this, SWT.BORDER | SWT.TOP);
        tabFolder.setSimple(false);

        // Tab 1: Threads
        CTabItem threadsTab = new CTabItem(tabFolder, SWT.NONE);
        threadsTab.setText("Threads");
        Composite threadsContent = new Composite(tabFolder, SWT.NONE);
        createThreadsTabContent(threadsContent);
        threadsTab.setControl(threadsContent);

        // Tab 2: Settings (database browser)
        CTabItem settingsTab = new CTabItem(tabFolder, SWT.NONE);
        settingsTab.setText("Settings DB");
        Composite settingsContent = new Composite(tabFolder, SWT.NONE);
        createSettingsTabContent(settingsContent);
        settingsTab.setControl(settingsContent);

        // Select threads tab by default
        tabFolder.setSelection(TAB_THREADS);

        // Tab selection listener
        tabFolder.addListener(SWT.Selection, e -> onTabSelected());

        // Stop auto-refresh on dispose
        addDisposeListener(e -> stopAutoRefresh());

        log.debug("AppInfoFrame content created");
    }

    /**
     * Create the Threads tab content (original functionality).
     */
    private void createThreadsTabContent(Composite parent) {
        parent.setLayout(new GridLayout(1, false));

        Font appFont = this.getApp().getAppFont();

        // Top section: General info + Auto-refresh checkbox
        Composite topSection = new Composite(parent, SWT.NONE);
        topSection.setLayout(new GridLayout(2, false));
        topSection.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        // Left: General info
        Composite infoComposite = new Composite(topSection, SWT.NONE);
        infoComposite.setLayout(new GridLayout(1, false));
        infoComposite.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Fresh start notification
        Label freshStartLabel = new Label(infoComposite, SWT.NONE);
        freshStartLabel.setText(AppSettings2.isFreshStart()
            ? "Fresh start - defaults populated"
            : "Settings loaded from database");
        freshStartLabel.setFont(appFont);

        Label appNameLabel = new Label(infoComposite, SWT.NONE);
        appNameLabel.setText("Application: " + this.getApp().getAppName() + "    Build: " + this.getApp().getBuildNumber());
        appNameLabel.setFont(appFont);

        Label wdLabel = new Label(infoComposite, SWT.NONE);
        wdLabel.setText("Working directory: " + this.getApp().getWorkingDirectory());
        wdLabel.setFont(appFont);

        disposeQueueLabel = new Label(infoComposite, SWT.NONE);
        disposeQueueLabel.setText("Dispose queue: " + DisposeQueue.size());
        disposeQueueLabel.setFont(appFont);

        // Right: Auto-refresh checkbox
        autoRefreshCheckbox = new Button(topSection, SWT.CHECK);
        autoRefreshCheckbox.setText("Auto-refresh");
        autoRefreshCheckbox.setSelection(settings.isAutoRefreshEnabled());
        autoRefreshCheckbox.setLayoutData(new GridData(SWT.RIGHT, SWT.TOP, false, false));
        autoRefreshCheckbox.addListener(SWT.Selection, e -> onAutoRefreshCheckboxChanged());

        // Separator
        Label sep = new Label(parent, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // SashForm for master/detail
        SashForm sashForm = new SashForm(parent, SWT.VERTICAL);
        sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Master: Thread table
        createThreadTable(sashForm);

        // Detail: Stack trace
        createStackTraceArea(sashForm);

        // Set sash weights (60% table, 40% stack trace)
        sashForm.setWeights(new int[]{60, 40});
    }

    /**
     * Create the Settings tab content (database browser).
     */
    private void createSettingsTabContent(Composite parent) {
        parent.setLayout(new GridLayout(1, false));

        Font appFont = this.getApp().getAppFont();

        // Top bar with Refresh button
        Composite topBar = new Composite(parent, SWT.NONE);
        topBar.setLayout(new GridLayout(2, false));
        topBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Label dbPathLabel = new Label(topBar, SWT.NONE);
        dbPathLabel.setText("Database: " + AppSettings2.getDbPath());
        dbPathLabel.setFont(appFont);
        dbPathLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Button refreshButton = new Button(topBar, SWT.PUSH);
        refreshButton.setText("Refresh");
        refreshButton.addListener(SWT.Selection, e -> refreshSettingsTab());

        // Separator
        Label sep = new Label(parent, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Master/detail SashForm
        SashForm sashForm = new SashForm(parent, SWT.VERTICAL);
        sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Master: Table list (DSTable)
        createDbTableListTable(sashForm);

        // Detail: Container for dynamically created DSTable
        dbDetailContainer = new Composite(sashForm, SWT.NONE);
        dbDetailContainer.setLayout(new FillLayout());

        // Set sash weights (30% table list, 70% contents)
        sashForm.setWeights(new int[]{30, 70});
    }

    /**
     * Create the master table list DSTable.
     */
    private void createDbTableListTable(Composite parent) {
        dbTableList = new DSTable<>(parent, SWT.BORDER | SWT.FULL_SELECTION);

        dbTableList.addColumn(new DSColumn(DbTableCol.NAME, "Table Name", DSColumnType.TEXT, 250, false, null, null));
        dbTableList.addColumn(new DSColumn(DbTableCol.ROW_COUNT, "Rows", DSColumnType.INTEGER, 80, false, null, null));

        dbTableList.setModel(new DSTableModel<>() {
            @Override
            public List<DbTableInfo> getItems() {
                return dbTableInfoList;
            }

            @Override
            public Object getValue(DbTableInfo info, Enum<?> column) {
                if (info == null) return "";
                return switch ((DbTableCol) column) {
                    case NAME -> info.name();
                    case ROW_COUNT -> info.rowCount();
                };
            }

            @Override
            public void setValue(DbTableInfo info, Enum<?> column, Object value) {
                // Read-only
            }
        });

        dbTableList.getTable().addListener(SWT.Selection, e -> onTableSelected());
    }

    /**
     * Handle tab selection changes.
     */
    private void onTabSelected() {
        int selectedTab = tabFolder.getSelectionIndex();
        if (selectedTab == TAB_THREADS) {
            // Entering Threads tab
            if (autoRefreshCheckbox.getSelection()) {
                startAutoRefresh();
            } else {
                refreshThreads();
            }
        } else if (selectedTab == TAB_SETTINGS) {
            // Entering Settings tab - stop auto-refresh and refresh settings
            stopAutoRefresh();
            refreshSettingsTab();
        }
    }

    private void createThreadTable(Composite parent) {
        threadTable = new DSTable<>(parent, SWT.BORDER | SWT.FULL_SELECTION);

        // Define all columns
        threadTable.addColumn(new DSColumn(Col.ID, "ID", DSColumnType.INTEGER, 50, false, null, null));
        threadTable.addColumn(new DSColumn(Col.NAME, "Name", DSColumnType.TEXT, 180, false, null, null));
        threadTable.addColumn(new DSColumn(Col.OWNER_SUBAPP, "Owner Subapp", DSColumnType.TEXT, 120, false, null, null));
        threadTable.addColumn(new DSColumn(Col.OWNER_FRAME, "Owner Frame", DSColumnType.TEXT, 80, false, null, null));
        threadTable.addColumn(new DSColumn(Col.STATE, "State", DSColumnType.TEXT, 90, false, null, null));
        threadTable.addColumn(new DSColumn(Col.DAEMON, "Daemon", DSColumnType.TEXT, 60, false, null, null));
        threadTable.addColumn(new DSColumn(Col.PRI, "Pri", DSColumnType.INTEGER, 40, false, null, null));
        threadTable.addColumn(new DSColumn(Col.BLOCKED_COUNT, "Blocked#", DSColumnType.INTEGER, 70, false, null, null));
        threadTable.addColumn(new DSColumn(Col.BLOCKED_TIME, "Blocked Time", DSColumnType.INTEGER, 90, false, null, null));
        threadTable.addColumn(new DSColumn(Col.WAITED_COUNT, "Waited#", DSColumnType.INTEGER, 70, false, null, null));
        threadTable.addColumn(new DSColumn(Col.WAITED_TIME, "Waited Time", DSColumnType.INTEGER, 90, false, null, null));
        threadTable.addColumn(new DSColumn(Col.LOCK, "Lock", DSColumnType.TEXT, 150, false, null, null));
        threadTable.addColumn(new DSColumn(Col.LOCK_OWNER_ID, "Lock Owner ID", DSColumnType.INTEGER, 80, false, null, null));
        threadTable.addColumn(new DSColumn(Col.LOCK_OWNER, "Lock Owner", DSColumnType.TEXT, 120, false, null, null));
        threadTable.addColumn(new DSColumn(Col.IN_NATIVE, "In Native", DSColumnType.TEXT, 70, false, null, null));
        threadTable.addColumn(new DSColumn(Col.SUSPENDED, "Suspended", DSColumnType.TEXT, 70, false, null, null));

        // Set model
        threadTable.setModel(new DSTableModel<>() {
            @Override
            public List<ThreadInfo> getItems() {
                return threadInfoList;
            }

            @Override
            public Object getValue(ThreadInfo info, Enum<?> column) {
                if (info == null) return "";
                return switch ((Col) column) {
                    case ID -> info.getThreadId();
                    case NAME -> info.getThreadName();
                    case OWNER_SUBAPP -> {
                        DSThread dst = findDSThread(info.getThreadId());
                        yield dst != null ? dst.getOwnerSubapp().getClass().getSimpleName() : "";
                    }
                    case OWNER_FRAME -> {
                        DSThread dst = findDSThread(info.getThreadId());
                        if (dst != null && dst.getOwnerFrame() != null) {
                            // Extract instance suffix from frame ID
                            String frameId = dst.getOwnerFrame().getId().toString();
                            int colonIndex = frameId.lastIndexOf(':');
                            yield colonIndex >= 0 ? frameId.substring(colonIndex + 1) : frameId;
                        }
                        yield "";
                    }
                    case STATE -> info.getThreadState().name();
                    case DAEMON -> info.isDaemon() ? "true" : "false";
                    case PRI -> info.getPriority();
                    case BLOCKED_COUNT -> info.getBlockedCount();
                    case BLOCKED_TIME -> info.getBlockedTime();
                    case WAITED_COUNT -> info.getWaitedCount();
                    case WAITED_TIME -> info.getWaitedTime();
                    case LOCK -> info.getLockName() != null ? info.getLockName() : "";
                    case LOCK_OWNER_ID -> info.getLockOwnerId();
                    case LOCK_OWNER -> info.getLockOwnerName() != null ? info.getLockOwnerName() : "";
                    case IN_NATIVE -> info.isInNative() ? "true" : "false";
                    case SUSPENDED -> info.isSuspended() ? "true" : "false";
                };
            }

            @Override
            public void setValue(ThreadInfo info, Enum<?> column, Object value) {
                // Read-only
            }
        });

        // Selection listener to update stack trace
        threadTable.getTable().addListener(SWT.Selection, e -> {
            ThreadInfo selected = threadTable.getSelection();
            updateStackTrace(selected);
        });
    }

    /**
     * Find a DSThread by thread ID. Returns null if not found or not a DSThread.
     */
    private DSThread findDSThread(long threadId) {
        for (DSThread dst : DSThread.getAllThreads()) {
            if (dst.threadId() == threadId) {
                return dst;
            }
        }
        return null;
    }

    private void createStackTraceArea(Composite parent) {
        stackTraceText = new Text(parent, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL | SWT.READ_ONLY);
        stackTraceText.setFont(new Font(getDisplay(), "Consolas", 10, SWT.NORMAL));

        // Dispose font when widget is disposed
        stackTraceText.addDisposeListener(e -> {
            Font font = stackTraceText.getFont();
            if (font != null && !font.isDisposed()) {
                font.dispose();
            }
        });
    }

    private void updateStackTrace(ThreadInfo info) {
        if (info == null) {
            stackTraceText.setText("");
            return;
        }

        StringBuilder sb = new StringBuilder();

        // Header
        sb.append("Thread: ").append(info.getThreadName())
          .append(" (ID: ").append(info.getThreadId()).append(")\n");
        sb.append("State: ").append(info.getThreadState()).append("\n\n");

        // Stack trace
        sb.append("Stack Trace:\n");
        StackTraceElement[] stackTrace = info.getStackTrace();
        if (stackTrace.length == 0) {
            sb.append("  (no stack trace available)\n");
        } else {
            for (StackTraceElement element : stackTrace) {
                sb.append("  at ").append(element.toString()).append("\n");
            }
        }

        // Locked monitors
        MonitorInfo[] monitors = info.getLockedMonitors();
        if (monitors.length > 0) {
            sb.append("\nLocked Monitors:\n");
            for (MonitorInfo monitor : monitors) {
                sb.append("  - ").append(monitor.getClassName())
                  .append(" at depth ").append(monitor.getLockedStackDepth()).append("\n");
            }
        }

        // Locked synchronizers
        LockInfo[] synchronizers = info.getLockedSynchronizers();
        if (synchronizers.length > 0) {
            sb.append("\nLocked Synchronizers:\n");
            for (LockInfo lock : synchronizers) {
                sb.append("  - ").append(lock.getClassName()).append("\n");
            }
        }

        stackTraceText.setText(sb.toString());
    }

    /**
     * Get the currently selected thread ID, or -1 if none selected.
     */
    private long getSelectedThreadId() {
        ThreadInfo selected = threadTable.getSelection();
        return selected != null ? selected.getThreadId() : -1;
    }

    /**
     * Select a thread by ID. Does nothing if not found.
     */
    private void selectThreadById(long threadId) {
        if (threadId < 0) return;

        Table table = threadTable.getTable();
        for (int i = 0; i < table.getItemCount(); i++) {
            TableItem item = table.getItem(i);
            ThreadInfo info = (ThreadInfo) item.getData();
            if (info != null && info.getThreadId() == threadId) {
                table.setSelection(i);
                updateStackTrace(info);
                return;
            }
        }
    }

    private void refreshThreads() {
        //log.trace("refresh threads for AppInfo");

        // Update dispose queue display
        if (disposeQueueLabel != null && !disposeQueueLabel.isDisposed()) {
            disposeQueueLabel.setText("Dispose queue: " + DisposeQueue.size());
        }

        // Save selection and scroll position
        long selectedId = getSelectedThreadId();
        int topIndex = threadTable.getTable().getTopIndex();

        // Use dumpAllThreads for reliable capture of all threads including those blocked in native code
        ThreadInfo[] infos = threadMXBean.dumpAllThreads(true, true);

        threadInfoList.clear();
        for (ThreadInfo info : infos) {
            if (info != null) {
                threadInfoList.add(info);
            }
        }

        // Sort by name by default
        threadInfoList.sort((a, b) -> a.getThreadName().compareToIgnoreCase(b.getThreadName()));

        threadTable.refresh();

        // Restore scroll position and selection
        threadTable.getTable().setTopIndex(topIndex);
        selectThreadById(selectedId);
    }

    // =========================================================================
    // Auto-refresh
    // =========================================================================

    private void startAutoRefresh() {
        if (autoRefreshActive) return;

        autoRefreshActive = true;
        autoRefreshRunnable = this::onAutoRefreshTick;

        // Immediate first refresh
        refreshThreads();

        // Schedule next tick
        getDisplay().timerExec(AUTO_REFRESH_INTERVAL_MS, autoRefreshRunnable);

        log.trace("Auto-refresh started");
    }

    private void onAutoRefreshTick() {
        if (!autoRefreshActive) return;

        refreshThreads();
        getDisplay().timerExec(AUTO_REFRESH_INTERVAL_MS, autoRefreshRunnable);
    }

    private void stopAutoRefresh() {
        autoRefreshActive = false;
        log.trace("Auto-refresh stopped");
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ROUTED_VISIBLE) {
            log.trace("AppInfoFrame activated");
            // Refresh based on current tab
            int selectedTab = tabFolder.getSelectionIndex();
            if (selectedTab == TAB_THREADS) {
                if (autoRefreshCheckbox.getSelection()) {
                    startAutoRefresh();
                } else {
                    refreshThreads();
                }
            } else if (selectedTab == TAB_SETTINGS) {
                refreshSettingsTab();
            }
        } else if (oldState == FrameState.ROUTED_VISIBLE) {
            log.trace("AppInfoFrame deactivated");
            stopAutoRefresh();
        }
    }

    private void onAutoRefreshCheckboxChanged() {
        if (autoRefreshCheckbox.getSelection()) {
            startAutoRefresh();
        } else {
            stopAutoRefresh();
        }
    }

    // =========================================================================
    // Settings tab - Database browser
    // =========================================================================

    /**
     * Refresh the Settings tab - reload table list and contents.
     */
    private void refreshSettingsTab() {
        log.trace("Refreshing settings tab");
        refreshTableList();
    }

    /**
     * Load table list from sqlite_master.
     */
    private void refreshTableList() {
        dbTableInfoList.clear();

        Connection conn = AppSettings2.getConnection();
        if (conn == null) {
            log.warn("Settings database connection not available");
            dbTableList.refresh();
            return;
        }

        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(
                 "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")) {

            while (rs.next()) {
                String tableName = rs.getString("name");

                // Get row count
                int rowCount = 0;
                try (Statement countStmt = conn.createStatement();
                     ResultSet countRs = countStmt.executeQuery(
                         "SELECT COUNT(*) FROM \"" + tableName + "\"")) {
                    if (countRs.next()) {
                        rowCount = countRs.getInt(1);
                    }
                }

                dbTableInfoList.add(new DbTableInfo(tableName, rowCount));
            }

            log.trace("Loaded {} tables", dbTableInfoList.size());

            dbTableList.refresh();

            // Re-select previously selected table if it still exists
            if (selectedTableName != null) {
                for (int i = 0; i < dbTableInfoList.size(); i++) {
                    if (selectedTableName.equals(dbTableInfoList.get(i).name())) {
                        dbTableList.getTable().select(i);
                        showTableContents(selectedTableName);
                        break;
                    }
                }
            }

        } catch (SQLException e) {
            log.error("Failed to load table list", e);
        }
    }

    /**
     * Handle table selection in master list.
     */
    private void onTableSelected() {
        DbTableInfo selected = dbTableList.getSelection();
        if (selected == null) {
            selectedTableName = null;
            disposeDetailTable();
            return;
        }

        selectedTableName = selected.name();
        showTableContents(selectedTableName);
    }

    /**
     * Dispose the current detail DSTable if it exists.
     */
    private void disposeDetailTable() {
        if (dbTableContents != null && !dbTableContents.isDisposed()) {
            dbTableContents.dispose();
            dbTableContents = null;
        }
        dbTableRows.clear();
    }

    /**
     * Display contents of selected table using a fresh DSTable.
     */
    private void showTableContents(String tableName) {
        disposeDetailTable();

        Connection conn = AppSettings2.getConnection();
        if (conn == null) return;

        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT * FROM \"" + tableName + "\"")) {

            ResultSetMetaData meta = rs.getMetaData();
            int colCount = meta.getColumnCount();

            // Collect column names
            String[] columnNames = new String[colCount];
            for (int i = 1; i <= colCount; i++) {
                columnNames[i - 1] = meta.getColumnName(i);
            }

            // Collect rows as String arrays
            dbTableRows = new ArrayList<>();
            while (rs.next()) {
                String[] values = new String[colCount];
                for (int i = 1; i <= colCount; i++) {
                    Object value = rs.getObject(i);
                    values[i - 1] = value != null ? value.toString() : "(null)";
                }
                dbTableRows.add(values);
            }

            // Create new DSTable with dynamic columns
            createDetailTable(columnNames);

            log.trace("Displayed {} rows from table {}", dbTableRows.size(), tableName);

        } catch (SQLException e) {
            log.error("Failed to load table contents: {}", tableName, e);
        }
    }

    /**
     * Create detail DSTable with the given column names.
     */
    private void createDetailTable(String[] columnNames) {
        dbTableContents = new DSTable<>(dbDetailContainer, SWT.BORDER | SWT.FULL_SELECTION);

        // Create columns using DynCol enum
        for (int i = 0; i < columnNames.length && i < DynCol.values().length; i++) {
            dbTableContents.addColumn(new DSColumn(
                DynCol.values()[i], // Use DynCol enum value by index
                columnNames[i],     // Column header from database
                DSColumnType.TEXT,  // All as TEXT for display
                120,                // Default width
                false,              // Not editable
                null, null
            ));
        }

        dbTableContents.setModel(new DSTableModel<>() {
            @Override
            public List<String[]> getItems() {
                return dbTableRows;
            }

            @Override
            public Object getValue(String[] row, Enum<?> column) {
                if (row == null) return "";
                int colIndex = ((DynCol) column).ordinal();
                if (colIndex < 0 || colIndex >= row.length) return "";
                return row[colIndex];
            }

            @Override
            public void setValue(String[] row, Enum<?> column, Object value) {
                // Read-only
            }
        });

        dbTableContents.refresh();
        dbDetailContainer.layout(true);
    }
}
