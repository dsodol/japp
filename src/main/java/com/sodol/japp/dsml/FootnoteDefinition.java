package com.sodol.japp.dsml;


import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.ext.footnotes.FootnoteBlock;
import com.vladsch.flexmark.util.ast.Node;

public class FootnoteDefinition extends StructuredSemanticBlock {

    protected final FootnoteBlock footnoteBlock;

    public FootnoteDefinition(StructuralBlock parent, FootnoteBlock footnoteBlock) {
        super(parent);
        this.footnoteBlock = footnoteBlock;
        this.indents.left = getFontRef().getTextWidth("WW");
    }

    public int getLabel() {
        return footnoteBlock.getFootnoteOrdinal() + 1;
    }

    @Override
    public void parseMarkdown(Node node, ParsingContext ctx) {
        String label = getLabel() + ". ";
        boolean first = true;

        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Paragraph) {
                if (first) {
                    // Prepend label into the first paragraph
                    HardPar hardPar = new HardPar(this);
                    SoftPar softPar = new SoftPar(hardPar);
                    new TextRun(softPar).append(label);
                    for (Node inlineNode = child.getFirstChild(); inlineNode != null; inlineNode = inlineNode.getNext()) {
                        softPar.parseMarkdownNode(inlineNode, ctx);
                    }
                    first = false;
                } else {
                    HardPar hardPar = new HardPar(this);
                    hardPar.parseMarkdown(child, ctx);
                }
            } else {
                String text = extractPlainText(child);
                if (!text.isEmpty()) {
                    HardPar.createWithText(this, text, ctx.getFontData());
                }
            }
        }

        if (first) {
            // No Paragraph children — show label alone
            HardPar.createWithText(this, label, ctx.getFontData());
        }
    }
}
