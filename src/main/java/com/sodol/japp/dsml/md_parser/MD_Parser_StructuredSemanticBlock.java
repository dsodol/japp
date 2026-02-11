package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.core.*;
import com.sodol.japp.dsml.dsml_md.*;
import com.vladsch.flexmark.ast.BlockQuote;
import com.vladsch.flexmark.ast.BulletList;
import com.vladsch.flexmark.ast.FencedCodeBlock;
import com.vladsch.flexmark.ast.IndentedCodeBlock;
import com.vladsch.flexmark.ast.OrderedList;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.ast.Reference;
import com.vladsch.flexmark.ast.ThematicBreak;
import com.vladsch.flexmark.ext.definition.DefinitionItem;
import com.vladsch.flexmark.ext.definition.DefinitionList;
import com.vladsch.flexmark.ext.definition.DefinitionTerm;
import com.vladsch.flexmark.ext.footnotes.FootnoteBlock;
import com.vladsch.flexmark.ext.tables.TableBlock;
import com.vladsch.flexmark.util.ast.Node;

public class MD_Parser_StructuredSemanticBlock extends MD_Parser_StructuralBlock {
    public MD_Parser_StructuredSemanticBlock(MD_Parser parent, TextBlock textBlock, Node node) {
        super(parent, textBlock, node);
        if (!(textBlock instanceof StructuredSemanticBlock)) {
            throw new RuntimeException();
        }
    }

    private static void parseCodeBlockContent(CodeBlock codeBlock, String content) {
        String[] lines = content.split("\n");
        for (String line : lines) {
            SoftPar softPar = new SoftPar(codeBlock, null);
            codeBlock.add(softPar);
            if (!line.isEmpty()) {
                TextRun tr = new TextRun(softPar, null);
                softPar.addTextRun(tr);
                tr.append(line);
            }
        }
    }

    @Override
    public TextBlock parseChild(Node childNode) {
        TextBlock childTextBlock = null;

        StructuredSemanticBlock stb = (StructuredSemanticBlock) textBlock;

        if (childNode instanceof Paragraph) {
            HardPar hardPar = new HardPar(stb, null);
            stb.add(hardPar);
            MD_Parser p = new MD_Parser_ContinuousSemanticBlock(this, hardPar, childNode);
            p.parse();
            childTextBlock = hardPar;
        } else if (childNode instanceof com.vladsch.flexmark.ast.Heading h) {
            MdHeading heading = new MdHeading(stb, null, h.getLevel());
            stb.add(heading);
            MD_Parser p = new MD_Parser_ContinuousSemanticBlock(this, heading, childNode, heading.getSoftPar());
            p.parse();
            childTextBlock = heading;
        } else if (childNode instanceof BlockQuote) {
            Blockquote blockquote = new Blockquote(stb, null);
            stb.add(blockquote);
            new MD_Parser_StructuredSemanticBlock(this, blockquote, childNode).parse();
            childTextBlock = blockquote;

        } else if (childNode instanceof FencedCodeBlock fcb) {
            CodeBlock codeBlock = new CodeBlock(stb, null);
            stb.add(codeBlock);
            codeBlock.setLanguage(fcb.getInfo().toString());
            parseCodeBlockContent(codeBlock, fcb.getContentChars().toString());
            childTextBlock = codeBlock;
        } else if (childNode instanceof IndentedCodeBlock icb) {
            CodeBlock codeBlock = new CodeBlock(stb, null);
            stb.add(codeBlock);
            parseCodeBlockContent(codeBlock, icb.getContentChars().toString());
            childTextBlock = codeBlock;

        } else if (childNode instanceof ThematicBreak) {
            HorizontalRule hr = new HorizontalRule(stb, null);
            stb.add(hr);
            childTextBlock = hr;

        } else if (childNode instanceof BulletList) {
            BulletedList list = new BulletedList(stb, null);
            stb.add(list);
            new MD_Parser_ListBlock(this, list, childNode).parse();
            childTextBlock = list;
        } else if (childNode instanceof OrderedList) {
            NumberedList list = new NumberedList(stb, null);
            stb.add(list);
            new MD_Parser_ListBlock(this, list, childNode).parse();
            childTextBlock = list;

        } else if (childNode instanceof TableBlock) {
            Table table = new Table(stb, null);
            stb.add(table);
            new MD_Parser_Table(this, table, childNode).parse();
            childTextBlock = table;

        } else if (childNode instanceof DefinitionList) {
            DefinitionListBlock defList = new DefinitionListBlock(stb, null);
            stb.add(defList);
            for (Node defChild = childNode.getFirstChild(); defChild != null; defChild = defChild.getNext()) {
                if (defChild instanceof DefinitionTerm) {
                    HardPar termPar = new HardPar(defList, null);
                    defList.add(termPar);
                    for (Node termChild = defChild.getFirstChild(); termChild != null; termChild = termChild.getNext()) {
                        if (termChild instanceof Paragraph) {
                            new MD_Parser_ContinuousSemanticBlock(this, termPar, termChild).parse();
                        }
                    }
                } else if (defChild instanceof DefinitionItem) {
                    DefinitionListBlock.DefinitionContent content = new DefinitionListBlock.DefinitionContent(defList, null);
                    defList.add(content);
                    new MD_Parser_StructuredSemanticBlock(this, content, defChild).parse();
                }
            }
            childTextBlock = defList;

        } else if (childNode instanceof FootnoteBlock fb) {
            FootnoteDefinition def = new FootnoteDefinition(stb, null, fb);
            stb.add(def);
            String label = def.getLabel() + ". ";
            boolean firstParagraph = true;
            for (Node fnChild = childNode.getFirstChild(); fnChild != null; fnChild = fnChild.getNext()) {
                if (fnChild instanceof Paragraph) {
                    if (firstParagraph) {
                        HardPar hardPar = new HardPar(def, null);
                        def.add(hardPar);
                        SoftPar softPar = new SoftPar(hardPar, null);
                        hardPar.add(softPar);
                        TextRun tr = new TextRun(softPar, null);
                        softPar.addTextRun(tr);
                        tr.append(label);
                        new MD_Parser_ContinuousSemanticBlock(this, hardPar, fnChild, softPar).parse();
                        firstParagraph = false;
                    } else {
                        HardPar hardPar = new HardPar(def, null);
                        def.add(hardPar);
                        new MD_Parser_ContinuousSemanticBlock(this, hardPar, fnChild).parse();
                    }
                } else {
                    String text = extractPlainText(fnChild);
                    if (!text.isEmpty()) {
                        HardPar.createWithText(def, text);
                    }
                }
            }
            if (firstParagraph) {
                HardPar.createWithText(def, label);
            }
            childTextBlock = def;

        } else if (childNode instanceof Reference) {
            // Link reference definition — metadata only, no visible output

        } else {
            String s = extractPlainText(childNode);
            childTextBlock = HardPar.createWithText((StructuralBlock) textBlock, s);
        }

        return childTextBlock;
    }
}
