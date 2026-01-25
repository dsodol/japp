package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.DS_Canvas;


public class CharGrid {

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
            this.width = fontRef.getCanvas().getCharWidth(ch);
        }

        public int getHeight() {
            return getFontMetrics().height();
        }

        public CharGridBox getNext() {
            return next;
        }

        public CharGridBox getPrevious() {
            return previous;
        }

        // It is assumed that the successor is not linked
        public void addSuccessor(CharGridBox successor) {
            if (this.next != null) {
                this.next.previous = successor;
                successor.next = this.next;
                successor.recalcWidth();
            }
            successor.previous = this;
            this.next = successor;
            recalcWidth();
            recalcPosition();
        }

        public void recalcPosition() {
            CharGridBox box;

            if (previous == null) {
                x = 0;
                column = 1;
                box = next;
            } else {
                box = this;
            }

            while (box != null) {
                box.x = box.previous.x + box.previous.getWidth();
                box.column = box.previous.column + 1;
                box = box.next;
            }
        }

        protected void recalcWidth() {
            if (next == null || next.fontRef != this.fontRef) {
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

        protected CharGridLine previous;
        protected CharGridLine next;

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

        public void append(CharGridBox box) {
            if (firstBox == null) {
                firstBox = box;
                lastBox = box;
                box.recalcPosition();
            } else {
                lastBox.addSuccessor(box);
                lastBox = box;
            }
            calcHeight();
        }

        public void append(char ch, DS_Canvas.FontRef fontRef) {
            append(new CharGridBox(ch, fontRef));
        }

        public CharGridLine getNext() {
            return next;
        }

        public CharGridLine getPrevious() {
            return previous;
        }

        public void addSuccessor(CharGridLine newLine) {
            if (this.next != null) {
                this.next.previous = newLine;
                newLine.next = this.next;
            }
            this.next = newLine;
            newLine.previous = this;
        }

        public CharGridLine addSuccessor() {
            CharGridLine newLine = new CharGridLine();
            addSuccessor(newLine);
            return newLine;
        }
    }


    protected CharGridLine firstLine;
    protected CharGridLine lastLine;


    public CharGridLine add() {
        CharGridLine line = new CharGridLine();
        if (firstLine == null) {
            firstLine = line;
            lastLine = line;
            return line;
        }
        lastLine.addSuccessor(line);
        lastLine = line;
        return line;
    }


}
