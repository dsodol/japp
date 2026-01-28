package com.sodol.japp.dsml;

import java.util.ArrayList;
import java.util.List;
import java.util.Stack;

public class RenderContext {
    int width;
    int height;

    Stack<Integer> leftIndent = new Stack<>();
    Stack<Integer> rightIndent = new Stack<>();

    int mouseX;
    int mouseY;
    List<TextBlock> mousePath = new ArrayList<>();

    SoftPar.PhysicalTextLine mouseHitLine;
    SoftPar.SubTextRun mouseHitSubTextRun;
    SoftPar.SubTextRun.CharBox mouseHitCharBox;

    //CharGrid charGrid;

    public RenderContext() {
        leftIndent.push(0);
        rightIndent.push(0);
    }

    void pushLeft(int value) {
        int v0 = 0;
        if (leftIndent.empty()) {
            leftIndent.push(value);
        } else {
            v0 = leftIndent.peek();
            leftIndent.push(v0 + value);
        }
    }

    void pushRight(int value) {
        int v0 = 0;
        if (rightIndent.empty()) {
            rightIndent.push(value);
        } else {
            v0 = rightIndent.peek();
            rightIndent.push(v0 + value);
        }

    }


    //int currentLeftIndent;
    //int currentRightIndent;
    int y;
    int x;
}
