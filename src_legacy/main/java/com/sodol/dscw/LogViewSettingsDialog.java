package com.sodol.dscw;

import ch.qos.logback.classic.Level;
import com.sodol.dscw.settings2.pojo.ClassViewLevelRow;
import com.sodol.dscw.settings2.pojo.ClassViewLevelsSettings;
import com.sodol.dscw.subapps.defaultsubapp.LogFrame;
import com.sodol.dscw.subapps.defaultsubapp.LogFrameSettings;
import com.sodol.dscw.ui.LogFilterBar;
import com.sodol.dscw.ui.LogLevelTree;
import com.sodol.dscw.ui.LogLevelTree.ClassLogLevel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;

/**
 * Dialog for configuring LogFrame view settings.
 *
 * Features:
 * - Display field visibility (timestamp, level, class, method, line)
 * - Buffer limit configuration
 * - Per-class view level filtering using LogLevelTree
 *
 * Uses the same tree component as LoggingOptionsDialog but with different
 * settings prefix ("logView." instead of "logging.").
 */
public class LogViewSettingsDialog extends Dialog {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String[] LOG_LEVEL_NAMES = {"TRACE", "DEBUG", "INFO", "WARN", "ERROR", "OFF"};
    private static final Level[] LOG_LEVELS = {Level.TRACE, Level.DEBUG, Level.INFO, Level.WARN, Level.ERROR, Level.OFF};

    private static final String DIALOG_ID = "LogViewSettingsDialog";

    protected final App app;

    public App getApp() {
        return app;
    }

    private final LogFrame logFrame;
    private static final int BUFFER_LIMIT_DEFAULT = 10000;

    // Display field controls
    private Button showTimestampCheck;
    private Button showLevelCheck;
    private Button showClassCheck;
    private Button showMethodCheck;
    private Button showLineCheck;
    private Button useFullClassCheck;

    // Buffer controls
    private Spinner bufferLimitSpinner;
    private Button noLimitCheck;
    private Label memoryLabel;

    // Class level controls
    private LogFilterBar filterBar;
    private Combo setAllCombo;
    private LogLevelTree levelTree;

    private Shell dialogShell;

