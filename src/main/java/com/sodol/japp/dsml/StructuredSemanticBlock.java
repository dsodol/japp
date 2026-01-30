package com.sodol.japp.dsml;

/**
 * A semantic block that can contain paragraphs and other structured content.
 *
 * Examples:
 * - Document (contains HardPar, ListBlock, CodeBlock, Blockquote, etc.)
 * - Blockquote (contains HardPar)
 * - Future: Chapter's anonymous subchapter content
 *
 * Key distinction from ContinuousSemanticBlock: CAN contain HardPar.
 */
public class StructuredSemanticBlock extends SemanticBlock {

    public StructuredSemanticBlock(StructuralBlock parent) {
        super(parent);
    }

    @Override
    protected boolean isAllowedChild(TextBlock child) {
        return child instanceof HardPar
            || child instanceof SoftPar
            || child instanceof ListBlock
            || child instanceof CodeBlock
            || child instanceof Blockquote
            || child instanceof FootnoteDefinition
            || child instanceof Table
            || child instanceof HorizontalRule
            || child instanceof DefinitionListBlock;
    }
}
