package com.sodol.japp.dsml.core;

public class OuterArea {
    public int left, right, top, height;
    
    public int getLeft() {
        return left;
    }

    public void setLeft(int left) {
        this.left = left;
    }

    public int getRight() {
        return right;
    }

    public void setRight(int right) {
        this.right = right;
    }

    public int getTop() {
        return top;
    }

    public void setTop(int top) {
        this.top = top;
    }

    public int getHeight() {
        return height;
    }

    public void setHeight(int height) {
        this.height = height;
    }

    public int getWidth() {
        return right - left;
    }

    public void setWidth(int w) {
        right = left + w;
    }

    public int getBottom() {
        return top + height - 1;
    }

    @Override
    public String toString() {
        return "OuterArea{" +
                "top=" + top +
                ", left=" + left +
                ", right=" + right +
                ", height=" + height +
                '}';
    }

    public boolean isPointInside(MouseInputData mid) {

        if (mid.mouseX < left) {
            return false;
        }

        if (mid.mouseX > right) {
            return false;
        }

        if (mid.mouseY < top) {
            return false;
        }

        if (mid.mouseY > getBottom()) {
            return false;
        }

        return true;

    }
}
