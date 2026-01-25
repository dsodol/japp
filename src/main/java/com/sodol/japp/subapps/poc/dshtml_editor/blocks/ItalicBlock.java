package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

/**
 * Italic wrapper ({@code <i>}).
 *
 * <p>Adds italic styling to contained text blocks.
 * Does not hold direct text — contains other TextBlocks.
 */
public class ItalicBlock extends TextBlock {

    public ItalicBlock(Block parent) {
        super(parent);
    }

    @Override
    public boolean addsItalic() {
        return true;
    }

    @Override
    public String getDisplayName() {
        return "ItalicBlock";
    }
}
