package com.sodol.japp.subapps.ds_md_editor.poc;

import com.sodol.japp.ui.DS_Canvas2;
import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.LogicalFontData;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Tab 1: GDI vs D2D Comparison.
 * Shows two canvases with identical content - one using GDI, one using D2D.
 * The "Switch Engine" button swaps which side uses which engine.
 */
class ComparisonTab {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final ComparisonCanvas leftCanvas;
    private final ComparisonCanvas rightCanvas;
    private final Label leftLabel;
    private final Label rightLabel;
    private boolean swapped = false;

    ComparisonTab(TabFolder tabFolder) {
        TabItem tabItem = new TabItem(tabFolder, SWT.NONE);
        tabItem.setText("Comparison");

        Composite container = new Composite(tabFolder, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 4;
        layout.marginHeight = 4;
        layout.verticalSpacing = 4;
        container.setLayout(layout);

        // Top bar with controls
        Composite topBar = new Composite(container, SWT.NONE);
        topBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        GridLayout topLayout = new GridLayout(3, false);
        topLayout.marginWidth = 0;
        topLayout.marginHeight = 0;
        topBar.setLayout(topLayout);

        Label statusLabel = new Label(topBar, SWT.NONE);
        statusLabel.setText("GDI vs D2D Comparison");
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Button switchEngineButton = new Button(topBar, SWT.PUSH);
        switchEngineButton.setText("Switch Engine");
        switchEngineButton.addListener(SWT.Selection, e -> switchEngines());

        Button redrawButton = new Button(topBar, SWT.PUSH);
        redrawButton.setText("Redraw");

        // Labels row
        Composite labelsRow = new Composite(container, SWT.NONE);
        labelsRow.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        GridLayout labelsLayout = new GridLayout(2, true);
        labelsLayout.marginWidth = 0;
        labelsLayout.marginHeight = 0;
        labelsRow.setLayout(labelsLayout);

        leftLabel = new Label(labelsRow, SWT.CENTER);
        leftLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        rightLabel = new Label(labelsRow, SWT.CENTER);
        rightLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Canvas container
        Composite canvasContainer = new Composite(container, SWT.NONE);
        canvasContainer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        GridLayout canvasLayout = new GridLayout(2, true);
        canvasLayout.marginWidth = 0;
        canvasLayout.marginHeight = 0;
        canvasLayout.horizontalSpacing = 4;
        canvasContainer.setLayout(canvasLayout);

        LogicalFontData defaultFont = new LogicalFontData("Consolas", 14);

        leftCanvas = new ComparisonCanvas(canvasContainer, SWT.BORDER, defaultFont);
        leftCanvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        rightCanvas = new ComparisonCanvas(canvasContainer, SWT.BORDER, defaultFont);
        rightCanvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Add redraw listener after canvases are created
        redrawButton.addListener(SWT.Selection, e -> {
            leftCanvas.redraw();
            rightCanvas.redraw();
        });

        applyEngineAssignment();

        tabItem.setControl(container);
    }

    private void switchEngines() {
        swapped = !swapped;
        applyEngineAssignment();
        leftCanvas.redraw();
        rightCanvas.redraw();
        log.info("Engines swapped: left={}, right={}",
                swapped ? "D2D" : "GDI",
                swapped ? "GDI" : "D2D");
    }

    private void applyEngineAssignment() {
        if (swapped) {
            leftCanvas.setBackend(DS_Canvas2.Backend.D2D);
            rightCanvas.setBackend(DS_Canvas2.Backend.GDI);
            leftLabel.setText("D2D (DirectWrite)");
            rightLabel.setText("GDI");
        } else {
            leftCanvas.setBackend(DS_Canvas2.Backend.GDI);
            rightCanvas.setBackend(DS_Canvas2.Backend.D2D);
            leftLabel.setText("GDI");
            rightLabel.setText("D2D (DirectWrite)");
        }
    }
}

// =============================================================================
// Comparison Canvas
// =============================================================================

/**
 * Canvas for GDI vs D2D comparison.
 * Displays font samples and primitives using switchable GDI/D2D backend.
 */
class ComparisonCanvas extends DS_Canvas2 {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private int frameCount = 0;

    ComparisonCanvas(Composite parent, int style, LogicalFontData defaultFont) {
        super(parent, style, defaultFont);
    }

    @Override
    protected void paint() {
        frameCount++;

        setBackgroundColor(240, 240, 240);
        fillBackground();

        int y = 10;

        setTextColor(0, 0, 128);
        String backendName = getBackend() == Backend.D2D ? "D2D" : "GDI";
        drawText(10, y, "Backend: " + backendName);
        y += getTextHeight() + 8;

        y = drawFontTest(y, "Consolas", 14, false, false);
        y = drawFontTest(y, "Consolas", 14, true, false);
        y = drawFontTest(y, "Segoe UI", 14, false, false);
        y = drawFontTest(y, "Segoe UI", 14, true, false);
        y = drawFontTest(y, "Segoe UI", 14, true, true);

        y += 5;
        setFillColor(255, 200, 200);
        fillRect(10, y, 50, 20);
        setFillColor(200, 255, 200);
        fillRect(70, y, 50, 20);
        setFillColor(200, 200, 255);
        fillRect(130, y, 50, 20);
        y += 25;

        setLineColor(0, 0, 0);
        drawLine(10, y, 180, y);
        drawLine(10, y + 3, 180, y + 3);
        drawLine(10, y + 6, 180, y + 6);
        y += 15;

        setFont(getDefaultFont());
        setTextColor(128, 128, 128);
        drawText(10, y, "Frame: " + frameCount);
    }

    private int drawFontTest(int y, String fontName, int fontSize, boolean bold, boolean italic) {
        LogicalFontData fontData = new LogicalFontData(fontName, fontSize);
        if (bold) fontData.setBold(true);
        if (italic) fontData.setItalic(true);

        IFontRef font = getOrCreateFontRef(fontData);
        setFont(font);

        String label = fontName + " " + fontSize + "pt" +
                (bold ? " B" : "") + (italic ? " I" : "") +
                " [Cell:" + font.getCellHeight() + " A:" + font.getAscent() + " D:" + font.getDescent() + " Gap:" + font.getLineGap() + "]";
        setTextColor(0, 0, 128);
        drawText(10, y, label);
        y += font.getCellHeight() + 2;

        String sample = "AaBbCcXxYyZz 0123456789";
        setTextColor(0, 0, 0);
        drawText(10, y, sample);
        y += font.getCellHeight() + 6;

        return y;
    }
}
