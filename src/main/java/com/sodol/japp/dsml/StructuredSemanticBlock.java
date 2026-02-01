package com.sodol.japp.dsml;

/**
 * A semantic block that can contain paragraphs and other structured content.
 * <p>
 * Examples:
 * - Document (contains HardPar, ListBlock, CodeBlock, Blockquote, etc.)
 * - Blockquote (contains HardPar)
 * - Future: Chapter's anonymous subchapter content
 * <p>
 * Key distinction from ContinuousSemanticBlock: CAN contain HardPar.
 */
public class StructuredSemanticBlock extends SemanticBlock {

    public StructuredSemanticBlock(StructuralBlock parent) {
        super(parent);
    }

    @Override
    protected boolean isAllowedChild(TextBlock child) {
        return true;
    }
}
