package com.sodol.japp.dsml;

import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

import com.sodol.japp.ui.LogicalFontData;
import com.vladsch.flexmark.ast.*;
import com.vladsch.flexmark.ext.footnotes.FootnoteExtension;
import com.sodol.japp.dsml.flexmark.HighlightExtension;
import com.vladsch.flexmark.ext.autolink.AutolinkExtension;
import com.vladsch.flexmark.ext.attributes.AttributesExtension;
import com.vladsch.flexmark.ext.definition.DefinitionExtension;
import com.vladsch.flexmark.ext.definition.DefinitionList;
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughSubscriptExtension;
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListExtension;
import com.vladsch.flexmark.ext.superscript.SuperscriptExtension;
import com.vladsch.flexmark.ext.tables.TableBlock;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Node;
import org.eclipse.swt.widgets.Event;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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

        this.setLogicalFontData(new LogicalFontData("Segoe UI", 12));

        this.borderTitleFontRef = drawingSurface.getOrCreateFontRef("Segoe UI", 10);
        this.wordWrapEnabled = false;
    }

    public void init() {
        new TextRun(new SoftPar(new HardPar(this)));
    }

    public void parseHtml(String html) {
        org.jsoup.nodes.Document doc = Jsoup.parse(html);
        Element body = doc.body();

        for (Element child : body.children()) {
            parseBlockElement(child, logicalFontData);
        }
    }

    protected void parseBlockElement(Element el, LogicalFontData fontData) {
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
        Parser parser = Parser.builder()
                .extensions(List.of(
                        FootnoteExtension.create(),
                        TablesExtension.create(),
                        StrikethroughSubscriptExtension.create(),
                        SuperscriptExtension.create(),
                        TaskListExtension.create(),
                        DefinitionExtension.create(),
                        AutolinkExtension.create(),
                        AttributesExtension.create(),
                        HighlightExtension.create()
                ))
                .build();
        com.vladsch.flexmark.util.ast.Document doc = parser.parse(markdown);

        //log.info(doc.getChars().unescape());

        ParsingContext ctx = new ParsingContext(logicalFontData);
        for (Node child = doc.getFirstChild(); child != null; child = child.getNext()) {
            parseMarkdownBlock(child, ctx);
        }
    }

    protected void parseMarkdownBlock(Node node, ParsingContext ctx) {
        if (node instanceof Paragraph) {
            HardPar hardPar = new HardPar(this);
            hardPar.parseMarkdown(node, ctx);
        } else if (node instanceof com.vladsch.flexmark.ast.Heading h) {
            Heading heading = new Heading(this, h.getLevel());
            heading.parseMarkdown(node, ctx);
        } else if (node instanceof BlockQuote) {
            Blockquote blockquote = new Blockquote(this);
            blockquote.parseMarkdown(node, ctx);
        } else if (node instanceof BulletList) {
            BulletedList list = new BulletedList(this);
            list.parseMarkdown(node, ctx);
        } else if (node instanceof OrderedList) {
            NumberedList list = new NumberedList(this);
            list.parseMarkdown(node, ctx);
        } else if (node instanceof FencedCodeBlock) {
            CodeBlock codeBlock = new CodeBlock(this);
            codeBlock.parseMarkdown(node, ctx);
        } else if (node instanceof IndentedCodeBlock) {
            CodeBlock codeBlock = new CodeBlock(this);
            codeBlock.parseMarkdown(node, ctx);
        } else if (node instanceof com.vladsch.flexmark.ext.footnotes.FootnoteBlock fb) {
            FootnoteDefinition def = new FootnoteDefinition(this, fb);
            def.parseMarkdown(node, ctx);
        } else if (node instanceof TableBlock) {
            Table table = new Table(this);
            table.parseMarkdown(node, ctx);
        } else if (node instanceof DefinitionList) {
            DefinitionListBlock defList = new DefinitionListBlock(this);
            defList.parseMarkdown(node, ctx);
        } else if (node instanceof ThematicBreak) {
            new HorizontalRule(this);
        } else if (node instanceof Reference) {
            // Link reference definition — metadata, no visible output
        } else {
            String text = extractPlainText(node);
            if (!text.isEmpty()) {
                HardPar.createWithText(this, text, ctx.getFontData());
            }
        }
    }

    public void loadFromMarkdownFile(Path path) throws IOException {
        String markdown = Files.readString(path);
        parseMarkdown(markdown);
    }

/*
    @Override
    public DS_Canvas getDsCanvas() {
        return dsCanvas;
    }
*/

/*
    @Override
    public CharGrid getCharGrid() {
        return charGrid;
    }
*/

    @Override
    public CharGridLine getPreviousCharGridLine(TextBlock targetChild) {
        if (targetChild == children.get(0)) {
            return null;
        }
        return super.getPreviousCharGridLine(targetChild);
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

    public void setShowBordersRecursive(boolean show) {
        setShowBordersRecursive(this, show);
    }

    private void setShowBordersRecursive(TextBlock block, boolean show) {
        if (block instanceof StructuralBlock sb) {
            sb.showBorder = show;
        }
        for (TextBlock child : block.getChildren()) {
            setShowBordersRecursive(child, show);
        }
    }

    public RenderContext calcDimensions() {

        int w = getDocument().getDrawingSurface().getPhysicalWidth();
        int h = getDocument().getDrawingSurface().getPhysicalHeight();
        if (w == 0 || h == 0) {
            return null;
        }

        rc = new RenderContext();
        rc.width = w;
        rc.height = h;
        rc.y = 0;

        //rc.charGrid = new CharGrid();

        try {
            long start = System.nanoTime();
            calcMinWidth(rc);
            totalCalcMinWidthNanos += System.nanoTime() - start;
            calcMinWidthCount++;

            if (rc.width < minWidth) {
                rc.width = minWidth;
            }

            start = System.nanoTime();
            doCalcDimensions(rc);
            totalDoCalcDimensionsNanos += System.nanoTime() - start;
            doCalcDimensionsCount++;
        } catch (Exception e) {
            log.error("Cannot calc dimensions", e);
        }

        return rc;
    }

    public void render() {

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
            List<TextBlock> childList = getChildren();

            for (int i = 0; i < childList.size(); i++) {
                int h = childList.get(i).getHeight();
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
                drawBlockBorder(rc);
                rc.pushLeft(getBorderLineThickness() + getLeftBorderMargin());
                rc.pushRight(getBorderLineThickness() + getRightBorderMargin());
            }

            // Set y for first visible child
            rc.y = y - drawingSurface.getScrollY();

            // Render from first visible block, stop when below viewport
            for (int i = startIndex; i < childList.size(); i++) {
                childList.get(i).render(rc);
                if (rc.y > drawingSurface.getPhysicalHeight()) {
                    break;
                }
            }

            if (showBorder) {
                rc.leftIndent.pop();
                rc.rightIndent.pop();
            }
        } catch (Exception e) {
            log.error("Cannot render", e);
        } finally {
            totalRenderNanos += System.nanoTime() - start;
            renderCount++;
        }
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
}
