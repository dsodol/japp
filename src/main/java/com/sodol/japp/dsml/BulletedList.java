package com.sodol.japp.dsml;

import com.sodol.japp.ui.LogicalFontData;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class BulletedList extends ListBlock {

    public BulletedList(StructuralBlock parent) {
        super(parent);
    }

    protected void parse(Element el, LogicalFontData fontData) {
        for (Node node : el.childNodes()) {
            HtmlWhitespaceNormalizer.normalizeBlock(el);
            Item item = new Item(this);

            if (node instanceof Element element) {
                item.setText(element.text());
            }
        }
    }

    @Override
    protected ListItem createItem() {
        return new Item(this);
    }

    public class Item extends ListItem {
        public Item(StructuralBlock parent) {
            super(parent);
            new TextRun(softPar).append("• ");
        }
    }

    public class TaskItem extends ListItem {
        public TaskItem(StructuralBlock parent, boolean isDone) {
            super(parent);
            new TextRun(softPar).append(isDone ? "[x] " : "[ ] ");
        }
    }
}
