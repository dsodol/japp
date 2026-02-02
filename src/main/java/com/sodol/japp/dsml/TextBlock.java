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

    // the border is functional and not just for debugging.
    protected boolean showBorder = true;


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
            if (parent instanceof StructuralBlock structuralBlock && this instanceof BlockWithOwnHeight blockWithOwnHeight) {
                structuralBlock.add(blockWithOwnHeight);
            }
            document = parent.getDocument();
            pullParentTextStyle();
        } else {
            document = (Document) this;
        }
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
/*
        generateHtmlOpenTag(sb, depth, indentSize);
        generateHtmlBody(sb, depth, indentSize);
        generateHtmlCloseTag(sb, depth, indentSize);
*/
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
/*
    protected void generateHtmlBody(StringBuilder sb, int depth, int indentSize) {
        for (TextBlock child : children) {
            child.toHtml(sb, depth + 1, indentSize);
        }
    }
*/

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


    public String getId() {
        return id;
    }

    public TextBlock getParent() {
        return parent;
    }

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

    public void moveCaretDown(TextBlock requestingChild, int targetX) {
    }

    public void moveCaretUp(TextBlock requestingChild, int targetX) {
    }

    public void processMouseInput(MouseInputData inputData) {

    }

    public TextBlockFromScreenPoint pointToCharBox(int docX, int docY) {
        return null;
    }

    public TextBlock onFocusReceived() {
        return null;
    }

    public void pullParentTextStyleForced() {
        lastParentTextStyle = null;
        pullParentTextStyle();
    }

    public boolean pullParentTextStyle() {
        if (parent.textStyle == this.lastParentTextStyle) {
            return false;
        }

        textStyle = cascadingTextStyle.buildFromParent(parent.textStyle);
        fontRef = getDocument().getDrawingSurface().getOrCreateFontRef(textStyle.fontStyle());

        lastParentTextStyle = parent.textStyle;

        return true;
    }

    public CascadingTextStyle getCascadingTextStyle() {
        return cascadingTextStyle;
    }

    public void setCascadingTextStyle(CascadingTextStyle cascadingTextStyle) {
        this.cascadingTextStyle = cascadingTextStyle;
        pullParentTextStyleForced();
    }

    public boolean isShowBorder() {
        return showBorder;
    }

    public void setShowBorder(boolean showBorder) {
        this.showBorder = showBorder;
    }

    protected TextBlock onFocusReceived(int targetX) {
        return null;
    }

    protected TextBlock onFocusReceivedFromDown(int targetX) {
        return null;
    }

}
