package com.sodol.japp.dsml.dsml_md;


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

    public DefinitionListBlock(StructuralBlock parent, String id) {
        super(parent, id);
    }

    @Override
    protected boolean isAllowedChild(TextBlock child) {
        return child instanceof HardPar || child instanceof DefinitionContent;
    }

    /**
     * Indented wrapper block for definition content (the "value" side of a definition).
     */
    public static class DefinitionContent extends StructuredSemanticBlock {
        public DefinitionContent(StructuralBlock parent, String id) {
            super(parent, id);
            this.indents.left = getFontRef().getTextWidth("WW");
        }
    }
}
