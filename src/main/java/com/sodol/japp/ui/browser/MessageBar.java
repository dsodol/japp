package com.sodol.japp.ui.browser;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;

/**
 * The bar under a browser toolbar for a message that matters (a statement filed, an install failed):
 * an icon, the text, optional action buttons and a close button. Hidden until {@link #show};
 * a new message replaces the current one. Lives in a GridLayout parent and excludes itself while hidden.
 */
public class MessageBar extends Composite {

    public enum Kind {
        INFO(BrowserTheme.MESSAGE_INFO, new Color(232, 240, 254), 0x1A73E8),
        SUCCESS(BrowserTheme.MESSAGE_SUCCESS, new Color(230, 244, 234), 0x188038),
        WARNING(BrowserTheme.MESSAGE_WARNING, new Color(254, 247, 224), 0xB06000),
        ERROR(BrowserTheme.MESSAGE_ERROR, new Color(252, 232, 230), 0xD93025);

        final String icon;
        final Color background;
        final int iconRgb;

        Kind(String icon, Color background, int iconRgb) {
            this.icon = icon;
            this.background = background;
            this.iconRgb = iconRgb;
        }
    }

    /** A button on the message: its label and what it does; the message stays up unless the action hides it. */
    public record Action(String label, Runnable run) {}

    public MessageBar(Composite parent) {
        super(parent, SWT.NONE);
        GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
        data.exclude = true;
        setLayoutData(data);
        setVisible(false);
        setBackgroundMode(SWT.INHERIT_FORCE);
    }

    public void show(Kind kind, String message, Action... actions) {
        for (Control child : getChildren()) child.dispose();
        GridLayout layout = new GridLayout(3 + actions.length, false);
        layout.marginWidth = BrowserTheme.px(12);
        layout.marginHeight = BrowserTheme.px(4);
        layout.horizontalSpacing = BrowserTheme.px(8);
        setLayout(layout);
        setBackground(kind.background);

        Label icon = new Label(this, SWT.NONE);
        icon.setImage(BrowserTheme.icon(getDisplay(), kind.icon, BrowserTheme.ICON, kind.iconRgb));
        Label text = new Label(this, SWT.WRAP);
        text.setText(message);
        text.setForeground(BrowserTheme.TEXT);
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        for (Action action : actions) new BrowserButton(this, null, action.label(), null, action.run());
        BrowserButton close = new BrowserButton(this, BrowserTheme.icon(getDisplay(), BrowserTheme.CLOSE), "Close", this::hide);
        close.setLayoutData(new GridData(SWT.END, SWT.CENTER, false, false));

        ((GridData) getLayoutData()).exclude = false;
        setVisible(true);
        getParent().layout(true, true);
    }

    public void hide() {
        if (!getVisible()) return;
        ((GridData) getLayoutData()).exclude = true;
        setVisible(false);
        getParent().layout(true, true);
    }
}
