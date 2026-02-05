package com.sodol.japp.dsml;

import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

public class TextRun extends TextBlock implements DoubleLinkedListItem<TextRun> {

    //private final StringBuilder stringBuilder = new StringBuilder();

    protected TextRun next;
    protected TextRun prev;

    protected DoubleLinkedList<CharBox> charBoxes = new DoubleLinkedList<>();

    // for debugging only
    protected String text;

    public TextRun(SoftPar parent) {
        this(parent, true);
    }

    public TextRun(SoftPar parent, String id) {
        super(parent, id);
        charBoxes.append(new NullCharBox());
        parent.addTextRun(this);
    }

    public TextRun(SoftPar parent, boolean autoAdd) {
        super(parent);

        charBoxes.append(new NullCharBox());

        if (autoAdd) {
            parent.addTextRun(this);
        }
    }

    @Override
    public TextRun getNext() {
        return next;
    }

    @Override
    public TextRun getPrev() {
        return prev;
    }

    @Override
    public void setPrev(TextRun prev) {
        this.prev = prev;
    }

    @Override
    public void setNext(TextRun next) {
        this.next = next;
    }

    @Override
    protected String getHtmlTag() {
        return "span";
    }

    @Override
    protected void generateHtmlOpenTag(StringBuilder sb, int depth, int indentSize) {
        super.generateHtmlOpenTag(sb, depth, indentSize);
        sb.setLength(sb.length() - 1);  // remove trailing newline
    }

    @Override
    protected void generateHtmlBody(StringBuilder sb, int depth, int indentSize) {
        CharBox box = charBoxes.first;
        while (box != null) {
            if (box instanceof NullCharBox) break;
            sb.append(escapeHtml(String.valueOf(box.ch)));
            if (box == charBoxes.last) break;
            box = box.next;
        }
    }

    @Override
    protected void generateHtmlCloseTag(StringBuilder sb, int depth, int indentSize) {
        sb.append("</span>\n");
    }

    public TextRun append(String s) {
        for (int i = 0; i < s.length(); i++) {
            append(s.charAt(i));
        }
        return this;
    }

    public void append(char ch) {

        if (charBoxes.first instanceof NullCharBox) {
            charBoxes.first = null;
            charBoxes.last = null;
        }

        CharBox charBox = createCharBox(ch);
        charBoxes.append(charBox);

        reconnectBounds();
    }

    @Override
    public SoftPar getParent() {
        return (SoftPar) parent;
    }

/*
    public int getLength() {
        return stringBuilder.length();
    }

    public StringBuilder getStringBuilder() {
        return stringBuilder;
    }
*/

    public int getBackgroundColor() {
        return -1;
    }

    /**
     * Factory for CharBox creation. Overridden by SuperscriptTextRun and SubscriptTextRun.
     */
    public CharBox createCharBox(char ch) {
        return new CharBox(ch);
    }

/*
    @Override
    public TextRun getFirstTextRun() {
        return this;
    }
*/

    public void reconnectLast() {
        if (this.next != null) {
            this.charBoxes.last.next = this.next.charBoxes.first;
            this.next.charBoxes.first.prev = this.charBoxes.last;
        } else {
            this.charBoxes.last.next = null;
        }
    }

    public void reconnectBounds() {
        reconnectLast();

        if (this.prev != null) {
            this.charBoxes.first.prev = this.prev.charBoxes.last;
            this.prev.charBoxes.last.next = this.charBoxes.first;
        } else {
            this.charBoxes.first.prev = null;
        }
    }

    public void getDebugText(StringBuilder sb) {
        StringBuilder sb2 = new StringBuilder();
        CharBox box = charBoxes.first;
        while (box != charBoxes.last) {
            sb2.append(box.ch);
            box = box.next;
        }
        sb2.append(box.ch);
        text = sb2.toString();
        sb.append(sb2);
    }

