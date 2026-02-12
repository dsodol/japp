package com.sodol.japp.dsml.core;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.core.IconCache;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.dsml.core.cascading_text_style.CTS_Field_Enum;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.core.Global_UI_Utils;
import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Reusable editor component combining toolbar, line number gutter, and DshtmlEditorBase.
 *
 * <p>Designed to be extended. Subclasses populate the toolbar via {@link #getToolbar()}
 * which returns a {@link SectionedBar3} with left/center/right sections.
 *
 * <h2>Layout</h2>
 * <pre>
 * ┌─────────────────────────────────────────────┐
 * │  SectionedBar3 [Left | Center | Right]      │
 * ├─────┬───────────────────────────────────────┤
 * │  1  │                                       │
 * │  2  │  DsmlEditorBase                     │
 * │  3  │  (scrollable content)                 │
 * │  4  │                                       │
 * └─────┴───────────────────────────────────────┘
 *   ↑
 *   LineNumberGutter (auto-width, syncs scrollY)
 * </pre>
 */
public class DsmlEditorBaseWithToolbar extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected SectionedBar3 toolbar;
    protected LineNumberGutter gutter;

    protected DsmlEditorBase editor;
    protected final IconCache iconCache;

    Button borderCheckbox;
//    Label coordsLabel;

    /**
     * Padding on each side of line numbers
     */
    private static final int GUTTER_PADDING = 8;

    /**
     * Minimum gutter width (for empty documents)
     */
    private static final int MIN_GUTTER_WIDTH = 30;

    /**
     * Current gutter width
     */
    protected int gutterWidth = MIN_GUTTER_WIDTH;

    /**
     * Font for the editor and gutter
     */
    protected final FontStyle defaultFont;

    /**
     * DPI scaling factors
     */
    protected final double dpiScaleX;
    protected final double dpiScaleY;

    public DsmlEditorBaseWithToolbar(Composite parent, int style, FontStyle defaultFont, IconCache iconCache) {
        this(parent, style, defaultFont, iconCache, 1.0, 1.0);
    }

    public DsmlEditorBaseWithToolbar(Composite parent, int style, FontStyle defaultFont,
                                     IconCache iconCache, double dpiScaleX, double dpiScaleY) {
        super(parent, style);
        this.defaultFont = defaultFont;
        this.iconCache = iconCache;
        this.dpiScaleX = dpiScaleX;
        this.dpiScaleY = dpiScaleY;

        // Vertical layout: toolbar on top, content below
        GridLayout mainLayout = new GridLayout(1, false);
        mainLayout.marginWidth = 0;
        mainLayout.marginHeight = 0;
        mainLayout.verticalSpacing = 0;
        setLayout(mainLayout);

        // 1. Toolbar (SectionedBar3)
        toolbar = new SectionedBar3(this, Global_UI_Utils.fontDataFromLogicalFontData(defaultFont));
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        // Bold button (icon)
        toolbar.getSectionLeft().addButton(iconCache.get(IconCache.TEXT_BOLD), "Bold", () -> {
            editor.toggleStyleOnSelection(CTS_Field_Enum.BOLD);
        });

        // Italic button (icon)
        toolbar.getSectionLeft().addButton(iconCache.get(IconCache.TEXT_ITALIC), "Italic", () -> {
            editor.toggleStyleOnSelection(CTS_Field_Enum.ITALIC);
        });

        // Checkbox: toggle block borders (right section)
        borderCheckbox = new Button(toolbar.getSectionRight().getComposite(), SWT.CHECK);
        borderCheckbox.setText("Borders");
        borderCheckbox.setSelection(false);
        borderCheckbox.addListener(SWT.Selection, e -> {
            editor.setFlag(EditorFlag.SHOW_BORDERS, borderCheckbox.getSelection());
        });

        // Checkbox: toggle text run boundaries (right section)
        Button textRunsCheckbox = new Button(toolbar.getSectionRight().getComposite(), SWT.CHECK);
        textRunsCheckbox.setText("Text Runs");
        textRunsCheckbox.setSelection(false);
        textRunsCheckbox.addListener(SWT.Selection, e -> {
            editor.setFlag(EditorFlag.SHOW_TEXT_RUNS, textRunsCheckbox.getSelection());
            editor.setFocus();
        });

        // Checkbox: toggle EOL markers (right section)
        Button eolsCheckbox = new Button(toolbar.getSectionRight().getComposite(), SWT.CHECK);
        eolsCheckbox.setText("EOLs");
        eolsCheckbox.setSelection(true);  // default is true
        eolsCheckbox.addListener(SWT.Selection, e -> {
            editor.setFlag(EditorFlag.SHOW_EOLS, eolsCheckbox.getSelection());
            editor.setFocus();
        });

        // Checkbox: highlight character under mouse cursor (right section)
//        Button highlightMouseCheckbox = new Button(toolbar.getSectionRight().getComposite(), SWT.CHECK);
//        highlightMouseCheckbox.setText("Highlight Mouse");
//        highlightMouseCheckbox.addListener(SWT.Selection, e -> {
//            editor.setHighlightMousePosition(highlightMouseCheckbox.getSelection());
//        });

        // Mouse screen coordinates display
//        coordsLabel = new Label(toolbar.getSectionRight().getComposite(), SWT.NONE);
//        coordsLabel.setText("");

        toolbar.requestLayout();

        // 2. Content area (gutter + editor side by side)
        Composite contentArea = new Composite(this, SWT.NONE);
        contentArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        GridLayout contentLayout = new GridLayout(2, false);
        contentLayout.marginWidth = 0;
        contentLayout.marginHeight = 0;
        contentLayout.horizontalSpacing = 0;
        contentArea.setLayout(contentLayout);

        // 2a. Gutter (line numbers)
        gutter = new LineNumberGutter(contentArea, SWT.NONE, defaultFont);
        GridData gutterGd = new GridData(SWT.LEFT, SWT.FILL, false, true);
        gutterGd.widthHint = gutterWidth;
        gutter.setLayoutData(gutterGd);
        gutter.setVisible(false);

        // 2b. Editor
        editor = new DsmlEditorBase(contentArea, defaultFont, dpiScaleX, dpiScaleY);
        editor.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Sync checkboxes when flags change (e.g. on document load or programmatic change)
        editor.onFlagChanged(EditorFlag.SHOW_BORDERS, val -> borderCheckbox.setSelection(val));
        editor.onFlagChanged(EditorFlag.SHOW_TEXT_RUNS, val -> textRunsCheckbox.setSelection(val));
        editor.onFlagChanged(EditorFlag.SHOW_EOLS, val -> eolsCheckbox.setSelection(val));

        // Mouse move: update editor-relative coords in toolbar
//        editor.addListener(SWT.MouseMove, e -> {
//            int[] screenPos = User32.GetPhysicalCursorPos();
//            if (screenPos != null) {
//                int[] clientPos = User32.ScreenToClient(editor.handle, screenPos[0], screenPos[1]);
//                if (clientPos != null) {
//                    coordsLabel.setText("X: " + clientPos[0] + "  Y: " + clientPos[1]);
//                    toolbar.layout(true, true);
//                }
//            }
//        });

/*
        editor.addListener(SWT.MouseMove, e -> {
            Document doc = editor.getDocument();
            if (doc != null && doc.highlightMousePosition) {
                int[] screenPos = User32.GetPhysicalCursorPos();
                if (screenPos != null) {
                    int[] clientPos = User32.ScreenToClient(editor.handle, screenPos[0], screenPos[1]);
                    if (clientPos != null) {
                        MouseInputData inputData = new MouseInputData();
                        inputData.mouseX = clientPos[0] + editor.getScrollX();
                        inputData.mouseY = clientPos[1] + editor.getScrollY();
                        doc.processMouseInput(inputData);
                        editor.redraw();
                    }
                }
            }
        });
*/

        // Wire scroll sync: when editor scrolls, redraw gutter
/*
        ScrollBar vBar = editor.getVerticalBar();
        if (vBar != null) {
            vBar.addListener(SWT.Selection, e -> gutter.redraw());
        }
*/

        // Also redraw gutter when editor content changes (resize triggers relayout)
/*
        editor.addListener(SWT.Resize, e -> {
            updateGutterWidth();
            gutter.redraw();
        });
*/

        log.info("DshtmlEditorBaseWithToolbar created");
    }

    /**
     * Get the toolbar for adding buttons.
     * Use getSectionLeft(), getSectionCenter(), getSectionRight() to add widgets.
     */
    public SectionedBar3 getToolbar() {
        return toolbar;
    }

    /**
     * Get the editor component.
     */
/*
    public DshtmlEditorBase getEditor() {
        return editor;
    }
*/

    /**
     * Get the gutter component.
     */
    public LineNumberGutter getGutter() {
        return gutter;
    }

    /**
     * Update gutter width based on line count.
     * Called when document changes.
     */
    public void updateGutterWidth() {
/*
        DocumentBlock doc = editor.getDocument();
        if (doc == null) {
            setGutterWidth(MIN_GUTTER_WIDTH);
            return;
        }

        int lineCount = doc.getCanonicalLines().size();
        if (lineCount == 0) {
            setGutterWidth(MIN_GUTTER_WIDTH);
            return;
        }

        // Calculate digits needed
        int digits = (int) Math.floor(Math.log10(lineCount)) + 1;
        String maxNumber = "9".repeat(digits);

        // Measure width
        int textWidth = gutter.getTextWidth(maxNumber);
        int newWidth = textWidth + (GUTTER_PADDING * 2);
        newWidth = Math.max(newWidth, MIN_GUTTER_WIDTH);

        setGutterWidth(newWidth);
*/
    }

    private void setGutterWidth(int width) {
        if (width != gutterWidth) {
            gutterWidth = width;
            GridData gd = (GridData) gutter.getLayoutData();
            gd.widthHint = gutterWidth;
            gutter.getParent().layout(true, true);
        }
    }

    /**
     * Line number gutter - displays line numbers synced with editor scroll.
     */
    public class LineNumberGutter extends DS_Canvas {

        /**
         * Background color for gutter
         */
        private static final int GUTTER_BG = GDI32.RGB(245, 245, 245);

        /**
         * Text color for line numbers
         */
        private static final int LINE_NUMBER_COLOR = GDI32.RGB(128, 128, 128);

        public LineNumberGutter(Composite parent, int style, FontStyle font) {
            super(parent, style, new FontStyle("Segoe UI", 14, true));
        }

        @Override
        public void paint() {
            //super.paint();  // Fill background
            fillBackground(GDI32.RGB(200, 200, 200));

/*
            DocumentBlock doc = editor.getDocument();
            if (doc == null) return;

            List<Line> lines = doc.getCanonicalLines();
            if (lines.isEmpty()) return;

            int scrollY = editor.getScrollY();
*/
            int scrollY = 0;

            int viewportHeight = getPhysicalHeight();

            // Find visible lines
            int y = 0;
            int firstVisibleLine = -1;
            int lastVisibleLine = -1;

/*
            for (int i = 0; i < lines.size(); i++) {
                Line line = lines.get(i);
                int lineTop = y - scrollY;
                int lineBottom = lineTop + line.height;

                if (lineBottom > 0 && lineTop < viewportHeight) {
                    if (firstVisibleLine == -1) firstVisibleLine = i;
                    lastVisibleLine = i;
                }

                y += line.height + line.spacingAfter;

                // Early exit if past viewport
                if (lineTop > viewportHeight) break;
            }
*/

            if (firstVisibleLine == -1) return;

            // Draw line numbers
            //setTextColor(LINE_NUMBER_COLOR);

            y = 0;
/*
            for (int i = 0; i <= lastVisibleLine; i++) {
                Line line = lines.get(i);

                if (i >= firstVisibleLine) {
                    int lineTop = y - scrollY;
                    String numberStr = String.valueOf(i + 1);  // 1-based line numbers

                    // Right-align: calculate X position
                    int textWidth = getTextWidth(numberStr);
                    int x = gutterWidth - GUTTER_PADDING - textWidth;

                    drawText(x, lineTop, numberStr);
                }

                y += line.height + line.spacingAfter;
            }
*/
        }
    }

    public void setDocument(DsmlGenericDocument document) {
        this.editor.setDocument(document);
    }

    public DsmlEditorBase getEditor() {
        return editor;
    }
}
