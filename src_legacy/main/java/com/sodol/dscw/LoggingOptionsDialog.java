package com.sodol.dscw;

import ch.qos.logback.classic.Level;
import com.sodol.dscw.settings2.AppSettingsJson;
import com.sodol.dscw.subapps.defaultsubapp.ClassLogLevelRow;
import com.sodol.dscw.subapps.defaultsubapp.ClassLogLevelsSettings;
import com.sodol.dscw.subapps.defaultsubapp.LogLevel;
import com.sodol.dscw.subapps.defaultsubapp.LoggingSettings;
import com.sodol.dscw.ui.LogLevelTree.ClassLogLevel;
import com.sodol.dscw.ui.LogFilterBar;
import com.sodol.dscw.ui.LogLevelTree;
import com.sodol.infra.AppLogger;
import com.sodol.infra.DebugSettings;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Dialog for logging configuration with hierarchical tree view.
 * Uses LogLevelTree component for efficient owner-draw rendering.
 */
public class LoggingOptionsDialog extends Dialog {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private Shell dialogShell;
    protected final App app;
    private final DebugSettings debugSettings;

    public App getApp() {
        return app;
    }

    private static final String DIALOG_ID = "LoggingOptionsDialog:singleton";

    // Log levels
    private static final String[] LOG_LEVEL_NAMES = {"TRACE", "DEBUG", "INFO", "WARN", "ERROR", "OFF"};
    private static final Level[] LOG_LEVELS = {Level.TRACE, Level.DEBUG, Level.INFO, Level.WARN, Level.ERROR, Level.OFF};

    // Logging detail options
    private static final String[] LOGGING_DETAIL_OPTIONS = {"Class, method and line", "Class and method", "Class only"};
    private static final String[] LOGGING_DETAIL_VALUES = {"line", "method", "class"};

    // Controls
    private Combo loggingDetailCombo;
    private Button loggingModeAppRadio;
    private Button loggingModeClassRadio;
    private Composite appLevelComposite;
    private Combo appLogLevelCombo;
    private Composite classLevelComposite;
    private LogFilterBar filterBar;
    private LogLevelTree logLevelTree;
    private Text debugApiPortText;
    private Text javaDebugPortText;

    private boolean okPressed = false;

    // Initial class to select in tree (from log line right-click)
    private String initialClassName;

