package com.sodol.japp.dsml.core;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;

public class BlockWithOwnHeight extends TextBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    //private int absoluteY;
    //private int height;

    public final OuterArea outerArea = new OuterArea();
    protected final ClientArea clientArea = new ClientArea();
    //protected final ClientArea contentArea = new ClientArea();

    protected final OuterArea renderOuterArea = new OuterArea();
    protected final ClientArea renderClientArea = new ClientArea();
    //protected final ClientArea renderContentArea = new ClientArea();

    protected int backgroundColor = GDI32.CLR_INVALID;

    //protected int indent;

    protected Indents indents = new Indents();
    protected Indents contentIndents = new Indents();

    public boolean inSelection;
    public boolean containsSelectionStart;
    public boolean containsSelectionEnd;

    protected int indexInParentsChildren;

    public BlockWithOwnHeight(TextBlock parent) {
        super(parent);
    }

    public BlockWithOwnHeight(TextBlock parent, String id) {
        super(parent, id);
    }

    public BlockWithOwnHeight(TextBlock parent, boolean autoAdd) {
        super(parent, autoAdd);
    }

    protected int getBorderLeftW() {
        if (showBorder) {
            return getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin();
        } else {
            return 0;
        }
    }

    protected int getBorderRightW() {
        if (showBorder) {
            return getDocument().getBorderLineThickness() + getDocument().getRightBorderMargin();
        } else {
            return 0;
        }
    }

    protected int getBorderTopH() {
        if (showBorder) {
            return getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
        } else {
            return 0;
        }
    }

    protected int getBorderBottomH() {
        if (showBorder) {
            return getDocument().getBorderLineThickness() + getDocument().getBottomBorderMargin();
        } else {
            return 0;
        }
    }

    protected int getEffectiveLeftIndent() {
        return indents.left + getBorderLeftW();
    }

    protected int getEffectiveRightIndent() {
        return indents.right + getBorderRightW();
    }

    protected int getEffectiveTopIndent() {
        return indents.top + getBorderTopH();
    }

    protected int getEffectiveBottomIndent() {
        return indents.bottom + getBorderBottomH();
    }

    protected int getBorderW() {
        return getBorderLeftW() + getBorderRightW();
    }

    protected int getBorderH() {
        return getBorderTopH() + getBorderBottomH();
    }

    public void drawBlockBorder() {

        IDrawingSurface canvas = this.getDocument().getDrawingSurface();

        int x = renderOuterArea.left;
        int y = renderOuterArea.top;
        int w = renderOuterArea.getWidth();
        int h = renderOuterArea.getHeight();

        //String label = this.getClass().getSimpleName() + "  #" + getId() + " " + outerArea + " " + clientArea;

        String label = this.getClass().getSimpleName() + "  #" + getId();

        //int labelHeight = getDocument().getDrawingSurface().getOrCreateFontRef(this.getLogicalFontData()).getCellHeight();
        int labelHeight = getDocument().getBorderTitleFontRef().getCellHeight();

        // Light gray border (draw 4 lines)
        //int borderColor = GDI32.RGB(200, 200, 200);
        int borderColor = GDI32.RGB(0, 0, 255);

        canvas.drawRect(x, y, w - 1, h, 1, borderColor);

        // Title bar: full width, light yellow background
        if (label != null && !label.isEmpty()) {
            int titleBarColor = GDI32.RGB(255, 255, 224);  // Light yellow
            // Fill full width of block, height = labelHeight (inside border)
            canvas.fillRect(x + 1, y + 1, w - 2, labelHeight - 10, titleBarColor);

            // Label text (left-aligned in title bar)
            canvas.drawText(x + 4, y + 2, label, GDI32.RGB(100, 100, 100), getDocument().borderTitleFontRef);

        }
    }


    public void fillBlockBackground() {
        int x = renderClientArea.getLeft();

        int y = renderClientArea.getTop();
        int w = renderClientArea.getAvailableWidth();
        int h = renderClientArea.getActualHeight();

        IDrawingSurface canvas = this.getDocument().getDrawingSurface();
        canvas.fillRect(x, y, w, h, backgroundColor);
    }

    public void calcContentAreaDimensions() {

    }

    /*
        Before calling doCalcDimensions, the parent sets
        outerArea left, top, and right (width). see StructuralBlock.

        The goal is to calc the outerArea height.

     */

    @Override
    public void doCalcDimensions() {

        clientArea.setLeft(outerArea.left + getEffectiveLeftIndent());
        clientArea.setRight(outerArea.getRight() - getEffectiveRightIndent());
        clientArea.setTop(outerArea.top + getEffectiveTopIndent());
        clientArea.setActualHeight(0);
        clientArea.setActualWidth(0);

        calcContentAreaDimensions();

        int h = getEffectiveTopIndent() +
                clientArea.getActualHeight() +
                getEffectiveBottomIndent();

        this.outerArea.setHeight(h);

    }

    public boolean renderClientArea() {
        return true;
    }

    @Override
    public boolean render() {

        int scrollX = document.drawingSurface.getScrollX();
        int scrollY = document.drawingSurface.getScrollY();

        renderOuterArea.left = outerArea.left - scrollX;
        renderOuterArea.right = outerArea.right - scrollX;
        renderOuterArea.top = outerArea.top - scrollY;
        renderOuterArea.height = outerArea.height;

        renderClientArea.left = clientArea.left - scrollX;
        renderClientArea.right = clientArea.right - scrollX;
        renderClientArea.top = clientArea.top - scrollY;
        renderClientArea.actualHeight = clientArea.actualHeight;
        renderClientArea.actualWidth = clientArea.actualWidth;

        if (renderClientArea.getBottom() < 0) {
            return true;
        }

        if (renderClientArea.getTop() > document.drawingSurface.getPhysicalHeight()) {
            return false;
        }

        if (backgroundColor != GDI32.CLR_INVALID) {
            fillBlockBackground();
        }

        if (showBorder) {
            drawBlockBorder();
        }

        return renderClientArea();
    }

    public ClientArea getClientArea() {
        return clientArea;
    }

    public int getBackgroundColor() {
        return backgroundColor;
    }

    public OuterArea getOuterArea() {
        return outerArea;
    }

    @Override
    public TextBlockFromDocumentPoint pointToCharBox(int docX, int docY) {
        // the point is in document space
        if (docY >= outerArea.top && docY <= outerArea.getBottom()) {
            return new TextBlockFromDocumentPoint(this, null);
        }
        return null;
    }

    // ── Nearest CharBox search ────────────────────────────────────

    /**
     * Search for the nearest CharBox to the given document-space point.
     * Bounds-checked: returns null if the point is outside this block's outerArea.
     * Subclasses override to recurse into children and expand to siblings.
     */
    public TextBlockFromDocumentPoint searchForNearestCharBoxByDocPoint(int docX, int docY) {
        if (docY < outerArea.top || docY > outerArea.getBottom()) {
            return null;
        }
        if (docX < outerArea.left || docX > outerArea.getRight()) {
            return null;
        }
        return null;
    }

    /**
     * Search for the nearest CharBox entering from the bottom edge, searching upward.
     * No bounds check — called on siblings that don't contain the original point.
     */
    public TextBlockFromDocumentPoint searchNearestCharBoxUp(int docX, int docY) {
        return null;
    }

    /**
     * Search for the nearest CharBox entering from the top edge, searching downward.
     * No bounds check — called on siblings that don't contain the original point.
     */
    public TextBlockFromDocumentPoint searchNearestCharBoxDown(int docX, int docY) {
        return null;
    }

    /**
     * Squared geometric distance from a point to a CharBox position.
     * No sqrt needed — only used for comparison.
     */
    protected static long distanceSquared(int docX, int docY, TextRun.CharBox charBox) {
        int cbX = charBox.getDocX();
        int cbY = charBox.getDocY();
        return (long) (docX - cbX) * (docX - cbX) + (long) (docY - cbY) * (docY - cbY);
    }

    /**
     * Compare two search results by geometric distance and return the closer one.
     */
    protected static TextBlockFromDocumentPoint closer(int docX, int docY,
                                                       TextBlockFromDocumentPoint a, TextBlockFromDocumentPoint b) {
        long distA = distanceSquared(docX, docY, a.charBox());
        long distB = distanceSquared(docX, docY, b.charBox());
        return distA <= distB ? a : b;
    }

    @Override
    protected boolean onMouseRightClick(MouseInputData mid, Menu menu, Runnable changeNotificationCallback) {

        if (showBorder) {

            if (!outerArea.isPointInside(mid)) {
                return false;
            }

            if (mid.mouseY < clientArea.getTop()) {
                log.info("Title bar click: {}", this);
                buildTitleBarContextMenu(menu);
                menu.setVisible(true);
                return true;
            }

            return false;
        }

        return false;
    }

    protected void buildTitleBarContextMenu(Menu menu) {
        MenuItem deleteItem = new MenuItem(menu, SWT.PUSH);
        deleteItem.setText("Delete");
        deleteItem.addListener(SWT.Selection, event -> {
            ((StructuralBlock) getParent()).removeChild(this, true);
        });
    }

    public TextRun.CharBox buildBlocksInBetweenAndFindLastCharBox(int childIndex, SoftPar endSoftPar, ArrayList<BlockWithOwnHeight> target, TextRun.CharBox lastCharBox) {
        return null;
    }

    public int getIndexInParentsChildren() {
        return indexInParentsChildren;
    }

    public void setIndexInParentsChildren(int index) {
        this.indexInParentsChildren = index;
    }
}
