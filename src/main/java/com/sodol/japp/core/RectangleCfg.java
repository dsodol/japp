package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import org.eclipse.swt.graphics.Rectangle;

public class RectangleCfg implements DS_Cfg {

    @DS_ORM
    protected int x;
    @DS_ORM protected int y;
    @DS_ORM protected int width;
    @DS_ORM protected int height;

    public int getHeight() {
        return height;
    }

    public void setHeight(int height) {
        this.height = height;
    }

    public int getWidth() {
        return width;
    }

    public void setWidth(int width) {
        this.width = width;
    }

    public int getX() {
        return x;
    }

    public void setX(int x) {
        this.x = x;
    }

    public int getY() {
        return y;
    }

    public void setY(int y) {
        this.y = y;
    }

    public void fromRectangle(Rectangle r) {
        this.x = r.x;
        this.y = r.y;
        this.width = r.width;
        this.height = r.height;
    }

    public Rectangle toRectangle() {
        return new Rectangle(x, y, width, height);
    }
}
