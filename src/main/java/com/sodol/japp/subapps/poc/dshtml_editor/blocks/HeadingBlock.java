package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

/**
 * Heading block ({@code <h1>} through {@code <h6>}).
 *
 * <p>Like ParagraphBlock, contains SoftParagraphBlock children.
 * Has a level (1-6) that affects font size and spacing.
 */
public class HeadingBlock extends StructuralBlockBase {

    private final int level;

    public HeadingBlock(Block parent, int level) {
        super(parent);
        if (level < 1 || level > 6) {
            throw new IllegalArgumentException("Heading level must be 1-6, got: " + level);
        }
        this.level = level;
    }

    public int getLevel() {
        return level;
    }

    @Override
    public String getLabel() {
        return "H" + level;
    }

    @Override
    public String getDisplayName() {
        return "HeadingBlock (level=" + level + ")";
    }

    @Override
    public int getSpacingAfter(Block child) {
        // Larger spacing for headings
        return switch (level) {
            case 1 -> 16;
            case 2 -> 14;
            case 3 -> 12;
            default -> 10;
        };
    }
}
