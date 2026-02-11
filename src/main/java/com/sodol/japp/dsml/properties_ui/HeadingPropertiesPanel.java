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

    //private final Heading heading;
    private Spinner levelSpinner;

    public HeadingPropertiesPanel(Composite parent, Heading block, Font headerFont, Runnable onPropertyChanged) {
        super(parent, block, headerFont, onPropertyChanged);
        //this.heading = block;
    }

    @Override
    protected void createStyleLabels() {
        // Level selector first

        Heading heading = (Heading)block;

        new Label(contentArea, SWT.NONE).setText("Level:");
        levelSpinner = new Spinner(contentArea, SWT.BORDER);
        levelSpinner.setMinimum(1);
        levelSpinner.setMaximum(4);
        levelSpinner.setSelection(heading.getLevel());
        levelSpinner.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        levelSpinner.addListener(SWT.Selection, e -> {
            int newLevel = levelSpinner.getSelection();
            if (newLevel != heading.getLevel()) {
                heading.setLevel(newLevel);
                heading.getDocument().setContentChanged(true);
                notifyPropertyChanged();
            }
        });

        // Then base style labels
        super.createStyleLabels();
    }

    @Override
    public void refresh() {
        levelSpinner.setSelection(((Heading)block).getLevel());
        super.refresh();
    }
}
