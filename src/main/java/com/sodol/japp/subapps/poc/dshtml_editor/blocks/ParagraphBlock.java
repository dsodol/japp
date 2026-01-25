package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

/**
 * Hard paragraph block ({@code <p>}).
 *
 * <p>Contains one or more {@link SoftParagraphBlock} children.
 * Each {@code <br>} in the source creates a new SoftParagraphBlock.
 */
public class ParagraphBlock extends StructuralBlockBase {

    public ParagraphBlock(Block parent) {
        super(parent);
    }

    @Override
    public String getLabel() {
        return "P";
    }

    @Override
    public int getSpacingAfter(Block child) {
        return 0;  // Soft paragraphs handle their own spacing
    }
}
