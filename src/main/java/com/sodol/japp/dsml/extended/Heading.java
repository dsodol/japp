package com.sodol.japp.dsml.extended;

import com.sodol.japp.dsml.core.*;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;

public class Heading extends HardPar {

    protected int level;

    public Heading(StructuralBlock parent, String id) {
        super(parent, id);
        if (id == null) {
            init();
        }
    }

    public void init() {
        SoftPar sp = new SoftPar(this, null);
        add(sp);
        setLevel(1);
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
        int fontSize = switch (level) {
            case 1 -> 20;
            case 2 -> 16;
            case 3 -> 14;
            default -> 12;
        };

        CascadingTextStyle cts = new CascadingTextStyle();
        cts.getFontStyle().setSize((int) (fontSize));
        cts.getFontStyle().setBold(true);
        this.setCascadingTextStyle(cts);
    }

    @Override
    protected void buildTitleBarContextMenu(Menu menu, Runnable changeNotificationCallback) {
        MenuItem convertItem = new MenuItem(menu, SWT.PUSH);
        convertItem.setText("Convert to Paragraph");
        convertItem.addListener(SWT.Selection, event -> {
            StructuralBlock parent = (StructuralBlock) getParent();
            int index = this.indexInParentsChildren;

            HardPar hardPar = new HardPar(parent, null);

            for (TextBlock child : this.children) {
                child.setParent(hardPar);
                hardPar.add((BlockWithOwnHeight) child);
            }

            parent.removeChild(this, false);
            parent.insertChildAt(index, hardPar, true);
            document.markContentChanged(null);
            if (changeNotificationCallback != null) {
                changeNotificationCallback.run();
            }

        });

        super.buildTitleBarContextMenu(menu, changeNotificationCallback);
    }
}
