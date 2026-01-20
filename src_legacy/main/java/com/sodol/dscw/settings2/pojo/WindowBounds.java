package com.sodol.dscw.settings2.pojo;

import com.sodol.dscw.settings2.DS_ORM;

/**
 * Window position and size. Designed to be flattened into parent settings.
 *
 * <p>When used with {@code shouldFlatten("bounds") = true}, columns become:
 * {@code bounds_x}, {@code bounds_y}, {@code bounds_width}, {@code bounds_height}
 *
 * <pre>{@code
 * public class MyFrameSettings implements DS_SingleRowSettings {
 *     protected WindowBounds bounds = new WindowBounds();
 *
 *     @Override
 *     public boolean shouldFlatten(String fieldName) {
 *         return "bounds".equals(fieldName);
 *     }
 * }
 * }</pre>
 */
public class WindowBounds {

    @DS_ORM protected int x = 100;
    @DS_ORM protected int y = 100;
    @DS_ORM protected int width = 800;
    @DS_ORM protected int height = 600;

    public WindowBounds() {}

    public WindowBounds(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public int getX() { return x; }
    public void setX(int x) { this.x = x; }

    public int getY() { return y; }
    public void setY(int y) { this.y = y; }

    public int getWidth() { return width; }
    public void setWidth(int width) { this.width = width; }

    public int getHeight() { return height; }
    public void setHeight(int height) { this.height = height; }

    public void set(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    @Override
    public String toString() {
        return "WindowBounds{x=" + x + ", y=" + y + ", width=" + width + ", height=" + height + "}";
    }
}
