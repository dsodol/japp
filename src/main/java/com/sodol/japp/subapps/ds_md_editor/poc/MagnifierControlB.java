package com.sodol.japp.subapps.ds_md_editor.poc;

import com.sodol.japp.ui.DS_Canvas2;
import com.sodol.japp.ui.LogicalFontData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.lang.invoke.MethodHandles;

/**
 * Self-contained magnifier control using DS_Canvas2 (switchable GDI/D2D backend).
 *
 * <p>Displays three regions: text rendering, magnified pixel grid, and metrics.
 * All drawing and capture is handled internally.</p>
 */
class MagnifierControlB extends DS_Canvas2 implements IMagnifierControl {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final MagnifierComponent magnifier;

    MagnifierControlB(Composite parent, int style, int id, LogicalFontData initialFont) {
        super(parent, style, initialFont);
        this.magnifier = new MagnifierComponent(id, initialFont);
    }

    @Override
    public void setText(String text) {
        magnifier.setSampleText(text);
    }

    @Override
    public void setFontData(LogicalFontData fontData) {
        magnifier.setFontData(fontData);
    }

    @Override
    public void setMagnification(int mag) {
        magnifier.setMagnification(mag);
        redraw();
    }

    @Override
    public void drawText() {
        redraw();
        update();
    }

    @Override
    public void magnify() {
        // Ensure text is painted first
        redraw();
        update();

        // Capture the text region
        try {
            Robot robot = new Robot();
            Point loc = toDisplay(0, 0);
            int captureHeight = magnifier.getTextRegionHeight();
            Point size = getSize();

            java.awt.Rectangle rect = new java.awt.Rectangle(loc.x, loc.y, size.x, captureHeight);
            BufferedImage image = robot.createScreenCapture(rect);

            int w = image.getWidth();
            int h = image.getHeight();
            int[] pixels = new int[w * h];
            image.getRGB(0, 0, w, h, pixels, 0, w);

            magnifier.setCapturedPixels(pixels, w, h);
            redraw();
        } catch (Exception e) {
            log.error("Capture failed for control {}", magnifier.getId(), e);
        }
    }

    @Override
    protected void paint() {
        Point size = getSize();
        magnifier.draw(this, size.x, size.y);
    }
}
