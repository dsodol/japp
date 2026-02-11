package com.sodol.japp.dsml.dsml_md;

import com.sodol.japp.dsml.core.HtmlWhitespaceNormalizer;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.TextRun;
import com.sodol.japp.ui.FontStyle;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class BulletedList extends ListBlock {

    public BulletedList(StructuralBlock parent, String id) {
        super(parent, id);
    }

    public void parse(Element el, FontStyle fontData) {
        for (Node node : el.childNodes()) {
            HtmlWhitespaceNormalizer.normalizeBlock(el);
            Item item = new Item(this, null);
            add(item);

            if (node instanceof Element element) {
                item.setText(element.text());
            }
        }
    }

    @Override
    public ListItem createItem() {
        Item item = new Item(this, null);
        add(item);
        return item;
    }

    public class Item extends ListItem {
        public Item(StructuralBlock parent, String id) {
            super(parent, id);
            TextRun tr = new TextRun(softPar, null);
            softPar.addTextRun(tr);
            tr.append("• ");
        }
    }

    public class TaskItem extends ListItem {
        public TaskItem(StructuralBlock parent, String id, boolean isDone) {
            super(parent, id);
            TextRun tr = new TextRun(softPar, null);
            softPar.addTextRun(tr);
            tr.append(isDone ? "[x] " : "[ ] ");
        }
    }
}
