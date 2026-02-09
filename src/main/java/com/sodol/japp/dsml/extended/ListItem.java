package com.sodol.japp.dsml.extended;

import com.sodol.japp.dsml.core.*;

/**
 * A single item in a list (bulleted or numbered).
 * <p>
 * Structure:
 * - ownContent: StructuredSemanticBlock containing the item's text (SoftPars, HardPars)
 * - childList: optional nested ListBlock for sub-items
 * <p>
 * Children of ListItem are: ownContent, and optionally childList.
 */
public class ListItem extends StructuralBlock {

    protected ListItem previous;

    /**
     * The item's own content. StructuredSemanticBlock allows both SoftPar
     * (first paragraph, with bullet prefix) and HardPar (subsequent paragraphs).
     */
    protected StructuredSemanticBlock ownContent;

    protected ContinuousSemanticBlock firstParagraph;

    /**
     * Convenience reference to the first SoftPar in ownContent.
     * Subclasses use this to add bullet/number prefix.
     */
    protected SoftPar softPar;

    /**
     * Optional nested list. Null if this item has no sub-items.
     */
    protected ListBlock childList;

    public ListItem(StructuralBlock parent) {
        super(parent);
        ownContent = new StructuredSemanticBlock(this);
        firstParagraph = new ContinuousSemanticBlock(ownContent);
        softPar = new SoftPar(firstParagraph);
    }

    public SoftPar getSoftPar() {
        return softPar;
    }

    public void setText(String text) {
        new TextRun(softPar).append(text);
    }

    @Override
    public ListBlock getParent() {
        return (ListBlock) super.getParent();
    }

    public StructuredSemanticBlock getOwnContent() {
        return ownContent;
    }

    public ListBlock getChildList() {
        return childList;
    }

    public void setChildList(ListBlock childList) {
        this.childList = childList;
    }

    public ContinuousSemanticBlock getFirstParagraph() {
        return firstParagraph;
    }

    // ── Plain text extraction ───────────────────────────────────────

    /**
     * Specialized — only ListBlock calls this with appropriate indent.
     */
    public void getPlainText(StringBuilder sb, String indent) {
        StringBuilder ownSb = new StringBuilder();
        ownContent.getPlainText(ownSb);
        String[] lines = ownSb.toString().split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) sb.append('\n');
            sb.append(indent).append(lines[i]);
        }
        if (childList != null) {
            sb.append('\n');
            childList.getPlainText(sb, indent + "  ");
        }
    }

    @Override
    public void getPlainText(StringBuilder sb) {
        getPlainText(sb, "");
    }

    /**
     * Specialized selection-aware — only ListBlock calls this.
     */
    public void getSelectionPlainText(StringBuilder sb, String indent) {
        StringBuilder ownSb = new StringBuilder();
        ownContent.getSelectionPlainText(ownSb);
        if (ownSb.length() > 0) {
            String[] lines = ownSb.toString().split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                if (i > 0) sb.append('\n');
                sb.append(indent).append(lines[i]);
            }
        }
        if (childList != null && (childList.inSelection || childList.containsSelectionStart || childList.containsSelectionEnd)) {
            if (sb.length() > 0) sb.append('\n');
            if (childList.inSelection) {
                childList.getPlainText(sb, indent + "  ");
            } else {
                childList.getSelectionPlainText(sb, indent + "  ");
            }
        }
    }

    @Override
    public void getSelectionPlainText(StringBuilder sb) {
        getSelectionPlainText(sb, "");
    }
}
