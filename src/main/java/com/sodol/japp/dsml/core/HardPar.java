package com.sodol.japp.dsml.core;

import com.sodol.japp.dsml.extended.Heading;
import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.jsoup.nodes.Element;

import java.util.Map;

public class HardPar extends ContinuousSemanticBlock {

    protected HorizontalAlignment horizontalAlignment = HorizontalAlignment.LEFT;

    public HardPar(StructuralBlock parent, String id) {
        super(parent, id);
        initIndents();
    }

    private void initIndents() {
        this.indents.top = getFontRef().getCharacterBodyHeight() / 2;
        this.indents.bottom = getFontRef().getCharacterBodyHeight() / 2;
    }

    public static HardPar createWithText(StructuralBlock parent, String text, FontStyle fontData) {
        HardPar hardPar = new HardPar(parent, null);
        parent.add(hardPar);
        SoftPar softPar = new SoftPar(hardPar, null);
        softPar.setHorizontalAlignment(hardPar.horizontalAlignment);
        hardPar.add(softPar);
        TextRun textRun = new TextRun(softPar, null);
        softPar.addTextRun(textRun);
        textRun.append(text);
        return hardPar;
    }

    public static HardPar createWithText(StructuralBlock parent, String text) {
        HardPar hardPar = new HardPar(parent, null);
        parent.add(hardPar);
        SoftPar softPar = new SoftPar(hardPar, null);
        softPar.setHorizontalAlignment(hardPar.horizontalAlignment);
        hardPar.add(softPar);
        TextRun tr = new TextRun(softPar, null);
        softPar.addTextRun(tr);
        tr.append(text);
        return hardPar;
    }

    @Override
    protected String getHtmlTag() {
        return "div";
    }

    public void parse(Element el, FontStyle fontStyle) {
/*
        SoftPar currentSoftPar = new SoftPar(this, null);
        add(currentSoftPar);

        for (Node node : el.childNodes()) {
            if (node instanceof Element child && child.tagName().equals("br")) {
                // br starts a new SoftPar
                currentSoftPar = new SoftPar(this, null);
                add(currentSoftPar);
            } else {
                currentSoftPar.parseNode(node, fontStyle);
            }
        }
*/
    }

    @Override
    public void handleKeyEvent(AncestorChainItem ancestorChainItem, Event event) {
        if (ancestorChainItem.getNextBlock() instanceof SoftPar softPar && ancestorChainItem.beforeLast()) {

            // backspace
            if (event.keyCode == SWT.BS) {
                if (softPar.caretBox.isFirst()) {
                    int i = softPar.indexInParentsChildren;
                    if (i > 0 && children.get(i - 1) instanceof SoftPar prevSoftPar) {

                        //document.markContentChanged(softPar);
                        //document.prepareSnapshot(prevSoftPar);

                        TextRun run = softPar.textRuns.first;

                        TextRun.CharBox newCaretBox = null;

                        // the last is EOL, no need to copy that
                        while (run != softPar.textRuns.last) {
                            TextRun newTextRun = run.copyTo(prevSoftPar);
                            prevSoftPar.addTextRun(newTextRun);
                            if (newCaretBox == null) {
                                newCaretBox = newTextRun.charBoxes.first;
                            }
                            run = run.next;
                        }

                        this.removeChild(softPar, true);
                        if (newCaretBox != null) {
                            document.focusedSoftPar = prevSoftPar;
                            prevSoftPar.caretBox = newCaretBox;
                        } else {
                            prevSoftPar.onFocusReceivedFromDown(-1);
                        }
                        document.markContentChanged(null);
                    }

                    return;
                }
            }

            if (event.keyCode == SWT.CR && (event.stateMask & SWT.SHIFT) != 0) {
                SoftPar newSoftPar = new SoftPar(this, null);
                newSoftPar.setHorizontalAlignment(this.horizontalAlignment);
                add(newSoftPar);
                document.focusedSoftPar = newSoftPar;
                newSoftPar.onFocusReceived();
                return;
            }
        }

        super.handleKeyEvent(ancestorChainItem, event);
    }

    public HorizontalAlignment getHorizontalAlignment() {
        return horizontalAlignment;
    }

    public void setHorizontalAlignment(HorizontalAlignment alignment) {
        this.horizontalAlignment = alignment;
        // Propagate to all child SoftPars
        for (TextBlock child : children) {
            if (child instanceof SoftPar softPar) {
                softPar.setHorizontalAlignment(alignment);
            }
        }
    }

    @Override
    public Map<String, String> getAttributes(ToHtmlContext ctx) {
        Map<String, String> result = super.getAttributes(ctx);
        if (horizontalAlignment != HorizontalAlignment.LEFT) {
            appendStyleProperty(result, "text-align: " + horizontalAlignment.name().toLowerCase() + ";");
        }
        return result;
    }

    @Override
    protected void buildTitleBarContextMenu(Menu menu, Runnable changeNotificationCallback) {
        MenuItem convertItem = new MenuItem(menu, SWT.PUSH);
        convertItem.setText("Convert to Heading");
        convertItem.addListener(SWT.Selection, event -> {
            StructuralBlock parent = (StructuralBlock) getParent();
            int index = this.indexInParentsChildren;

            // Create Heading (auto-creates one SoftPar via init())
            Heading heading = new Heading(parent, null);

            // Clear auto-created SoftPar, transfer our children
            heading.children.clear();
            for (TextBlock child : this.children) {
                child.setParent(heading);
                heading.children.add((BlockWithOwnHeight) child);
            }

            // Replace in tree
            parent.removeChild(this, false);
            parent.insertChildAt(index, heading, true);
            document.markContentChanged(null);
            if (changeNotificationCallback != null) {
                changeNotificationCallback.run();
            }
        });

        super.buildTitleBarContextMenu(menu, changeNotificationCallback);
    }
}
