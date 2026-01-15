package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

import java.util.HashSet;
import java.util.Set;

public class SectionedBar3 extends Composite {

    protected Font font;
    protected Label labelLeft;
    protected Label separator;
    protected Label labelRight;

    protected Set<Label> separators = new HashSet<>();

    public SectionedBar3(Composite parent, FontData fontData) {
        super(parent, SWT.BORDER);
        updateFont(fontData);
        GridLayout layout = new GridLayout(3, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        setLayout(layout);

        labelLeft = new Label(this, SWT.NONE);
        labelLeft.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        createSeparator();

        labelRight = new Label(this, SWT.NONE);
        labelRight.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        labelRight.setText("This is a long label text to test the second column grabbing extra space");

        requestLayout();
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

    public void setTextRight(String text) {
        labelRight.setText(text);
        requestLayout();
    }

    public void createSeparator() {
        separator = new Label(this, SWT.SEPARATOR | SWT.VERTICAL);
        separators.add(separator);
        GridData gd = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        gd.heightHint = Global_UI_Utils.calculateFontHeight(separator.getFont())+4;
        separator.setLayoutData(gd);
    }
}
