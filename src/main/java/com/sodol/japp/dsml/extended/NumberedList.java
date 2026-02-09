package com.sodol.japp.dsml.extended;

import com.sodol.japp.dsml.core.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class NumberedList extends ListBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public NumberedList(StructuralBlock parent) {
        super(parent);
    }

    @Override
    protected BlockWithOwnHeight add(BlockWithOwnHeight child) {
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
        return new Item(this);
    }

    public class Item extends ListItem {

        public int getOrdinal() {
            if (previous == null) {
                return 1;
            } else {
                return ((NumberedList.Item) previous).getOrdinal() + 1;
            }
        }

        public Item(StructuralBlock parent) {
            super(parent);
            new TextRun(softPar).append(getOrdinal() + ". ");
        }
    }
}
