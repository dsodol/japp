package com.sodol.japp.subapps.poc;

import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.DS_Canvas;
import org.eclipse.swt.SWT;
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
        toolbar.setLayout(new GridLayout(3, false));
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Button randomRectsBtn = new Button(toolbar, SWT.PUSH);
        randomRectsBtn.setText("Random Rects");
        randomRectsBtn.addListener(SWT.Selection, e -> {
            canvas.generateRandomRects(10);
            canvas.redraw();
        });

        Button clearBtn = new Button(toolbar, SWT.PUSH);
        clearBtn.setText("Clear");
        clearBtn.addListener(SWT.Selection, e -> {
            canvas.clearRects();
            canvas.redraw();
        });

        Button changeBgBtn = new Button(toolbar, SWT.PUSH);
        changeBgBtn.setText("Random Background");
        changeBgBtn.addListener(SWT.Selection, e -> {
            canvas.setBackgroundColor(
                random.nextInt(256),
                random.nextInt(256),
                random.nextInt(256)
            );
        });

        // Canvas
        canvas = new TestCanvas(this, SWT.BORDER);
        canvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        canvas.setBackgroundColor(240, 240, 240);  // light gray

        log.info("DS_Canvas_Poc_Frame created");
    }

    /**
     * Test canvas that draws random rectangles.
     */
    private class TestCanvas extends DS_Canvas {
        private final List<int[]> rects = new ArrayList<>();

        public TestCanvas(Composite parent, int style) {
            super(parent, style);
        }

        public void generateRandomRects(int count) {
            rects.clear();
            int w = getCanvasWidth();
            int h = getCanvasHeight();
            if (w <= 0 || h <= 0) {
                w = 400;
                h = 300;
            }

            for (int i = 0; i < count; i++) {
                int x = random.nextInt(w - 50);
                int y = random.nextInt(h - 50);
                int rw = 30 + random.nextInt(100);
                int rh = 30 + random.nextInt(100);
                int r = random.nextInt(256);
                int g = random.nextInt(256);
                int b = random.nextInt(256);
                rects.add(new int[]{x, y, rw, rh, r, g, b});
            }
        }

        public void clearRects() {
            rects.clear();
        }

        @Override
        protected void paint() {
            super.paint();  // fills background

            for (int[] rect : rects) {
                fillRect(rect[0], rect[1], rect[2], rect[3], rect[4], rect[5], rect[6]);
            }
        }
    }
}
