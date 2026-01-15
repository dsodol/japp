package com.sodol.japp.core.swt;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Sash;

/**
 * DS wrapper for SashForm.
 * Extends SashForm with custom grip pattern on sashes.
 */
public class DS_SashForm extends SashForm {

    protected Color sashColor;
    private Image gripImageH;  // For horizontal sash (vertical SashForm)
    private Image gripImageV;  // For vertical sash (horizontal SashForm)

    public DS_SashForm(Composite parent, int style) {
        super(parent, style);
        setSashWidth(SASH_WIDTH);
        DRAG_MINIMUM = 0;  // Allow panels to be resized to zero
    }

    @Override
    protected Sash createSash() {
        Sash sash = super.createSash();
        sash.setBackground(sashColor);
        sash.addListener(SWT.Paint, event -> paintSash(event, sash));
        sash.addListener(SWT.Resize, event -> sash.redraw());
        return sash;
    }

    private Image createGripImage(Display display, boolean horizontal) {
        // Grip pattern: 2 columns x 10 rows of dots
        int dotSize = 2;
        int spacing = 1;
        int cols = 2;
        int rows = 10;

        int width, height;
        if (horizontal) {
            // Dots spread horizontally (for horizontal sash)
            width = rows * dotSize + (rows - 1) * spacing;
            height = cols * dotSize + (cols - 1) * spacing;
        } else {
            // Dots spread vertically (for vertical sash)
            width = cols * dotSize + (cols - 1) * spacing;
            height = rows * dotSize + (rows - 1) * spacing;
        }

        // Indexed palette: 0=transparent, 1=dot color
        PaletteData palette = new PaletteData(new RGB[] {
            new RGB(240, 240, 240),  // background (transparent)
            new RGB(128, 128, 128)   // dot color
        });

        ImageData data = new ImageData(width, height, 1, palette);
        data.transparentPixel = 0;

        // Draw dots
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                int dx, dy;
                if (horizontal) {
                    dx = row * (dotSize + spacing);
                    dy = col * (dotSize + spacing);
                } else {
                    dx = col * (dotSize + spacing);
                    dy = row * (dotSize + spacing);
                }
                // Fill 2x2 dot
                for (int px = 0; px < dotSize; px++) {
                    for (int py = 0; py < dotSize; py++) {
                        data.setPixel(dx + px, dy + py, 1);
                    }
                }
            }
        }

        return new Image(display, data);
    }

    private void paintSash(Event event, Sash sash) {
        GC gc = event.gc;
        Rectangle bounds = sash.getBounds();
        Display display = sash.getDisplay();

        boolean isVerticalSashForm = (getStyle() & SWT.VERTICAL) != 0;
        boolean horizontalSash = isVerticalSashForm;

        // Lazy create and cache grip image
        Image gripImage;
        if (horizontalSash) {
            if (gripImageH == null) {
                gripImageH = createGripImage(display, true);
            }
            gripImage = gripImageH;
        } else {
            if (gripImageV == null) {
                gripImageV = createGripImage(display, false);
            }
            gripImage = gripImageV;
        }

        // Center the grip image on the sash
        Rectangle imgBounds = gripImage.getBounds();
        int x = (bounds.width - imgBounds.width) / 2;
        int y = (bounds.height - imgBounds.height) / 2;

        gc.drawImage(gripImage, x, y);
    }

    @Override
    public void dispose() {
        if (gripImageH != null && !gripImageH.isDisposed()) {
            gripImageH.dispose();
        }
        if (gripImageV != null && !gripImageV.isDisposed()) {
            gripImageV.dispose();
        }
        if (sashColor != null && !sashColor.isDisposed()) {
            sashColor.dispose();
        }
        super.dispose();
    }

}
