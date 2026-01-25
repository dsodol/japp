package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;

public class BaseAppToolbar extends SectionedBar3 {

    private final ToolbarSection saveSection;
    private final ToolbarSection subappsSection;
    private final Button saveButton;
    private Runnable saveHandler;

    public BaseAppToolbar(FontData fontData, Composite parent, IconCache iconCache) {
        super(parent, fontData);

        // Create save section (after sectionLeft, before center)
        saveSection = addLeftSection();

        // Create Save button - manual creation for setEnabled() control
        saveButton = new Button(saveSection.getComposite(), SWT.PUSH | SWT.FLAT);
        saveButton.setImage(iconCache.get(IconCache.SAVE));
        saveButton.setToolTipText("Save (Ctrl+S)");
        saveButton.setEnabled(false);
        saveButton.addListener(SWT.Selection, e -> {
            if (saveHandler != null) {
                saveHandler.run();
            }
        });

        // Create subapps section (after save section)
        // Subapps register their "new frame" buttons here
        subappsSection = addLeftSection();

        requestLayout();
    }

    public void setSaveHandler(Runnable handler) {
        this.saveHandler = handler;
        saveButton.setEnabled(handler != null);
    }

    /**
     * Section for subapp "new frame" buttons.
     * Subapps call this in initSubapp() to register their buttons.
     */
    public ToolbarSection getSubappsSection() {
        return subappsSection;
    }
}
