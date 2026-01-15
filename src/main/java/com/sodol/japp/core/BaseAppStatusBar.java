package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Status bar component for DSBaseApp.
 * Self-contained: manages its own sections and visibility.
 *
 * Layout: Section 0 (left), Section 1 (fill), Section 2 (right).
 * Middle section(s) grab excess horizontal space.
 */
public class BaseAppStatusBar extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Composite[] sections;
    private final Label[] labels;

    protected Font font;

    /**
     * Create a status bar with the specified number of sections.
     * First section is left-aligned, last is right-aligned, middle fills.
     * @param parent Parent composite (typically the shell)
     * @param sectionCount Number of sections (minimum 2)
     */
    public BaseAppStatusBar(Composite parent, int sectionCount, FontData fontData) {
        super(parent, SWT.BORDER);
        this.font = Global_UI_Utils.createFont(fontData);

        log.debug("Creating status bar with {} sections", sectionCount);

        // Columns: sections + separators between them
        int separatorCount = Math.max(0, sectionCount - 1);
        int columnCount = sectionCount + separatorCount;

        GridLayout layout = new GridLayout(columnCount, false);
        layout.marginHeight = 0;
        layout.marginWidth = 2;
        layout.horizontalSpacing = 2;
        setLayout(layout);

        sections = new Composite[sectionCount];
        labels = new Label[sectionCount];

        for (int i = 0; i < sectionCount; i++) {
            // Add separator before section (except first)
            if (i > 0) {
                Label separator = new Label(this, SWT.SEPARATOR | SWT.VERTICAL);
                GridData sepGd = new GridData(SWT.CENTER, SWT.FILL, false, true);
                separator.setLayoutData(sepGd);
            }

            // Determine alignment and grab behavior
            int alignment;
            boolean grabHorizontal;

            if (i == 0) {
                // First section: left-aligned, no grab
                alignment = SWT.LEFT;
                grabHorizontal = false;
            } else if (i == sectionCount - 1) {
                // Last section: right-aligned, no grab
                alignment = SWT.RIGHT;
                grabHorizontal = false;
            } else {
                // Middle section(s): fill, grab horizontal
                alignment = SWT.FILL;
                grabHorizontal = true;
            }

            sections[i] = new Composite(this, SWT.NONE);
            GridData sectionGd = new GridData(alignment, SWT.FILL, grabHorizontal, true);
            sections[i].setLayoutData(sectionGd);

            // Use GridLayout for label so it respects alignment
            GridLayout sectionLayout = new GridLayout(1, false);
            sectionLayout.marginWidth = 2;
            sectionLayout.marginHeight = 0;
            sections[i].setLayout(sectionLayout);

            // Label alignment within section
            int labelStyle;
            int labelAlignment;
            if (i == 0) {
                labelStyle = SWT.LEFT;
                labelAlignment = SWT.LEFT;
            } else if (i == sectionCount - 1) {
                labelStyle = SWT.RIGHT;
                labelAlignment = SWT.RIGHT;
            } else {
                labelStyle = SWT.CENTER;
                labelAlignment = SWT.CENTER;
            }

            labels[i] = new Label(sections[i], labelStyle);
            GridData labelGd = new GridData(labelAlignment, SWT.CENTER, true, true);
            labels[i].setLayoutData(labelGd);
        }


        GridData sbData = new GridData(SWT.FILL, SWT.BOTTOM, true, false);
        sbData.heightHint = font.getFontData()[0].getHeight() + 4;
        this.setLayoutData(sbData);

    }

    /**
     * Set text in a section.
     * @param sectionIndex Index of the section (0-based)
     * @param text Text to display
     */
    public void setText(int sectionIndex, String text) {
        if (sectionIndex < 0 || sectionIndex >= labels.length) {
            throw new IndexOutOfBoundsException("Section index " + sectionIndex +
                " out of bounds (0-" + (labels.length - 1) + ")");
        }
        labels[sectionIndex].setText(text != null ? text : "");
        // Request layout to adjust to new text size
        sections[sectionIndex].layout(true);
        this.layout(true);
    }

    /**
     * Get text from a section.
     * @param sectionIndex Index of the section (0-based)
     * @return Current text
     */
    public String getText(int sectionIndex) {
        if (sectionIndex < 0 || sectionIndex >= labels.length) {
            throw new IndexOutOfBoundsException("Section index " + sectionIndex +
                " out of bounds (0-" + (labels.length - 1) + ")");
        }
        return labels[sectionIndex].getText();
    }

    /**
     * Get the number of sections.
     */
    public int getSectionCount() {
        return sections.length;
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
     * Add a custom widget composite to a section.
     * Returns a composite that the caller can populate with their own controls.
     * The widget is added to the left of the section's label.
     *
     * @param id Unique identifier for the widget (for later removal)
     * @return Composite to populate with controls
     */
    public Composite addWidget(String id) {
        // Add to section 0 (left)
        Composite section = sections[0];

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
     * Update the status bar font. Disposes the old font and creates a new one.
     */
    public void updateFont(FontData fontData) {
        Font oldFont = this.font;
        this.font = Global_UI_Utils.createFont(fontData);

        // Update height hint based on new font
        GridData sbData = (GridData) this.getLayoutData();
        sbData.heightHint = font.getFontData()[0].getHeight() + 4;

        // Propagate to all children
        for (Control child : this.getChildren()) {
            child.setFont(this.font);
            if (child instanceof Composite comp) {
                for (Control grandchild : comp.getChildren()) {
                    grandchild.setFont(this.font);
                }
            }
        }

        if (oldFont != null && !oldFont.isDisposed()) {
            oldFont.dispose();
        }

        this.getParent().layout(true);
    }

    /**
     * Set status bar visibility. Handles layout update.
     * @param visible True to show, false to hide
     */
    @Override
    public void setVisible(boolean visible) {
        log.debug("Status bar visibility: {}", visible);

        GridData gd = (GridData) getLayoutData();
        if (gd != null) {
            gd.exclude = !visible;
        }
        super.setVisible(visible);

        // Update layout
        if (getShell() != null && !getShell().isDisposed()) {
            getShell().layout(true);
        }
    }
}
