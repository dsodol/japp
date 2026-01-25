package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.japp.subapps.poc.dshtml_editor.FontProps;

/**
 * Basic text container ({@code <span>}).
 *
 * <p>Holds direct text content with resolved font.
 */
public class SpanBlock extends TextBlock {

    public SpanBlock(Block parent) {
        super(parent);
    }

    public SpanBlock(Block parent, FontProps font) {
        super(parent);
        this.font = font;
    }

    public SpanBlock(Block parent, String text, FontProps font) {
        super(parent);
        this.text = text;
        this.font = font;
    }

    @Override
    public String getDisplayName() {
        return "SpanBlock";
    }
}
