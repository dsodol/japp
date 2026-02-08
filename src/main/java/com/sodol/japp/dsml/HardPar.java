package com.sodol.japp.dsml;

import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

public class HardPar extends ContinuousSemanticBlock {
    public HardPar(StructuralBlock parent) {
        super(parent);
        initIndents();
    }

    public HardPar(StructuralBlock parent, String id) {
        super(parent, id);
        initIndents();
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
            if (event.keyCode == SWT.CR && (event.stateMask & SWT.SHIFT) != 0) {
                SoftPar newSoftPar = new SoftPar(this);
                document.focusedSoftPar = newSoftPar;
                newSoftPar.onFocusReceived();
                document.markContentChanged();
                return;
            }
        }

        super.handleKeyEvent(ancestorChainItem, event);
    }

}
