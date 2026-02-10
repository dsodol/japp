package com.sodol.japp.dsml.core;

import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;
import org.jsoup.nodes.Element;

public class HardPar extends ContinuousSemanticBlock {
    public HardPar(StructuralBlock parent) {
        super(parent);
        initIndents();
    }

    public HardPar(StructuralBlock parent, String id) {
        super(parent, id);
        initIndents();
    }

    public HardPar(StructuralBlock parent, boolean autoAdd) {
        super(parent, autoAdd);
    }

    private void initIndents() {
        this.indents.top = getFontRef().getCharacterBodyHeight() / 2;
        this.indents.bottom = getFontRef().getCharacterBodyHeight() / 2;
    }

    public static HardPar createWithText(StructuralBlock parent, String text, FontStyle fontData) {
        HardPar hardPar = new HardPar(parent);
        SoftPar softPar = new SoftPar(hardPar);
        TextRun textRun = new TextRun(softPar);
        textRun.append(text);
        return hardPar;
    }

    public static HardPar createWithText(StructuralBlock parent, String text) {
        HardPar hardPar = new HardPar(parent);
        SoftPar softPar = new SoftPar(hardPar);
        new TextRun(softPar).append(text);
        return hardPar;
    }

    @Override
    protected String getHtmlTag() {
        return "p";
    }

    public void parse(Element el, FontStyle fontStyle) {
/*
        SoftPar currentSoftPar = new SoftPar(this);

        for (Node node : el.childNodes()) {
            if (node instanceof Element child && child.tagName().equals("br")) {
                // br starts a new SoftPar
                currentSoftPar = new SoftPar(this);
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
                SoftPar newSoftPar = new SoftPar(this);  // Auto-add handles undo snapshot
                document.focusedSoftPar = newSoftPar;
                newSoftPar.onFocusReceived();
                return;
            }
        }

        super.handleKeyEvent(ancestorChainItem, event);
    }

}