    public LoggingOptionsDialog(Shell parent, App app, DebugSettings debugSettings) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        this.app = app;
        this.debugSettings = debugSettings;
        setText("Logging Options");
    }

    /**
     * Set the initial class name to select in the tree when dialog opens.
     * The class name should be a simple name (e.g., "LogFrame") extracted from a log line.
     *
     * @param className the simple class name, or null to open without pre-selection
     */
    public void setInitialClassName(String className) {
        this.initialClassName = className;
    }

    public boolean open() {
        Shell parent = getParent();
        dialogShell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        dialogShell.setText(getText());
        dialogShell.setMinimumSize(550, 450);

        // Load saved size or use defaults (persistence removed)
        int width = 650;
        int height = 550;
        dialogShell.setSize(width, height);

        // Center on parent
        int x = parent.getBounds().x + (parent.getBounds().width - dialogShell.getSize().x) / 2;
        int y = parent.getBounds().y + (parent.getBounds().height - dialogShell.getSize().y) / 2;
        dialogShell.setLocation(x, y);

        createContents();
        loadCurrentSettings();

        dialogShell.addListener(SWT.Close, e -> saveDialogSize());

        dialogShell.open();
        Display display = parent.getDisplay();

        while (!dialogShell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }

        return okPressed;
    }

    private void createContents() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 10;
        layout.marginHeight = 10;
        dialogShell.setLayout(layout);

        // Main content
        Composite content = new Composite(dialogShell, SWT.NONE);
        content.setLayout(new GridLayout(2, false));
        content.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Logging detail
        Label detailLabel = new Label(content, SWT.NONE);
        detailLabel.setText("Logging detail:");

        loggingDetailCombo = new Combo(content, SWT.READ_ONLY);
        loggingDetailCombo.setItems(LOGGING_DETAIL_OPTIONS);
        loggingDetailCombo.setLayoutData(new GridData(200, SWT.DEFAULT));

        Label restartNote = new Label(content, SWT.NONE);
        restartNote.setText("(Requires restart)");
        restartNote.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 2, 1));

        // Separator
        Label sep1 = new Label(content, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep1.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

        // Logging mode selection
        Label modeLabel = new Label(content, SWT.NONE);
        modeLabel.setText("Log level mode:");
        modeLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 2, 1));

        Composite modeComposite = new Composite(content, SWT.NONE);
        modeComposite.setLayout(new GridLayout(2, false));
        modeComposite.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

        loggingModeAppRadio = new Button(modeComposite, SWT.RADIO);
        loggingModeAppRadio.setText("Per application");
        loggingModeAppRadio.addListener(SWT.Selection, e -> updateLoggingModeUI());

        loggingModeClassRadio = new Button(modeComposite, SWT.RADIO);
        loggingModeClassRadio.setText("Per class");
        loggingModeClassRadio.addListener(SWT.Selection, e -> updateLoggingModeUI());

        // Per-app level composite
        appLevelComposite = new Composite(content, SWT.NONE);
        appLevelComposite.setLayout(new GridLayout(2, false));
        appLevelComposite.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));

        Label appLevelLabel = new Label(appLevelComposite, SWT.NONE);
        appLevelLabel.setText("Application log level:");

        appLogLevelCombo = new Combo(appLevelComposite, SWT.READ_ONLY);
        appLogLevelCombo.setItems(LOG_LEVEL_NAMES);
        appLogLevelCombo.setLayoutData(new GridData(100, SWT.DEFAULT));

        // Per-class level composite
        classLevelComposite = new Composite(content, SWT.NONE);
        classLevelComposite.setLayout(new GridLayout(1, false));
        GridData classData = new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1);
        classLevelComposite.setLayoutData(classData);

        Label levelsLabel = new Label(classLevelComposite, SWT.NONE);
        levelsLabel.setText("Per-class log levels:");

        // Filter bar and Set All row
        Composite searchRow = new Composite(classLevelComposite, SWT.NONE);
        searchRow.setLayout(new GridLayout(2, false));
        searchRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // LogFilterBar for class filtering and level selection
        filterBar = new LogFilterBar(searchRow, SWT.NONE);
        filterBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        filterBar.setOnClassFilterChanged(filter -> logLevelTree.setFilter(filter));
        filterBar.setLevel(Level.INFO); // Default "Set All" level

        // Set All button (uses level from filterBar)
        Button setAllButton = new Button(searchRow, SWT.PUSH);
        setAllButton.setText("Set All");
        setAllButton.setToolTipText("Set all unlocked classes to selected level");
        setAllButton.addListener(SWT.Selection, e -> {
            Level level = filterBar.getLevel();
            logLevelTree.setAllLevels(level);
        });

        // LogLevelTree component
        logLevelTree = new LogLevelTree(classLevelComposite, SWT.NONE, this.getApp());
        logLevelTree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Debug ports
        Group portsGroup = new Group(content, SWT.NONE);
        portsGroup.setText("Debug Ports");
        portsGroup.setLayout(new GridLayout(2, false));
        GridData portsGroupData = new GridData(SWT.FILL, SWT.TOP, true, false);
        portsGroupData.horizontalSpan = 2;
        portsGroup.setLayoutData(portsGroupData);

        Label apiPortLabel = new Label(portsGroup, SWT.NONE);
        apiPortLabel.setText("Debug API port:");

        debugApiPortText = new Text(portsGroup, SWT.BORDER);
        debugApiPortText.setLayoutData(new GridData(80, SWT.DEFAULT));

        Label javaPortLabel = new Label(portsGroup, SWT.NONE);
        javaPortLabel.setText("Java debug port:");

        javaDebugPortText = new Text(portsGroup, SWT.BORDER);
        javaDebugPortText.setLayoutData(new GridData(80, SWT.DEFAULT));

        Label portsNote = new Label(portsGroup, SWT.NONE);
        portsNote.setText("(Changes take effect on restart)");
        portsNote.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 2, 1));

        // Button bar
        Composite buttonBar = new Composite(dialogShell, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.BOTTOM, true, false));
        buttonBar.setLayout(new GridLayout(2, true));

        Button okButton = new Button(buttonBar, SWT.PUSH);
        okButton.setText("OK");
        okButton.setLayoutData(new GridData(80, SWT.DEFAULT));
        okButton.addListener(SWT.Selection, e -> {
            okPressed = true;
            applyChanges();
            dialogShell.close();
        });

        Button cancelButton = new Button(buttonBar, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setLayoutData(new GridData(80, SWT.DEFAULT));
        cancelButton.addListener(SWT.Selection, e -> dialogShell.close());

        dialogShell.setDefaultButton(okButton);
    }

    private void loadCurrentSettings() {
        // Get logging settings from app (loaded from JSON)
        LoggingSettings loggingSettings = ((BaseApp_Foundation) this.getApp()).getLoggingSettings();
        ClassLogLevelsSettings classLogLevels = ((BaseApp_Foundation) this.getApp()).getClassLogLevelsSettings();

        // Logging detail
        AppLogger.LogDetailLevel detail = (loggingSettings != null) ? loggingSettings.getLoggingDetail() : AppLogger.LogDetailLevel.LINE;
        int detailIndex = detail.ordinal();
        loggingDetailCombo.select(detailIndex);

        // Debug ports
        debugApiPortText.setText(String.valueOf(debugSettings.getPort()));
        javaDebugPortText.setText(String.valueOf(debugSettings.getJavaDebugPort()));

        // Logging mode
        AppLogger.LoggingMode mode = (loggingSettings != null) ? loggingSettings.getLoggingMode() : AppLogger.LoggingMode.APP;
        boolean perClass = (mode == AppLogger.LoggingMode.CLASS);
        loggingModeAppRadio.setSelection(!perClass);
        loggingModeClassRadio.setSelection(perClass);

        // App-level log level
        Level appLevel = (loggingSettings != null) ? loggingSettings.getAppLogLevel() : Level.TRACE;
        String appLevelStr = (appLevel != null) ? appLevel.toString() : "TRACE";
        int levelIndex = indexOf(LOG_LEVEL_NAMES, appLevelStr);
        appLogLevelCombo.select(levelIndex >= 0 ? levelIndex : 0);

        // Load tree data with persisted class levels
        logLevelTree.setClasses(this.getApp().getAppClasses());
        if (classLogLevels != null) {
            // Convert to tree format
            java.util.Map<String, ClassLogLevel> treeMap = new java.util.HashMap<>();
            if (classLogLevels.getRows() != null) {
                for (ClassLogLevelRow row : classLogLevels.getRows()) {
                    String levelStr = (row.getLevel() != null) ? row.getLevel().name() : "DEBUG";
                    treeMap.put(row.getClassName(), new ClassLogLevel(row.getClassName(), levelStr, true, row.isLocked()));
                }
            }
            logLevelTree.loadSettings(treeMap);
        } else {
            logLevelTree.loadDefaults();
        }

        // Pre-select class if specified (from log line right-click)
        if (initialClassName != null && !initialClassName.isBlank()) {
            logLevelTree.selectBySimpleName(initialClassName);
        }

        // Update visibility
        updateLoggingModeUI();
    }

    private static int indexOf(String[] array, String value) {
        for (int i = 0; i < array.length; i++) {
            if (array[i].equals(value)) return i;
        }
        return -1;
    }

    private void updateLoggingModeUI() {
        boolean perApp = loggingModeAppRadio.getSelection();
        appLevelComposite.setVisible(perApp);
        ((GridData) appLevelComposite.getLayoutData()).exclude = !perApp;

        boolean perClass = !perApp;
        filterBar.setBarEnabled(perClass);
        logLevelTree.setTreeEnabled(perClass);

        dialogShell.layout(true, true);
    }

    private void applyChanges() {
        // Get logging settings from app (loaded from JSON)
        LoggingSettings loggingSettings = ((BaseApp_Foundation) this.getApp()).getLoggingSettings();
        ClassLogLevelsSettings classLogLevels = ((BaseApp_Foundation) this.getApp()).getClassLogLevelsSettings();

        // Logging detail (requires restart)
        int detailIndex = loggingDetailCombo.getSelectionIndex();
        if (detailIndex >= 0 && loggingSettings != null) {
            loggingSettings.setLoggingDetail(AppLogger.LogDetailLevel.values()[detailIndex]);
        }

        // Logging mode
        boolean perClass = loggingModeClassRadio.getSelection();
        if (loggingSettings != null) {
            loggingSettings.setLoggingMode(perClass ? AppLogger.LoggingMode.CLASS : AppLogger.LoggingMode.APP);
        }

        // App-level log level
        int appLevelIndex = appLogLevelCombo.getSelectionIndex();
        if (appLevelIndex >= 0 && appLevelIndex < LOG_LEVELS.length) {
            Level appLevel = LOG_LEVELS[appLevelIndex];
            if (loggingSettings != null) {
                loggingSettings.setAppLogLevel(appLevel);
            }
            if (!perClass) {
                AppLogger.setAppLogLevel(appLevel);
                log.debug("App log level set to {}", appLevel);
            }
        }

        // Apply and save class levels
        if (classLogLevels != null) {
            java.util.List<ClassLogLevelRow> rows = new java.util.ArrayList<>();

            // Get levels from tree
            java.util.Map<String, Level> runtimeLevels = new java.util.HashMap<>();
            for (ClassLogLevel cll : logLevelTree.getClassLevels()) {
                if (cll.explicit()) {
                    // Create new row
                    ClassLogLevelRow row = new ClassLogLevelRow();
                    row.setClassName(cll.className());
                    row.setLevel(LogLevel.valueOf(cll.level()));
                    row.setLocked(cll.locked());
                    rows.add(row);
                    // Prepare for runtime application
                    Level level = Level.toLevel(cll.level(), null);
                    if (level != null) {
                        runtimeLevels.put(cll.className(), level);
                    }
                }
            }
            classLogLevels.setRows(rows);

            // Apply to AppLogger if in per-class mode
            if (perClass) {
                AppLogger.setClassLogLevels(runtimeLevels);
            }

            // Save logging settings to JSON
            AppSettingsJson.save(loggingSettings);
            AppSettingsJson.save(classLogLevels);
            log.debug("Logging settings saved to JSON: mode={}, detail={}, appLevel={}, {} class levels",
                loggingSettings.getLoggingMode(), loggingSettings.getLoggingDetail(),
                loggingSettings.getAppLogLevel(), rows.size());
        }

        // Debug ports (still use DebugSettings)
        try {
            int apiPort = Integer.parseInt(debugApiPortText.getText().trim());
            debugSettings.setPort(apiPort);
        } catch (NumberFormatException ignored) {}

        try {
            int javaPort = Integer.parseInt(javaDebugPortText.getText().trim());
            debugSettings.setJavaDebugPort(javaPort);
        } catch (NumberFormatException ignored) {}
    }

    private void saveDialogSize() {
        // Settings persistence removed - no-op
    }
}
