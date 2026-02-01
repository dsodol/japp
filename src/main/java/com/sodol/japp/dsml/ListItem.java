package com.sodol.japp.dsml;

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
}
