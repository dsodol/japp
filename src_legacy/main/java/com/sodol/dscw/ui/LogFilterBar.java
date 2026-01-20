package com.sodol.dscw.ui;

import ch.qos.logback.classic.Level;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

import java.util.function.Consumer;

/**
 * Reusable composite for class/level filtering.
 * Used by both LoggingOptionsDialog (for tree filtering) and LogViewSettingsDialog (for view filtering).
 *
 * Layout: [Class: [__________] [×]]  [Level: [COMBO ▼]]
 */
public class LogFilterBar extends Composite {

    private static final String[] LOG_LEVEL_NAMES = {"TRACE", "DEBUG", "INFO", "WARN", "ERROR", "OFF"};
    private static final Level[] LOG_LEVELS = {Level.TRACE, Level.DEBUG, Level.INFO, Level.WARN, Level.ERROR, Level.OFF};

    private Text classFilterText;
    private Button clearButton;
    private Combo levelCombo;

    private Consumer<String> onClassFilterChanged;
    private Consumer<Level> onLevelChanged;

    /**
     * Create a LogFilterBar with class filter and level combo.
     *
     * @param parent parent composite
     * @param style  SWT style bits
     */
    public LogFilterBar(Composite parent, int style) {
        super(parent, style);
        createContents();
    }

    private void createContents() {
        GridLayout layout = new GridLayout(5, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.horizontalSpacing = 5;
        setLayout(layout);

        // Class filter label
        Label classLabel = new Label(this, SWT.NONE);
        classLabel.setText("Class:");

        // Class filter text
        classFilterText = new Text(this, SWT.BORDER | SWT.SEARCH);
        GridData textData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        textData.minimumWidth = 150;
        classFilterText.setLayoutData(textData);
        classFilterText.setMessage("Filter by class...");
        classFilterText.addListener(SWT.Modify, e -> {
            if (onClassFilterChanged != null) {
                onClassFilterChanged.accept(classFilterText.getText());
            }
        });

        // Clear button
        clearButton = new Button(this, SWT.PUSH);
        clearButton.setText("\u00D7"); // × character
        clearButton.setToolTipText("Clear filter");
        clearButton.addListener(SWT.Selection, e -> {
            classFilterText.setText("");
            // onClassFilterChanged will be triggered by the Modify event
        });

        // Level label
        Label levelLabel = new Label(this, SWT.NONE);
        levelLabel.setText("Level:");

        // Level combo
        levelCombo = new Combo(this, SWT.READ_ONLY);
        levelCombo.setItems(LOG_LEVEL_NAMES);
        levelCombo.select(0); // TRACE by default
        levelCombo.setLayoutData(new GridData(80, SWT.DEFAULT));
        levelCombo.addListener(SWT.Selection, e -> {
            if (onLevelChanged != null) {
                int idx = levelCombo.getSelectionIndex();
                if (idx >= 0 && idx < LOG_LEVELS.length) {
                    onLevelChanged.accept(LOG_LEVELS[idx]);
                }
            }
        });
    }

    /**
     * Get the current class filter text.
     */
    public String getClassFilter() {
        return classFilterText.getText();
    }

    /**
     * Set the class filter text.
     */
    public void setClassFilter(String pattern) {
        classFilterText.setText(pattern != null ? pattern : "");
    }

    /**
     * Get the currently selected level.
     */
    public Level getLevel() {
        int idx = levelCombo.getSelectionIndex();
        if (idx >= 0 && idx < LOG_LEVELS.length) {
            return LOG_LEVELS[idx];
        }
        return Level.TRACE;
    }

    /**
     * Set the selected level.
     */
    public void setLevel(Level level) {
        if (level == null) {
            levelCombo.select(0);
            return;
        }
        for (int i = 0; i < LOG_LEVELS.length; i++) {
            if (LOG_LEVELS[i].equals(level)) {
                levelCombo.select(i);
                return;
            }
        }
        levelCombo.select(0);
    }

    /**
     * Set listener for class filter changes.
     * Called on every text modification.
     */
    public void setOnClassFilterChanged(Consumer<String> listener) {
        this.onClassFilterChanged = listener;
    }

    /**
     * Set listener for level selection changes.
     */
    public void setOnLevelChanged(Consumer<Level> listener) {
        this.onLevelChanged = listener;
    }

    /**
     * Enable or disable all controls in the bar.
     */
    public void setBarEnabled(boolean enabled) {
        classFilterText.setEnabled(enabled);
        clearButton.setEnabled(enabled);
        levelCombo.setEnabled(enabled);
    }

    /**
     * Get the level combo widget for additional customization.
     * Use sparingly - prefer the setLevel/getLevel methods.
     */
    public Combo getLevelCombo() {
        return levelCombo;
    }

    /**
     * Get the class filter text widget for additional customization.
     * Use sparingly - prefer the setClassFilter/getClassFilter methods.
     */
    public Text getClassFilterText() {
        return classFilterText;
    }
}
