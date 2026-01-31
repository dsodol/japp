package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.sodol.japp.dsml.*;
import com.vladsch.flexmark.ast.BlockQuote;
import com.vladsch.flexmark.ast.BulletList;
import com.vladsch.flexmark.ast.FencedCodeBlock;
import com.vladsch.flexmark.ast.IndentedCodeBlock;
import com.vladsch.flexmark.ast.OrderedList;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.ast.ThematicBreak;
import com.vladsch.flexmark.ext.definition.DefinitionList;
import com.vladsch.flexmark.ext.tables.TableBlock;
import com.vladsch.flexmark.util.ast.Node;

/**
 * Parses Flexmark list nodes (BulletList / OrderedList) into DSML ListBlock trees.
 *
 * <p>Handles two responsibilities:
 * <ul>
 *   <li>{@link #parse} — iterates child ListItem nodes, creates DSML ListItems
 *       (including TaskListItems), delegates content parsing.</li>
 *   <li>{@link #parseListItemContent} — parses the interior of a single list item:
 *       first paragraph inlines go into the item's SoftPar, subsequent paragraphs
 *       become HardPars, and nested blocks (lists, blockquotes, code, tables, etc.)
 *       are dispatched to their respective parsers.</li>
 * </ul>
 */
public abstract class MD_ListBlockParser extends MD_StructuralBlockParser {

    public static void parse(ListBlock listBlock, Node node, ParsingContext ctx) {
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof com.vladsch.flexmark.ast.ListItem listItemNode) {
                ListItem item;
                if (listItemNode instanceof com.vladsch.flexmark.ext.gfm.tasklist.TaskListItem taskItem) {
                    item = ((BulletedList) listBlock).new TaskItem(listBlock, taskItem.isItemDoneMarker());
                } else {
                    item = listBlock.createItem();
                }
                parseListItemContent(item, listItemNode, ctx);
            }
        }
    }

    /**
     * Parse the content of a single Flexmark ListItem into our DSML ListItem.
     *
     * <p>First Paragraph's inlines go into the item's initial SoftPar (which already
     * has the bullet/number prefix). Subsequent Paragraphs become new HardPars in
     * the item's ownContent block. Nested lists, blockquotes, code blocks, tables,
     * definition lists, and horizontal rules are dispatched to their respective parsers.</p>
     */
    protected static void parseListItemContent(ListItem item, Node listItemNode, ParsingContext ctx) {
        boolean firstParagraph = true;
        for (Node child = listItemNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Paragraph) {
                if (firstParagraph) {
                    // First paragraph: inline content goes into the item's initial SoftPar
                    for (Node inlineNode = child.getFirstChild(); inlineNode != null; inlineNode = inlineNode.getNext()) {
                        MD_SoftParParser.parse(item.getSoftPar(), inlineNode, ctx);
                    }
                    firstParagraph = false;
                } else {
                    // Subsequent paragraphs: create HardPar in ownContent
                    HardPar hardPar = new HardPar(item.getOwnContent());
                    MD_HardParParser.parse(hardPar, child, ctx);
                }
            } else if (child instanceof BulletList) {
                BulletedList nestedList = new BulletedList(item);
                parse(nestedList, child, ctx);
                item.setChildList(nestedList);
            } else if (child instanceof OrderedList) {
                NumberedList nestedList = new NumberedList(item);
                parse(nestedList, child, ctx);
                item.setChildList(nestedList);
            } else if (child instanceof BlockQuote) {
                MD_BlockquoteParser.parse(new Blockquote(item), child, ctx);
            } else if (child instanceof FencedCodeBlock || child instanceof IndentedCodeBlock) {
                MD_CodeBlockParser.parse(new CodeBlock(item), child, ctx);
            } else if (child instanceof TableBlock) {
                MD_TableParser.parse(new Table(item), child, ctx);
            } else if (child instanceof DefinitionList) {
                MD_DefinitionListBlockParser.parse(new DefinitionListBlock(item), child, ctx);
            } else if (child instanceof ThematicBreak) {
                new HorizontalRule(item);
            } else {
                String text = extractPlainText(child);
                if (!text.isEmpty()) {
                    TextRun textRun = new TextRun(item.getSoftPar());
                    // textRun.setLogicalFontData(ctx.getFontData());
                    textRun.append(text);
                }
            }
        }
    }
}
