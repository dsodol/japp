package com.sodol.japp.subapps.poc;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.LogicalFontData;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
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
        setLayout(new FillLayout());

        TabFolder tabFolder = new TabFolder(this, SWT.NONE);

        // Tab 1: Original drawing tests
        TabItem tab1 = new TabItem(tabFolder, SWT.NONE);
        tab1.setText("Drawing Tests");
        tab1.setControl(createDrawingTestsTab(tabFolder));

        // Tab 2: Multi-font text with caret
        TabItem tab2 = new TabItem(tabFolder, SWT.NONE);
        tab2.setText("Rich Text");
        tab2.setControl(createRichTextTab(tabFolder));

        log.info("DS_Canvas_Poc_Frame created with tabs");
    }

    // =========================================================================
    // Tab 1: Drawing Tests (original functionality)
    // =========================================================================

    private TestCanvas testCanvas;

    private Composite createDrawingTestsTab(Composite parent) {
        Composite container = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        container.setLayout(layout);

        // Toolbar
        Composite toolbar = new Composite(container, SWT.NONE);
        toolbar.setLayout(new GridLayout(6, false));
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Button randomRectsBtn = new Button(toolbar, SWT.PUSH);
        randomRectsBtn.setText("Rects");
        randomRectsBtn.addListener(SWT.Selection, e -> {
            testCanvas.testMode = TestCanvas.Mode.RECTS;
            testCanvas.generateRandomRects(10);
            testCanvas.redraw();
        });

        Button linesBtn = new Button(toolbar, SWT.PUSH);
        linesBtn.setText("Lines");
        linesBtn.addListener(SWT.Selection, e -> {
            testCanvas.testMode = TestCanvas.Mode.LINES;
            testCanvas.generateRandomLines(15);
            testCanvas.redraw();
        });

        Button textBtn = new Button(toolbar, SWT.PUSH);
        textBtn.setText("Text");
        textBtn.addListener(SWT.Selection, e -> {
            testCanvas.testMode = TestCanvas.Mode.TEXT;
            testCanvas.redraw();
        });

        Button fontsBtn = new Button(toolbar, SWT.PUSH);
        fontsBtn.setText("Fonts");
        fontsBtn.addListener(SWT.Selection, e -> {
            testCanvas.testMode = TestCanvas.Mode.FONTS;
            testCanvas.redraw();
        });

        Button clearBtn = new Button(toolbar, SWT.PUSH);
        clearBtn.setText("Clear");
        clearBtn.addListener(SWT.Selection, e -> {
            testCanvas.testMode = TestCanvas.Mode.NONE;
            testCanvas.clear();
            testCanvas.redraw();
        });

        Button changeBgBtn = new Button(toolbar, SWT.PUSH);
        changeBgBtn.setText("Bg");
        changeBgBtn.addListener(SWT.Selection, e -> {
            testCanvas.setBackgroundColor(
                random.nextInt(256),
                random.nextInt(256),
                random.nextInt(256)
            );
            testCanvas.redraw();
        });

        // Canvas with app default font
        FontData defaultFont = getApp().getAppFontDataCfg().toFontData();
        testCanvas = new TestCanvas(container, SWT.BORDER, defaultFont);
        testCanvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        testCanvas.setBackgroundColor(240, 240, 240);

        // Register additional fonts for testing
        testCanvas.boldFont = testCanvas.registerFont(new LogicalFontData("Segoe UI", 14).setBold(true));
        testCanvas.italicFont = testCanvas.registerFont(new LogicalFontData("Segoe UI", 14).setItalic(true));
        testCanvas.monoFont = testCanvas.registerFont(new LogicalFontData("Segoe UI", 14));

        return container;
    }

    /**
     * Test canvas demonstrating basic DS_Canvas features.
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
            super(parent, style, DS_Canvas.logicalFontDataFromFontData(defaultFont));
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
        public void paint() {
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

    // =========================================================================
    // Tab 2: Rich Text with Multi-Font and Caret
    // =========================================================================

    private RichTextCanvas richTextCanvas;

    private Composite createRichTextTab(Composite parent) {
        Composite container = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        container.setLayout(layout);

        // Info label
        Label infoLabel = new Label(container, SWT.NONE);
        infoLabel.setText("Use Left/Right arrow keys to move caret. Click to position.");
        infoLabel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        // Canvas
        FontData defaultFont = getApp().getAppFontDataCfg().toFontData();
        richTextCanvas = new RichTextCanvas(container, SWT.BORDER, defaultFont);
        richTextCanvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        richTextCanvas.setBackgroundColor(255, 255, 255);

        return container;
    }

    /**
     * Canvas demonstrating multi-font text rendering with character-by-character
     * drawing and a movable caret.
     */
    private class RichTextCanvas extends DS_Canvas {

        // The text and its style ranges
        private final String text = "Hello WORLD today";
        //                           01234567890123456
        //                           "Hello " = 0-5 (6 chars), "WORLD" = 6-10 (5 chars), " today" = 11-16 (6 chars)

        // Style ranges: [startIndex, endIndex (exclusive), fontRef index, color]
        private final StyleRange[] ranges;

        // Fonts
        private final FontRef normalFont;
        private final FontRef boldFont;
        private final FontRef italicFont;

        // Computed character positions (absolute X for each char)
        private int[] charPositions;
        private int totalWidth;
        private int lineHeight;

        // Caret
        private int caretIndex = 0;
        private boolean caretVisible = true;
        private Runnable caretBlinker;

        // Drawing offset
        private static final int MARGIN_X = 20;
        private static final int MARGIN_Y = 40;

        public RichTextCanvas(Composite parent, int style, FontData defaultFont) {
            super(parent, style, DS_Canvas.logicalFontDataFromFontData(defaultFont));

            // Register fonts
            normalFont = getDefaultFont();
            boldFont = registerFont(new LogicalFontData("Segoe UI", 16).setBold(true));
            italicFont = registerFont(new LogicalFontData("Segoe UI", 12).setItalic(true));

            // Define style ranges
            ranges = new StyleRange[] {
                new StyleRange(0, 6, normalFont, GDI32.RGB(0, 0, 0)),       // "Hello "
                new StyleRange(6, 11, boldFont, GDI32.RGB(200, 0, 0)),      // "WORLD"
                new StyleRange(11, 17, italicFont, GDI32.RGB(0, 0, 200))    // " today"
            };

            // Compute positions
            computeLayout();

            // Keyboard handling
            addListener(SWT.KeyDown, this::handleKeyDown);

            // Mouse click handling
            addListener(SWT.MouseDown, this::handleMouseDown);

            // Focus handling for caret
            addListener(SWT.FocusIn, e -> {
                startCaretBlink();
                redraw();
            });
            addListener(SWT.FocusOut, e -> {
                stopCaretBlink();
                redraw();
            });

            // Start caret blink if focused
            addListener(SWT.Paint, e -> {
                if (isFocusControl() && caretBlinker == null) {
                    startCaretBlink();
                }
            });
        }

        private void computeLayout() {
            // Compute character positions for multi-font text
            // Each range is measured with its font, then chained together

            charPositions = new int[text.length()];
            int currentX = 0;
            lineHeight = 0;

            for (StyleRange range : ranges) {
                String segment = text.substring(range.start, range.end);
                int[] segmentPositions = getCharacterPositions(segment, range.font);

                // Copy positions, offset by currentX
                for (int i = 0; i < segmentPositions.length; i++) {
                    charPositions[range.start + i] = currentX + segmentPositions[i];
                }

                // Advance currentX by the width of this segment
                // Width = last char position + width of last char
                if (segmentPositions.length > 0) {
                    // Get width of last character
                    String lastChar = segment.substring(segment.length() - 1);
                    int[] lastCharPos = getCharacterPositions(lastChar + " ", range.font);
                    int lastCharWidth = lastCharPos.length > 1 ? lastCharPos[1] : 10;
                    currentX = charPositions[range.end - 1] + lastCharWidth;
                }

                // Track max line height
                int fontHeight = getTextHeight(range.font);
                if (fontHeight > lineHeight) {
                    lineHeight = fontHeight;
                }
            }

            totalWidth = currentX;
            log.debug("Layout computed: {} chars, width={}, height={}", text.length(), totalWidth, lineHeight);
        }

        private void handleKeyDown(Event e) {
            if (e.keyCode == SWT.ARROW_LEFT) {
                if (caretIndex > 0) {
                    caretIndex--;
                    caretVisible = true;
                    redraw();
                }
            } else if (e.keyCode == SWT.ARROW_RIGHT) {
                if (caretIndex < text.length()) {
                    caretIndex++;
                    caretVisible = true;
                    redraw();
                }
            } else if (e.keyCode == SWT.HOME) {
                caretIndex = 0;
                caretVisible = true;
                redraw();
            } else if (e.keyCode == SWT.END) {
                caretIndex = text.length();
                caretVisible = true;
                redraw();
            }
        }

        private void handleMouseDown(Event e) {
            setFocus();

            // Convert click X to character index
            int clickX = e.x - MARGIN_X;

            if (clickX <= 0) {
                caretIndex = 0;
            } else if (clickX >= totalWidth) {
                caretIndex = text.length();
            } else {
                // Find the character position closest to click
                caretIndex = 0;
                for (int i = 0; i < charPositions.length; i++) {
                    int charX = charPositions[i];
                    int nextX = (i + 1 < charPositions.length) ? charPositions[i + 1] : totalWidth;
                    int midpoint = (charX + nextX) / 2;

                    if (clickX < midpoint) {
                        caretIndex = i;
                        break;
                    }
                    caretIndex = i + 1;
                }
            }

            caretVisible = true;
            redraw();
        }

        private void startCaretBlink() {
            if (caretBlinker != null) return;

            caretBlinker = new Runnable() {
                @Override
                public void run() {
                    if (isDisposed() || !isFocusControl()) {
                        caretBlinker = null;
                        return;
                    }
                    caretVisible = !caretVisible;
                    redraw();
                    getDisplay().timerExec(500, this);
                }
            };
            getDisplay().timerExec(500, caretBlinker);
        }

        private void stopCaretBlink() {
            caretBlinker = null;
            caretVisible = false;
        }

        @Override
        public void paint() {
            super.paint();

            // Draw each character with its style
            for (StyleRange range : ranges) {
                setFont(range.font);
                setTextColor(range.color);

                for (int i = range.start; i < range.end; i++) {
                    int x = MARGIN_X + charPositions[i];
                    char c = text.charAt(i);
                    drawChar(x, MARGIN_Y, c);
                }
            }

            // Draw info text
            setFont(normalFont);
            setTextColor(0, 0, 0);
            drawText(MARGIN_X, MARGIN_Y + lineHeight + 20,
                    "Caret position: " + caretIndex + " / " + text.length());

            // Draw caret
            if (isFocusControl() && caretVisible) {
                int caretX = MARGIN_X + getCaretX();
                drawLine(caretX, MARGIN_Y - 2, caretX, MARGIN_Y + lineHeight + 2, GDI32.RGB(0, 0, 0));
            }
        }

        private int getCaretX() {
            if (caretIndex == 0) {
                return 0;
            } else if (caretIndex >= text.length()) {
                return totalWidth;
            } else {
                return charPositions[caretIndex];
            }
        }

        /**
         * Style range: defines font and color for a range of characters.
         */
        private record StyleRange(int start, int end, FontRef font, int color) {}
    }
}
