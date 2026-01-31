package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.CodeBlock;
import com.sodol.japp.dsml.ParsingContext;
import com.sodol.japp.dsml.SoftPar;
import com.sodol.japp.dsml.TextRun;
import com.vladsch.flexmark.util.ast.Node;

public class MD_CodeBlockParser extends MD_ContinuousSemanticBlockParser {

    public static void parse(CodeBlock codeBlock, Node node, ParsingContext ctx) {
        String content;
        if (node instanceof com.vladsch.flexmark.ast.FencedCodeBlock fcb) {
            content = fcb.getContentChars().toString();
            codeBlock.setLanguage(fcb.getInfo().toString());
        } else if (node instanceof com.vladsch.flexmark.ast.IndentedCodeBlock icb) {
            content = icb.getContentChars().toString();
        } else {
            content = extractPlainText(node);
        }

        String[] lines = content.split("\n");
        for (String line : lines) {
            SoftPar softPar = new SoftPar(codeBlock);
            if (!line.isEmpty()) {
                new TextRun(softPar).append(line);
            }
        }
    }
}
