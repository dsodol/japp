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
    protected Label labelLeft;
    protected Label labelCenter;
    protected Label labelRight;

    protected Set<Label> separators = new HashSet<>();

    public SectionedBar3(Composite parent, FontData fontData) {
        super(parent, SWT.BORDER);
        setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        updateFont(fontData);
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

        labelLeft = new Label(sectionLeft, SWT.NONE);
        labelLeft.setText("Left");
        Button btnLeft = new Button(sectionLeft, SWT.PUSH);
        btnLeft.setText("Btn");
        Combo comboLeft = new Combo(sectionLeft, SWT.DROP_DOWN | SWT.READ_ONLY);
        comboLeft.add("Option 1");
        comboLeft.select(0);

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

        labelCenter = new Label(sectionCenter, SWT.NONE);
        labelCenter.setText("Center");
        Button btnCenter = new Button(sectionCenter, SWT.PUSH);
        btnCenter.setText("Btn");
        Combo comboCenter = new Combo(sectionCenter, SWT.DROP_DOWN | SWT.READ_ONLY);
        comboCenter.add("Option 1");
        comboCenter.select(0);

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

        labelRight = new Label(sectionRight, SWT.NONE);
        labelRight.setText("Right");
        Button btnRight = new Button(sectionRight, SWT.PUSH);
        btnRight.setText("Btn");
        Combo comboRight = new Combo(sectionRight, SWT.DROP_DOWN | SWT.READ_ONLY);
        comboRight.add("Option 1");
        comboRight.select(0);

        requestLayout();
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
        if (old != null && !old.isDisposed()) old.dispose();
        requestLayout();
    }

    public void setText(String text) {
        labelLeft.setText(text);
        requestLayout();
    }

    public void setTextLeft(String text) {
        labelLeft.setText(text);
        requestLayout();
    }

    public void setTextCenter(String text) {
        labelCenter.setText(text);
        requestLayout();
    }

    public void setTextRight(String text) {
        labelRight.setText(text);
        requestLayout();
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
