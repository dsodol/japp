package com.sodol.japp.core;

import com.sodol.japp.ui.ToolbarButton;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Composite;

public class BaseAppToolbar extends SectionedBar3 {

    private final ToolbarSection saveSection;
    private final ToolbarSection subappsSection;
    private final ToolbarButton saveButton;
    private Runnable saveHandler;

    public BaseAppToolbar(FontData fontData, Composite parent, IconCache iconCache) {
        super(parent, fontData);

        // Create save section (after sectionLeft, before center)
        saveSection = addLeftSection();

        // Save button - a ToolbarButton (NO_FOCUS canvas), never a native Button: taking focus
        // would deactivate the layout, and the focused frame would clear saveHandler and disable
        // this button on mouse-down, before the click ever arrived.
        saveButton = saveSection.addButton(iconCache.get(IconCache.SAVE), "Save (Ctrl+S)", this::runSaveHandler);
        saveButton.setEnabled(false);

        // Create subapps section (after save section)
        // Subapps register their "new frame" buttons here
        subappsSection = addLeftSection();

        requestLayout();
    }

    private void runSaveHandler() {
        if (saveHandler != null) {
            saveHandler.run();
        }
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
