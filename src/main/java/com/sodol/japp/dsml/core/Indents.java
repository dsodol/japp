package com.sodol.japp.dsml.core;

public class Indents {
    public int left, right, top, bottom;

    public int getWidth() {
        return right - left;
    }
}
