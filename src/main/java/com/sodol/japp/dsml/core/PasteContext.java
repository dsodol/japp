package com.sodol.japp.dsml.core;

public class PasteContext {

    protected boolean isCommonAncestorReached;
    protected DsmlGenericDocument doc;
    protected CharBoxRange range;
    protected AncestorChainItem currentChainItem;
    protected TextBlock pasteTarget;
    protected AncestorChain chainToPasteTarget;

    public PasteContext(DsmlGenericDocument doc, TextBlock pasteTarget) {
        this.doc = doc;

        this.pasteTarget = pasteTarget;
        this.chainToPasteTarget = pasteTarget.getAncestorChain();
        this.currentChainItem = chainToPasteTarget.first;

        String rangeStartId = doc.getDataAttribute("data-range-start");
        String rangeEndId = doc.getDataAttribute("data-range-end");

        if (rangeStartId == null || rangeEndId == null) {
            return;
        }

        SoftPar startSoftPar = (SoftPar) doc.findBlockById(rangeStartId);
        SoftPar endSoftPar = (SoftPar) doc.findBlockById(rangeEndId);

        if (startSoftPar == null || endSoftPar == null) {
            return;
        }

        TextRun.CharBox startBox = startSoftPar.textRuns.first.charBoxes.first;
        TextRun.CharBox endBox = endSoftPar.lastCharBox;  // EOL charbox
        doc.selectionRange = new CharBoxRange(startBox, endBox);


        this.range = doc.selectionRange;
    }


}
