package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

/**
 * Generic container block ({@code <div>}).
 *
 * <p>Simply stacks children vertically with no additional styling.
 */
public class DivBlock extends StructuralBlockBase {

    public DivBlock(Block parent) {
        super(parent);
    }

    @Override
    public String getLabel() {
        return "DIV";
    }
}
