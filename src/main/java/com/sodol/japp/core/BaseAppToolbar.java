package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;

public class BaseAppToolbar extends SectionedBar3 {

    private final Composite saveSection;
    private final Button saveButton;
    private Runnable saveHandler;

    public BaseAppToolbar(FontData fontData, Composite parent, IconCache iconCache) {
        super(parent, fontData);

        // Create save section (after sectionLeft, before center)
        saveSection = addLeftSection();

        // Create Save button
        saveButton = new Button(saveSection, SWT.PUSH | SWT.FLAT);
        saveButton.setImage(iconCache.get(IconCache.SAVE));
        saveButton.setToolTipText("Save (Ctrl+S)");
        saveButton.setEnabled(false);
        saveButton.addListener(SWT.Selection, e -> {
            if (saveHandler != null) {
                saveHandler.run();
            }
        });

        requestLayout();
    }

    public void setSaveHandler(Runnable handler) {
        this.saveHandler = handler;
        saveButton.setEnabled(handler != null);
    }
}