    public void insertAfter(CharBox charBoxToInsertAfter, char ch) {
        CharBox charBox = createCharBox(ch);
        charBoxes.insertAfter(charBoxToInsertAfter, charBox);
        reconnectBounds();
    }

    public void insertBefore(CharBox caretBox, char ch) {
        CharBox charBox = createCharBox(ch);
        charBoxes.insertBefore(caretBox, charBox);
        reconnectBounds();
    }

    public class CharBox implements DoubleLinkedListItem<CharBox> {

        //final SoftPar_OldDoNotUse.SubTextRun subTextRun;

        protected final char ch;
        protected int x;           // X position within line
        // note it is mutable: depends on the next char due to kerning
        protected int width;

        //protected int charIndex;

        protected CharBox prev;
        protected CharBox next;

        //protected int physicalLineIndex;
        //protected int absoluteX;
        //protected int absoluteY;
        protected SoftPar.PhysicalLine physicalLine;
        protected int yOffset;
        //protected int backgroundColor = -1;

        //final IFontRef fontRef;

        public CharBox(char ch) {
            //this.subTextRun = subTextRun;
            this.ch = ch;
            //this.fontRef = fontRef;
        }

        public int getDocX() {
            return getSoftPar().clientArea.getLeft() + x;
        }

        public int getDrawX() {
            // cannot rely on render client area since it's possible this box is off screen
            int x = getDocX() - getTextRun().document.drawingSurface.getScrollX();
            return x;
        }

        public int getDrawY() {
            int y = getDocY() - getTextRun().document.drawingSurface.getScrollY();
            return y;
        }

        public int getDocY() {
            return getSoftPar().clientArea.getTop() + physicalLine.y;
        }

        public void render(boolean drawBackground, int bgColor) {
            IDrawingSurface surface = getTextRun().getDocument().getDrawingSurface();
            int drawX = getDrawX();
            int drawY = getDrawY();
            render(surface, drawX, drawY, textStyle.color(), drawBackground, bgColor);
        }

        public void render(IDrawingSurface canvas, int x, int y, int color, boolean drawBackground, int bgColor) {
            int drawY = y + yOffset;
            if (drawBackground) {
                canvas.fillRect(x, drawY, width, fontRef.getCellHeight(), bgColor);
            }
            canvas.drawChar(x, drawY, ch, color, fontRef);
        }

        @Override
        public CharBox getNext() {
            return next;
        }

        @Override
        public CharBox getPrev() {
            return prev;
        }

        @Override
        public void setPrev(CharBox prev) {
            this.prev = prev;
        }

        @Override
        public void setNext(CharBox next) {
            this.next = next;
        }

        public void calcWidth() {
            if (this.next != null) {
                this.width = fontRef.getCharPairWidth(ch, next.ch);
            } else {
                this.width = fontRef.getCharPairWidth(ch, ',');
            }
        }

        public TextRun getTextRun() {
            return TextRun.this;
        }

        @Override
        public String toString() {
            return "CB{" +
                    ch +
                    '}';
        }

        public SoftPar.PhysicalLine getPhysicalLine() {
            return physicalLine;
        }

        public SoftPar getSoftPar() {
            return getTextRun().getParent();
        }
    }

    public class NullCharBox extends CharBox {
        public NullCharBox() {
            super('°');
        }

        @Override
        public void calcWidth() {
            width = 0;
            if (getSoftPar().caretBox == this) {
                super.calcWidth();
            }
        }

        @Override
        public void render(IDrawingSurface canvas, int x, int y, int color, boolean drawBackground, int bgColor) {
            if (getSoftPar().caretBox == this) {
                super.render(canvas, x, y, color, drawBackground, bgColor);
            }

        }
    }

    @Override
    public String toString() {
        return "TextRun{" +
                "text='" + text + '\'' +
                '}';
    }

    public boolean isEmpty() {
        return charBoxes.first == null || charBoxes.first instanceof NullCharBox;
    }

    public boolean isEditable() {
        return true;
    }
}
