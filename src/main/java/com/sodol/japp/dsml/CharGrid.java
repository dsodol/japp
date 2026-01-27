package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

import java.util.ArrayList;

public class CharGrid extends ArrayList<CharGrid.Line> {

    public class Line extends ArrayList<Line.Box> {

        public class Box {

            protected int index; // index in the line

            protected final char ch;

            protected int x;           // X position within line

            // note it is mutable: depends on the next char due to kerning
            protected int width;

            protected final IFontRef fontRef;

            private Box(char ch, IFontRef fontRef) {
                this.ch = ch;
                this.fontRef = fontRef;
                //recalcWidth();
            }

            public Line getLine() {
                return Line.this;
            }

            public void render(IDrawingSurface canvas, int x, int y) {
                // Baseline alignment: offset based on ascent difference
                int drawY = y + (getLine().getAscent() - fontRef.getAscent());

                canvas.setFont(fontRef);
                canvas.setTextColor(GDI32.RGB(0, 0, 0));
                canvas.drawChar(x, drawY, ch);
            }

            protected void calcWidthFromPair(char secondChar) {
                StringBuilder sb = new StringBuilder();
                sb.append(this.ch);
                sb.append(secondChar);
                String s = sb.toString();
                int[] widths = fontRef.getCharacterPositions(s);
                this.width = widths[0];
            }

            public boolean isLast() {
                return index == getLine().size() - 1;
            }

            private Box getNext() {
                return getLine().get(index + 1);
            }

            protected void recalcWidth() {
                if (isLast()) {
                    calcWidthFromPair(',');
                    return;
                }

                if (getNext().fontRef != this.fontRef) {
                    calcWidthFromPair(',');
                }

                calcWidthFromPair(getNext().ch);
            }

            public char getCh() {
                return ch;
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

            public IFontRef getFontRef() {
                return fontRef;
            }

            public int getIndex() {
                return index;
            }
        } // CharGridBox

        boolean isComplete;

        protected int height;
        protected int ascent;

        public int getAscent() {
            return ascent;
        }

        public int getHeight() {
            return height;
        }

        public Box addBox(char ch, IFontRef fontRef) {
            Box box = new Box(ch, fontRef);
            this.add(box);
            box.recalcWidth();
            if (this.size() > 1) {
                Box prev = this.get(this.size() - 2);
                prev.recalcWidth();
            }
            return box;
        }

        public void complete() {
            for (int i = 0; i < size(); i++) {
                Box box = get(i);
                if (box.getFontRef().getAscent() > ascent) {
                    ascent = box.getFontRef().getAscent();
                }
                if (box.getFontRef().getHeight() > getHeight()) {
                    height = box.getFontRef().getHeight();
                }
                if (i > 0) {
                    box.x = get(i - 1).x + get(i - 1).width;
                }
            }
            isComplete = true;
        }

        public int getWidth() {

            if (!isComplete) {
                complete();
            }

            if (size() == 0) {
                return 0;
            }

            return getLast().x + getLast().getWidth();
        }

    } // Line

    public Line addLine() {
        Line line = new Line();
        this.add(line);
        return line;
    }

}
