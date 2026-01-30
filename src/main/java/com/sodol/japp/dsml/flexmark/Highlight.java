package com.sodol.japp.dsml.flexmark;

import com.vladsch.flexmark.util.ast.DelimitedNode;
import com.vladsch.flexmark.util.ast.Node;
import com.vladsch.flexmark.util.sequence.BasedSequence;
import org.jetbrains.annotations.NotNull;

/**
 * AST node for ==highlighted text== syntax.
 */
public class Highlight extends Node implements DelimitedNode {
    protected BasedSequence openingMarker = BasedSequence.NULL;
    protected BasedSequence text = BasedSequence.NULL;
    protected BasedSequence closingMarker = BasedSequence.NULL;

    public Highlight() {}

    public Highlight(BasedSequence openingMarker, BasedSequence content, BasedSequence closingMarker) {
        super(openingMarker.baseSubSequence(openingMarker.getStartOffset(), closingMarker.getEndOffset()));
        this.openingMarker = openingMarker;
        this.text = content;
        this.closingMarker = closingMarker;
    }

    @NotNull
    @Override
    public BasedSequence[] getSegments() {
        return new BasedSequence[]{openingMarker, text, closingMarker};
    }

    @Override
    public void getAstExtra(@NotNull StringBuilder out) {
        delimitedSegmentSpanChars(out, openingMarker, text, closingMarker, "text");
    }

    @Override public BasedSequence getOpeningMarker() { return openingMarker; }
    @Override public void setOpeningMarker(BasedSequence openingMarker) { this.openingMarker = openingMarker; }
    @Override public BasedSequence getText() { return text; }
    @Override public void setText(BasedSequence text) { this.text = text; }
    @Override public BasedSequence getClosingMarker() { return closingMarker; }
    @Override public void setClosingMarker(BasedSequence closingMarker) { this.closingMarker = closingMarker; }
}
