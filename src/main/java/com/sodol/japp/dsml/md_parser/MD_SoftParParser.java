package com.sodol.japp.dsml.md_parser;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.ParsingContext;
import com.sodol.japp.dsml.SoftPar;
import com.sodol.japp.dsml.TextRun;
import com.sodol.japp.ui.FontStyle;
import com.vladsch.flexmark.ast.*;
import com.vladsch.flexmark.util.ast.Node;

public class MD_SoftParParser extends MD_StructuralBlockParser {

    public static void parse(SoftPar softPar, Node node, ParsingContext ctx) {
        if (node instanceof Text text) {
            String chars = text.getChars().unescape();
            if (!chars.isEmpty()) {
                new TextRun(softPar).append(chars);
            }
        } else if (node instanceof Code code) {
            String literal = code.getText().toString();
            if (!literal.isEmpty()) {
                // ctx.pushCode();
                new TextRun(softPar).append(literal);
                // ctx.pop();
            }
        } else if (node instanceof Emphasis) {
            // ctx.pushItalic();
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parse(softPar, child, ctx);
            }
            // ctx.pop();
        } else if (node instanceof StrongEmphasis) {
            // ctx.pushBold();
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parse(softPar, child, ctx);
            }
            // ctx.pop();
        } else if (node instanceof com.vladsch.flexmark.ext.gfm.strikethrough.Strikethrough) {
            // ctx.pushStrikethrough();
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parse(softPar, child, ctx);
            }
            // ctx.pop();
        } else if (node instanceof Link) {
            // ctx.push(new FontStyle(ctx.getFontData())
            //         .setColor(GDI32.RGB(0, 0, 238))
            //         .setUnderline(true));
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parse(softPar, child, ctx);
            }
            // ctx.pop();
        } else if (node instanceof com.vladsch.flexmark.ext.footnotes.Footnote fn) {
            com.vladsch.flexmark.ext.footnotes.FootnoteBlock fb = fn.getFootnoteBlock();
            String label = String.valueOf(fb != null ? fb.getFootnoteOrdinal() + 1 : 0);
            // ctx.pushSuperscript();
            // ctx.push(new FontStyle(ctx.getFontData()).setColor(GDI32.RGB(0, 0, 238)));
            new TextRun(softPar).append(label);
            // ctx.pop();
            // ctx.pop();
        } else if (node instanceof AutoLink al) {
            // ctx.push(new FontStyle(ctx.getFontData())
            //         .setColor(GDI32.RGB(0, 0, 238))
            //         .setUnderline(true));
            new TextRun(softPar).append(al.getText().unescape());
            // ctx.pop();
        } else if (node instanceof MailLink ml) {
            // ctx.push(new FontStyle(ctx.getFontData())
            //         .setColor(GDI32.RGB(0, 0, 238))
            //         .setUnderline(true));
            new TextRun(softPar).append(ml.getText().unescape());
            // ctx.pop();
        } else if (node instanceof LinkRef) {
            // ctx.push(new FontStyle(ctx.getFontData())
            //         .setColor(GDI32.RGB(0, 0, 238))
            //         .setUnderline(true));
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parse(softPar, child, ctx);
            }
            // ctx.pop();
        } else if (node instanceof Image img) {
            // ctx.push(new FontStyle(ctx.getFontData())
            //         .setColor(GDI32.RGB(128, 128, 128))
            //         .setItalic(true));
            String alt = img.getText().toString();
            new TextRun(softPar).append("[Image: " + alt + "]");
            // ctx.pop();
        } else if (node instanceof ImageRef ir) {
            // ctx.push(new FontStyle(ctx.getFontData())
            //         .setColor(GDI32.RGB(128, 128, 128))
            //         .setItalic(true));
            String alt = ir.getText().toString();
            new TextRun(softPar).append("[Image: " + alt + "]");
            // ctx.pop();
        } else if (node instanceof com.vladsch.flexmark.ext.gfm.strikethrough.Subscript) {
            // ctx.pushSubscript();
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parse(softPar, child, ctx);
            }
            // ctx.pop();
        } else if (node instanceof com.vladsch.flexmark.ext.superscript.Superscript) {
            // ctx.pushSuperscript();
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parse(softPar, child, ctx);
            }
            // ctx.pop();
        } else if (node instanceof com.sodol.japp.dsml.flexmark.Highlight) {
            // ctx.pushHighlight();
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parse(softPar, child, ctx);
            }
            // ctx.pop();
        } else if (node instanceof TextBase) {
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parse(softPar, child, ctx);
            }
        } else if (node instanceof com.vladsch.flexmark.ext.attributes.AttributesNode) {
            // Metadata node ({#id .class}) — produces no visible output
        } else if (node instanceof SoftLineBreak) {
            new TextRun(softPar).append(" ");
        } else {
            String text = extractPlainText(node);
            if (!text.isEmpty()) {
                new TextRun(softPar).append(text);
            }
        }
    }
}
