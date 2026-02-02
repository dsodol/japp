package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

public class StructuralBlock extends BlockWithOwnHeight {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final List<BlockWithOwnHeight> children = new ArrayList<>();

    public StructuralBlock(StructuralBlock parent) {
        super(parent);
        //calcMinDimensions();
    }

    public List<BlockWithOwnHeight> getChildren() {
        return children;
    }

    protected BlockWithOwnHeight add(BlockWithOwnHeight child) {
        children.add(child);
        return child;
    }


    @Override
    protected void calcMinWidth(RenderContext rc) {
        pullParentTextStyle();

        minWidth = getEffectiveLeftIndent() + getEffectiveRightIndent() + contentIndents.left + contentIndents.right;

        for (TextBlock child : children) {
            child.calcMinWidth(rc);

            int w = child.minWidth + contentIndents.left + contentIndents.right;

            if (w > minWidth) {
                minWidth = w;
            }
        }

    }

    @Override
    public RenderContext doCalcDimensions(RenderContext rc) {
        this.absoluteY = rc.y;

        // that's the available width as specified by the parent
        int w = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek() - 1;

        if (w < minWidth) {
            w = minWidth;
        }

        this.width = w;

        this.height = 0;

        int leftIndent = getEffectiveLeftIndent();
        int rightIndent = getEffectiveRightIndent();

        rc.pushLeft(leftIndent + contentIndents.left);
        rc.pushRight(rightIndent + contentIndents.right);

        rc.y += getEffectiveTopIndent();
        this.height += getEffectiveTopIndent();

        for (BlockWithOwnHeight child : children) {
            child.doCalcDimensions(rc);
            height += child.getHeight();
        }

        this.height += getEffectiveBottomIndent();
        rc.y += getEffectiveBottomIndent();

        rc.leftIndent.pop();
        rc.rightIndent.pop();

        return rc;
    }

    @Override
    public void processMouseInput(MouseInputData inputData) {
        if (inputData.mouseY < absoluteY || inputData.mouseY >= absoluteY + height) {
            return;
        }
        for (TextBlock child : children) {
            child.processMouseInput(inputData);
        }
    }

    @Override
    void render(RenderContext rc) {

        if (backgroundColor != GDI32.CLR_INVALID) {
            fillBlockBackground(rc);
        }

        if (showBorder) {
            drawBlockBorder(rc);
        }

        int leftIndent = getEffectiveLeftIndent();
        int rightIndent = getEffectiveRightIndent();

        rc.pushLeft(leftIndent + contentIndents.left);
        rc.pushRight(rightIndent + contentIndents.right);

        rc.y += getEffectiveTopIndent();

        for (TextBlock child : children) {
            child.render(rc);
        }

        rc.y += getEffectiveBottomIndent();

        rc.leftIndent.pop();
        rc.rightIndent.pop();

    }


/*
    public void moveCaretDown(TextBlock requestingChild, int targetX) {
        int index = children.indexOf(requestingChild);
        for (int i = index + 1; i < children.size(); i++) {
            SoftPar sp = children.get(i).getFirstSoftPar();
            if (sp != null) {
                document.focusedSoftPar = sp;
                sp.acceptFocusAtFirstLine(targetX);
                return;
            }
        }
        if (parent != null) {
            parent.moveCaretDown(this, targetX);
        }
    }

    public void moveCaretUp(TextBlock requestingChild, int targetX) {
        int index = children.indexOf(requestingChild);
        for (int i = index - 1; i >= 0; i--) {
            SoftPar sp = children.get(i).getLastSoftPar();
            if (sp != null) {
                document.focusedSoftPar = sp;
                sp.acceptFocusAtLastLine(targetX);
                return;
            }
        }
        if (parent != null) {
            parent.moveCaretUp(this, targetX);
        }
    }
*/

    @Override
    public TextBlock onFocusReceived() {
        for (TextBlock child : children) {
            TextBlock focused = child.onFocusReceived();
            if (focused != null) return focused;
        }
        return null;
    }

    @Override
    public TextBlock onFocusReceived(int targetX) {
        for (TextBlock child : children) {
            TextBlock focused = child.onFocusReceived(targetX);
            if (focused != null) return focused;
        }
        return null;
    }

    @Override
    public void moveCaretDown(TextBlock requestingChild, int targetX) {
        int index = findChildIndex((BlockWithOwnHeight) requestingChild);

        for (int i = index + 1; i < children.size(); i++) {
            TextBlock child = children.get(i);
            TextBlock focused = child.onFocusReceived(targetX);
            if (focused != null) return;
        }

        if (parent != null) {
            parent.moveCaretDown(requestingChild, targetX);
        }
    }

    @Override
    public void moveCaretUp(TextBlock requestingChild, int targetX) {
        int index = findChildIndex((BlockWithOwnHeight) requestingChild);

        for (int i = index - 1; i >= 0; i--) {
            TextBlock child = children.get(i);
            TextBlock focused = child.onFocusReceivedFromDown(targetX);
            if (focused != null) return;
        }

        if (parent != null) {
            parent.moveCaretUp(requestingChild, targetX);
        }
    }

    public void setShowBorder(boolean show) {
        showBorder = show;
        for (TextBlock child : children) {
            child.setShowBorder(show);
        }
    }

    @Override
    public TextBlockFromScreenPoint pointToCharBox(int docX, int docY) {
        log.trace("pointToCharBox: {} docX={} docY={} absoluteY={} height={}", getClass().getSimpleName(), docX, docY, absoluteY, height);
        if (docY < absoluteY || docY >= absoluteY + height) {
            log.trace("pointToCharBox: {} OUT OF BOUNDS", getClass().getSimpleName());
            return null;
        }

        BlockWithOwnHeight child = findChildAtY(docY);
        log.trace("pointToCharBox: {} findChildAtY -> {}", getClass().getSimpleName(), child != null ? child.getClass().getSimpleName() : "null");
        if (child != null) {
            TextBlockFromScreenPoint result = child.pointToCharBox(docX, docY);
            if (result != null) {
                return result;
            }
        }

        log.trace("pointToCharBox: {} returning (this, null)", getClass().getSimpleName());
        return new TextBlockFromScreenPoint(this, null);
    }

    public int findChildIndex(BlockWithOwnHeight targetChild) {

        int y = targetChild.absoluteY + 1;

        int lo = 0;
        int hi = children.size() - 1;

        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            BlockWithOwnHeight child = (BlockWithOwnHeight) children.get(mid);

            if (y < child.absoluteY) {
                hi = mid - 1;
            } else if (y >= child.absoluteY + child.height) {
                lo = mid + 1;
            } else {
                return mid;
            }
        }

        return -1;
    }

    public BlockWithOwnHeight findChildAtY(int y) {
        int lo = 0;
        int hi = children.size() - 1;

        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            BlockWithOwnHeight child = (BlockWithOwnHeight) children.get(mid);

            if (y < child.absoluteY) {
                hi = mid - 1;
            } else if (y >= child.absoluteY + child.height) {
                lo = mid + 1;
            } else {
                return child;
            }
        }

        return null;
    }

    @Override
    protected TextBlock onFocusReceivedFromDown(int targetX) {
        for (int i = children.size() - 1; i >= 0; i--) {
            TextBlock child = children.get(i);
            TextBlock focused = child.onFocusReceivedFromDown(targetX);
            if (focused != null) return focused;
        }
        return null;
    }
}
