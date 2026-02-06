package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;

public class BaseAppStatusBar extends SectionedBar3 {

    protected ToolbarSection activeFrameSection;
    protected Label activeFrameLabel;

    public BaseAppStatusBar(Composite parent, FontData fontData) {
        super(parent, fontData);
        activeFrameSection = addLeftSection();
        activeFrameLabel = activeFrameSection.addLabel("AF: ");
        activeFrameLabel.setFont(Globals.getApp().createFont());
    }
}
