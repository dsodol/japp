package com.sodol.japp.dsml.extended;

import com.sodol.japp.dsml.core.HtmlWhitespaceNormalizer;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.TextRun;
import com.sodol.japp.ui.FontStyle;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class BulletedList extends ListBlock {

    public BulletedList(StructuralBlock parent) {
        super(parent);
    }

    public void parse(Element el, FontStyle fontData) {
        for (Node node : el.childNodes()) {
            HtmlWhitespaceNormalizer.normalizeBlock(el);
            Item item = new Item(this);

            if (node instanceof Element element) {
                item.setText(element.text());
            }
        }
    }

    @Override
    public ListItem createItem() {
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
