package com.sodol.japp.dsml;

import com.sodol.japp.ui.DS_Canvas;
import org.eclipse.swt.graphics.FontData;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/*

    DSML (DS Markup Language) document designed to be used in DS ML editor.
    Since it's pirpose is to serve as model for the editor, the data and
    presentation are closely coupled by design.

 */


public class Document extends StructuralBlock {

    protected final DsmlIdGenerator dsmlIdGenerator = new DsmlIdGenerator();
    protected final DS_Canvas dsCanvas;
    protected final CharGrid charGrid = new CharGrid();

    protected DS_Canvas.FontRef borderTitleFontRef;

    public Document(DS_Canvas dsCanvas) {
        super(null);
        this.dsCanvas = dsCanvas;
        this.fontRef = dsCanvas.registerFont(new FontData("Segoe UI", 12, 0));
        this.borderTitleFontRef = dsCanvas.registerFont(new FontData("Segoe UI", 10, 0));
    }

    public void init() {
        new TextRun(new SoftPar(new HardPar(this)));
    }

    public void parseHtml(String html) {
        org.jsoup.nodes.Document doc = Jsoup.parse(html);
        Element body = doc.body();
        FontData baseFontData = fontRef.getFont().getFontData()[0];

        for (Element child : body.children()) {
            if (child.tagName().equals("p")) {
                HtmlWhitespaceNormalizer.normalizeBlock(child);
                HardPar hardPar = new HardPar(this);
                hardPar.parse(child, baseFontData);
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

    public void saveToFile(Path path) throws IOException {
        Files.writeString(path, toHtml());
    }

    public void saveToFile(Path path, int indentSize) throws IOException {
        Files.writeString(path, toHtml(indentSize));
    }

    @Override
    public DS_Canvas getDsCanvas() {
        return dsCanvas;
    }

    @Override
    public CharGrid getCharGrid() {
        return charGrid;
    }

    @Override
    public CharGrid.CharGridLine getPreviousCharGridLine(TextBlock targetChild) {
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
        return this.borderTitleFontRef.getMetrics().height() + 4;
    }

    @Override
    public RenderContext calcDimensions(RenderContext rc) {

        rc = new RenderContext();
        rc.width = getDsCanvas().getPhysicalWidth();
        rc.height = getDsCanvas().getPhysicalWidth();
        rc.y = 0;
        rc.currentLeftIndent = 0;

        super.calcDimensions(rc);

        return rc;
    }

}
