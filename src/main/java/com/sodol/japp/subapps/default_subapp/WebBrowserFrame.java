package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.browser.AddressBar;
import com.sodol.japp.ui.browser.BrowserButton;
import com.sodol.japp.ui.browser.BrowserFrame;
import com.sodol.japp.ui.browser.BrowserTheme;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/**
 * The general-purpose browser tab (File - New - Web Browser), with favorites: the star in the address
 * field adds or removes the page, and the favorites bar under the toolbar holds them (hidden while
 * empty, or when switched off in the menu). Favorites belong to the DefaultSubapp, which every
 * application has, and are shared by every browser tab, those of subclasses in other subapps included.
 *
 * <p>Subclasses add to it (DS_Money's browser adds extensions and downloads): they use the protected
 * constructor and call {@link #createContent()} once their own fields are set.
 */
public class WebBrowserFrame extends BrowserFrame {

    public static final String DEFAULT_URL = NEW_TAB_URL;

    /** Longer favorite labels are cut, as on a bookmarks bar. */
    private static final int MAX_LABEL = 28;

    private BrowserButton starButton;
    private Composite favoritesBar;

    public WebBrowserFrame(Subapp owner, String url) {
        this(owner, url, true);
    }

    /**
     * @param createContentNow false for subclasses, whose overrides may need their own fields: they
     *                         call {@link #createContent()} at the end of their constructor
     */
    protected WebBrowserFrame(Subapp owner, String url, boolean createContentNow) {
        super(owner, url);
        if (createContentNow) createContent();
    }

    private DefaultSubapp defaultSubapp() { return getApp().getdefaultSubapp(); }

    private WebBrowserFavorites favorites() { return defaultSubapp().getBrowserFavorites(); }

    @Override
    protected void addAddressBarButtons(AddressBar bar) {
        starButton = bar.addButton(BrowserTheme.icon(getDisplay(), BrowserTheme.STAR_OUTLINE),
                "Add this page to favorites", this::toggleFavorite);
    }

    @Override
    protected void addRows(Composite parent) {
        favoritesBar = new Composite(parent, SWT.NONE);
        favoritesBar.setBackground(BrowserTheme.TOOLBAR);
        favoritesBar.setBackgroundMode(SWT.INHERIT_FORCE);
        RowLayout layout = new RowLayout(SWT.HORIZONTAL);
        layout.wrap = true;
        layout.center = true;
        layout.marginTop = 0;
        layout.marginBottom = BrowserTheme.px(2);
        layout.marginLeft = BrowserTheme.px(8);
        layout.marginRight = BrowserTheme.px(8);
        layout.spacing = BrowserTheme.px(2);
        favoritesBar.setLayout(layout);
        favoritesBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        favoritesBar.addListener(SWT.Resize, e -> adjustFavoritesBarHeight());
        rebuildFavoritesBar();
    }

    @Override
    protected void fillMenu(Menu menu) {
        MenuItem show = new MenuItem(menu, SWT.CHECK);
        show.setText("Show favorites bar");
        show.setSelection(favorites().isBarVisible());
        show.addListener(SWT.Selection, e -> {
            favorites().setBarVisible(show.getSelection());
            defaultSubapp().browserFavoritesChanged();
        });
    }

    @Override
    protected void openInNewTab(String url) {
        defaultSubapp().openBrowser(url);
    }

    @Override
    protected void urlChanged(String url) {
        updateStar();
    }

    // =========================================================================
    // Favorites
    // =========================================================================

    /** Recreate the favorite buttons from the shared list; DefaultSubapp calls this for every tab on each change. */
    public void rebuildFavoritesBar() {
        for (Control child : favoritesBar.getChildren()) child.dispose();
        for (WebBrowserFavorites.Favorite favorite : favorites().getFavorites()) {
            String label = favorite.getLabel().length() > MAX_LABEL
                    ? favorite.getLabel().substring(0, MAX_LABEL - 3) + "..." : favorite.getLabel();
            BrowserButton button = new BrowserButton(favoritesBar, BrowserTheme.icon(getDisplay(), BrowserTheme.GLOBE),
                    label, favorite.getUrl(), () -> navigate(favorite.getUrl()));
            button.addListener(SWT.MenuDetect, e -> showFavoriteMenu(button, favorite));
        }
        boolean visible = favorites().isBarVisible() && !favorites().getFavorites().isEmpty();
        ((GridData) favoritesBar.getLayoutData()).exclude = !visible;
        favoritesBar.setVisible(visible);
        layout(true, true);
        adjustFavoritesBarHeight();
        updateStar();
    }

