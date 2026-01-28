package com.sodol.japp.subapps.ds_md_editor;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.LogicalFontData;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class DS_MD_FontTest_Frame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public DS_MD_FontTest_Frame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public void createContent() {
        GridLayout mainLayout = new GridLayout(1, false);
        mainLayout.marginWidth = 0;
        mainLayout.marginHeight = 0;
        mainLayout.verticalSpacing = 0;
        setLayout(mainLayout);

        SectionedBar3 toolBar = new SectionedBar3(this, this.getApp().getAppFontDataCfg().toFontData());
        //toolBar.getSectionLeft().addButton("Check Perf", "Measure calcDimensions and render time", this::checkPerf);
        //toolBar.getSectionLeft().addButton("Test GCP", "Test GetCharacterPlacementW performance", this::testGetCharacterPositions);

        DS_Canvas canvas = new DS_Canvas(this, 0, new LogicalFontData("Segoe UI", 12));
        canvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        canvas.drawText(100, 100, "Test of text drawing");
    }
}
