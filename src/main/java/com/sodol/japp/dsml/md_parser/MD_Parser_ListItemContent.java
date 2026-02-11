package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.dsml_md.BulletedList;
import com.sodol.japp.dsml.dsml_md.ListItem;
import com.sodol.japp.dsml.dsml_md.NumberedList;
import com.sodol.japp.dsml.core.TextBlock;
import com.vladsch.flexmark.ast.BulletList;
import com.vladsch.flexmark.ast.OrderedList;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.util.ast.Node;

/**
 * Parses the block-level content inside a single list item.
 * <p>
 * Extends MD_Parser_StructuredSemanticBlock with the textBlock set to
 * item.getOwnContent() — so the inherited parseChild() dispatch creates
 * blocks (paragraphs, blockquotes, code blocks, etc.) inside the item's
 * content area automatically.
 * <p>
 * Overrides parseChild() for three list-item-specific behaviors:
 * - First paragraph: inlines go into the item's existing SoftPar (with bullet prefix)
 * - Nested BulletList: creates list under the item and calls setChildList()
 * - Nested OrderedList: same
 * <p>
 * Everything else delegates to super.parseChild().
 */
public class MD_Parser_ListItemContent extends MD_Parser_StructuredSemanticBlock {

    private final ListItem item;
    private boolean firstParagraph = true;

    public MD_Parser_ListItemContent(MD_Parser parent, ListItem item, Node listItemNode) {
        super(parent, item.getOwnContent(), listItemNode);
        this.item = item;
    }

    @Override
    public TextBlock parseChild(Node childNode) {
        if (childNode instanceof Paragraph p && firstParagraph) {

            //item.getSoftPar().setText(p.getChars().unescape());

            //HardPar hardPar = new HardPar(item.getOwnContent());
            new MD_Parser_ContinuousSemanticBlock(this, item.getFirstParagraph(), childNode, item.getSoftPar())
                    .parse();

            firstParagraph = false;
            return item.getOwnContent();
        }

        if (childNode instanceof BulletList) {
            BulletedList nestedList = new BulletedList(item, null);
            item.add(nestedList);
            new MD_Parser_ListBlock(this, nestedList, childNode).parse();
            item.setChildList(nestedList);
            return nestedList;
        }

        if (childNode instanceof OrderedList) {
            NumberedList nestedList = new NumberedList(item, null);
            item.add(nestedList);
            new MD_Parser_ListBlock(this, nestedList, childNode).parse();
            item.setChildList(nestedList);
            return nestedList;
        }

        return super.parseChild(childNode);
    }
}
