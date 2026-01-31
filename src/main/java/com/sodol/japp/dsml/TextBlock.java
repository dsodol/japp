package com.sodol.japp.dsml;

import com.sodol.japp.dsml.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.dsml.cascading_text_style.TextStyle;
import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.FontStyle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class TextBlock {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final List<TextBlock> children = new ArrayList<>();

    protected final String id;

    protected final TextBlock parent;

    //protected FontStyle fontStyle;

    protected TextStyle lastParentTextStyle;

    protected TextStyle textStyle;

    protected CascadingTextStyle cascadingTextStyle = CascadingTextStyle.EMPTY;

    protected IFontRef fontRef;

    protected int minWidth;

    protected int width;
    protected int height;

    protected Boolean wordWrapEnabled;

    protected final Document document;

    public TextBlock(TextBlock parent) {
        this(parent, parent == null ? "__document" : parent.generateId());
    }

    public TextBlock(TextBlock parent, String id) {
        this.parent = parent;
/*
        if (id==null) {
            id = "__document";
        }
*/
        this.id = id;
        if (parent != null) {
            parent.add(this);
            document = parent.getDocument();
            pullParentTextStyle();
        } else {
            document = (Document) this;
        }
    }

    public List<TextBlock> getChildren() {
        return children;
    }

    protected TextBlock add(TextBlock child) {
        children.add(child);
        return child;
    }

    public Document getDocument() {
        return document;
    }

    public String generateId() {
        return getDocument().generateId();
    }

    public int getHeight() {
        return height;
    }

    public Map<String, String> getAttributes() {
        Map<String, String> result = new TreeMap<>();
        result.put("id", id);
        result.put("data-class", this.getClass().getSimpleName());
        return result;
    }

    /**
     * Returns the HTML tag name for this block.
     * Subclasses override to return their specific tag.
     */
    protected String getHtmlTag() {
        return "div";
    }

    /**
     * Renders this block and its children to HTML.
     *
     * @param sb         StringBuilder to append to
     * @param depth      current nesting depth (for indentation)
     * @param indentSize number of spaces per indent level
     */
    protected void toHtml(StringBuilder sb, int depth, int indentSize) {
        generateHtmlOpenTag(sb, depth, indentSize);
        generateHtmlBody(sb, depth, indentSize);
        generateHtmlCloseTag(sb, depth, indentSize);
    }

    /**
     * Generates opening tag with attributes.
     */
    protected void generateHtmlOpenTag(StringBuilder sb, int depth, int indentSize) {
        String tag = getHtmlTag();
        String indent = " ".repeat(depth * indentSize);

        sb.append(indent).append("<").append(tag);
        for (var entry : getAttributes().entrySet()) {
            sb.append(" ").append(entry.getKey()).append("=\"")
                    .append(escapeHtml(entry.getValue())).append("\"");
        }
        sb.append(">\n");
    }

    /**
     * Generates body content. Default: renders children.
     * Subclasses override for custom content (e.g., Span outputs text).
     */
    protected void generateHtmlBody(StringBuilder sb, int depth, int indentSize) {
        for (TextBlock child : children) {
            child.toHtml(sb, depth + 1, indentSize);
        }
    }

    /**
     * Generates closing tag.
     */
    protected void generateHtmlCloseTag(StringBuilder sb, int depth, int indentSize) {
        String tag = getHtmlTag();
        String indent = " ".repeat(depth * indentSize);
        sb.append(indent).append("</").append(tag).append(">\n");
    }

    /**
     * Convenience overload with default indent = 1 space.
     */
    protected void toHtml(StringBuilder sb, int depth) {
        toHtml(sb, depth, 1);
    }

    /**
     * Escapes special HTML characters.
     */
    protected static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    public TextRun getFirstTextRun() {
        for (TextBlock child : children) {
            TextRun textRun = child.getFirstTextRun();
            if (textRun != null) {
                return textRun;
            }
        }
        return null;
    }

/*
    public DS_Canvas getDsCanvas() {
        return getDocument().getDsCanvas();
    }
*/

/*
    public FontStyle getLogicalFontData() {
        if (fontStyle != null) {
            return fontStyle;
        }
        return parent.getLogicalFontData();
    }

    public void setLogicalFontData(FontStyle fontStyle) {
        this.fontStyle = fontStyle;
        this.fontRef = document.getDrawingSurface().getOrCreateFontRef(fontStyle);
    }
*/

    public void renderCharGrid() {

    }

/*
    public CharGrid getCharGrid() {
        return getDocument().getCharGrid();
    }
*/

    public CharGridLine getPreviousCharGridLine(TextBlock targetChild) {
        if (targetChild == children.get(0)) {
            return parent.getPreviousCharGridLine(this);
        }
        for (int i = 1; i < children.size(); i++) {
            TextBlock child = children.get(i);
            if (child == targetChild) {
                return children.get(i - 1).getLastCharGridLine();
            }
        }
        throw new RuntimeException();
    }

    protected CharGridLine getLastCharGridLine() {
        return null;
    }

    public String getId() {
        return id;
    }

    public TextBlock getParent() {
        return parent;
    }

/*
    protected void calcMinDimensions() {
        minWidth = 0;
        minHeight = 0;
        minChildWidth = 0;
        for (TextBlock child:children) {
            child.calcMinDimensions();
            int w = child.minWidth;
            if (w>minChildWidth) {
                minChildWidth = w;
            }
            int h = child.minHeight;
            minHeight += child.minHeight;
        }
        minWidth = minChildWidth;
    }
*/


    void render(RenderContext rc) {

    }

    public int getWidth() {
        return width;
    }

    protected void calcMinWidth(RenderContext rc) {
        pullParentTextStyle();
    }

    public RenderContext doCalcDimensions(RenderContext rc) {
        return rc;
    }

    public boolean getWordWrapEnabled() {
        if (wordWrapEnabled == null) {
            return parent.getWordWrapEnabled();
        }
        return wordWrapEnabled;
    }

    public void setWordWrapEnabled(Boolean wordWrapEnabled) {
        this.wordWrapEnabled = wordWrapEnabled;
    }

    public IFontRef getFontRef() {
        if (fontRef == null) {
            return parent.getFontRef();
        }
        return fontRef;
    }

    public SoftPar getFirstSoftPar() {
        if (this instanceof SoftPar sp) return sp;
        for (TextBlock child : children) {
            SoftPar sp = child.getFirstSoftPar();
            if (sp != null) return sp;
        }
        return null;
    }

    public SoftPar getLastSoftPar() {
        if (this instanceof SoftPar sp) return sp;
        for (int i = children.size() - 1; i >= 0; i--) {
            SoftPar sp = children.get(i).getLastSoftPar();
            if (sp != null) return sp;
        }
        return null;
    }

    public void moveCaretDown(TextBlock requestingChild, int targetX) {
        int index = children.indexOf(requestingChild);
        for (int i = index + 1; i < children.size(); i++) {
            SoftPar sp = children.get(i).getFirstSoftPar();
            if (sp != null) {
                document.focusedSoftPar = sp;
                sp.acceptFocusAtFirstLine(targetX);
                return;
            }
        }
        if (parent != null) {
            parent.moveCaretDown(this, targetX);
        }
    }

    public void moveCaretUp(TextBlock requestingChild, int targetX) {
        int index = children.indexOf(requestingChild);
        for (int i = index - 1; i >= 0; i--) {
            SoftPar sp = children.get(i).getLastSoftPar();
            if (sp != null) {
                document.focusedSoftPar = sp;
                sp.acceptFocusAtLastLine(targetX);
                return;
            }
        }
        if (parent != null) {
            parent.moveCaretUp(this, targetX);
        }
    }

    public void processMouseInput(MouseInputData inputData) {

    }

    public TextBlock onFocusReceived() {
        for (TextBlock child : children) {
            TextBlock focused = child.onFocusReceived();
            if (focused != null) return focused;
        }
        return null;
    }

    public void pullParentTextStyle() {
        if (parent.textStyle == this.lastParentTextStyle) {
            return;
        }

        textStyle = cascadingTextStyle.buildFromParent(parent.textStyle);
        fontRef = getDocument().getDrawingSurface().getOrCreateFontRef(textStyle.fontStyle());

        lastParentTextStyle = parent.textStyle;
    }

    public CascadingTextStyle getCascadingTextStyle() {
        return cascadingTextStyle;
    }

    public void setCascadingTextStyle(CascadingTextStyle cascadingTextStyle) {
        this.cascadingTextStyle = cascadingTextStyle;
    }
}
