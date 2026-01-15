package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

public class SectionedBar extends Composite {

    protected Font font;
    protected Label label;

    public SectionedBar(Composite parent, FontData fontData) {
        super(parent, SWT.BORDER);
        setLayout(new FillLayout());
        label = new Label(this, SWT.NONE);
        label.setText("haha");
        updateFont(fontData);
    }

    public void updateFont(FontData fontData) {
        Font old = this.font;
        this.font = Global_UI_Utils.createFont(fontData);
        setFont(font);
        label.setFont(font);
        if (old != null && !old.isDisposed()) old.dispose();
        layout(true, true);
    }

    public void setText(String text) {
        label.setText(text);
        label.requestLayout();
        //layout(true, true);
    }

}
