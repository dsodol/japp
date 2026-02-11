package com.sodol.japp.dsml.md_parser;

import com.sodol.japp.dsml.dsml_md.BulletedList;
import com.sodol.japp.dsml.dsml_md.ListBlock;
import com.sodol.japp.dsml.dsml_md.ListItem;
import com.sodol.japp.dsml.core.TextBlock;
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListItem;
import com.vladsch.flexmark.util.ast.Node;

/**
 * Parses Flexmark BulletList / OrderedList nodes into DSML ListBlock trees.
 * <p>
 * Iterates ListItem children, creates DSML ListItems (including TaskItems),
 * and delegates each item's interior parsing to MD_Parser_ListItemContent.
 */
public class MD_Parser_ListBlock extends MD_Parser_StructuralBlock {

    public MD_Parser_ListBlock(MD_Parser parent, TextBlock textBlock, Node node) {
        super(parent, textBlock, node);
    }

    @Override
    public void parse() {
        ListBlock listBlock = (ListBlock) textBlock;

        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof com.vladsch.flexmark.ast.ListItem listItemNode) {
                ListItem item;
                if (listItemNode instanceof TaskListItem taskItem) {
                    item = ((BulletedList) listBlock).new TaskItem(listBlock, null, taskItem.isItemDoneMarker());
                    listBlock.add(item);
                } else {
                    item = listBlock.createItem();  // createItem() now adds the item
                }

                MD_Parser_ListItemContent p = new MD_Parser_ListItemContent(this, item, child);

                p.parse();
            }
        }
    }
}
