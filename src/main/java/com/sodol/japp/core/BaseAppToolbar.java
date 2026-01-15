package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;

import java.lang.invoke.MethodHandles;

/**
 * Toolbar component for DSBaseApp.
 * Self-contained: manages its own sections and visibility.
 * 
 * Layout: left sections, spacer, right sections.
 * Last section is right-aligned by default.
 */
public class BaseAppToolbar extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Composite[] sections;
    private final int rightAlignedCount;
    private Button alertButton;

    // Layout switcher (initialized in onFrameManagerReady)
    private Combo layoutCombo;
    //private LayoutName[] layouts;

    //protected Font font;

    /**
     * Create a toolbar with the specified number of sections.
     * Last section is right-aligned.
     * @param parent Parent composite (typically the shell)
     * @param sectionCount Number of sections
     */
    public BaseAppToolbar(FontData fontData, Composite parent, int sectionCount) {
        this(fontData, parent, sectionCount, 1);
    }

    /**
     * Create a toolbar with specified alignment.
     * @param parent Parent composite
     * @param sectionCount Number of sections
     * @param rightAlignedCount Number of sections on right side (from end)
     */
    public BaseAppToolbar(FontData fontData, Composite parent, int sectionCount, int rightAlignedCount) {
        super(parent, SWT.BORDER);
        Font font = Global_UI_Utils.createFont(fontData);
        this.setFont(font);
        this.rightAlignedCount = rightAlignedCount;
        log.debug("Creating toolbar with {} sections ({} right-aligned)", sectionCount, rightAlignedCount);

        int leftCount = sectionCount - rightAlignedCount;
        
        // Columns: left sections + separators + spacer + right sections + separators
        int leftSeparators = Math.max(0, leftCount - 1);
        int rightSeparators = Math.max(0, rightAlignedCount - 1);
        int columnCount = leftCount + leftSeparators + 1 + rightAlignedCount + rightSeparators;
        
        GridLayout layout = new GridLayout(columnCount, false);
        layout.marginHeight = 0;
        layout.marginWidth = 2;
        layout.horizontalSpacing = 2;
        setLayout(layout);

        sections = new Composite[sectionCount];

        // Left-aligned sections with separators between them
        for (int i = 0; i < leftCount; i++) {
            if (i > 0) {
                createSeparator();
            }
            sections[i] = createSection(SWT.LEFT, false);
        }

        // Spacer - grabs excess horizontal space
        Label spacer = new Label(this, SWT.NONE);
        spacer.setFont(this.getFont());
        spacer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));

        // Right-aligned sections with separators between them
        for (int i = leftCount; i < sectionCount; i++) {
            if (i > leftCount) {
                createSeparator();
            }
            sections[i] = createSection(SWT.RIGHT, false);
        }

        // Add debug cursor checkbox to last (right-aligned) section
/*
        Button debugCursorCheck = new Button(sections[sectionCount - 1], SWT.CHECK);
        debugCursorCheck.setText("Debug Cursor");
        debugCursorCheck.addListener(SWT.Selection, e -> {
            if (debugCursorCheck.getSelection()) {
                this.getApp().getDebugCursor().activate(this.getApp().getDisplay());
            } else {
                this.getApp().getDebugCursor().deactivate();
            }
        });
*/

        // Layout switcher (selection set in onFrameManagerReady)
        layoutCombo = new Combo(sections[sectionCount - 1], SWT.DROP_DOWN | SWT.READ_ONLY);
        layoutCombo.setFont(this.getFont());
