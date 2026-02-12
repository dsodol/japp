package com.sodol.japp.dsml.properties_ui;

import com.sodol.japp.dsml.extended.Heading;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Spinner;

/**
 * Properties panel for Heading blocks.
 * Allows setting the heading level (1-4).
 */
public class HeadingPropertiesPanel extends HardParPropertiesPanel {

    private Spinner levelSpinner;

    public HeadingPropertiesPanel(Composite parent, Heading block, Font headerFont, Runnable onPropertyChanged) {
        super(parent, block, headerFont, onPropertyChanged);
    }

    @Override
    protected void createStyleLabels() {
        // Level selector first
        new Label(contentArea, SWT.NONE).setText("Level:");
        levelSpinner = new Spinner(contentArea, SWT.BORDER);
        levelSpinner.setMinimum(1);
        levelSpinner.setMaximum(4);
        levelSpinner.setSelection(((Heading) block).getLevel());
        levelSpinner.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Listener reads block at event time (not captured local variable)
        levelSpinner.addListener(SWT.Selection, e -> {
            Heading h = (Heading) block;
            int newLevel = levelSpinner.getSelection();
            if (newLevel != h.getLevel()) {
                h.setLevel(newLevel);
                h.getDocument().setContentChanged(true);
                notifyPropertyChanged();
            }
        });

        // Then base style labels
        super.createStyleLabels();
    }

    @Override
    public void refresh() {
        int newLevel = ((Heading) block).getLevel();
        if (levelSpinner.getSelection() != newLevel) {
            levelSpinner.setSelection(newLevel);
        }
        super.refresh();
    }
}
