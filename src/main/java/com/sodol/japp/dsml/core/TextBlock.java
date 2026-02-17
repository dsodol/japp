package com.sodol.japp.dsml.core;

import com.sodol.japp.dsml.core.cascading_text_style.CTS_BgStyleEnum;
import com.sodol.japp.dsml.core.cascading_text_style.CTS_SubSuperScriptEnum;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingFontStyle;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.dsml.core.cascading_text_style.TextStyle;
import com.sodol.japp.ui.IFontRef;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

public class TextBlock {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final String id;

    protected TextBlock parent;

    //protected FontStyle fontStyle;

    protected TextStyle lastParentTextStyle;

    protected TextStyle textStyle;

    protected CascadingTextStyle cascadingTextStyle = CascadingTextStyle.EMPTY;

    protected IFontRef fontRef;

    public int minWidth;

    //protected int width;

    protected Boolean wordWrapEnabled = true;

    protected final DsmlGenericDocument document;

    // the border is functional and not just for debugging.
    protected boolean showBorder = true;

    protected Map<String, String> dataAttributes;

    public TextBlock(TextBlock parent, String id) {
        this.parent = parent;
        this.id = (id != null) ? id : (parent != null ? parent.generateId() : "__document");
        if (parent != null) {
            document = parent.getDocument();
            showBorder = document.showBorder;
            pullParentTextStyle();
        } else {
            document = (DsmlGenericDocument) this;
        }
    }

    public DsmlGenericDocument getDocument() {
        return document;
    }

    public String generateId() {
        return getDocument().generateId();
    }

    public Map<String, String> getAttributes(ToHtmlContext ctx) {
        Map<String, String> result = new TreeMap<>();
        result.put("id", id);
        result.put("data-class", this.getClass().getSimpleName());

        // Save showBorder state
        if (!showBorder) {
            result.put("data-show-border", "false");
        }

        // Add style attributes from cascadingTextStyle
        if (cascadingTextStyle != CascadingTextStyle.EMPTY) {
            String style = buildStyleAttribute();
            if (!style.isEmpty()) {
                result.put("style", style);
            }

            CTS_BgStyleEnum bgStyle = cascadingTextStyle.getBgStyle();
            if (bgStyle != null && bgStyle != CTS_BgStyleEnum.NONE) {
                result.put("data-bg-style", bgStyle.name().toLowerCase());
            }

            CTS_SubSuperScriptEnum script = cascadingTextStyle.getSubSuperScript();
            if (script != null && script != CTS_SubSuperScriptEnum.NONE) {
                String value = (script == CTS_SubSuperScriptEnum.SUBSCRIPT) ? "sub" : "super";
                result.put("data-script", value);
            }
        }

        return result;
    }

    private String buildStyleAttribute() {
        StringBuilder sb = new StringBuilder();
        CascadingFontStyle fs = cascadingTextStyle.getFontStyle();

        if (Boolean.TRUE.equals(fs.getBold())) {
            sb.append("font-weight: bold; ");
        }
        if (Boolean.TRUE.equals(fs.getItalic())) {
            sb.append("font-style: italic; ");
        }
        if (Boolean.TRUE.equals(fs.getUnderline())) {
            sb.append("text-decoration: underline; ");
        }
        if (Boolean.TRUE.equals(fs.getStrike())) {
            sb.append("text-decoration: line-through; ");
        }
        if (fs.getSize() != null) {
            sb.append("font-size: ").append(fs.getSize()).append("pt; ");
        }
        if (fs.getFontName() != null) {
            sb.append("font-family: '").append(fs.getFontName()).append("'; ");
        }

        Integer color = cascadingTextStyle.getColor();
        if (color != null) {
            int r = color & 0xFF;
            int g = (color >> 8) & 0xFF;
            int b = (color >> 16) & 0xFF;
            sb.append("color: #").append(String.format("%02X%02X%02X", r, g, b)).append("; ");
        }

        // Remove trailing space and semicolon
        if (sb.length() > 0) {
            sb.setLength(sb.length() - 1);
        }

        return sb.toString().trim();
    }

    /**
     * Appends a CSS property to the style attribute in the given map.
     * Creates the style attribute if it doesn't exist.
     */
    protected void appendStyleProperty(Map<String, String> attrs, String css) {
        String existing = attrs.get("style");
        if (existing != null && !existing.isEmpty()) {
            attrs.put("style", existing + " " + css);
        } else {
            attrs.put("style", css);
        }
    }

    /**
     * Returns the HTML tag name for this block.
     * Subclasses override to return their specific tag.
     */
    protected String getHtmlTag() {
        return "div";
    }


    /**
     * Generates opening tag with attributes.
     */
    protected void generateHtmlOpenTag(ToHtmlContext ctx) {
        String tag = getHtmlTag();
        ctx.start("<" + tag);
        for (var entry : getAttributes(ctx).entrySet()) {
            ctx.append(" " + entry.getKey() + "=\"" + escapeHtml(entry.getValue()) + "\"");
        }
        ctx.append(">\n");
    }