    public LogViewSettingsDialog(Shell parent, App app, LogFrame logFrame) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        this.app = app;
        this.logFrame = logFrame;
        setText("Log View Settings");
    }

    public void open() {
        Shell parent = getParent();
        dialogShell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        dialogShell.setText(getText());
        dialogShell.setMinimumSize(550, 500);

        // Load saved size or use defaults
        LogFrameSettings settings = logFrame.getSettings();
        int width = settings.getDialogWidth() != null ? settings.getDialogWidth() : 600;
        int height = settings.getDialogHeight() != null ? settings.getDialogHeight() : 600;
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
    }

    private void createContents() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 10;
        layout.marginHeight = 10;
        dialogShell.setLayout(layout);

        // Display Fields group
        Group fieldsGroup = new Group(dialogShell, SWT.NONE);
        fieldsGroup.setText("Display Fields");
        fieldsGroup.setLayout(new GridLayout(3, true));
        fieldsGroup.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        showTimestampCheck = new Button(fieldsGroup, SWT.CHECK);
        showTimestampCheck.setText("Timestamp");

        showLevelCheck = new Button(fieldsGroup, SWT.CHECK);
        showLevelCheck.setText("Level");

        showClassCheck = new Button(fieldsGroup, SWT.CHECK);
        showClassCheck.setText("Class");

        showMethodCheck = new Button(fieldsGroup, SWT.CHECK);
        showMethodCheck.setText("Method");

        showLineCheck = new Button(fieldsGroup, SWT.CHECK);
        showLineCheck.setText("Line");

        // Placeholder for alignment
        new Label(fieldsGroup, SWT.NONE);

        // Full class path option
        useFullClassCheck = new Button(fieldsGroup, SWT.CHECK);
        useFullClassCheck.setText("Show full class path");
        GridData fullClassData = new GridData();
        fullClassData.horizontalSpan = 3;
        useFullClassCheck.setLayoutData(fullClassData);

        // Buffer group
        Group bufferGroup = new Group(dialogShell, SWT.NONE);
        bufferGroup.setText("Buffer");
        bufferGroup.setLayout(new GridLayout(3, false));
        bufferGroup.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Label limitLabel = new Label(bufferGroup, SWT.NONE);
        limitLabel.setText("Max records:");

        bufferLimitSpinner = new Spinner(bufferGroup, SWT.BORDER);
        bufferLimitSpinner.setMinimum(100);
        bufferLimitSpinner.setMaximum(1000000);
        bufferLimitSpinner.setIncrement(1000);
        bufferLimitSpinner.setPageIncrement(10000);
        bufferLimitSpinner.setLayoutData(new GridData(100, SWT.DEFAULT));

        noLimitCheck = new Button(bufferGroup, SWT.CHECK);
        noLimitCheck.setText("No limit");
        noLimitCheck.addListener(SWT.Selection, e -> {
            bufferLimitSpinner.setEnabled(!noLimitCheck.getSelection());
        });

        // Memory usage display
        Composite memoryRow = new Composite(bufferGroup, SWT.NONE);
        memoryRow.setLayout(new GridLayout(2, false));
        GridData memoryRowData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        memoryRowData.horizontalSpan = 3;
        memoryRow.setLayoutData(memoryRowData);

        Label memoryCaption = new Label(memoryRow, SWT.NONE);
        memoryCaption.setText("Current:");

        memoryLabel = new Label(memoryRow, SWT.NONE);
        memoryLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        updateMemoryLabel();

        // Per-class level section
        Label levelLabel = new Label(dialogShell, SWT.NONE);
        levelLabel.setText("Per-class view level threshold:");

        // Filter bar + Set All
        Composite filterRow = new Composite(dialogShell, SWT.NONE);
        filterRow.setLayout(new GridLayout(4, false));
        filterRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        filterBar = new LogFilterBar(filterRow, SWT.NONE);
        filterBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        filterBar.setOnClassFilterChanged(filter -> levelTree.setFilter(filter));

        Label setAllLabel = new Label(filterRow, SWT.NONE);
        setAllLabel.setText("Set All:");

        setAllCombo = new Combo(filterRow, SWT.READ_ONLY);
        setAllCombo.setItems(LOG_LEVEL_NAMES);
        setAllCombo.select(2); // INFO default

        Button setAllButton = new Button(filterRow, SWT.PUSH);
        setAllButton.setText("Apply");
        setAllButton.setToolTipText("Set all unlocked classes to selected level");
        setAllButton.addListener(SWT.Selection, e -> {
            int idx = setAllCombo.getSelectionIndex();
            if (idx >= 0 && idx < LOG_LEVELS.length) {
                levelTree.setAllLevels(LOG_LEVELS[idx]);
            }
        });

        // LogLevelTree for per-class view levels
        levelTree = new LogLevelTree(dialogShell, SWT.NONE, this.getApp());
        levelTree.setApplyToLogger(false);  // Don't apply to AppLogger - these are VIEW settings only
        levelTree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Button bar
        Composite buttonBar = new Composite(dialogShell, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.BOTTOM, true, false));
        buttonBar.setLayout(new GridLayout(3, true));

        Button okButton = new Button(buttonBar, SWT.PUSH);
        okButton.setText("OK");
        okButton.setLayoutData(new GridData(80, SWT.DEFAULT));
        okButton.addListener(SWT.Selection, e -> {
            applySettings();
            dialogShell.close();
        });

        Button applyButton = new Button(buttonBar, SWT.PUSH);
        applyButton.setText("Apply");
        applyButton.setLayoutData(new GridData(80, SWT.DEFAULT));
        applyButton.addListener(SWT.Selection, e -> {
            applySettings();
            updateMemoryLabel();
        });

        Button cancelButton = new Button(buttonBar, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setLayoutData(new GridData(80, SWT.DEFAULT));
        cancelButton.addListener(SWT.Selection, e -> dialogShell.close());

        dialogShell.setDefaultButton(okButton);
    }

    private void loadCurrentSettings() {
        // Display field settings (from current LogFrame state)
        showTimestampCheck.setSelection(logFrame.isShowTimestamp());
        showLevelCheck.setSelection(logFrame.isShowLevel());
        showClassCheck.setSelection(logFrame.isShowClass());
        showMethodCheck.setSelection(logFrame.isShowMethod());
        showLineCheck.setSelection(logFrame.isShowLine());
        useFullClassCheck.setSelection(logFrame.isUseFullClass());

        // Buffer settings
        int maxRecords = logFrame.getMaxRecords();
        if (maxRecords == 0) {
            noLimitCheck.setSelection(true);
            bufferLimitSpinner.setEnabled(false);
            bufferLimitSpinner.setSelection(BUFFER_LIMIT_DEFAULT);
        } else {
            noLimitCheck.setSelection(false);
            bufferLimitSpinner.setEnabled(true);
            bufferLimitSpinner.setSelection(maxRecords);
        }

        // Load level tree with persisted per-class view levels
        levelTree.setClasses(this.getApp().getAppClasses());

        // Convert ClassViewLevelRow to ClassLogLevel map for the tree
        ClassViewLevelsSettings cvl = logFrame.getSettings().getClassViewLevels();
        Map<String, ClassLogLevel> classLevels = new HashMap<>();
        if (cvl != null && cvl.getRows() != null) {
            for (ClassViewLevelRow row : cvl.getRows()) {
                // explicit=true because these are all explicitly saved levels
                classLevels.put(row.getClassName(), new ClassLogLevel(row.getClassName(), row.getLevel(), true, row.isLocked()));
            }
        }

        if (classLevels.isEmpty()) {
            levelTree.loadDefaults();
        } else {
            levelTree.loadSettings(classLevels);
        }
    }

    private void applySettings() {
        // Gather display field settings
        boolean showTimestamp = showTimestampCheck.getSelection();
        boolean showLevel = showLevelCheck.getSelection();
        boolean showClass = showClassCheck.getSelection();
        boolean showMethod = showMethodCheck.getSelection();
        boolean showLine = showLineCheck.getSelection();
        boolean useFullClass = useFullClassCheck.getSelection();
        int bufferLimit = noLimitCheck.getSelection() ? 0 : bufferLimitSpinner.getSelection();

        // Apply to LogFrame (updates local state, settings object, and re-renders)
        logFrame.applyViewSettings(showTimestamp, showLevel, showClass,
            showMethod, showLine, useFullClass, bufferLimit);

        // Get per-class view levels from tree and build rows list
        java.util.List<ClassViewLevelRow> newLevels = new java.util.ArrayList<>();
        for (ClassLogLevel cll : levelTree.getClassLevels()) {
            // Only save explicit levels (not inherited)
            if (cll.explicit()) {
                newLevels.add(new ClassViewLevelRow(cll.className(), cll.level(), cll.locked()));
            }
        }

        // Apply per-class view levels to LogFrame
        logFrame.applyClassViewLevels(newLevels);

        // Persist class view levels immediately
        logFrame.getSettings().saveClassViewLevels();

        // Re-render with new filter settings
        logFrame.reloadViewLevelSettings();

        log.debug("Log view settings applied and persisted");
    }

    private void updateMemoryLabel() {
        int count = logFrame.getRecordCount();
        long bytes = logFrame.getBufferBytes();
        String memoryStr = formatBytes(bytes);
        memoryLabel.setText(String.format("%,d records (~%s)", count, memoryStr));
        memoryLabel.getParent().layout();
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        } else if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        } else {
            return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
        }
    }

    private void saveDialogSize() {
        if (dialogShell == null || dialogShell.isDisposed()) return;

        LogFrameSettings settings = logFrame.getSettings();
        org.eclipse.swt.graphics.Point size = dialogShell.getSize();
        settings.setDialogWidth(size.x);
        settings.setDialogHeight(size.y);
        // Settings will be persisted on app exit via LogFrame.saveInnerUISettings()
    }
}
