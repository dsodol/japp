package com.sodol.japp.ui.browser;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Menu;

/**
 * A browser toolbar button: icon, or icon and text, with a rounded hover and pressed highlight.
 * Like ToolbarButton it never takes focus (SWT.NO_FOCUS canvas), so clicking it leaves the page or
 * the address field focused; unlike it, the icon and tooltip can change (Reload/Stop, the star).
 * Icon-only buttons are square, {@link BrowserTheme#BUTTON} logical pixels.
 */
public class BrowserButton extends Canvas {

    private static final int DISABLED_ALPHA = 80;

    private Image icon;
    private final String text;
    private final Runnable handler;
    private boolean hovered;
    private boolean pressed;

    public BrowserButton(Composite parent, Image icon, String text, String tooltip, Runnable handler) {
        super(parent, SWT.NO_FOCUS | SWT.DOUBLE_BUFFERED);
        this.icon = icon;
        this.text = text;
        this.handler = handler;
        setToolTipText(tooltip);
        setForeground(BrowserTheme.TEXT);
        addListener(SWT.Paint, e -> paint(e.gc));
        addListener(SWT.MouseEnter, e -> { hovered = true; redraw(); });
        addListener(SWT.MouseExit, e -> { hovered = false; pressed = false; redraw(); });
        addListener(SWT.MouseDown, e -> { if (e.button == 1) { pressed = true; redraw(); } });
        addListener(SWT.MouseUp, e -> {
            if (e.button != 1 || !pressed) return;
            pressed = false;
            redraw();
            if (hovered) handler.run();
        });
    }

    public BrowserButton(Composite parent, Image icon, String tooltip, Runnable handler) {
        this(parent, icon, null, tooltip, handler);
    }

    public void setIcon(Image icon) {
        if (this.icon == icon) return;
        this.icon = icon;
        redraw();
    }

    /** A disabled canvas gets no mouse events; only the look and the stale hover state need handling. */
    @Override
    public void setEnabled(boolean enabled) {
        if (enabled == getEnabled()) return;
        super.setEnabled(enabled);
        hovered = false;
        pressed = false;
        redraw();
    }

    /** Opens {@code menu} under this button, as a toolbar drop-down does. */
    public void showMenuBelow(Menu menu) {
        Rectangle bounds = getBounds();
        Point below = getParent().toDisplay(bounds.x, bounds.y + bounds.height);
        menu.setLocation(below);
        menu.setVisible(true);
    }

    private void paint(GC gc) {
        Point size = getSize();
        gc.setAdvanced(true);
        gc.setAntialias(SWT.ON);
        boolean enabled = isEnabled();
        if (enabled && hovered) {
            gc.setBackground(pressed ? BrowserTheme.PRESSED : BrowserTheme.HOVER);
            int arc = text == null ? size.y : BrowserTheme.px(8);
            gc.fillRoundRectangle(0, 0, size.x, size.y, arc, arc);
        }
        int x = text == null && icon != null ? (size.x - icon.getBounds().width) / 2 : BrowserTheme.px(8);
        if (icon != null) {
            Rectangle iconBounds = icon.getBounds();
            if (!enabled) gc.setAlpha(DISABLED_ALPHA);
            gc.drawImage(icon, x, (size.y - iconBounds.height) / 2);
            gc.setAlpha(255);
            x += iconBounds.width + BrowserTheme.px(6);
        }
        if (text != null) {
            gc.setFont(getFont());
            gc.setForeground(enabled ? getForeground() : BrowserTheme.SECONDARY_TEXT);
            Point extent = gc.textExtent(text);
            gc.drawText(text, x, (size.y - extent.y) / 2, SWT.DRAW_TRANSPARENT);
        }
    }

    @Override
    public Point computeSize(int wHint, int hHint, boolean changed) {
        int side = BrowserTheme.px(BrowserTheme.BUTTON);
        int width = side;
        if (text != null) {
            GC gc = new GC(this);
            gc.setFont(getFont());
            int textWidth = gc.textExtent(text).x;
            gc.dispose();
            width = BrowserTheme.px(8) * 2 + textWidth
                    + (icon == null ? 0 : icon.getBounds().width + BrowserTheme.px(6));
        }
        return new Point(wHint == SWT.DEFAULT ? width : wHint, hHint == SWT.DEFAULT ? side : hHint);
    }
}
