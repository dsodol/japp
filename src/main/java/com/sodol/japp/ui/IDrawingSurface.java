package com.sodol.japp.ui;

import com.sodol.infra.windows.GDI32;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

public interface IDrawingSurface {
    DS_Canvas.FontRef registerFont(FontData fd);

    void setFont(IFontRef font);

    IFontRef getDefaultFont();

    void setBackgroundColor(int r, int g, int b);

    void setFillColor(int r, int g, int b);

    void setLineColor(int r, int g, int b);

    void setTextColor(int r, int g, int b);

    void setTextColor(int colorRef);

    void paint();

    void fillBackground();

    void fillRect(int x, int y, int width, int height);

    void fillRect(int x, int y, int width, int height, int colorRef);

    void drawLine(int x1, int y1, int x2, int y2);

    void drawLine(int x1, int y1, int x2, int y2, int colorRef);


    void drawChar(int x, int y, char c);

    void drawChar(int x, int y, char c, int colorRef);

    void drawText(int x, int y, String s);

    void drawText(int x, int y, String s, int colorRef);

    int getTextWidth(String s);

    int getCharWidth(char c);

    int getTextHeight();

    int getTextHeight(DS_Canvas.FontRef font);

    GDI32.TextMetrics getTextMetrics(Font font);

    GDI32.TextMetrics getTextMetrics(DS_Canvas.FontRef fontRef);

    int[] getCharacterPositions(String text, DS_Canvas.FontRef font);

    int getCanvasWidth();

    int getCanvasHeight();

    int getPhysicalHeight();

    int getPhysicalWidth();
}
