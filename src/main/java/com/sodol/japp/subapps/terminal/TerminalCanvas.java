package com.sodol.japp.subapps.terminal;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.FontStyle;
import com.sodol.japp.ui.IFontRef;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Step 1: minimal terminal canvas.
 *
 * Extends DS_Canvas (the project's GDI-backed drawing surface) and paints a
 * hardcoded grid of text on a light background. No buffer, no ConPTY yet — the
 * sole purpose is to confirm that a DS_Canvas-based terminal canvas actually
 * renders text inside a japp frame.
 */
public class TerminalCanvas extends DS_Canvas {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int FG = GDI32.RGB(0, 0, 0);          // black text
    private static final int BG = GDI32.RGB(255, 255, 255);    // white background
    private static final int ACCENT = GDI32.RGB(0, 120, 0);    // green, to prove color works

    private FontStyle fontStyle;

    public TerminalCanvas(Composite parent, FontStyle fontStyle, double dpiScaleX, double dpiScaleY) {
        super(parent, SWT.NONE, fontStyle, dpiScaleX, dpiScaleY);
        this.fontStyle = fontStyle;
        log.trace("TerminalCanvas (step 1) created: font={}, dpiScale={}x{}", fontStyle, dpiScaleX, dpiScaleY);
    }

    /**
     * Change the rendering font at runtime (e.g. when the app's default
     * monospaced font is changed in Options). The DS_Canvas font registry caches
     * by FontStyle, so the new font is resolved on the next paint; we just store
     * the new style and request a redraw.
     */
    public void setFontStyle(FontStyle newStyle) {
        if (newStyle == null || newStyle.equals(fontStyle)) {
            return;
        }
        this.fontStyle = newStyle;
        log.debug("TerminalCanvas font changed to {}", newStyle);
        if (!isDisposed()) {
            redraw();
        }
    }

    @Override
    public void paint() {
        fillBackground(BG);

        IFontRef font = getOrCreateFontRef(fontStyle);
        int cellHeight = font.getCellHeight();

        drawText(4, 0 * cellHeight, "TERMINAL CANVAS STEP 1", FG, font);
        drawText(4, 1 * cellHeight, "If you can read this, DS_Canvas rendering works.", FG, font);
        drawText(4, 2 * cellHeight, "abcdefghijklmnopqrstuvwxyz 0123456789", FG, font);
        drawText(4, 3 * cellHeight, "this line is green", ACCENT, font);
    }
}
