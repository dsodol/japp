package com.sodol.japp.dsml.dsml_md;

import com.sodol.japp.dsml.core.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class NumberedList extends ListBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public NumberedList(StructuralBlock parent, String id) {
        super(parent, id);
    }

    @Override
    public BlockWithOwnHeight add(BlockWithOwnHeight child) {
        if (child instanceof NumberedList.Item item) {
            if (children.size() > 0) {
                item.previous = (ListItem) children.getLast();
            }
        } else {
            log.warn("Cannot add: {}", child);
            return null;
        }
        return super.add(child);
    }

    @Override
    public ListItem createItem() {
        Item item = new Item(this, null);
        add(item);
        return item;
    }

    public class Item extends ListItem {

        public int getOrdinal() {
            if (previous == null) {
                return 1;
            } else {
                return ((NumberedList.Item) previous).getOrdinal() + 1;
            }
        }

        public Item(StructuralBlock parent, String id) {
            super(parent, id);
            TextRun tr = new TextRun(softPar, null);
            softPar.addTextRun(tr);
            tr.append(getOrdinal() + ". ");
        }
    }
}
