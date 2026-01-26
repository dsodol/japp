package com.sodol.japp.dsml;

import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.IFontRefProvider;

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


public class Document extends StructuralBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final DsmlIdGenerator dsmlIdGenerator = new DsmlIdGenerator();
    //protected final DS_Canvas dsCanvas;
    //protected final CharGrid charGrid = new CharGrid();

    protected IFontRef borderTitleFontRef;

    protected IFontRefProvider iFontRefProvider;

    protected IDrawingSurface drawingSurface;

    public Document(IFontRefProvider iFontRefProvider, IDrawingSurface drawingSurface) {
        super(null);
        this.iFontRefProvider = iFontRefProvider;
        this.drawingSurface = drawingSurface;
        this.fontRef = iFontRefProvider.getOrCreateFontRef("Segoe UI", 12);
        this.borderTitleFontRef = iFontRefProvider.getOrCreateFontRef("Segoe UI", 10);
        this.wordWrapEnabled = false;
    }

    public void init() {
        new TextRun(new SoftPar(new HardPar(this)));
    }

    public void parseHtml(String html) {
        org.jsoup.nodes.Document doc = Jsoup.parse(html);
        Element body = doc.body();

        for (Element child : body.children()) {
            parseBlockElement(child, fontRef);
        }
    }

    protected void parseBlockElement(Element el, IFontRef fontData) {
        switch (el.tagName()) {
            case "p" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                HardPar hardPar = new HardPar(this);
                hardPar.parse(el, fontRef);
            }
            default -> {
                // Unknown block element - create HardPar with single SoftPar, flatten text
                String text = el.text();
                if (!text.isEmpty()) {
                    HardPar hardPar = new HardPar(this);
                    SoftPar softPar = new SoftPar(hardPar);
                    TextRun textRun = new TextRun(softPar);
                    textRun.setFontRef(iFontRefProvider.getOrCreateFontRef(fontData));
                    textRun.append(text);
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
    public CharGrid.Line getPreviousCharGridLine(TextBlock targetChild) {
        if (targetChild==children.get(0)) {
            return null;
        }
        return super.getPreviousCharGridLine(targetChild);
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
        return this.borderTitleFontRef.getHeight() + 4;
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

    @Override
    public RenderContext calcDimensions(RenderContext rc) {

        try {
            rc = new RenderContext();
            rc.width = getDocument().getDrawingSurface().getPhysicalWidth();
            rc.height = getDocument().getDrawingSurface().getPhysicalHeight();
            rc.y = 0;

            rc.charGrid = new CharGrid();

            super.calcDimensions(rc);

            return rc;
        } catch (Exception e) {
            log.error("Cannot calc dimensions", e);
        }

        return null;
    }

    public void renderWithScroll(int scrollY, int viewportHeight) {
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
            if (y + h > scrollY) {
                startIndex = i;
                break;
            }
            y += h;
        }

        // Create render context
        RenderContext rc = new RenderContext();
        rc.width = getDocument().getDrawingSurface().getPhysicalWidth();
        rc.height = viewportHeight;

        // Draw Document's border and apply margins
        if (showBorder) {
            rc.y = -scrollY;
            drawBlockBorder(rc);
            rc.pushLeft(getBorderLineThickness() + getLeftBorderMargin());
            rc.pushRight(getBorderLineThickness() + getRightBorderMargin());
        }

        // Set y for first visible child
        rc.y = y - scrollY;

        // Render from first visible block, stop when below viewport
        for (int i = startIndex; i < childList.size(); i++) {
            childList.get(i).render(rc);
            if (rc.y > viewportHeight) {
                break;
            }
        }

        if (showBorder) {
            rc.leftIndent.pop();
            rc.rightIndent.pop();
        }
    }

    public IFontRef getBorderTitleFontRef() {
        return borderTitleFontRef;
    }

    public IDrawingSurface getDrawingSurface() {
        return drawingSurface;
    }

    public IFontRefProvider getiFontRefProvider() {
        return iFontRefProvider;
    }
}