    /**
     * Generates body content. Default: renders children.
     * Subclasses override for custom content (e.g., Span outputs text).
     */
    protected void generateHtmlBody(ToHtmlContext ctx) {
    }


    /**
     * Generates closing tag.
     */
    protected void generateHtmlCloseTag(ToHtmlContext ctx) {
        ctx.line("</" + getHtmlTag() + ">");
    }

    /**
     * Convenience overload with default indent = 1 space.
     */
    protected void toHtml(StringBuilder sb, int depth) {
        toHtml(new ToHtmlContext(sb, depth, 1));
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

    public void setParent(TextBlock newParent) {
        if (newParent == null) {
            throw new IllegalArgumentException("newParent cannot be null");
        }
        if (newParent.getDocument() != this.document) {
            throw new IllegalArgumentException("Cannot reparent across documents");
        }

        this.parent = newParent;
        this.lastParentTextStyle = null;
        this.fontRef = null;
        pullParentTextStyle();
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

    protected boolean onMouseRightClick(MouseInputData mid, Menu menu, Runnable changeNotificationCallback) {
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
        return buildAncestorChain();
    }

    public boolean isAncestorOf(TextBlock descendant) {
        return descendant.getAncestorChain().contains(this);
    }

    /**
     * Finds a descendant block by ID. Returns this block if ID matches,
     * otherwise searches children. Base implementation has no children.
     */
    public TextBlock findBlockById(String targetId) {
        if (targetId.equals(this.id)) {
            return this;
        }
        return null;
    }

    public void handleKeyEvent(AncestorChainItem ancestorChainItem, Event event) {
        AncestorChainItem next = ancestorChainItem.getNext();
        if (next == null) {
            return;
        }
        TextBlock nextTextBlock = next.block;
        nextTextBlock.handleKeyEvent(next, event);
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


    /**
     * Renders this block and its children to HTML.
     */
    protected void toHtml(ToHtmlContext ctx) {
        generateHtmlOpenTag(ctx);
        ctx.push();
        generateHtmlBody(ctx);
        ctx.pop();
        generateHtmlCloseTag(ctx);
    }

    public void copyRangeToHtmlAsCommonAncestor(CopyToHtmlContext ctx) {
        generateHtmlBody(ctx);
    }

    /*
        See DsmlGenericDocument for description of copyRangeToHtml.
     */

    public void copyRangeToHtmlMiddle(CopyToHtmlContext ctx) {
        generateHtmlBody(ctx);
    }

    public void copyRangeToHtmlTerminal(CopyToHtmlContext ctx) {
        generateHtmlBody(ctx);
    }

    public void copyRangeToHtml(CopyToHtmlContext ctx) {

        generateHtmlOpenTag(ctx);
        ctx.push();

        if (!ctx.isCommonAncestorReached) {
            if (ctx.range.commonAncestor != this) {
                ctx.currentChainItem = ctx.currentChainItem.getNext();
                ctx.currentChainItem.block.copyRangeToHtml(ctx);
            } else {
                ctx.isCommonAncestorReached = true;
                copyRangeToHtmlAsCommonAncestor(ctx);
            }
        } else {
            switch (ctx.state) {
                case START_CHAIN -> {
                    ctx.currentChainItem = ctx.currentChainItem.getNext();
                    if (ctx.currentChainItem != null) {
                        ctx.currentChainItem.block.copyRangeToHtml(ctx);
                    } else {
                        copyRangeToHtmlTerminal(ctx);
                    }
                }
                case END_CHAIN -> {
                    ctx.currentChainItem = ctx.currentChainItem.getNext();
                    if (ctx.currentChainItem != null) {
                        ctx.currentChainItem.block.copyRangeToHtml(ctx);
                    } else {
                        copyRangeToHtmlTerminal(ctx);
                    }
                }
                case MIDDLE -> {
                    copyRangeToHtmlMiddle(ctx);
                }
            }
        }

        ctx.pop();
        generateHtmlCloseTag(ctx);

    }

    public TextBlock deepCopy(TextBlock targetParent) {
        return null;
    }

    public void pasteAsCommonAncestor(PasteContext ctx) {

    }

    public void paste(PasteContext ctx) {
        if (!ctx.isCommonAncestorReached) {
            if (ctx.range.commonAncestor != this) {
                ctx.currentChainItem = ctx.currentChainItem.getNext();
                ctx.currentChainItem.block.paste(ctx);
            } else {
                ctx.isCommonAncestorReached = true;

            }
        }
    }

    public void setDataAttribute(String name, String value) {
        if (dataAttributes == null) {
            dataAttributes = new HashMap<>();
        }
        dataAttributes.put(name, value);
    }

    public String getDataAttribute(String name) {
        return dataAttributes != null ? dataAttributes.get(name) : null;
    }

    public BlockIndexPath getPath() {
        AncestorChain ancestorChain = getAncestorChain();
        BlockIndexPath blockIndexPath = new BlockIndexPath(ancestorChain);
        return blockIndexPath;
    }
}
