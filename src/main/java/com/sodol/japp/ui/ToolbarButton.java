package com.sodol.japp.ui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;

/**
 * Custom-painted toolbar button that never steals focus.
 *
 * <p>Extends {@link Canvas} with {@code SWT.NO_FOCUS} — the underlying window class
 * uses {@code DefWindowProc} which does not call {@code SetFocus} on mouse clicks.
 * This avoids the native BUTTON control's hardcoded focus-stealing behavior entirely.
 *
 * <p>Supports icon-only, text-only, or icon+text modes. Renders hover, pressed and
 * disabled visual states. Fires a {@link Runnable} handler on click.
 */
public class ToolbarButton extends Canvas {

    private static final int PAD_H = 6;
    private static final int PAD_V = 2;
    private static final int ICON_TEXT_GAP = 4;
    private static final int DISABLED_ALPHA = 90;

    private final Image icon;
    private final String text;
    private final Runnable handler;

    private boolean hovered;
    private boolean pressed;

    /**
     * @param parent  parent composite (typically a toolbar section)
     * @param icon    button icon, or null for text-only
     * @param text    button label, or null for icon-only
     * @param tooltip tooltip text
     * @param handler action to run on click
     */
    public ToolbarButton(Composite parent, Image icon, String text, String tooltip, Runnable handler) {
        super(parent, SWT.NO_FOCUS | SWT.DOUBLE_BUFFERED);
        this.icon = icon;
        this.text = text;
        this.handler = handler;

        if (tooltip != null) {
            setToolTipText(tooltip);
        }

        addListener(SWT.Paint, e -> paint(e.gc));
        addListener(SWT.MouseEnter, e -> { hovered = true; redraw(); });
        addListener(SWT.MouseExit, e -> { hovered = false; pressed = false; redraw(); });
        addListener(SWT.MouseDown, e -> { if (e.button == 1) { pressed = true; redraw(); } });
        addListener(SWT.MouseUp, e -> {
            if (e.button == 1 && pressed) {
                pressed = false;
                redraw();
                if (hovered) {
                    handler.run();
                }
            }
        });
    }

    /**
     * A disabled canvas receives no mouse events, so the click is already inert — only the
     * look has to follow, and any hover/pressed state from before has to go.
     */
    @Override
    public void setEnabled(boolean enabled) {
        if (enabled == getEnabled()) return;
        super.setEnabled(enabled);
        hovered = false;
        pressed = false;
        redraw();
    }

    private void paint(GC gc) {
        Point size = getSize();
        boolean enabled = isEnabled();

        // Background
        if (enabled && pressed && hovered) {
            gc.setBackground(new Color(getDisplay(), 200, 200, 200));
            gc.fillRectangle(0, 0, size.x, size.y);
        } else if (enabled && hovered) {
            gc.setBackground(new Color(getDisplay(), 220, 220, 220));
            gc.fillRectangle(0, 0, size.x, size.y);
        }

        int contentOffset = (enabled && pressed && hovered) ? 1 : 0;
        int x = PAD_H + contentOffset;

        // Centered vertically
        if (icon != null) {
            int iconH = icon.getBounds().height;
            int iconY = (size.y - iconH) / 2 + contentOffset;
            if (!enabled) gc.setAlpha(DISABLED_ALPHA);
            gc.drawImage(icon, x, iconY);
            if (!enabled) gc.setAlpha(255);
            x += icon.getBounds().width;
            if (text != null) {
                x += ICON_TEXT_GAP;
            }
        }

        if (text != null) {
            gc.setFont(getFont());
            if (!enabled) gc.setForeground(getDisplay().getSystemColor(SWT.COLOR_GRAY));
            int textH = gc.textExtent(text).y;
            int textY = (size.y - textH) / 2 + contentOffset;
            gc.drawText(text, x, textY, SWT.DRAW_TRANSPARENT);
        }
    }

    @Override
    public Point computeSize(int wHint, int hHint, boolean changed) {
        int width = PAD_H * 2;
        int height = 0;

        if (icon != null) {
            width += icon.getBounds().width;
            height = icon.getBounds().height;
        }

        if (text != null) {
            GC gc = new GC(this);
            gc.setFont(getFont());
            Point textSize = gc.textExtent(text);
            gc.dispose();

            if (icon != null) {
                width += ICON_TEXT_GAP;
            }
            width += textSize.x;
            height = Math.max(height, textSize.y);
        }

        height += PAD_V * 2;

        if (wHint != SWT.DEFAULT) width = wHint;
        if (hHint != SWT.DEFAULT) height = hHint;
        return new Point(width, height);
    }
}
