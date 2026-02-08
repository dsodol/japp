package com.sodol.japp.dsml;

import com.sodol.japp.dsml.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.dsml.cascading_text_style.TextStyle;
import com.sodol.japp.ui.IFontRef;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.Map;
import java.util.TreeMap;

public class TextBlock {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final String id;

    protected final TextBlock parent;

    AncestorChain ancestorChain;

    //protected FontStyle fontStyle;

    protected TextStyle lastParentTextStyle;

    protected TextStyle textStyle;

    protected CascadingTextStyle cascadingTextStyle = CascadingTextStyle.EMPTY;

    protected IFontRef fontRef;

    protected int minWidth;

    //protected int width;

    protected Boolean wordWrapEnabled = true;

    protected final Document document;

    // the border is functional and not just for debugging.
    protected boolean showBorder = true;


    public TextBlock(TextBlock parent) {
        this(parent, parent == null ? "__document" : parent.generateId());
    }

    public TextBlock(TextBlock parent, boolean autoAdd) {
        this(parent, parent == null ? "__document" : parent.generateId(), autoAdd);
    }

    public TextBlock(TextBlock parent, String id) {
        this(parent, id, true);
    }

    public TextBlock(TextBlock parent, String id, boolean autoAdd) {
        this.parent = parent;

        this.id = id;
        if (parent != null) {

            ancestorChain = buildAncestorChain();

            if (autoAdd && parent instanceof StructuralBlock structuralBlock && this instanceof BlockWithOwnHeight blockWithOwnHeight) {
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
/*
        for (TextBlock child : children) {
            child.toHtml(sb, depth + 1, indentSize);
        }
*/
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


    public String getId() {
        return id;
    }

    public TextBlock getParent() {
        return parent;
    }

    public boolean render() {
        return false;
    }

    protected void calcMinWidth() {
        pullParentTextStyle();
    }

    public void doCalcDimensions() {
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

    // the point is in document space
    public TextBlockFromDocumentPoint pointToCharBox(int docX, int docY) {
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

        if (parent == null) {
            TextStyle newTextStyle = cascadingTextStyle.buildTextStyle();
            if (textStyle == null || !textStyle.equals(newTextStyle)) {
                textStyle = cascadingTextStyle.buildTextStyle();
                fontRef = document.getDrawingSurface().getOrCreateFontRef(textStyle.fontStyle());
            }
            return true;
        }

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

    // ── Plain text extraction ───────────────────────────────────────

    public void getPlainText(StringBuilder sb) {
        // base: no text
    }

    public void getSelectionPlainText(StringBuilder sb) {
        // base: no text
    }

    protected boolean onMouseRightClick(MouseInputData mid, Menu menu) {
        return false;
    }

    public AncestorChain buildAncestorChain() {
        AncestorChain chain = new AncestorChain();
        for (TextBlock b = this; b != null; b = b.parent) {
            AncestorChainItem item = new AncestorChainItem(b);
            if (chain.first != null) {
                chain.insertBefore(chain.first, item);
            } else {
                chain.append(item);
            }
        }
        return chain;
    }

    public AncestorChain getAncestorChain() {
        return ancestorChain;
    }

    public boolean isAncestorOf(TextBlock descendant) {
        return descendant.getAncestorChain().contains(this);
    }

    public boolean handleKeyEvent(AncestorChainItem ancestorChainItem, Event event) {
        AncestorChainItem next = ancestorChainItem.getNext();
        if (next == null) {
            return false;
        }
        TextBlock nextTextBlock = next.block;
        return nextTextBlock.handleKeyEvent(next, event);
    }

    public TextStyle getTextStyle() {
        return textStyle;
    }

    /**
     * Checks structural integrity of this block and its descendants.
     * Returns true if OK, false if any problems found. Logs errors.
     */
    public boolean checkIntegrity(VerificationContext ctx) {
        return true;
    }
}
