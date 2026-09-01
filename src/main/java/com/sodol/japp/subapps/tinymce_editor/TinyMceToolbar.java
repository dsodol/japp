package com.sodol.japp.subapps.tinymce_editor;

import com.sodol.japp.core.SectionedBar3;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;

import java.util.ArrayList;
import java.util.List;

/**
 * Toolbar for {@link TinyMceEditorFrame}: a {@link SectionedBar3} whose contents wrap onto extra
 * lines when the frame is too narrow, growing the bar's height to match.
 *
 * <p>Wrapping happens at section granularity — a section composite is one indivisible item, so the
 * edit-mode radio group can never be split across two lines.
 *
 * <p>Cost of wrapping: the base class right-aligns its right section and lets the center section
 * grab excess width, both via GridData. RowLayout has no such notion, so everything packs to the
 * left. Left/center/right become ordering, not position.
 *
 * <p>Call {@link #enableWrapping()} once, after every section has been added. It cannot happen in
 * the constructor: the base class's addLeftSection()/addRightSection() cast getLayout() to
 * GridLayout, so the GridLayout must survive until section creation is finished.
 */
public class TinyMceToolbar extends SectionedBar3 {

    /** Separators taken over from the base class, re-sized here because RowLayout ignores GridData. */
    private final List<Label> ownedSeparators = new ArrayList<>();

    private boolean wrapping;

    public TinyMceToolbar(Composite parent, FontData fontData) {
        super(parent, fontData);
    }

    /**
     * Swap the base class's fixed-column GridLayout for a wrapping RowLayout and start tracking the
     * bar's width. Safe to call more than once; only the first call does anything.
     */
    public void enableWrapping() {
        if (wrapping) return;
        wrapping = true;

        // Take ownership of the separators: the base class sizes them through GridData.heightHint
        // (see updateSeparatorHeights), which RowLayout ignores, and a vertical SWT separator with
        // no explicit height reports a large default that would set the row height on its own.
        // Emptying the base set also stops updateSeparatorHeights() casting RowData to GridData.
        ownedSeparators.addAll(separators);
        separators.clear();

        // RowLayout.layoutHorizontal() casts every child's layout data straight to RowData with no
        // instanceof guard, so the GridData the base class attached is fatal on the first layout
        // pass. Strip it from every child; applySeparatorHeights() puts RowData back where needed.
        // The bar's own layout data stays GridData — that belongs to the parent frame's GridLayout.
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

        applySeparatorHeights();

        addListener(SWT.Resize, e -> adjustHeightToWidth());

        requestLayout();
    }

    /**
     * The base class's section-adding methods end in updateColumnCount(), which casts getLayout()
     * to GridLayout — fatal once wrapping is on. Fail with a clear message instead of a
     * ClassCastException from deep inside the base class.
     */
    @Override
    public ToolbarSection addLeftSection() {
        if (wrapping) throw new IllegalStateException("add sections before enableWrapping()");
        return super.addLeftSection();
    }

    @Override
    public ToolbarSection addRightSection() {
        if (wrapping) throw new IllegalStateException("add sections before enableWrapping()");
        return super.addRightSection();
    }

    /**
     * The base class re-applies the font and then asks the (now empty) separator set to resize, so
     * the separators are ours to fix up afterwards. Height may change with the font, so re-measure.
     */
    @Override
    public void updateFont(FontData fontData) {
        super.updateFont(fontData);
        if (!wrapping) return;
        applySeparatorHeights();
        adjustHeightToWidth();
    }

    /** Size every separator to the current row height. */
    private void applySeparatorHeights() {
        int height = rowHeight();
        for (Label separator : ownedSeparators) {
            if (separator.isDisposed()) continue;
            separator.setLayoutData(new RowData(SWT.DEFAULT, height));
        }
    }

    /** Height of the tallest section, i.e. the height one row of the bar needs. */
    private int rowHeight() {
        int height = 0;
        height = Math.max(height, sectionHeight(getSectionLeft()));
        height = Math.max(height, sectionHeight(getSectionCenter()));
        height = Math.max(height, sectionHeight(getSectionRight()));
        for (ToolbarSection section : leftSections) {
            height = Math.max(height, sectionHeight(section));
        }
        for (ToolbarSection section : rightSections) {
            height = Math.max(height, sectionHeight(section));
        }
        return height;
    }

    private int sectionHeight(ToolbarSection section) {
        Composite comp = section.getComposite();
        if (comp.isDisposed()) return 0;
        return comp.computeSize(SWT.DEFAULT, SWT.DEFAULT, true).y;
    }

    /**
     * Feed the bar's real width back into its own height. A GridLayout parent asks a child for its
     * preferred size with no width hint, which for a wrapping layout answers "one row" — so without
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

    @Override
    public String toString() {
        return "TinyMceToolbar{wrapping=" + wrapping + "}";
    }
}
