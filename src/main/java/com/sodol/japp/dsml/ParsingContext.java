package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.FontStyle;

import java.util.ArrayDeque;

/**
 * Mutable formatting state carried through all markdown parsing methods.
 *
 * <p>A stack of {@link Data} frames, each holding a {@link FontStyle}
 * and a {@link VerticalPosition}. Push methods derive a new frame from the
 * current top; {@link #pop()} restores the previous state.</p>
 *
 * <p>{@link #createTextRun(SoftPar)} creates the correct TextRun subclass
 * (plain, superscript, or subscript) with the current font data applied.</p>
 */
public class ParsingContext {

    public enum VerticalPosition {NORMAL, SUPERSCRIPT, SUBSCRIPT}

    public record Data(FontStyle fontData, VerticalPosition verticalPosition) {
        public Data(FontStyle fontData) {
            this(fontData, VerticalPosition.NORMAL);
        }
    }

    private final ArrayDeque<Data> stack = new ArrayDeque<>();

    public ParsingContext(FontStyle fontData) {
        stack.push(new Data(fontData));
    }

    /**
     * No-arg constructor — used when font assignment is disabled in parsers.
     * Push/pop/getFontData are not called; the context is just carried as a placeholder.
     */
    public ParsingContext() {
    }

    public FontStyle getFontData() {
        return stack.peek().fontData();
    }

    public VerticalPosition getVerticalPosition() {
        return stack.peek().verticalPosition();
    }

    /**
     * Push new font data, preserve current vertical position.
     */
    public void push(FontStyle newFontData) {
        stack.push(new Data(newFontData, getVerticalPosition()));
    }

    public void pushItalic() {
        push(new FontStyle(getFontData()).setItalic(true));
    }

    public void pushBold() {
        push(new FontStyle(getFontData()).setBold(true));
    }

    public void pushStrikethrough() {
        push(new FontStyle(getFontData()).setStrikethrough(true));
    }

    public void pushUnderline() {
        push(new FontStyle(getFontData()).setUnderline(true));
    }

    public void pushCode() {
        stack.push(new Data(
                new FontStyle(getFontData())
                        .setName("Consolas")
                        .setBackgroundColor(GDI32.RGB(240, 240, 240)),
                getVerticalPosition()));
    }

    public void pushHighlight() {
        stack.push(new Data(
                new FontStyle(getFontData())
                        .setBackgroundColor(GDI32.RGB(255, 255, 0)),
                getVerticalPosition()));
    }

    public void pushSuperscript() {
        stack.push(new Data(
                new FontStyle(getFontData()).setSize((int) (getFontData().getSize() * 0.7)),
                VerticalPosition.SUPERSCRIPT));
    }

    public void pushSubscript() {
        stack.push(new Data(
                new FontStyle(getFontData()).setSize((int) (getFontData().getSize() * 0.7)),
                VerticalPosition.SUBSCRIPT));
    }

    public void pop() {
        stack.pop();
    }

    /**
     * Create the right TextRun subclass based on current vertical position, with font data applied.
     */
    public TextRun createTextRun(SoftPar parent) {
        TextRun run = switch (getVerticalPosition()) {
            case SUPERSCRIPT -> new SuperscriptTextRun(parent);
            case SUBSCRIPT -> new SubscriptTextRun(parent);
            default -> new TextRun(parent);
        };
        run.setLogicalFontData(getFontData());
        return run;
    }
}
