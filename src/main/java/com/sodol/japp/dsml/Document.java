package com.sodol.japp.dsml;

import com.sodol.japp.dsml.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.dsml.cascading_text_style.TextStyle;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

import com.sodol.japp.ui.FontStyle;
import com.sodol.japp.dsml.md_parser_old_do_not_use.MD_Parser;
import org.eclipse.swt.widgets.Event;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

/*

    DSML (DS Markup Language) document designed to be used in DS ML editor.
    Since it's pirpose is to serve as model for the editor, the data and
    presentation are closely coupled by design.

 */


public class Document extends StructuredSemanticBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final DsmlIdGenerator dsmlIdGenerator = new DsmlIdGenerator();
    //protected final DS_Canvas dsCanvas;
    //protected final CharGrid charGrid = new CharGrid();

    protected IFontRef borderTitleFontRef;

    protected IDrawingSurface drawingSurface;

    protected boolean highlightMousePosition;
    protected boolean showEols;


    protected TextRun.CharBox selectionStart;
    protected TextRun.CharBox selectionEnd;

    /**
     * Single highlight result — the CharBox under the mouse. Cleared before each processMouseInput traversal.
     */
    protected TextRun.CharBox mouseHitCharBox;

    protected RenderContext rc;

    // if false, do not show the caret
    protected boolean hasFocusInPrinciple;

    /**
     * The SoftPar that currently has the caret. Set by onFocusReceived propagation.
     */
    protected SoftPar focusedSoftPar;

    /**
     * Caret blink state — toggled by the editor's blink timer.
     */
    protected boolean caretVisible = true;

    /**
     * Caret line thickness in pixels.
     */
    protected int caretThickness = 3;

    // Performance tracking
    private long totalCalcMinWidthNanos;
    private int calcMinWidthCount;
    private long totalDoCalcDimensionsNanos;
    private int doCalcDimensionsCount;
    private long totalRenderNanos;
    private int renderCount;

    public void highlightMouseCharBox(TextRun.CharBox charBox) {
        TextRun textRun = charBox.getTextRun();
        SoftPar softPar = (SoftPar) textRun.parent;
        softPar.highlightMouseCharBox(charBox);
    }

    public record DocumentPerfStats(
            long calcMinWidthNanos, int calcMinWidthCount,
            long doCalcDimensionsNanos, int doCalcDimensionsCount,
            long renderNanos, int renderCount
    ) {
        public double calcMinWidthAvgMs() {
            return calcMinWidthCount > 0 ? (calcMinWidthNanos / 1_000_000.0) / calcMinWidthCount : 0;
        }

        public double doCalcDimensionsAvgMs() {
            return doCalcDimensionsCount > 0 ? (doCalcDimensionsNanos / 1_000_000.0) / doCalcDimensionsCount : 0;
        }

        public double renderAvgMs() {
            return renderCount > 0 ? (renderNanos / 1_000_000.0) / renderCount : 0;
        }
    }

    public Document(IDrawingSurface drawingSurface) {
        super(null);
        this.drawingSurface = drawingSurface;

        this.textStyle = new TextStyle();

        this.borderTitleFontRef = drawingSurface.getOrCreateFontRef("Segoe UI", 10);
        this.wordWrapEnabled = false;

        this.cascadingTextStyle = new CascadingTextStyle();
        pullParentTextStyle();
    }

    public void init() {
        new TextRun(new SoftPar(new HardPar(this)));
    }

    public void parseHtml(String html) {
/*
        org.jsoup.nodes.Document doc = Jsoup.parse(html);
        Element body = doc.body();

        for (Element child : body.children()) {
            parseBlockElement(child, fontStyle);
        }
*/
    }

    protected void parseBlockElement(Element el, FontStyle fontData) {
        switch (el.tagName()) {
            case "p" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                HardPar hardPar = new HardPar(this);
                hardPar.parse(el, fontData);
            }
            case "blockquote" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                var block = new Blockquote(this);
                block.parse(el, fontData);
            }
            case "h1" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                Heading heading = new Heading(this);
                heading.parse(el, fontData);
            }
            case "ul" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                BulletedList unorderedList = new BulletedList(this);
                unorderedList.parse(el, fontData);
            }
            default -> {
                String text = el.text();
                if (!text.isEmpty()) {
                    HardPar.createWithText(this, text, fontData);
                }
            }
        }
    }

    @Override
    public String generateId() {
        return dsmlIdGenerator.generate();
    }

    @Override
    public Document getDocument() {
        return this;
    }

    public String toHtml() {
        return toHtml(1);  // default indent = 1 space
    }

    public String toHtml(int indentSize) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<!DOCTYPE html PUBLIC \"-//W3C//DTD XHTML 1.0 Strict//EN\" ");
        sb.append("\"http://www.w3.org/TR/xhtml1/DTD/xhtml1-strict.dtd\">\n");
        sb.append("<html xmlns=\"http://www.w3.org/1999/xhtml\">\n");
        sb.append("<head><title>Document</title></head>\n");
        sb.append("<body>\n");
        for (TextBlock child : getChildren()) {
            child.toHtml(sb, 1, indentSize);
        }
        sb.append("</body>\n</html>");
        return sb.toString();
    }

    public void loadFromFile(Path path) throws IOException {
        String html = Files.readString(path);
        parseHtml(html);
    }

    public void saveToFile(Path path) throws IOException {
        Files.writeString(path, toHtml());
    }

    public void saveToFile(Path path, int indentSize) throws IOException {
        Files.writeString(path, toHtml(indentSize));
    }

    public void parseMarkdown(String markdown) {
        MD_Parser.parse(markdown, this);
    }

    public void loadFromMarkdownFile(Path path) throws IOException {
        MD_Parser.parseFile(path, this);
    }

    @Override
    public void processMouseInput(MouseInputData inputData) {
        mouseHitCharBox = null;
        super.processMouseInput(inputData);
    }

    @Override
    public TextBlock onFocusReceived() {
        TextBlock focused = super.onFocusReceived();
        if (focused instanceof SoftPar sp) {
            focusedSoftPar = sp;
        }
        return focused;
    }

    public boolean handleKeyEvent(Event event) {
        if (focusedSoftPar != null) {
            return focusedSoftPar.handleKeyEvent(event);
        }
        return false;
    }

    public SoftPar getFocusedSoftPar() {
        return focusedSoftPar;
    }

    public int getBorderLineThickness() {
        return 1;
    }

    public int getLeftBorderMargin() {
        return 30;
    }

    public int getRightBorderMargin() {
        return 30;
    }

    public int getBottomBorderMargin() {
        return 2;
    }

    public int getBorderTitleHeight() {
        return this.borderTitleFontRef.getCellHeight() + 4;
    }


    public RenderContext calcDimensions() {

        int availableWidth = drawingSurface.getPhysicalWidth();
        int h = drawingSurface.getPhysicalHeight();

/*
        rc = new RenderContext();
        rc.width = w;
        rc.height = h;
        rc.y = 0;
*/

        //rc.charGrid = new CharGrid();

        try {
            long start = System.nanoTime();

            calcMinWidth();

            totalCalcMinWidthNanos += System.nanoTime() - start;
            calcMinWidthCount++;

            if (availableWidth < minWidth) {
                availableWidth = minWidth;
            }

/*
            if (rc.width < minWidth) {
                rc.width = minWidth;
            }
*/

            start = System.nanoTime();

            outerArea.left = 0;
            outerArea.setWidth(availableWidth);
            outerArea.top = 0;

            doCalcDimensions();

            totalDoCalcDimensionsNanos += System.nanoTime() - start;
            doCalcDimensionsCount++;
        } catch (Exception e) {
            log.error("Cannot calc dimensions", e);
        }

        return rc;
    }

    public boolean render() {

        super.render();

        if (caretVisible && focusedSoftPar != null) {
            focusedSoftPar.drawCaret(rc);
        }

        return true;
/*
        if (rc == null) {
            return;
        }

        long start = System.nanoTime();
        try {
            rc.x = -drawingSurface.getScrollX();

            // Account for Document's border at top
            int docBorderHeight = 0;
            if (showBorder) {
                docBorderHeight = getBorderLineThickness() + getBorderTitleHeight();
            }

            // Find first visible block (accounting for document border)
            int y = docBorderHeight;
            int startIndex = 0;
            List<BlockWithOwnHeight> childList = getChildren();

            for (int i = 0; i < childList.size(); i++) {
                int h = childList.get(i).outerArea.getHeight();
                if (y + h > drawingSurface.getScrollY()) {
                    startIndex = i;
                    break;
                }
                y += h;
            }

            // Create render context
            //RenderContext rc = new RenderContext();
            //rc.width = getDocument().getDrawingSurface().getPhysicalWidth();
            //rc.height = drawingSurface.getPhysicalHeight();

            // Draw Document's border and apply margins
            if (showBorder) {
                rc.y = -drawingSurface.getScrollY();
                drawBlockBorder();
                rc.pushLeft(getBorderLineThickness() + getLeftBorderMargin());
                rc.pushRight(getBorderLineThickness() + getRightBorderMargin());
            }

            // Set y for first visible child
            rc.y = y - drawingSurface.getScrollY();

            // Render from first visible block, stop when below viewport
            for (int i = startIndex; i < childList.size(); i++) {
                childList.get(i).render();
                if (rc.y > drawingSurface.getPhysicalHeight()) {
                    break;
                }
            }

            if (showBorder) {
                rc.leftIndent.pop();
                rc.rightIndent.pop();
            }

            if (caretVisible) {
                rc.y = y - drawingSurface.getScrollY();
                //focusedSoftPar.drawCaret(rc);
            }

        } catch (Exception e) {
            log.error("Cannot render", e);
        } finally {
            totalRenderNanos += System.nanoTime() - start;
            renderCount++;
        }
*/
    }

    public IFontRef getBorderTitleFontRef() {
        return borderTitleFontRef;
    }

    public IDrawingSurface getDrawingSurface() {
        return drawingSurface;
    }

    /**
     * Get accumulated performance stats and reset counters.
     */
    public DocumentPerfStats getPerfStats() {
        DocumentPerfStats stats = new DocumentPerfStats(
                totalCalcMinWidthNanos, calcMinWidthCount,
                totalDoCalcDimensionsNanos, doCalcDimensionsCount,
                totalRenderNanos, renderCount
        );
        totalCalcMinWidthNanos = 0;
        calcMinWidthCount = 0;
        totalDoCalcDimensionsNanos = 0;
        doCalcDimensionsCount = 0;
        totalRenderNanos = 0;
        renderCount = 0;
        return stats;
    }

    @Override
    public boolean pullParentTextStyle() {
        TextStyle newTextStyle = cascadingTextStyle.buildTextStyle();
        if (textStyle == null || !textStyle.equals(newTextStyle)) {
            textStyle = cascadingTextStyle.buildTextStyle();
            fontRef = getDrawingSurface().getOrCreateFontRef(textStyle.fontStyle());
            return true;
        }
        return false;
    }

    public TextBlockFromDocumentPoint screenPointToCharBox(int screenPointX, int screenPointY) {
        int docX = screenPointX + drawingSurface.getScrollX();
        int docY = screenPointY + drawingSurface.getScrollY();
        return pointToCharBox(docX, docY);
    }

    @Override
    public TextBlockFromDocumentPoint pointToCharBox(int docX, int docY) {
        return super.pointToCharBox(docX, docY);
    }

    public void moveCaretToNearestCharBox(int docX, int docY) {
        TextBlockFromDocumentPoint hit = pointToNearestCharBox(docX, docY);
        if (hit != null && hit.charBox() != null) {
            SoftPar targetSp = (SoftPar) hit.textBlock();
            targetSp.caretBox = hit.charBox();
            document.focusedSoftPar = targetSp;
        }
    }


    public TextBlockFromDocumentPoint pointToNearestCharBox(int docX, int docY) {
        TextBlockFromDocumentPoint tb = pointToCharBox(docX, docY);
        if (tb == null) {
            return null;
        }
        if (tb.textBlock() == null) {
            return null;
        }

        if (tb.charBox() != null) {
            return tb;
        }

        TextBlock newFocusedTextBlock = tb.textBlock().onFocusReceived(docX);

        if (newFocusedTextBlock == null) {
            return null;
        }

        if (newFocusedTextBlock instanceof SoftPar softPar) {
            return new TextBlockFromDocumentPoint(softPar, softPar.caretBox);
        }

        return new TextBlockFromDocumentPoint(newFocusedTextBlock, null);
    }

    public ArrayList<TextBlock> getAncestorChain(TextBlock a) {
        ArrayList<TextBlock> parentChain = new ArrayList<>();
        TextBlock parent = a.parent;
        while (parent != document) {
            parentChain.add(parent);
            parent = parent.parent;
        }
        return parentChain;
    }

    public BlockWithOwnHeight findCommonAncestor(TextBlock a, TextBlock b) {

        ArrayList<TextBlock> chainA = getAncestorChain(a);
        ArrayList<TextBlock> chainB = getAncestorChain(b);

        int i = chainA.size() - 1;
        int j = chainB.size() - 1;

        BlockWithOwnHeight commonAncestor = this;
        while (i >= 0 && j >= 0 && chainA.get(i) == chainB.get(j)) {
            commonAncestor = (BlockWithOwnHeight) chainA.get(i);
            i--;
            j--;
        }
        return commonAncestor;
    }
}
