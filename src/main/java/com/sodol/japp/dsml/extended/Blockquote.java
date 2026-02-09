package com.sodol.japp.dsml.extended;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.core.*;
import com.sodol.japp.ui.FontStyle;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class Blockquote extends StructuredSemanticBlock {
    public Blockquote(StructuralBlock parent) {
        super(parent);
        //this.backgroundColor = GDI32.RGB(200, 200, 200);
        //this.indents.left = getFontRef().getTextWidth("W");
        this.contentIndents.left = getFontRef().getTextWidth("W");
    }

    @Override
    public boolean renderClientArea() {
        int x = renderClientArea.getLeft();
        int y = renderClientArea.getTop();
        int w = contentIndents.left - (contentIndents.left) / 3;
        int h = renderClientArea.getActualHeight();

        getDocument().getDrawingSurface().fillRect(x, y, w, h, GDI32.RGB(200, 200, 200));

        return super.renderClientArea();
    }

    // ── Plain text extraction ───────────────────────────────────────

    @Override
    public void getPlainText(StringBuilder sb) {
        StringBuilder childText = new StringBuilder();
        for (int i = 0; i < children.size(); i++) {
            if (i > 0) childText.append('\n');
            children.get(i).getPlainText(childText);
        }
        indentLines(sb, childText, "  ");
    }

    @Override
    public void getSelectionPlainText(StringBuilder sb) {
        StringBuilder childText = new StringBuilder();
        boolean first = true;
        for (int i = 0; i < children.size(); i++) {
            BlockWithOwnHeight child = children.get(i);
            if (child.inSelection) {
                if (!first) childText.append('\n');
                child.getPlainText(childText);
                first = false;
            } else if (child.containsSelectionStart || child.containsSelectionEnd) {
                if (!first) childText.append('\n');
                child.getSelectionPlainText(childText);
                first = false;
            }
        }
        indentLines(sb, childText, "  ");
    }

    private void indentLines(StringBuilder sb, StringBuilder source, String indent) {
        String[] lines = source.toString().split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) sb.append('\n');
            sb.append(indent).append(lines[i]);
        }
    }

    public void parse(Element bqElem, FontStyle fontData) {

        for (Node node : bqElem.childNodes()) {

            if (node instanceof Element el) {
                switch (el.tagName()) {
                    case "p" -> {
                        HtmlWhitespaceNormalizer.normalizeBlock(el);
                        HardPar hardPar = new HardPar(this);
                        hardPar.parse(el, fontData);
                    }
                    default -> {
                        String text = el.text();
                        if (!text.isEmpty()) {
                            HardPar.createWithText(this, text, fontData);
                        }
                    }

                }

            }


        }
    }

}
