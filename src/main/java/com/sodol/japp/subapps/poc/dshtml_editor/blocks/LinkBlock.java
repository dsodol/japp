package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

/**
 * Hyperlink ({@code <a>}).
 *
 * <p>Holds href attribute. Contains text blocks for link text.
 */
public class LinkBlock extends TextBlock {

    private String href;

    public LinkBlock(Block parent) {
        super(parent);
    }

    public LinkBlock(Block parent, String href) {
        super(parent);
        this.href = href;
    }

    public String getHref() {
        return href;
    }

    public void setHref(String href) {
        this.href = href;
    }

    @Override
    public String getDisplayName() {
        return "LinkBlock";
    }
}
