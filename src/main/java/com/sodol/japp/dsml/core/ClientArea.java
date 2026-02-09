package com.sodol.japp.dsml.core;

public class ClientArea {
    // these are provided to calcClientAreaDimensions
    protected int left, right, top;

    // these are calculated in calcClientAreaDimensions
    protected int actualHeight, actualWidth;

    public int getAvailableWidth() {
        return right - left;
    }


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

    public int getActualHeight() {
        return actualHeight;
    }

    public void setActualHeight(int actualHeight) {
        this.actualHeight = actualHeight;
    }

    public int getActualWidth() {
        return actualWidth;
    }

    public void setActualWidth(int actualWidth) {
        this.actualWidth = actualWidth;
    }

    public void setAvailableWidth(int width) {
        this.right = left + width;
    }

    @Override
    public String toString() {
        return "ClientArea{" +
                "top=" + top +
                ", left=" + left +
                ", right=" + right +
                ", actualWidth=" + actualWidth +
                ", actualHeight=" + actualHeight +
                '}';
    }

    public int getBottom() {
        return top + actualHeight - 1;
    }

}
