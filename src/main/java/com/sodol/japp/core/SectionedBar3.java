package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.*;

import java.util.HashSet;
import java.util.Set;

public class SectionedBar3 extends Composite {

    protected Font font;
    protected Composite sectionLeft;
    protected Composite sectionCenter;
    protected Composite sectionRight;

    protected Set<Label> separators = new HashSet<>();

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
        sectionLeft = new Composite(this, SWT.NONE);
        sectionLeft.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        RowLayout rlLeft = new RowLayout(SWT.HORIZONTAL);
        rlLeft.center = true;
        rlLeft.marginTop = 0;
        rlLeft.marginBottom = 0;
        rlLeft.marginLeft = 0;
        rlLeft.marginRight = 0;
        sectionLeft.setLayout(rlLeft);

        createSeparator();

        // Center section - left aligned, grabs space
        sectionCenter = new Composite(this, SWT.NONE);
        sectionCenter.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        RowLayout rlCenter = new RowLayout(SWT.HORIZONTAL);
        rlCenter.center = true;
        rlCenter.marginTop = 0;
        rlCenter.marginBottom = 0;
        rlCenter.marginLeft = 0;
        rlCenter.marginRight = 0;
        sectionCenter.setLayout(rlCenter);

        createSeparator();

        // Right section
        sectionRight = new Composite(this, SWT.NONE);
        sectionRight.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        RowLayout rlRight = new RowLayout(SWT.HORIZONTAL);
        rlRight.center = true;
        rlRight.marginTop = 0;
        rlRight.marginBottom = 0;
        rlRight.marginLeft = 0;
        rlRight.marginRight = 0;
        sectionRight.setLayout(rlRight);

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
        gd.heightHint = Global_UI_Utils.calculateFontHeight(separator.getFont()) + 4;
        separator.setLayoutData(gd);
        return separator;
    }

    public void updateFont(FontData fontData) {
        Font old = this.font;
        this.font = Global_UI_Utils.createFont(fontData);
        setFont(font);
        applyFontRecursive(this, font);
        updateSeparatorHeights();
        if (old != null && !old.isDisposed()) old.dispose();
        sectionLeft.layout(true, true);
        sectionCenter.layout(true, true);
        sectionRight.layout(true, true);
        layout(true, true);
        getParent().layout(true, true);
    }

    public Font getBarFont() {
        return font;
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

    public Composite getSectionLeft() {
        return sectionLeft;
    }

    public Composite getSectionCenter() {
        return sectionCenter;
    }

    public Composite getSectionRight() {
        return sectionRight;
    }
}
