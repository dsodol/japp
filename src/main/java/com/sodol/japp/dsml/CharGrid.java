package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.DS_Canvas;

import java.util.ArrayList;
import java.util.LinkedList;

public class CharGrid extends ArrayList<CharGrid.CharGridLine> {

    /*
        The char box always exists in a grid.
        However, it can move from one line to another.
     */

    public static class CharGridBox {

        CharGridBox previous;
        CharGridBox next;

        public final char ch;

        // note it is mutable: the box can shift within the line
        public int x;           // X position within line
        public int column;

        // note it is mutable: depends on the next char due to kerning
        public int width;

        public final DS_Canvas.FontRef fontRef;

        //public final TextBlock owner;  // back-reference for debugging/traceability

        public CharGridBox(char ch, DS_Canvas.FontRef fontRef) {
            this(ch, 0, 0, fontRef);
        }

        public CharGridBox(char ch, int column, int x, DS_Canvas.FontRef fontRef) {
            this.ch = ch;
            this.column = column;
            this.x = x;
            this.fontRef = fontRef;
            this.width = fontRef.getMetrics().aveCharWidth();
        }

        public int getHeight() {
            return getFontMetrics().height();
        }

        public CharGridBox getNext() {
            return next;
        }

        public void setNext(CharGridBox next) {
            if (this.next == next) {
                return;
            }
            this.next = next;
            if (next.fontRef!=this.fontRef) {
                this.width = fontRef.getCanvas().getCharWidth(ch);
                return;
            }
            StringBuilder sb = new StringBuilder();
            sb.append(this.ch);
            sb.append(next.ch);
            String s = sb.toString();
            int[] widths = fontRef.getCanvas().getCharacterPositions(s, fontRef);
            this.width = widths[0];
        }

        public CharGridBox getPrevious() {
            return previous;
        }

        public void setPrevious(CharGridBox previous) {
            if (this.previous==previous) {
                return;
            }
            this.previous = previous;
            previous.setNext(this);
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
    } // CharGridBox

    public class CharGridLine {

        protected CharGridBox firstBox;
        protected CharGridBox lastBox;

        protected int height;

        protected void calcHeight() {
            height = 0;
            CharGridBox box = firstBox;
            while (box!=null) {
                if (box.getHeight()>height) {
                    height = box.getHeight();
                }
                box = box.getNext();
            }
        }

        public void append(char ch, DS_Canvas.FontRef fontRef) {
            CharGridBox box = new CharGridBox(ch, fontRef);
            box.width = fontRef.getCanvas().getCharWidth(ch);
            if (firstBox==null) {
                firstBox = box;
                lastBox = box;
            }
            else {
                box.setPrevious(lastBox);
                lastBox = box;
            }
            calcHeight();
        }

    }

    public CharGridLine add() {
        return new CharGridLine();
    }

}
