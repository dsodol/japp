package com.sodol.japp.subapps.poc;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.DS_Canvas;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Test frame for DS_Canvas component.
 */
public class DS_Canvas_Poc_Frame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private TestCanvas canvas;
    private final Random random = new Random();

    public DS_Canvas_Poc_Frame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "DS_Canvas POC";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        setLayout(layout);

        // Toolbar
        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayout(new GridLayout(6, false));
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Button randomRectsBtn = new Button(toolbar, SWT.PUSH);
        randomRectsBtn.setText("Rects");
        randomRectsBtn.addListener(SWT.Selection, e -> {
            canvas.testMode = TestCanvas.Mode.RECTS;
            canvas.generateRandomRects(10);
            canvas.redraw();
        });

        Button linesBtn = new Button(toolbar, SWT.PUSH);
        linesBtn.setText("Lines");
        linesBtn.addListener(SWT.Selection, e -> {
            canvas.testMode = TestCanvas.Mode.LINES;
            canvas.generateRandomLines(15);
            canvas.redraw();
        });

        Button textBtn = new Button(toolbar, SWT.PUSH);
        textBtn.setText("Text");
        textBtn.addListener(SWT.Selection, e -> {
            canvas.testMode = TestCanvas.Mode.TEXT;
            canvas.redraw();
        });

        Button fontsBtn = new Button(toolbar, SWT.PUSH);
        fontsBtn.setText("Fonts");
        fontsBtn.addListener(SWT.Selection, e -> {
            canvas.testMode = TestCanvas.Mode.FONTS;
            canvas.redraw();
        });

        Button clearBtn = new Button(toolbar, SWT.PUSH);
        clearBtn.setText("Clear");
        clearBtn.addListener(SWT.Selection, e -> {
            canvas.testMode = TestCanvas.Mode.NONE;
            canvas.clear();
            canvas.redraw();
        });

        Button changeBgBtn = new Button(toolbar, SWT.PUSH);
        changeBgBtn.setText("Bg");
        changeBgBtn.addListener(SWT.Selection, e -> {
            canvas.setBackgroundColor(
                random.nextInt(256),
                random.nextInt(256),
                random.nextInt(256)
            );
        });

        // Canvas with app default font
        FontData defaultFont = getApp().getAppFontDataCfg().toFontData();
        canvas = new TestCanvas(this, SWT.BORDER, defaultFont);
        canvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        canvas.setBackgroundColor(240, 240, 240);

        // Register additional fonts for testing
        canvas.boldFont = canvas.registerFont(new FontData("Segoe UI", 14, SWT.BOLD));
        canvas.italicFont = canvas.registerFont(new FontData("Segoe UI", 12, SWT.ITALIC));
        canvas.monoFont = canvas.registerFont(new FontData("Consolas", 12, SWT.NORMAL));

        log.info("DS_Canvas_Poc_Frame created");
    }

    /**
     * Test canvas demonstrating all DS_Canvas features.
     */
    private class TestCanvas extends DS_Canvas {
        enum Mode { NONE, RECTS, LINES, TEXT, FONTS }

        Mode testMode = Mode.NONE;
        private final List<int[]> rects = new ArrayList<>();
        private final List<int[]> lines = new ArrayList<>();

        DS_Canvas.FontRef boldFont;
        DS_Canvas.FontRef italicFont;
        DS_Canvas.FontRef monoFont;

        public TestCanvas(Composite parent, int style, FontData defaultFont) {
            super(parent, style, defaultFont);
        }

        public void generateRandomRects(int count) {
            rects.clear();
            int w = Math.max(getCanvasWidth(), 400);
            int h = Math.max(getCanvasHeight(), 300);

            for (int i = 0; i < count; i++) {
                int x = random.nextInt(w - 50);
                int y = random.nextInt(h - 50);
                int rw = 30 + random.nextInt(100);
                int rh = 30 + random.nextInt(100);
                int r = random.nextInt(256);
                int g = random.nextInt(256);
                int b = random.nextInt(256);
                rects.add(new int[]{x, y, rw, rh, GDI32.RGB(r, g, b)});
            }
        }

        public void generateRandomLines(int count) {
            lines.clear();
            int w = Math.max(getCanvasWidth(), 400);
            int h = Math.max(getCanvasHeight(), 300);

            for (int i = 0; i < count; i++) {
                int x1 = random.nextInt(w);
                int y1 = random.nextInt(h);
                int x2 = random.nextInt(w);
                int y2 = random.nextInt(h);
                int r = random.nextInt(256);
                int g = random.nextInt(256);
                int b = random.nextInt(256);
                lines.add(new int[]{x1, y1, x2, y2, GDI32.RGB(r, g, b)});
            }
        }

        public void clear() {
            rects.clear();
            lines.clear();
        }

        @Override
        protected void paint() {
            super.paint();

            switch (testMode) {
                case RECTS -> paintRects();
                case LINES -> paintLines();
                case TEXT -> paintText();
                case FONTS -> paintFonts();
                case NONE -> {}
            }
        }

        private void paintRects() {
            for (int[] rect : rects) {
                fillRect(rect[0], rect[1], rect[2], rect[3], rect[4]);
            }
        }

        private void paintLines() {
            for (int[] line : lines) {
                drawLine(line[0], line[1], line[2], line[3], line[4]);
            }
        }

        private void paintText() {
            int y = 20;
            int lineHeight = getTextHeight() + 5;

            setTextColor(0, 0, 0);
            drawText(20, y, "Default font text");
            y += lineHeight;

            drawText(20, y, "Explicit color: RED", GDI32.RGB(255, 0, 0));
            y += lineHeight;

            setTextColor(0, 128, 0);
            drawText(20, y, "State color: GREEN");
            y += lineHeight;

            setTextColor(0, 0, 255);
            drawText(20, y, "State color: BLUE");
        }

        private void paintFonts() {
            int y = 20;

            setFont(getDefaultFont());
            setTextColor(0, 0, 0);
            drawText(20, y, "Default font (app font)");
            y += getTextHeight() + 10;

            setFont(boldFont);
            drawText(20, y, "Bold font (14pt)");
            y += getTextHeight() + 10;

            setFont(italicFont);
            drawText(20, y, "Italic font");
            y += getTextHeight() + 10;

            setFont(monoFont);
            drawText(20, y, "Monospace: Consolas 12pt");
            y += getTextHeight() + 10;

            // Back to default
            setFont(getDefaultFont());
            drawText(20, y, "Back to default font");
        }
    }
}
