package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Base class for toolbar and status bar components with a standard three-region layout.
 * 
 * Layout structure:
 * [LEFT sections...] [sep] [CENTER] [sep] [RIGHT sections...]
 * 
 * - CENTER always exists and grabs horizontal space
 * - LEFT sections accumulate left-to-right (new ones closer to center)
 * - RIGHT sections accumulate right-to-left (new ones closer to center, first-added at far right)
 */
public class SectionedBar extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public enum SectionAlignment {
        LEFT, CENTER, RIGHT
    }

    // Protected fields for extension
    protected Font font;
    protected final List<Composite> leftSections = new ArrayList<>();
    protected final List<Composite> rightSections = new ArrayList<>();
    protected Composite centerSection;

    // Internal tracking for separators
    private final List<Label> separators = new ArrayList<>();

    // Layout margins (subclasses can adjust in constructor before calling initLayout)
    protected int marginHeight = 0;
    protected int marginWidth = 2;
    protected int horizontalSpacing = 2;

    /**
     * Create a sectioned bar.
     * @param parent Parent composite
     * @param style SWT style (typically SWT.BORDER or SWT.NONE)
     * @param fontData Font to use
     */
    public SectionedBar(Composite parent, int style, FontData fontData) {
        super(parent, style);
        this.font = Global_UI_Utils.createFont(fontData);
        this.setFont(this.font);

        // Initial layout with just CENTER
        GridLayout layout = new GridLayout(1, false);
        layout.marginHeight = marginHeight;
        layout.marginWidth = marginWidth;
        layout.horizontalSpacing = horizontalSpacing;
        setLayout(layout);

        // Create center section (always present, grabs horizontal)
        centerSection = createSectionComposite(this, SectionAlignment.CENTER);
        GridData centerGd = new GridData(SWT.FILL, SWT.FILL, true, false);
        centerSection.setLayoutData(centerGd);

        log.debug("SectionedBar created with CENTER section");
    }

    // === Public API ===

    /**
     * Add a new section to LEFT or RIGHT region.
     * CENTER is created automatically and cannot be added.
     * 
     * @param alignment LEFT or RIGHT
     * @return The section Composite for caller to populate
     */
    public Composite addSection(SectionAlignment alignment) {
        if (alignment == SectionAlignment.CENTER) {
            throw new IllegalArgumentException("CENTER section exists automatically, use getCenterSection()");
        }

        Composite section = createSectionComposite(this, alignment);

        if (alignment == SectionAlignment.LEFT) {
            leftSections.add(section);
            log.debug("Added LEFT section, count now: {}", leftSections.size());
        } else {
            // RIGHT sections: insert at beginning so first-added stays at far right
            rightSections.add(0, section);
            log.debug("Added RIGHT section, count now: {}", rightSections.size());
        }

        rebuildLayout();
        return section;
    }

    /**
     * Get the CENTER section.
     */
    public Composite getCenterSection() {
        return centerSection;
    }

    /**
     * Get the first (primary) LEFT section, or null if none exist.
     */
    public Composite getLeftSection() {
        return leftSections.isEmpty() ? null : leftSections.get(0);
    }

    /**
     * Get the first-added (rightmost) RIGHT section, or null if none exist.
     */
    public Composite getRightSection() {
        return rightSections.isEmpty() ? null : rightSections.get(rightSections.size() - 1);
    }

    /**
     * Get a LEFT or RIGHT section by index.
     * Index 0 is the leftmost LEFT section or the rightmost RIGHT section (first-added).
     */
    public Composite getSection(SectionAlignment alignment, int index) {
        return switch (alignment) {
            case LEFT -> leftSections.get(index);
            case CENTER -> centerSection;
            case RIGHT -> {
                // Index 0 = first-added = far right = last in internal list
                int internalIndex = rightSections.size() - 1 - index;
                yield rightSections.get(internalIndex);
            }
        };
    }

    /**
     * Get section count for alignment.
     */
    public int getSectionCount(SectionAlignment alignment) {
        return switch (alignment) {
            case LEFT -> leftSections.size();
            case CENTER -> 1;
            case RIGHT -> rightSections.size();
        };
    }

    // === Protected Extension Points ===

    /**
     * Create a section composite. Override to customize internal layout.
     * Default: RowLayout(HORIZONTAL) with tight margins.
     */
    protected Composite createSectionComposite(Composite parent, SectionAlignment alignment) {
        Composite section = new Composite(parent, SWT.NONE);
        section.setFont(this.font);

        RowLayout rowLayout = new RowLayout(SWT.HORIZONTAL);
        rowLayout.marginTop = 0;
        rowLayout.marginBottom = 0;
        rowLayout.marginLeft = 2;
        rowLayout.marginRight = 2;
        rowLayout.spacing = 2;
        section.setLayout(rowLayout);

        return section;
    }

    /**
     * Create a separator. Override to customize appearance.
     */
    protected Label createSeparator(Composite parent) {
        Label separator = new Label(parent, SWT.SEPARATOR | SWT.VERTICAL);
        separator.setFont(this.font);
        GridData gd = new GridData(SWT.CENTER, SWT.FILL, false, false);
        gd.heightHint = 1; // Don't let separator determine row height
        separator.setLayoutData(gd);
        return separator;
    }

    // === Font Management ===

    /**
     * Update the bar font. Disposes the old font and propagates to all children.
     */
    public void updateFont(FontData fontData) {
        Font oldFont = this.font;
        this.font = Global_UI_Utils.createFont(fontData);

        this.setFont(this.font);
        propagateFontToChildren(this, this.font);

        if (oldFont != null && !oldFont.isDisposed()) {
            oldFont.dispose();
        }

        this.layout(true, true);
    }

    protected void propagateFontToChildren(Composite parent, Font newFont) {
        for (Control child : parent.getChildren()) {
            child.setFont(newFont);
            if (child instanceof Composite comp) {
                propagateFontToChildren(comp, newFont);
            }
        }
    }

    // === Visibility Override ===

    @Override
    public void setVisible(boolean visible) {
        log.debug("SectionedBar visibility: {}", visible);

        GridData gd = (GridData) getLayoutData();
        if (gd != null) {
            gd.exclude = !visible;
        }
        super.setVisible(visible);

        if (getShell() != null && !getShell().isDisposed()) {
            getShell().layout(true);
        }
    }

    // === Private Implementation ===

    /**
     * Rebuild the entire layout after sections change.
     * Reorders children and updates GridLayout columns.
     */
    private void rebuildLayout() {
        // Dispose old separators
        for (Label sep : separators) {
            if (!sep.isDisposed()) {
                sep.dispose();
            }
        }
        separators.clear();

        // Calculate column count
        int leftCount = leftSections.size();
        int rightCount = rightSections.size();
        int leftSeps = Math.max(0, leftCount - 1);
        int rightSeps = Math.max(0, rightCount - 1);
        int leftCenterSep = (leftCount > 0) ? 1 : 0;
        int centerRightSep = (rightCount > 0) ? 1 : 0;

        int totalColumns = leftCount + leftSeps + leftCenterSep + 1 + centerRightSep + rightSeps + rightCount;

        // Update layout
        GridLayout layout = (GridLayout) getLayout();
        layout.numColumns = totalColumns;

        // Reorder children using moveAbove/moveBelow
        Control previous = null;

        // LEFT sections with separators between them
        for (int i = 0; i < leftSections.size(); i++) {
            Composite section = leftSections.get(i);
            if (previous == null) {
                section.moveAbove(null); // First child
            } else {
                section.moveBelow(previous);
            }
            section.setLayoutData(new GridData(SWT.LEFT, SWT.FILL, false, false));
            previous = section;

            // Separator after each LEFT section except last
            if (i < leftSections.size() - 1) {
                Label sep = createSeparator(this);
                sep.moveBelow(previous);
                separators.add(sep);
                previous = sep;
            }
        }

        // Separator between LEFT and CENTER
        if (leftCount > 0) {
            Label sep = createSeparator(this);
            sep.moveBelow(previous);
            separators.add(sep);
            previous = sep;
        }

        // CENTER
        if (previous == null) {
            centerSection.moveAbove(null);
        } else {
            centerSection.moveBelow(previous);
        }
        centerSection.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
        previous = centerSection;

        // Separator between CENTER and RIGHT
        if (rightCount > 0) {
            Label sep = createSeparator(this);
            sep.moveBelow(previous);
            separators.add(sep);
            previous = sep;
        }

        // RIGHT sections (in internal order: newest first, oldest last = far right)
        for (int i = 0; i < rightSections.size(); i++) {
            Composite section = rightSections.get(i);
            section.moveBelow(previous);
            section.setLayoutData(new GridData(SWT.RIGHT, SWT.FILL, false, false));
            previous = section;

            // Separator after each RIGHT section except last
            if (i < rightSections.size() - 1) {
                Label sep = createSeparator(this);
                sep.moveBelow(previous);
                separators.add(sep);
                previous = sep;
            }
        }

        this.layout(true, true);
    }
}
