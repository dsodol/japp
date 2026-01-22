package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

import com.sodol.japp.ui.MonoSpaceFontTextRenderer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;

public class DOMSourceView2 extends MonoSpaceFontTextRenderer {

    public DOMSourceView2(Composite parent, int style) {
        super(parent, style);
        setFontData(new FontData("Consolas", 10, SWT.NORMAL));
        setContentSize(80, 25);
        setBackgroundColor(getDisplay().getSystemColor(SWT.COLOR_WHITE));
        setGutterVisible(true);
        setGridVisible(true);
    }

    @Override
    protected void paint(Event event) {
        super.paint(event);  // setup + background, gutter, grid
        // No content yet - just testing the base rendering
        drawCaret();
    }
}
