package com.sodol.japp.dsml.core;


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
