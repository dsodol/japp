package com.sodol.japp.ui.browser;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;

/**
 * The line under a browser toolbar. Idle it is the toolbar's bottom border; while a page loads a
 * blue segment sweeps across it. Its height never changes, so the page under it does not move.
 */
public class LoadingLine extends Canvas {

    private static final int FRAME_MS = 16;
    /** One sweep across the line. */
    private static final int SWEEP_MS = 1200;

    private boolean loading;
    private long startedAt;
    private final Runnable tick = this::tick;

    public LoadingLine(Composite parent) {
        super(parent, SWT.NO_FOCUS | SWT.DOUBLE_BUFFERED);
        addListener(SWT.Paint, e -> paint(e.gc));
    }

    public void setLoading(boolean loading) {
        if (this.loading == loading) return;
        this.loading = loading;
        if (loading) {
            startedAt = System.currentTimeMillis();
            getDisplay().timerExec(FRAME_MS, tick);
        } else {
            getDisplay().timerExec(-1, tick);
        }
        redraw();
    }

    private void tick() {
        if (isDisposed() || !loading) return;
        redraw();
        getDisplay().timerExec(FRAME_MS, tick);
    }

    private void paint(GC gc) {
        Point size = getSize();
        gc.setBackground(BrowserTheme.SEPARATOR);
        gc.fillRectangle(0, 0, size.x, size.y);
        if (!loading) return;
        // A segment of a third of the width, entering from the left and leaving on the right.
        double phase = ((System.currentTimeMillis() - startedAt) % SWEEP_MS) / (double) SWEEP_MS;
        int segment = Math.max(1, size.x / 3);
        int x = (int) (phase * (size.x + segment)) - segment;
        gc.setBackground(BrowserTheme.LOADING);
        gc.fillRectangle(x, 0, segment, size.y);
    }

    @Override
    public Point computeSize(int wHint, int hHint, boolean changed) {
        return new Point(wHint == SWT.DEFAULT ? 1 : wHint, Math.max(2, BrowserTheme.px(2)));
    }
}