/*
        layouts = LayoutName.values();
        layoutCombo.setItems(Arrays.stream(layouts).map(LayoutName::displayName).toArray(String[]::new));

        // Switch on selection
        layoutCombo.addListener(SWT.Selection, e -> {
            int idx = layoutCombo.getSelectionIndex();
            if (idx >= 0 && idx < layouts.length) {
                this.getApp().getFrameManager().switchLayout(layouts[idx]);
                this.getApp().getFrameManager().saveCurrentLayout();
                this.getApp().getShell().forceFocus();
            }
        });

        // Alert button (hidden by default, shows when errors exist)
        createAlertButton(sections[0]);
        app = null;
*/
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
/*
        LayoutName current = this.getApp().getDefaultSubappSettings().getCurrentLayout();
        for (int i = 0; i < layouts.length; i++) {
            if (layouts[i] == current) {
                layoutCombo.select(i);
                break;
            }
        }
*/
    }

    private void createAlertButton(Composite parent) {
/*
        alertButton = new Button(parent, SWT.PUSH | SWT.FLAT);
        alertButton.setImage(getApp().getIconCache().get(IconCache.ALERT_RED));
        alertButton.setToolTipText("Errors occurred - click to view");
        alertButton.setVisible(false);

        // Hide from layout when not visible
        RowData rd = new RowData();
        rd.exclude = true;
        alertButton.setLayoutData(rd);

        alertButton.addListener(SWT.Selection, e -> {
            ErrorListDialog dialog = new ErrorListDialog(this.getApp().getShell(), this.getApp());
            dialog.open();
        });

        // Listen for error changes
        ErrorCollector collector = this.getApp().getErrorCollector();
        if (collector != null) {
            collector.addListener(() -> {
                Display.getDefault().asyncExec(this::updateAlertVisibility);
            });
        }
*/
    }

    private void updateAlertVisibility() {
/*
        if (alertButton == null || alertButton.isDisposed()) {
            return;
        }

        ErrorCollector collector = this.getApp().getErrorCollector();
        boolean hasErrors = collector != null && collector.hasErrors();

        alertButton.setVisible(hasErrors);

        // Update layout data to include/exclude from layout
        RowData rd = (RowData) alertButton.getLayoutData();
        if (rd != null) {
            rd.exclude = !hasErrors;
        }

        // Update tooltip with count
        if (hasErrors) {
            int count = collector.getErrorCount();
            alertButton.setToolTipText(count + " error" + (count == 1 ? "" : "s") + " - click to view");
        }

        // Relayout parent
        alertButton.getParent().layout(true);
*/
    }

    /**
     * Create a section composite.
     */
    private Composite createSection(int alignment, boolean grabHorizontal) {
        Composite section = new Composite(this, SWT.NONE);
        section.setFont(this.getFont());
        GridData gd = new GridData(alignment, SWT.FILL, grabHorizontal, false);
        section.setLayoutData(gd);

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
     * Create a vertical separator between sections.
     */
    private void createSeparator() {
        Label separator = new Label(this, SWT.SEPARATOR | SWT.VERTICAL);
        separator.setFont(this.getFont());
        GridData gd = new GridData(SWT.CENTER, SWT.FILL, false, false);
        gd.heightHint = 1;  // Don't let separator determine row height
        separator.setLayoutData(gd);
    }

    /**
     * Get a section composite. Callers add controls to this.
     * @param sectionIndex Index of the section (0-based)
     * @return The section composite
     */
    public Composite getSection(int sectionIndex) {
        if (sectionIndex < 0 || sectionIndex >= sections.length) {
            throw new IndexOutOfBoundsException("Section index " + sectionIndex + 
                " out of bounds (0-" + (sections.length - 1) + ")");
        }
        return sections[sectionIndex];
    }

    /**
     * Get the number of sections.
     */
    public int getSectionCount() {
        return sections.length;
    }

    /**
     * Update the toolbar font. Disposes the old font and creates a new one.
     */
    public void updateFont(FontData fontData) {
        Font oldFont = this.getFont();
        Font newFont = Global_UI_Utils.createFont(fontData);

        this.setFont(newFont);

        // Propagate to all children recursively
        for (Control child : this.getChildren()) {
            child.setFont(newFont);
            if (child instanceof Composite comp) {
                for (Control grandchild : comp.getChildren()) {
                    grandchild.setFont(newFont);
                }
            }
        }

        if (oldFont != null && !oldFont.isDisposed()) {
            oldFont.dispose();
        }

        this.layout(true);
    }

    /**
     * Set toolbar visibility. Handles layout update.
     * @param visible True to show, false to hide
     */
    @Override
    public void setVisible(boolean visible) {
        log.debug("Toolbar visibility: {}", visible);
        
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
