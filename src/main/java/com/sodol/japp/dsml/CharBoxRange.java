package com.sodol.japp.dsml;

public class CharBoxRange {

    // start is always less or equals end
    protected TextRun.CharBox start;
    protected TextRun.CharBox end;

    protected BlockPairChains chains;
    protected StructuralBlock commonAncestor;

    public CharBoxRange(TextRun.CharBox a, TextRun.CharBox b) {
        start = a;
        end = b;

        if (!isProperOrder()) {
            TextRun.CharBox c = end;
            end = start;
            start = c;
            chains.exchangeBandA();
        }

    }

    protected boolean isProperOrder() {
        if (start.getSoftPar() == end.getSoftPar()) {
            boolean result = start.getSoftPar().isCharBoxBefore(start, end);
            return result;
        } else {
            chains = new BlockPairChains(start.getSoftPar(), end.getSoftPar());
            commonAncestor = (StructuralBlock) chains.getCommonAncestor();
            boolean result = commonAncestor.isABeforeB(chains);
            return result;
        }

    }
}
