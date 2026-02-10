package com.sodol.japp.dsml.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Base class for semantic content blocks.
 * <p>
 * Semantic blocks represent meaningful content containers (as opposed to
 * structural organizing blocks like ListBlock or ListItem).
 * <p>
 * Subclasses define what children they allow via isAllowedChild().
 */
public abstract class SemanticBlock extends StructuralBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public SemanticBlock(StructuralBlock parent) {
        super(parent);
    }

    public SemanticBlock(StructuralBlock parent, String id) {
        super(parent, id);
    }

    public SemanticBlock(StructuralBlock parent, boolean autoAdd) {
        super(parent, autoAdd);
    }

    /**
     * Returns true if the given child block is allowed in this semantic block.
     * Subclasses override to define their containment rules.
     */
    protected abstract boolean isAllowedChild(TextBlock child);

    @Override
    protected BlockWithOwnHeight add(BlockWithOwnHeight child) {
        if (!isAllowedChild(child)) {
            log.warn("Cannot add {} to {}",
                    child.getClass().getSimpleName(),
                    this.getClass().getSimpleName());
            return null;
        }
        return super.add(child);
    }
}
