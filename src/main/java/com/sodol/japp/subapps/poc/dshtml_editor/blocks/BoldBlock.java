package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

/**
 * Bold wrapper ({@code <b>}).
 *
 * <p>Adds bold styling to contained text blocks.
 * Does not hold direct text — contains other TextBlocks.
 */
public class BoldBlock extends TextBlock {

    @Override
    public boolean addsBold() {
        return true;
    }

    @Override
    public String getDisplayName() {
        return "BoldBlock";
    }
}
