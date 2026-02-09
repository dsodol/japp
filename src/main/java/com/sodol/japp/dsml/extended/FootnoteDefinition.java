package com.sodol.japp.dsml.extended;


import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.StructuredSemanticBlock;
import com.vladsch.flexmark.ext.footnotes.FootnoteBlock;

public class FootnoteDefinition extends StructuredSemanticBlock {

    protected final FootnoteBlock footnoteBlock;

    public FootnoteDefinition(StructuralBlock parent, FootnoteBlock footnoteBlock) {
        super(parent);
        this.footnoteBlock = footnoteBlock;
        this.indents.left = getFontRef().getTextWidth("WW");
    }

    public int getLabel() {
        return footnoteBlock.getFootnoteOrdinal() + 1;
    }

}
