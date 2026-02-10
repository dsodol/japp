package com.sodol.japp.dsml.core;

/**
 * A semantic block that contains continuous content without paragraph breaks.
 * <p>
 * Examples:
 * - HardPar (a paragraph - contains SoftPars)
 * - CodeBlock (code - contains SoftPars)
 * - ListItem's ownContent (item text - may contain SoftPar, CodeBlock, Blockquote)
 * <p>
 * Key constraint: cannot contain HardPar (no paragraph nesting).
 * <p>
 * By default allows SoftPar. Subclasses may override isAllowedChild() for
 * stricter or looser rules.
 */
public class ContinuousSemanticBlock extends SemanticBlock {

    public ContinuousSemanticBlock(StructuralBlock parent) {
        super(parent);
    }

    public ContinuousSemanticBlock(StructuralBlock parent, String id) {
        super(parent, id);
    }

    public ContinuousSemanticBlock(StructuralBlock parent, boolean autoAdd) {
        super(parent, autoAdd);
    }

    @Override
    protected boolean isAllowedChild(TextBlock child) {
        // Default: allow SoftPar only
        // Subclasses override for different rules
        return child instanceof SoftPar;
    }

}
