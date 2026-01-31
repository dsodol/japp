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
        FontStyle f = getFontData();
        push(new FontStyle(f.name(), f.size(), f.isBold(), true, f.isUnderline(), f.isStrikethrough(), f.color(), f.backgroundColor()));
    }

    public void pushBold() {
        FontStyle f = getFontData();
        push(new FontStyle(f.name(), f.size(), true, f.isItalic(), f.isUnderline(), f.isStrikethrough(), f.color(), f.backgroundColor()));
    }

    public void pushStrikethrough() {
        FontStyle f = getFontData();
        push(new FontStyle(f.name(), f.size(), f.isBold(), f.isItalic(), f.isUnderline(), true, f.color(), f.backgroundColor()));
    }

    public void pushUnderline() {
        FontStyle f = getFontData();
        push(new FontStyle(f.name(), f.size(), f.isBold(), f.isItalic(), true, f.isStrikethrough(), f.color(), f.backgroundColor()));
    }

    public void pushCode() {
        FontStyle f = getFontData();
        stack.push(new Data(
                new FontStyle("Consolas", f.size(), f.isBold(), f.isItalic(), f.isUnderline(), f.isStrikethrough(), f.color(), GDI32.RGB(240, 240, 240)),
                getVerticalPosition()));
    }

    public void pushHighlight() {
        FontStyle f = getFontData();
        stack.push(new Data(
                new FontStyle(f.name(), f.size(), f.isBold(), f.isItalic(), f.isUnderline(), f.isStrikethrough(), f.color(), GDI32.RGB(255, 255, 0)),
                getVerticalPosition()));
    }

    public void pushSuperscript() {
        FontStyle f = getFontData();
        stack.push(new Data(
                new FontStyle(f.name(), (int) (f.size() * 0.7), f.isBold(), f.isItalic(), f.isUnderline(), f.isStrikethrough(), f.color(), f.backgroundColor()),
                VerticalPosition.SUPERSCRIPT));
    }

    public void pushSubscript() {
        FontStyle f = getFontData();
        stack.push(new Data(
                new FontStyle(f.name(), (int) (f.size() * 0.7), f.isBold(), f.isItalic(), f.isUnderline(), f.isStrikethrough(), f.color(), f.backgroundColor()),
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
