package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

public class CharGrid {

    public class CharGridLine {

        public class CharGridBox {

            CharGridBox previous;
            CharGridBox next;

            public final char ch;

            public int x;           // X position within line

            // note it is mutable: depends on the next char due to kerning
            public int width;

            public final IFontRef fontRef;

            public CharGridBox(char ch, IFontRef fontRef) {
                this.ch = ch;
                this.fontRef = fontRef;
            }

            public CharGridLine getLine() {
                return CharGridLine.this;
            }

            public void render(IDrawingSurface canvas, int x, int y) {
                // Baseline alignment: offset based on ascent difference
                int drawY = y + (getLine().ascent - fontRef.getAscent());

                canvas.setFont(fontRef);
                canvas.setTextColor(GDI32.RGB(0, 0, 0));
                canvas.drawChar(x, drawY, ch);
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
                    box = next;
                } else {
                    box = this;
                }

                while (box != null) {
                    box.x = box.previous.x + box.previous.getWidth();
                    box = box.next;
                }
            }

            protected void calcWidthFromPair(char secondChar) {
                StringBuilder sb = new StringBuilder();
                sb.append(this.ch);
                sb.append(secondChar);
                String s = sb.toString();
                int[] widths = fontRef.getCharacterPositions(s);
                this.width = widths[0];

            }

            protected void recalcWidth() {
                if (next == null) {
                    calcWidthFromPair(',');
                    return;
                }

                if (next.fontRef != this.fontRef) {
                    calcWidthFromPair(',');
                }

                calcWidthFromPair(next.ch);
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
        } // CharGridBox


        protected CharGridLine previous;
        protected CharGridLine next;

        protected CharGridBox firstBox;
        protected CharGridBox lastBox;

        protected int height;
        protected int ascent;

        public CharGrid getCharGrid() {
            return CharGrid.this;
        }

        protected void calcHeight() {
            // First pass: find max height and ascent
            height = 0;
            ascent = 0;
            CharGridBox box = firstBox;
            while (box != null) {
                int boxHeight = box.fontRef.getHeight();
                int boxAscent = box.fontRef.getAscent();
                if (boxHeight > height) height = boxHeight;
                if (boxAscent > ascent) ascent = boxAscent;
                box = box.getNext();
            }

            // Second pass: propagate to all boxes
            box = firstBox;
            while (box != null) {
                //box.setLineMetrics(height, ascent);
                box = box.getNext();
            }
        }

        public void append(CharGridBox box) {
            if (firstBox == null) {
                firstBox = box;
                // Walk to find true lastBox (box may have successors)
                CharGridBox last = box;
                while (last.next != null) {
                    last = last.next;
                }
                lastBox = last;
                box.recalcPosition();
            } else {
                lastBox.addSuccessor(box);
                lastBox = box;
            }
            calcHeight();
        }

        public void detachFrom(CharGridBox box) {
            if (box.previous != null) {
                box.previous.next = null;
                this.lastBox = box.previous;
            } else {
                this.firstBox = null;
                this.lastBox = null;
            }
            box.previous = null;
        }

        public void append(char ch, IFontRef fontRef) {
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

    public CharGridLine insertAfter(CharGridLine existingLine) {
        CharGridLine newLine = new CharGridLine();

        if (existingLine == null) {
            // Insert as first line
            if (firstLine != null) {
                newLine.next = firstLine;
                firstLine.previous = newLine;
            } else {
                lastLine = newLine;
            }
            firstLine = newLine;
        } else {
            // Insert after existingLine
            newLine.previous = existingLine;
            newLine.next = existingLine.next;

            if (existingLine.next != null) {
                existingLine.next.previous = newLine;
            } else {
                lastLine = newLine;
            }
            existingLine.next = newLine;
        }

        return newLine;
    }

    public void remove(CharGridLine line) {
        if (line.previous != null) {
            line.previous.next = line.next;
        } else {
            firstLine = line.next;
        }

        if (line.next != null) {
            line.next.previous = line.previous;
        } else {
            lastLine = line.previous;
        }

        line.previous = null;
        line.next = null;
    }

}
