package com.sodol.japp.ui.browser;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;

import java.util.function.Consumer;

/**
 * The address field: a rectangle, grey at rest and white with a blue frame while focused, holding
 * the security icon, a borderless text field and optional buttons at its right end (the star).
 *
 * <p>While the user is typing, page navigation does not overwrite the text. Enter hands the text to
 * the navigate callback; Esc puts the page's address back and hands focus back via the escape callback.
 * A click into the field selects all of it, as browsers do.
 */
public class AddressBar extends Composite {

    private final Label securityIcon;
    private final Text text;
    private final Composite trailing;
    private String url = "";
    private boolean hovered;

    public AddressBar(Composite parent, Consumer<String> onNavigate, Runnable onEscape) {
        super(parent, SWT.DOUBLE_BUFFERED);
        GridLayout layout = new GridLayout(3, false);
        layout.marginWidth = BrowserTheme.px(10);
        layout.marginHeight = BrowserTheme.px(4);
        layout.horizontalSpacing = BrowserTheme.px(8);
        setLayout(layout);

        // The field is taller than its contents (see computeSize): the one row takes the whole height
        // (grab vertical) so that CENTER centres the contents in it.
        securityIcon = new Label(this, SWT.NONE);
        securityIcon.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, false, true));

        text = new Text(this, SWT.SINGLE);
        text.setForeground(BrowserTheme.TEXT);
        text.setMessage("Search or type a web address");
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, true));
        text.addListener(SWT.DefaultSelection, e -> {
            String typed = text.getText().trim();
            if (!typed.isEmpty()) onNavigate.accept(typed);
        });
        text.addListener(SWT.KeyDown, e -> {
            if (e.keyCode != SWT.ESC) return;
            showUrl();
            onEscape.run();
        });
        // Selecting in FocusIn would be undone by the click that set the caret; select after it.
        text.addListener(SWT.FocusIn, e -> { updateColors(); getDisplay().asyncExec(this::selectAllIfFocused); });
        text.addListener(SWT.FocusOut, e -> { updateColors(); showUrl(); });

        trailing = new Composite(this, SWT.NONE);
        RowLayout trailingLayout = new RowLayout(SWT.HORIZONTAL);
        trailingLayout.marginLeft = trailingLayout.marginRight = trailingLayout.marginTop = trailingLayout.marginBottom = 0;
        trailingLayout.spacing = 0;
        trailing.setLayout(trailingLayout);
        GridData trailingData = new GridData(SWT.END, SWT.CENTER, false, true);
        trailingData.exclude = true;
        trailing.setLayoutData(trailingData);
        trailing.setVisible(false);

        for (Control control : new Control[]{this, securityIcon, text, trailing}) {
            control.addListener(SWT.MouseEnter, e -> setHovered(true));
            control.addListener(SWT.MouseExit, e -> setHovered(false));
        }
        securityIcon.addListener(SWT.MouseDown, e -> text.setFocus());
        addListener(SWT.MouseDown, e -> text.setFocus());
        addListener(SWT.Paint, e -> paint(e.gc));
        updateColors();
        setUrl("");
    }

    /** The page's address. Ignored for the text while the user is editing it. */
    public void setUrl(String url) {
        this.url = url == null ? "" : url;
        // No icon on an empty (new tab) field; a lock for https, an info sign for everything else.
        boolean blank = displayText(this.url).isEmpty();
        boolean secure = this.url.startsWith("https://");
        securityIcon.setImage(BrowserTheme.icon(getDisplay(), secure ? BrowserTheme.LOCK : BrowserTheme.INFO));
        securityIcon.setToolTipText(secure ? "Connection is secure" : "Connection is not secure");
        securityIcon.setVisible(!blank);
        ((GridData) securityIcon.getLayoutData()).exclude = blank;
        if (!text.isFocusControl()) showUrl();
        layout(true);
    }

    public void focusAndSelectAll() {
        text.setFocus();
        text.selectAll();
    }

    public boolean isEditing() {
        return text.isFocusControl();
    }

    /** A button inside the field at its right end, e.g. the star. */
    public BrowserButton addButton(Image icon, String tooltip, Runnable action) {
        BrowserButton button = new BrowserButton(trailing, icon, tooltip, action);
        int side = BrowserTheme.px(BrowserTheme.BUTTON - 4);
        button.setLayoutData(new RowData(side, side));
        ((GridData) trailing.getLayoutData()).exclude = false;
        trailing.setVisible(true);
        updateColors();
        layout(true);
        return button;
    }

    private void showUrl() {
        text.setText(displayText(url));
    }

    /** about:blank shows as an empty field with the prompt, as a new tab does. */
    private static String displayText(String url) {
        return url.equals("about:blank") ? "" : url;
    }

    private void selectAllIfFocused() {
        if (!text.isDisposed() && text.isFocusControl()) text.selectAll();
    }

    private void setHovered(boolean hovered) {
        if (this.hovered == hovered) return;
        this.hovered = hovered;
        updateColors();
    }

    private Color fieldColor() {
        if (text.isFocusControl()) return BrowserTheme.TOOLBAR;
        return hovered ? BrowserTheme.ADDRESS_FIELD_HOVER : BrowserTheme.ADDRESS_FIELD;
    }

    private void updateColors() {
        Color fill = fieldColor();
        for (Control control : new Control[]{securityIcon, text, trailing}) control.setBackground(fill);
        for (Control button : trailing.getChildren()) button.setBackground(fill);
        redraw();
    }

    private void paint(GC gc) {
        Point size = getSize();
        gc.setBackground(fieldColor());
        gc.fillRectangle(0, 0, size.x, size.y);
        if (text.isFocusControl()) {
            int ring = BrowserTheme.px(2);
            gc.setForeground(BrowserTheme.FOCUS_RING);
            gc.setLineWidth(ring);
            gc.drawRectangle(ring / 2, ring / 2, size.x - ring, size.y - ring);
        }
    }

    @Override
    public Point computeSize(int wHint, int hHint, boolean changed) {
        Point size = super.computeSize(wHint, hHint, changed);
        return new Point(size.x, Math.max(size.y, BrowserTheme.px(BrowserTheme.BUTTON + 6)));
    }
}
