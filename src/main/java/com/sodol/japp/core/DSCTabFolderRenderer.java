package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabFolderRenderer;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Control;

/**
 * Custom renderer for DSPanel tabs.
 * Draws a pin icon instead of X for pinned tabs.
 */
public class DSCTabFolderRenderer extends CTabFolderRenderer {

    public DSCTabFolderRenderer(CTabFolder parent) {
        super(parent);
    }

    @Override
    protected void drawClose(GC gc, Rectangle closeRect, int closeImageState, int itemIndex) {
        if (closeRect.width == 0 || closeRect.height == 0) return;

        CTabItem item = parent.getItem(itemIndex);
        Control control = item.getControl();

        if (control instanceof ContentFrame && ((ContentFrame) control).isPinned()) {
            drawPin(gc, closeRect, closeImageState);
        } else {
            super.drawClose(gc, closeRect, closeImageState, itemIndex);
        }
    }

    /**
     * Draw a pin/tack icon.
     */
    private void drawPin(GC gc, Rectangle rect, int state) {
        int x = rect.x + rect.width / 2;
        int y = rect.y + rect.height / 2;

        int originalLineWidth = gc.getLineWidth();

        boolean hot = (state & (SWT.HOT | SWT.SELECTED)) != 0;
        if (hot) {
            gc.setLineWidth(2);
        }

        gc.setLineCap(SWT.CAP_ROUND);

        // Draw pin shape:
        //   - Circle/head at top
        //   - Vertical line (needle)
        //   - Small horizontal line (base of head)

        // Pin head (small filled circle)
        int headRadius = 3;
        gc.fillOval(x - headRadius, y - 5, headRadius * 2, headRadius * 2);
        gc.drawOval(x - headRadius, y - 5, headRadius * 2, headRadius * 2);

        // Pin needle (vertical line down)
        gc.drawLine(x, y, x, y + 5);

        // Pin base (horizontal line under head)
        gc.drawLine(x - 3, y, x + 3, y);

        gc.setLineWidth(originalLineWidth);
    }
}
