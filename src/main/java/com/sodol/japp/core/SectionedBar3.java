package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.layout.RowLayout;
import com.sodol.japp.ui.ToolbarButton;
import org.eclipse.swt.widgets.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class SectionedBar3 extends Composite {

    protected Font font;
    protected ToolbarSection sectionLeft;
    protected ToolbarSection sectionCenter;
    protected ToolbarSection sectionRight;

    protected List<ToolbarSection> leftSections = new ArrayList<>();
    protected List<ToolbarSection> rightSections = new ArrayList<>();
    protected Set<Label> separators = new HashSet<>();

    /** Separators re-sized through RowData once wrapping is on; RowLayout ignores their GridData. */
    private final List<Label> wrappedSeparators = new ArrayList<>();
    private boolean wrapping;

    public SectionedBar3(Composite parent, FontData fontData) {
        super(parent, SWT.BORDER);
        setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Create font first (needed for separator height calculation)
        this.font = Global_UI_Utils.createFont(fontData);
        setFont(font);

        GridLayout layout = new GridLayout(5, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        setLayout(layout);

        // Left section
        Composite leftComp = new Composite(this, SWT.NONE);
        leftComp.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        RowLayout rlLeft = new RowLayout(SWT.HORIZONTAL);
        rlLeft.center = true;
        rlLeft.marginTop = 0;
        rlLeft.marginBottom = 0;
        rlLeft.marginLeft = 0;
        rlLeft.marginRight = 0;
        leftComp.setLayout(rlLeft);
        sectionLeft = new ToolbarSection(leftComp);

        createSeparator();

        // Center section - left aligned, grabs space
        Composite centerComp = new Composite(this, SWT.NONE);
        centerComp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        RowLayout rlCenter = new RowLayout(SWT.HORIZONTAL);
        rlCenter.center = true;
        rlCenter.marginTop = 0;
        rlCenter.marginBottom = 0;
        rlCenter.marginLeft = 0;
        rlCenter.marginRight = 0;
        centerComp.setLayout(rlCenter);
        sectionCenter = new ToolbarSection(centerComp);

        createSeparator();

        // Right section
        Composite rightComp = new Composite(this, SWT.NONE);
        rightComp.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        RowLayout rlRight = new RowLayout(SWT.HORIZONTAL);
        rlRight.center = true;
        rlRight.marginTop = 0;
        rlRight.marginBottom = 0;
        rlRight.marginLeft = 0;
        rlRight.marginRight = 0;
        rightComp.setLayout(rlRight);
        sectionRight = new ToolbarSection(rightComp);

        requestLayout();
    }

    @Override
    public void requestLayout() {
        if (font != null) {
            applyFontRecursive(this, font);
        }
        layout(true, true);
        super.requestLayout();
    }

    public Label createSeparator() {
        Label separator = new Label(this, SWT.SEPARATOR | SWT.VERTICAL);
        separators.add(separator);
        GridData gd = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        gd.heightHint = Global_UI_Utils.calculateFontHeight(font) + 4;
        separator.setLayoutData(gd);
        return separator;
    }

    /**
     * Adds a new section to the right of existing left sections.
     * The section is owned by the caller.
     */
    public ToolbarSection addLeftSection() {
        if (wrapping) throw new IllegalStateException("add sections before enableWrapping()");
        // Create the new section
        Composite comp = createSectionComposite(SWT.LEFT);
        ToolbarSection section = new ToolbarSection(comp);
        leftSections.add(section);

        // Create separator after section
        Label sep = createSeparator();

        // Position: section then separator before sectionCenter
        comp.moveAbove(sectionCenter.getComposite());
        sep.moveAbove(sectionCenter.getComposite());

        updateColumnCount();
        requestLayout();
        return section;
    }

    /**
     * Adds a new section to the left of existing right sections.
     * The section is owned by the caller.
     */
    public ToolbarSection addRightSection() {
        if (wrapping) throw new IllegalStateException("add sections before enableWrapping()");
        // Create the new section
        Composite comp = createSectionComposite(SWT.RIGHT);
        ToolbarSection section = new ToolbarSection(comp);
        rightSections.add(0, section); // Insert at beginning of list

        // Create separator after section
        Label sep = createSeparator();

        // Position: section then separator before sectionRight
        comp.moveAbove(sectionRight.getComposite());
        sep.moveAbove(sectionRight.getComposite());

        updateColumnCount();
        requestLayout();
        return section;
    }

    private Composite createSectionComposite(int alignment) {
        Composite section = new Composite(this, SWT.NONE);
        section.setLayoutData(new GridData(alignment, SWT.CENTER, false, false));
        RowLayout rl = new RowLayout(SWT.HORIZONTAL);
        rl.center = true;
        rl.marginTop = 0;
        rl.marginBottom = 0;
        rl.marginLeft = 0;
        rl.marginRight = 0;
        section.setLayout(rl);
        return section;
    }

    private void updateColumnCount() {
        // Base: 3 sections + 2 separators = 5
        // Each added left/right section adds 2 (section + separator)
        int columns = 5 + (leftSections.size() * 2) + (rightSections.size() * 2);
        ((GridLayout) getLayout()).numColumns = columns;
    }

    public void updateFont(FontData fontData) {
        Font old = this.font;
        this.font = Global_UI_Utils.createFont(fontData);
        setFont(font);
        applyFontRecursive(this, font);
        updateSeparatorHeights();
        if (old != null && !old.isDisposed()) old.dispose();
        sectionLeft.getComposite().layout(true, true);
        sectionCenter.getComposite().layout(true, true);
        sectionRight.getComposite().layout(true, true);
        for (ToolbarSection section : leftSections) {
            section.getComposite().layout(true, true);
        }
        for (ToolbarSection section : rightSections) {
            section.getComposite().layout(true, true);
        }
        layout(true, true);
        getParent().layout(true, true);
        if (wrapping) {
            // Row height may change with the font, so the separators and the bar height are re-measured.
            applyWrappedSeparatorHeights();
            adjustHeightToWidth();
        }
    }

    public Font getBarFont() {
        return font;
    }

    // =========================================================================
    // Wrapping
    // =========================================================================

    /**
     * Let the sections wrap onto extra lines when the bar is too narrow, growing the bar's height to
     * match. Wrapping happens at section granularity: a section composite is one indivisible item, so
     * a group of related controls is never split across two lines.
     *
     * <p>Cost: the fixed-column GridLayout right-aligned the right section and let the center section
     * grab excess width. RowLayout has no such notion, so everything packs to the left and
     * left/center/right become ordering, not position.
     *
     * <p>Call once, after every section has been added: addLeftSection()/addRightSection() need the
     * GridLayout and refuse to run afterwards. Calling it again does nothing.
     */
    public void enableWrapping() {
        if (wrapping) return;
        wrapping = true;

        // Take ownership of the separators: updateSeparatorHeights() sizes them through
        // GridData.heightHint, which RowLayout ignores, and a vertical SWT separator with no explicit
        // height reports a large default that would set the row height on its own. Emptying the base
        // set also stops updateSeparatorHeights() casting RowData to GridData.
        wrappedSeparators.addAll(separators);
        separators.clear();

        // RowLayout.layoutHorizontal() casts every child's layout data straight to RowData with no
        // instanceof guard, so the GridData attached above is fatal on the first layout pass. Strip
        // it from every child; applyWrappedSeparatorHeights() puts RowData back where needed. The
        // bar's own layout data stays GridData - that belongs to the parent frame's GridLayout.
        for (Control child : getChildren()) {
            child.setLayoutData(null);
        }

        RowLayout rl = new RowLayout(SWT.HORIZONTAL);
        rl.wrap = true;
        rl.center = true;
        rl.spacing = 5;          // matches GridLayout's default horizontalSpacing
        rl.marginTop = 0;
        rl.marginBottom = 0;
        rl.marginLeft = 0;
        rl.marginRight = 0;
        rl.marginWidth = 0;
        rl.marginHeight = 0;
        setLayout(rl);

        applyWrappedSeparatorHeights();

        addListener(SWT.Resize, e -> adjustHeightToWidth());

        requestLayout();
    }

    public boolean isWrapping() {
        return wrapping;
    }

    /** Size every separator to the current row height. */
    private void applyWrappedSeparatorHeights() {
        int height = rowHeight();
        for (Label separator : wrappedSeparators) {
            if (separator.isDisposed()) continue;
            separator.setLayoutData(new RowData(SWT.DEFAULT, height));
        }
    }

    /** Height of the tallest section, i.e. the height one row of the bar needs. */
    private int rowHeight() {
        int height = 0;
        height = Math.max(height, sectionHeight(sectionLeft));
        height = Math.max(height, sectionHeight(sectionCenter));
        height = Math.max(height, sectionHeight(sectionRight));
        for (ToolbarSection section : leftSections) {
            height = Math.max(height, sectionHeight(section));
        }
        for (ToolbarSection section : rightSections) {
            height = Math.max(height, sectionHeight(section));
        }
        return height;
    }

    private static int sectionHeight(ToolbarSection section) {
        Composite comp = section.getComposite();
        if (comp.isDisposed()) return 0;
        return comp.computeSize(SWT.DEFAULT, SWT.DEFAULT, true).y;
    }

    /**
     * Feed the bar's real width back into its own height. A GridLayout parent asks a child for its
     * preferred size with no width hint, which for a wrapping layout answers "one row", so without
     * this the bar would be given a single row of height while its contents wrapped into two.
     *
     * <p>The heightHint comparison is what keeps resize -> layout -> resize from looping.
     */
    private void adjustHeightToWidth() {
        if (isDisposed()) return;
        int widthHint = getClientArea().width;
        if (widthHint <= 0) return;

        int height = computeSize(widthHint, SWT.DEFAULT, true).y;
        if (getLayoutData() instanceof GridData gd && gd.heightHint != height) {
            gd.heightHint = height;
            getParent().layout(true, true);
        }
    }

    private void updateSeparatorHeights() {
        int height = Global_UI_Utils.calculateFontHeight(font) + 4;
        for (Label separator : separators) {
            GridData gd = (GridData) separator.getLayoutData();
            gd.heightHint = height;
        }
    }

    private void applyFontRecursive(Composite parent, Font font) {
        for (Control child : parent.getChildren()) {
            child.setFont(font);
            if (child instanceof Composite) {
                applyFontRecursive((Composite) child, font);
            }
        }
    }

    public ToolbarSection getSectionLeft() {
        return sectionLeft;
    }

    public ToolbarSection getSectionCenter() {
        return sectionCenter;
    }

    public ToolbarSection getSectionRight() {
        return sectionRight;
    }

    /**
     * Demo method showing how to use sections and dynamic section insertion.
     */
    public void populateDemo() {
        // Left section content - using convenience methods
        getSectionLeft().addLabel("Left");
        getSectionLeft().addButton("Btn", "Left button", () -> {
        });
        // Combo needs direct access
        Combo leftCombo = new Combo(getSectionLeft().getComposite(), SWT.DROP_DOWN | SWT.READ_ONLY);
        leftCombo.add("Option 1");
        leftCombo.select(0);

        // Center section content
        getSectionCenter().addLabel("Center");
        getSectionCenter().addButton("Btn", "Center button", () -> {
        });
        Combo centerCombo = new Combo(getSectionCenter().getComposite(), SWT.DROP_DOWN | SWT.READ_ONLY);
        centerCombo.add("Option 1");
        centerCombo.select(0);

        // Right section content
        getSectionRight().addLabel("Right");
        getSectionRight().addButton("Btn", "Right button", () -> {
        });
        Combo rightCombo = new Combo(getSectionRight().getComposite(), SWT.DROP_DOWN | SWT.READ_ONLY);
        rightCombo.add("Option 1");
        rightCombo.select(0);

        // Add a left section (appears after the original left section)
        ToolbarSection extraLeft = addLeftSection();
        extraLeft.addLabel("L2");
        extraLeft.addButton("L2Btn", "L2 button", () -> {
        });

        // Add another left section (appears after L2)
        ToolbarSection extraLeft2 = addLeftSection();
        extraLeft2.addLabel("L3");

        // Add a right section (appears before the original right section)
        ToolbarSection extraRight = addRightSection();
        extraRight.addLabel("R2");
        extraRight.addButton("R2Btn", "R2 button", () -> {
        });

        requestLayout();
    }

    // =========================================================================
    // ToolbarSection Inner Class
    // =========================================================================

    /**
     * Wrapper for toolbar section composites with convenience methods for adding widgets.
     */
    public class ToolbarSection {
        private final Composite composite;

        private ToolbarSection(Composite composite) {
            this.composite = composite;
        }

        /**
         * Add icon-only button.
         */
        public ToolbarButton addButton(Image icon, String tooltip, Runnable handler) {
            if (icon == null) {
                throw new IllegalArgumentException("icon required");
            }
            return createButton(icon, null, tooltip, handler);
        }

        /**
         * Add text-only button.
         */
        public ToolbarButton addButton(String text, String tooltip, Runnable handler) {
            if (text == null || text.isEmpty()) {
                throw new IllegalArgumentException("text required");
            }
            return createButton(null, text, tooltip, handler);
        }

        /**
         * Add button with both icon and text.
         */
        public ToolbarButton addButton(Image icon, String text, String tooltip, Runnable handler) {
            if (icon == null && (text == null || text.isEmpty())) {
                throw new IllegalArgumentException("icon or text required");
            }
            return createButton(icon, text, tooltip, handler);
        }

        private ToolbarButton createButton(Image icon, String text, String tooltip, Runnable handler) {
            ToolbarButton btn = new ToolbarButton(composite, icon, text, tooltip, handler);
            requestLayout();
            return btn;
        }

        /**
         * Add label.
         */
        public Label addLabel(String text) {
            Label lbl = new Label(composite, SWT.NONE);
            lbl.setText(text);
            lbl.setFont(font);
            requestLayout();
            return lbl;
        }

        /**
         * Get underlying composite for custom widget creation.
         */
        public Composite getComposite() {
            return composite;
        }
    }

    @Override
    public String toString() {
        return "SectionedBar3{wrapping=" + wrapping + "}";
    }
}
