package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import org.eclipse.swt.graphics.FontData;

public class FontDataCfg implements DS_Cfg {

    @DS_ORM protected String name;
    @DS_ORM protected int height;
    @DS_ORM protected int style;

    public FontDataCfg() {
        this.name = "Segoe UI";
        this.height = 12;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getHeight() {
        return height;
    }

    public void setHeight(int height) {
        this.height = height;
    }

    public int getStyle() {
        return style;
    }

    public void setStyle(int style) {
        this.style = style;
    }

    public void fromFontData(FontData fd) {
        this.name = fd.getName();
        this.height = fd.getHeight();
        this.style = fd.getStyle();
    }

    public FontData toFontData() {
        return new FontData(name, height, style);
    }

    @Override
    public String toString() {
        return "FontDataCfg{" +
                "height=" + height +
                ", name='" + name + '\'' +
                ", style=" + style +
                '}';
    }
}
