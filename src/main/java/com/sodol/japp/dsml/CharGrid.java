package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.DS_Canvas;

import java.util.ArrayList;

public class CharGrid extends ArrayList<CharGrid.CharGridLine> {

    public class CharGridLine extends ArrayList<CharGridLine.CharGridBox> {

        public class CharGridBox {
            public final char ch;

            // note it is mutable: the box can shift within the line
            public int x;           // X position within line
            public int column;

            // note it is mutable: depends on the next char due to kerning
            public int width;

            public final DS_Canvas.FontRef fontRef;

            //public final TextBlock owner;  // back-reference for debugging/traceability

            public CharGridBox(char ch, int column, int x, DS_Canvas.FontRef fontRef) {
                this.ch = ch;
                this.column = column;
                this.x = x;
                this.fontRef = fontRef;
                this.width = fontRef.getMetrics().aveCharWidth();
            }

            public char getCh() {
                return ch;
            }

            public DS_Canvas.FontRef getFontRef() {
                return fontRef;
            }

            public GDI32.TextMetrics getFontMetrics() {
                return fontRef.getMetrics();
            }

            public int getColumn() {
                return column;
            }

            public void setColumn(int column) {
                this.column = column;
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
        }

    }

}
