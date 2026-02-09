package com.sodol.japp.dsml.extended;


import com.sodol.japp.dsml.core.HardPar;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.StructuredSemanticBlock;
import com.sodol.japp.dsml.core.TextBlock;

/**
 * Renders a markdown definition list.
 *
 * <p>Flexmark produces: DefinitionList → DefinitionTerm + DefinitionItem children.
 * Terms render as bold text, items render indented beneath them.</p>
 */
public class DefinitionListBlock extends StructuredSemanticBlock {

    public DefinitionListBlock(StructuralBlock parent) {
        super(parent);
    }

    @Override
    protected boolean isAllowedChild(TextBlock child) {
        return child instanceof HardPar || child instanceof DefinitionContent;
    }

    /**
     * Indented wrapper block for definition content (the "value" side of a definition).
     */
    public static class DefinitionContent extends StructuredSemanticBlock {
        public DefinitionContent(StructuralBlock parent) {
            super(parent);
            this.indents.left = getFontRef().getTextWidth("WW");
        }
    }
}
