package com.sodol.japp.dsml;

/**
 * A single item in a list (bulleted or numbered).
 *
 * Structure:
 * - ownContent: ContinuousSemanticBlock containing the item's text (SoftPars)
 * - childList: optional nested ListBlock for sub-items
 *
 * Children of ListItem are: ownContent, and optionally childList.
 */
public class ListItem extends StructuralBlock {

    protected ListItem previous;

    /**
     * The item's own content (text, code, quotes — but not paragraphs).
     */
    protected ContinuousSemanticBlock ownContent;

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
        ownContent = new ContinuousSemanticBlock(this);
        softPar = new SoftPar(ownContent);
    }

    public void setText(String text) {
        new TextRun(softPar).append(text);
    }

    @Override
    public ListBlock getParent() {
        return (ListBlock) super.getParent();
    }

    public ContinuousSemanticBlock getOwnContent() {
        return ownContent;
    }

    public ListBlock getChildList() {
        return childList;
    }

    public void setChildList(ListBlock childList) {
        this.childList = childList;
    }
}
