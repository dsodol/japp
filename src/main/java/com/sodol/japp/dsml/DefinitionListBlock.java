package com.sodol.japp.dsml;


import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.ext.definition.DefinitionItem;
import com.vladsch.flexmark.ext.definition.DefinitionTerm;
import com.vladsch.flexmark.util.ast.Node;

/**
 * Renders a markdown definition list.
 *
 * <p>Flexmark produces: DefinitionList → DefinitionTerm + DefinitionItem children.
 * Terms render as bold text, items render indented beneath them.</p>
 */
public class DefinitionListBlock extends StructuredSemanticBlock {

    public DefinitionListBlock(StructuralBlock parent) {
        super(parent);
    }

    @Override
    protected boolean isAllowedChild(TextBlock child) {
        return child instanceof HardPar || child instanceof DefinitionContent;
    }

    @Override
    public void parseMarkdown(Node node, ParsingContext ctx) {
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof DefinitionTerm) {
                parseTerm(child, ctx);
            } else if (child instanceof DefinitionItem) {
                parseItem(child, ctx);
            }
        }
    }

    private void parseTerm(Node termNode, ParsingContext ctx) {
        HardPar hardPar = new HardPar(this);
        SoftPar softPar = new SoftPar(hardPar);
        ctx.pushBold();
        for (Node child = termNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Paragraph) {
                for (Node inline = child.getFirstChild(); inline != null; inline = inline.getNext()) {
                    softPar.parseMarkdownNode(inline, ctx);
                }
            } else {
                softPar.parseMarkdownNode(child, ctx);
            }
        }
        ctx.pop();
    }

    private void parseItem(Node itemNode, ParsingContext ctx) {
        DefinitionContent content = new DefinitionContent(this);
        for (Node child = itemNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Paragraph) {
                HardPar hardPar = new HardPar(content);
                hardPar.parseMarkdown(child, ctx);
            } else {
                String text = extractPlainText(child);
                if (!text.isEmpty()) {
                    HardPar.createWithText(content, text, ctx.getFontData());
                }
            }
        }
    }

    /**
     * Indented wrapper block for definition content (the "value" side of a definition).
     */
    static class DefinitionContent extends StructuredSemanticBlock {
        public DefinitionContent(StructuralBlock parent) {
            super(parent);
            this.indents.left = getFontRef().getTextWidth("WW");
        }
    }
}
