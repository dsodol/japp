package com.sodol.japp.dsml.core;

import java.util.Stack;

public class RenderContext {
    int width;
    int height;

    Stack<Integer> leftIndent = new Stack<>();
    Stack<Integer> rightIndent = new Stack<>();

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
