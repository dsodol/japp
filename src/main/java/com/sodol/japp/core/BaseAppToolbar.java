package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Toolbar component for BaseApp.
 * Extends SectionedBar for standard LEFT/CENTER/RIGHT layout.
 *
 * Default sections use RowLayout (inherited from SectionedBar).
 */
public class BaseAppToolbar extends SectionedBar {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final int leftCount;
    private final int rightCount;
    private Button alertButton;

    // Layout switcher (initialized in onFrameManagerReady)
    private Combo layoutCombo;

    /**
     * Create a toolbar with the specified number of sections.
     * Last section is right-aligned.
     * @param fontData Font to use
     * @param parent Parent composite (typically the shell)
     * @param sectionCount Number of sections
     */
    public BaseAppToolbar(FontData fontData, Composite parent, int sectionCount) {
        this(fontData, parent, sectionCount, 1);
    }

    /**
     * Create a toolbar with specified alignment.
     * @param fontData Font to use
     * @param parent Parent composite
     * @param sectionCount Number of sections
     * @param rightAlignedCount Number of sections on right side (from end)
     */
    public BaseAppToolbar(FontData fontData, Composite parent, int sectionCount, int rightAlignedCount) {
        super(parent, SWT.BORDER, fontData);

        this.leftCount = sectionCount - rightAlignedCount;
        this.rightCount = rightAlignedCount;

        log.debug("Creating toolbar with {} left sections, {} right sections", leftCount, rightCount);

        // Add LEFT sections
        for (int i = 0; i < leftCount; i++) {
            addSection(SectionAlignment.LEFT);
        }

        // Add RIGHT sections
        for (int i = 0; i < rightCount; i++) {
            addSection(SectionAlignment.RIGHT);
        }

        // Layout switcher in rightmost section (if we have right sections)
        if (rightCount > 0) {
            Composite rightSection = getSection(SectionAlignment.RIGHT, 0);
            layoutCombo = new Combo(rightSection, SWT.DROP_DOWN | SWT.READ_ONLY);
            layoutCombo.setFont(this.font);
        }
    }

    /**
     * Called after FrameManager is initialized.
     * Initializes controls that depend on FrameManager.
     */
    public void onFrameManagerReady() {
        updateLayoutCombo();
    }

    /**
     * Update layout combo to reflect current layout.
     * Called after layout changes (e.g., restoreLayout).
     */
    public void updateLayoutCombo() {
        // Placeholder - subclasses populate combo based on available layouts
    }

    /**
     * Get a section by flat index (backward compatibility).
     * Index 0..leftCount-1 maps to LEFT sections.
     * Index leftCount..sectionCount-1 maps to RIGHT sections.
     *
     * @param sectionIndex Index of the section (0-based)
     * @return The section composite
     */
    public Composite getSection(int sectionIndex) {
        if (sectionIndex < 0 || sectionIndex >= leftCount + rightCount) {
            throw new IndexOutOfBoundsException("Section index " + sectionIndex +
                " out of bounds (0-" + (leftCount + rightCount - 1) + ")");
        }

        if (sectionIndex < leftCount) {
            return getSection(SectionAlignment.LEFT, sectionIndex);
        } else {
            return getSection(SectionAlignment.RIGHT, sectionIndex - leftCount);
        }
    }

    /**
     * Get the total number of sections (LEFT + RIGHT).
     */
    public int getSectionCount() {
        return leftCount + rightCount;
    }

    private void createAlertButton(Composite parent) {
        // Placeholder for alert button functionality
        // Subclasses can implement error indicator
    }
}