    /** RowLayout wraps, but the parent GridLayout must be told the resulting height. */
    private void adjustFavoritesBarHeight() {
        int width = favoritesBar.getClientArea().width;
        if (width <= 0) return;
        int height = favoritesBar.computeSize(width, SWT.DEFAULT, true).y;
        GridData data = (GridData) favoritesBar.getLayoutData();
        if (data.heightHint != height) {
            data.heightHint = height;
            layout(true, true);
        }
    }

    private void updateStar() {
        boolean favorite = favorites().find(url) != null;
        starButton.setIcon(favorite
                ? BrowserTheme.icon(getDisplay(), BrowserTheme.STAR, BrowserTheme.ICON, 0x1A73E8)
                : BrowserTheme.icon(getDisplay(), BrowserTheme.STAR_OUTLINE));
        starButton.setToolTipText(favorite ? "Remove this page from favorites" : "Add this page to favorites");
        starButton.setEnabled(!NEW_TAB_URL.equals(url));
    }

    /** The star: remove the page if it is a favorite, otherwise add it under the page's title. */
    private void toggleFavorite() {
        WebBrowserFavorites.Favorite existing = favorites().find(url);
        if (existing != null) {
            favorites().remove(existing);
        } else {
            favorites().add(pageTitle(), url);
        }
        defaultSubapp().browserFavoritesChanged();
    }

    private void showFavoriteMenu(Control anchor, WebBrowserFavorites.Favorite favorite) {
        Menu menu = new Menu(anchor);
        MenuItem open = new MenuItem(menu, SWT.PUSH);
        open.setText("Open in new tab");
        open.addListener(SWT.Selection, e -> openInNewTab(favorite.getUrl()));
        MenuItem rename = new MenuItem(menu, SWT.PUSH);
        rename.setText("Edit...");
        rename.addListener(SWT.Selection, e -> {
            String[] edited = FavoriteDialog.open(getShell(), "Edit favorite", favorite.getLabel(), favorite.getUrl());
            if (edited == null) return;
            favorite.setLabel(edited[0]);
            favorite.setUrl(edited[1]);
            defaultSubapp().browserFavoritesChanged();
        });
        MenuItem remove = new MenuItem(menu, SWT.PUSH);
        remove.setText("Remove");
        remove.addListener(SWT.Selection, e -> {
            favorites().remove(favorite);
            defaultSubapp().browserFavoritesChanged();
        });
        menu.addListener(SWT.Hide, e -> getDisplay().asyncExec(menu::dispose));
        menu.setVisible(true);
    }

    /** Modal two-field dialog; returns {label, url} or null when cancelled. */
    private static final class FavoriteDialog {
        static String[] open(Shell parent, String title, String label, String url) {
            Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
            shell.setText(title);
            shell.setLayout(new GridLayout(2, false));

            new Label(shell, SWT.NONE).setText("Name");
            Text labelText = new Text(shell, SWT.BORDER);
            labelText.setText(label == null ? "" : label);
            GridData wide = new GridData(SWT.FILL, SWT.CENTER, true, false);
            wide.widthHint = 420;
            labelText.setLayoutData(wide);

            new Label(shell, SWT.NONE).setText("URL");
            Text urlText = new Text(shell, SWT.BORDER);
            urlText.setText(url == null ? "" : url);
            urlText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

            Composite buttons = new Composite(shell, SWT.NONE);
            buttons.setLayout(new RowLayout(SWT.HORIZONTAL));
            buttons.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false, 2, 1));
            String[][] result = new String[1][];
            Button ok = new Button(buttons, SWT.PUSH);
            ok.setText("OK");
            ok.addListener(SWT.Selection, e -> {
                String name = labelText.getText().trim();
                String target = urlText.getText().trim();
                if (target.isEmpty()) return;
                result[0] = new String[]{name.isEmpty() ? target : name, target};
                shell.close();
            });
            Button cancel = new Button(buttons, SWT.PUSH);
            cancel.setText("Cancel");
            cancel.addListener(SWT.Selection, e -> shell.close());
            shell.setDefaultButton(ok);

            shell.pack();
            Rectangle bounds = parent.getBounds();
            Point size = shell.getSize();
            shell.setLocation(bounds.x + (bounds.width - size.x) / 2, bounds.y + (bounds.height - size.y) / 2);
            shell.open();
            labelText.setFocus();
            Display display = shell.getDisplay();
            while (!shell.isDisposed()) {
                if (!display.readAndDispatch()) display.sleep();
            }
            return result[0];
        }
    }
}
