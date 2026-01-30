package com.sodol.japp.dsml;

import com.sodol.japp.ui.LogicalFontData;
import com.vladsch.flexmark.ast.*;
import com.vladsch.flexmark.ext.definition.DefinitionList;
import com.vladsch.flexmark.ext.tables.TableBlock;

import java.util.List;

public abstract class ListBlock extends StructuralBlock {
    public ListBlock(StructuralBlock parent) {
        super(parent);
        this.indents.left = getFontRef().getTextWidth("WW");
    }

    @SuppressWarnings("unchecked")
    public List<ListItem> getListItems() {
        return (List<ListItem>) (List<?>) children;
    }

    public void parseMarkdown(com.vladsch.flexmark.util.ast.Node node, LogicalFontData fontData) {
        for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof com.vladsch.flexmark.ast.ListItem listItemNode) {
                ListItem item;
                if (listItemNode instanceof com.vladsch.flexmark.ext.gfm.tasklist.TaskListItem taskItem) {
                    item = ((BulletedList) this).new TaskItem(this, taskItem.isItemDoneMarker());
                } else {
                    item = createItem();
                }
                parseListItemContent(item, listItemNode, fontData);
            }
        }
    }

    /**
     * Parse the content of a flexmark ListItem into our ListItem.
     * Handles text content (Paragraph) and nested lists (BulletList/OrderedList).
     */
    protected void parseListItemContent(ListItem item, com.vladsch.flexmark.ast.ListItem listItemNode, LogicalFontData fontData) {
        for (com.vladsch.flexmark.util.ast.Node child = listItemNode.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof Paragraph) {
                // Text content goes into the item's ownContent
                // Iterate through Paragraph's children (inline nodes)
                for (com.vladsch.flexmark.util.ast.Node inlineNode = child.getFirstChild();
                     inlineNode != null;
                     inlineNode = inlineNode.getNext()) {
                    item.softPar.parseMarkdownNode(inlineNode, fontData);
                }
            } else if (child instanceof BulletList) {
                // Nested bulleted list
                BulletedList nestedList = new BulletedList(item);
                nestedList.parseMarkdown(child, fontData);
                item.setChildList(nestedList);
            } else if (child instanceof OrderedList) {
                // Nested numbered list
                NumberedList nestedList = new NumberedList(item);
                nestedList.parseMarkdown(child, fontData);
                item.setChildList(nestedList);
            } else if (child instanceof BlockQuote) {
                Blockquote blockquote = new Blockquote(item);
                blockquote.parseMarkdown(child, fontData);
            } else if (child instanceof FencedCodeBlock || child instanceof IndentedCodeBlock) {
                CodeBlock codeBlock = new CodeBlock(item);
                codeBlock.parseMarkdown(child, fontData);
            } else if (child instanceof TableBlock) {
                Table table = new Table(item);
                table.parseMarkdown(child, fontData);
            } else if (child instanceof DefinitionList) {
                DefinitionListBlock defList = new DefinitionListBlock(item);
                defList.parseMarkdown(child, fontData);
            } else if (child instanceof ThematicBreak) {
                new HorizontalRule(item);
            } else {
                String text = extractPlainText(child);
                if (!text.isEmpty()) {
                    TextRun textRun = new TextRun(item.softPar);
                    textRun.setLogicalFontData(fontData);
                    textRun.append(text);
                }
            }
        }
    }

    protected abstract ListItem createItem();
}
