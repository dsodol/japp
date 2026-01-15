package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;

/**
 * Status bar component for BaseApp.
 * Extends SectionedBar for standard LEFT/CENTER/RIGHT layout.
 *
 * Each section contains a Label for text display.
 * Override createSectionComposite() to use GridLayout with centered labels.
 */
public class BaseAppStatusBar extends SectionedBar {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Track labels per section for setText/getText
    // Lazy init required: superclass constructor calls createSectionComposite() before subclass fields initialize
    private Map<Composite, Label> sectionLabels;

    // Track section count for backward compat indexing
    private int leftCount;
    private int rightCount;

    /**
     * Create a status bar with the specified number of sections.
     * First section is left-aligned, last is right-aligned, middle fills.
     * @param parent Parent composite (typically the shell)
     * @param sectionCount Number of sections (minimum 2)
     * @param fontData Font to use
     */
    public BaseAppStatusBar(Composite parent, int sectionCount, FontData fontData) {
        super(parent, SWT.BORDER, fontData);

        log.debug("Creating status bar with {} sections", sectionCount);

        // First section = LEFT, last section = RIGHT, middle sections = CENTER label
        // With SectionedBar: we have 1 LEFT, CENTER (built-in), 1 RIGHT
        // For sectionCount > 3, we'd add more LEFT or RIGHT sections
        // But typical usage is 3 sections: LEFT, CENTER, RIGHT

        // Add LEFT section (section 0)
        if (sectionCount >= 1) {
            addSection(SectionAlignment.LEFT);
            leftCount = 1;
        }

        // Add RIGHT section (last section)
        if (sectionCount >= 2) {
            addSection(SectionAlignment.RIGHT);
            rightCount = 1;
        }

        // CENTER section already has a label from createSectionComposite

        // Set height hint based on font
        GridData sbData = new GridData(SWT.FILL, SWT.BOTTOM, true, false);
        sbData.heightHint = font.getFontData()[0].getHeight() + 4;
        this.setLayoutData(sbData);
    }

    /**
     * Override to create sections with GridLayout and Label (instead of RowLayout).
     */
    @Override
    protected Composite createSectionComposite(Composite parent, SectionAlignment alignment) {
        // Lazy init: superclass constructor calls this before subclass fields are initialized
        if (sectionLabels == null) {
            sectionLabels = new HashMap<>();
        }

        Composite section = new Composite(parent, SWT.NONE);
        section.setFont(this.font);

        // GridLayout for label alignment
        GridLayout sectionLayout = new GridLayout(1, false);
        sectionLayout.marginWidth = 2;
        sectionLayout.marginHeight = 0;
        section.setLayout(sectionLayout);

        // Determine label style based on alignment
        int labelStyle = switch (alignment) {
            case LEFT -> SWT.LEFT;
            case CENTER -> SWT.CENTER;
            case RIGHT -> SWT.RIGHT;
        };

        // Create label
        Label label = new Label(section, labelStyle);
        label.setFont(this.font);

        int labelAlignment = switch (alignment) {
            case LEFT -> SWT.LEFT;
            case CENTER -> SWT.CENTER;
            case RIGHT -> SWT.RIGHT;
        };
        GridData labelGd = new GridData(labelAlignment, SWT.CENTER, true, true);
        label.setLayoutData(labelGd);

        // Track label for setText/getText
        sectionLabels.put(section, label);

        return section;
    }

    /**
     * Set text in a section (backward compatibility with flat index).
     * Index 0 = LEFT section, index 1 = CENTER, index 2 = RIGHT
     * @param sectionIndex Index of the section (0-based)
     * @param text Text to display
     */
    public void setText(int sectionIndex, String text) {
        Composite section = getSectionByFlatIndex(sectionIndex);
        Label label = sectionLabels.get(section);
        if (label != null && !label.isDisposed()) {
            label.setText(text != null ? text : "");
            section.layout(true);
            this.layout(true);
        }
    }

    /**
     * Get text from a section (backward compatibility with flat index).
     * @param sectionIndex Index of the section (0-based)
     * @return Current text
     */
    public String getText(int sectionIndex) {
        Composite section = getSectionByFlatIndex(sectionIndex);
        Label label = sectionLabels.get(section);
        return (label != null && !label.isDisposed()) ? label.getText() : "";
    }

    /**
     * Map flat index to section: 0=LEFT, 1=CENTER, 2=RIGHT
     */
    private Composite getSectionByFlatIndex(int index) {
        // Standard 3-section layout: 0=LEFT, 1=CENTER, 2=RIGHT
        return switch (index) {
            case 0 -> {
                if (leftCount > 0) {
                    yield getSection(SectionAlignment.LEFT, 0);
                }
                yield getCenterSection();
            }
            case 1 -> getCenterSection();
            case 2 -> {
                if (rightCount > 0) {
                    yield getSection(SectionAlignment.RIGHT, 0);
                }
                yield getCenterSection();
            }
            default -> throw new IndexOutOfBoundsException("Section index " + index + " out of bounds");
        };
    }

    /**
     * Get the number of sections (LEFT + CENTER + RIGHT).
     */
    public int getSectionCount() {
        return leftCount + 1 + rightCount;
    }

    /**
     * Compute size with minimum height based on font.
     * Ensures status bar is tall enough to display text.
     */
    @Override
    public Point computeSize(int wHint, int hHint, boolean changed) {
        GC gc = new GC(this);
        gc.setFont(font);
        int fontHeight = gc.getFontMetrics().getHeight();
        gc.dispose();

        int minHeight = fontHeight + 4;

        Point size = super.computeSize(wHint, hHint, changed);
        if (size.y < minHeight) {
            size.y = minHeight;
        }
        return size;
    }

    /**
     * Add a custom widget composite to the LEFT section.
     * Returns a composite that the caller can populate with their own controls.
     *
     * @param id Unique identifier for the widget (for later removal)
     * @return Composite to populate with controls
     */
    public Composite addWidget(String id) {
        // Add to LEFT section
        Composite section = leftCount > 0
            ? getSection(SectionAlignment.LEFT, 0)
            : getCenterSection();

        // Change section layout to accommodate multiple children
        GridLayout sectionLayout = (GridLayout) section.getLayout();
        sectionLayout.numColumns++;

        // Create widget container
        Composite widget = new Composite(section, SWT.NONE);
        GridLayout widgetLayout = new GridLayout(2, false);
        widgetLayout.marginWidth = 0;
        widgetLayout.marginHeight = 0;
        widgetLayout.horizontalSpacing = 2;
        widget.setLayout(widgetLayout);
        widget.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        widget.setData("widget_id", id);

        // Move widget to be first child (before label)
        widget.moveAbove(null);

        section.layout(true);
        this.layout(true);

        return widget;
    }

    /**
     * Update font and height hint.
     */
    @Override
    public void updateFont(FontData fontData) {
        super.updateFont(fontData);

        // Update height hint based on new font
        GridData sbData = (GridData) this.getLayoutData();
        if (sbData != null) {
            sbData.heightHint = font.getFontData()[0].getHeight() + 4;
        }

        // Also update labels
        for (Label label : sectionLabels.values()) {
            if (!label.isDisposed()) {
                label.setFont(this.font);
            }
        }

        this.getParent().layout(true);
    }
}
