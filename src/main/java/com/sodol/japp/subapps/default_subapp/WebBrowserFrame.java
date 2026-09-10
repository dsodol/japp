package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.ToolbarButton;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.nio.file.Path;

/**
 * One WebView2 browser tab, for debugging: type a URL, watch how long WebView2 takes to create its
 * controller and to complete the navigation. It is the same DS_WebView2 the editors use, so a slow
 * page here is slow for them too, and a fast page here points at the editor's own resource handling.
 *
 * <p>Multi-instance: File - New - Web Browser opens another tab; closing disposes it. Pinned tabs
 * restore their URL through the persistence suffix.
 */
public class WebBrowserFrame extends ContentFrame implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static final String DEFAULT_URL = "about:blank";

    @DS_ORM protected String url;

    private SectionedBar3 toolbar;
    private Composite favoritesBar;
    private Text urlText;
    private Label statusLabel;
    private DS_WebView2 webView;
    private boolean webViewReady;
    private long webViewCreatedNanos;
    private long navigationStartedNanos;
    private String pendingUrl;

    public WebBrowserFrame(Subapp owner, String url) {
        super(owner);
        this.url = url == null || url.isBlank() ? DEFAULT_URL : url;
        createContent();
    }

    @Override
    public String getTitle() {
        try {
            String host = URI.create(url).getHost();
            if (host != null && !host.isBlank()) return "Web: " + host;
        } catch (RuntimeException ignored) {
            // Not a parseable URL; fall through to the generic title.
        }
        return "Web Browser";
    }

    @Override
    public PanelName getDefaultPanel() { return PanelName.CENTER_LEFT; }

    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        toolbar = new SectionedBar3(this, getApp().getAppFontDataCfg().toFontData());
        SectionedBar3.ToolbarSection navigation = toolbar.getSectionLeft();
        navigation.addButton("<", "Back", () -> script("history.back()"));
        navigation.addButton(">", "Forward", () -> script("history.forward()"));
        navigation.addButton("Reload", "Reload the current page", this::reload);

        SectionedBar3.ToolbarSection address = toolbar.getSectionCenter();
        urlText = new Text(address.getComposite(), SWT.BORDER);
        urlText.setLayoutData(new RowData(520, SWT.DEFAULT));
        urlText.setText(url);
        urlText.addListener(SWT.DefaultSelection, e -> go());
        address.addButton("Go", "Navigate to the URL (Enter)", this::go);

        address.addButton("+ Fav", "Add the current page to the favorites bar", this::addFavorite);

        statusLabel = toolbar.getSectionRight().addLabel("Creating WebView2...");
        toolbar.enableWrapping();
        toolbar.requestLayout();

        favoritesBar = new Composite(this, SWT.NONE);
        RowLayout favoritesLayout = new RowLayout(SWT.HORIZONTAL);
        favoritesLayout.wrap = true;
        favoritesLayout.center = true;
        favoritesLayout.marginTop = 1;
        favoritesLayout.marginBottom = 1;
        favoritesLayout.marginLeft = 2;
        favoritesLayout.marginRight = 2;
        favoritesLayout.spacing = 3;
        favoritesBar.setLayout(favoritesLayout);
        favoritesBar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        favoritesBar.addListener(SWT.Resize, e -> adjustFavoritesBarHeight());
        rebuildFavoritesBar();

        webViewCreatedNanos = System.nanoTime();
        pendingUrl = url;
        Path userDataPath = getApp().getWorkingDirectory().toAbsolutePath().resolve("data_runtime/webview2_browser");
        webView = new DS_WebView2(this, SWT.NONE, this::onWebViewReady, userDataPath);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
    }

    private void onWebViewReady() {
        webViewReady = true;
        long ms = (System.nanoTime() - webViewCreatedNanos) / 1_000_000;
        log.debug("WebBrowser: WebView2 controller ready in {} ms", ms);
        setStatus("WebView2 ready in " + ms + " ms");
        webView.setSourceChangedListener(this::sourceChanged);
        String target = pendingUrl;
        pendingUrl = null;
        if (target != null && !target.isBlank()) navigate(target);
    }

    private void go() {
        String typed = urlText.getText().trim();
        if (typed.isEmpty()) return;
        if (!typed.contains("://") && !typed.startsWith("about:")) typed = "https://" + typed;
        navigate(typed);
    }

    private void reload() {
        if (!webViewReady) return;
        String current = webView.getSource();
        navigate(current != null && !current.isBlank() ? current : url);
    }

    /** Navigate and report the time until WebView2 raises NavigationCompleted. */
    public void navigate(String target) {
        url = target;
        if (!urlText.isDisposed() && !urlText.getText().equals(target)) urlText.setText(target);
        if (!webViewReady) {
            pendingUrl = target;
            return;
        }
        navigationStartedNanos = System.nanoTime();
        setStatus("Loading...");
        log.debug("WebBrowser: navigating to {}", target);
        webView.navigate(target, this::navigationCompleted);
    }

    private void navigationCompleted() {
        if (isDisposed()) return;
        long ms = (System.nanoTime() - navigationStartedNanos) / 1_000_000;
        log.debug("WebBrowser: navigation completed in {} ms ({})", ms, url);
        setStatus("Loaded in " + ms + " ms");
    }

    private void sourceChanged(String newUrl) {
        if (isDisposed() || newUrl == null) return;
        url = newUrl;
        if (!urlText.isDisposed() && !urlText.getText().equals(newUrl)) urlText.setText(newUrl);
    }

    // =========================================================================
    // Favorites bar
    // =========================================================================

    private DefaultSubapp owner() { return (DefaultSubapp) getOwnerSubapp(); }

    /** Recreate the favorite buttons from the shared list; called on every change in any tab. */
    public void rebuildFavoritesBar() {
        if (favoritesBar == null || favoritesBar.isDisposed()) return;
        for (Control child : favoritesBar.getChildren()) child.dispose();
        Font font = toolbar.getBarFont();
        for (WebBrowserFavorites.Favorite favorite : owner().getBrowserFavorites().getFavorites()) {
            ToolbarButton button = new ToolbarButton(favoritesBar, null, favorite.getLabel(), favorite.getUrl(),
                    () -> navigate(favorite.getUrl()));
            button.setFont(font);
            button.addListener(SWT.MenuDetect, e -> showFavoriteMenu(button, favorite));
        }
        if (favoritesBar.getChildren().length == 0) {
            Label hint = new Label(favoritesBar, SWT.NONE);
            hint.setText("No favorites yet - use \"+ Fav\" to add the current page.");
            hint.setFont(font);
            hint.setForeground(getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
        }
        favoritesBar.layout(true, true);
        adjustFavoritesBarHeight();
    }

    /** RowLayout wraps, but the parent GridLayout must be told the resulting height. */
    private void adjustFavoritesBarHeight() {
        if (favoritesBar == null || favoritesBar.isDisposed()) return;
        int width = favoritesBar.getClientArea().width;
        if (width <= 0) return;
        int height = favoritesBar.computeSize(width, SWT.DEFAULT, true).y;
        if (favoritesBar.getLayoutData() instanceof GridData gd && gd.heightHint != height) {
            gd.heightHint = height;
            layout(true, true);
        }
    }

    private void showFavoriteMenu(Control anchor, WebBrowserFavorites.Favorite favorite) {
        Menu menu = new Menu(anchor);
        MenuItem open = new MenuItem(menu, SWT.PUSH);
        open.setText("Open in new tab");
        open.addListener(SWT.Selection, e -> owner().openBrowser(favorite.getUrl()));
        MenuItem rename = new MenuItem(menu, SWT.PUSH);
        rename.setText("Edit...");
        rename.addListener(SWT.Selection, e -> {
            String[] edited = FavoriteDialog.open(getShell(), "Edit favorite", favorite.getLabel(), favorite.getUrl());
            if (edited == null) return;
            favorite.setLabel(edited[0]);
            favorite.setUrl(edited[1]);
            owner().browserFavoritesChanged();
        });
        MenuItem remove = new MenuItem(menu, SWT.PUSH);
        remove.setText("Remove");
        remove.addListener(SWT.Selection, e -> {
            owner().getBrowserFavorites().remove(favorite);
            owner().browserFavoritesChanged();
        });
        menu.addListener(SWT.Hide, e -> getDisplay().asyncExec(menu::dispose));
        menu.setVisible(true);
    }

    private void addFavorite() {
        String current = url == null ? "" : url;
        String label = "";
        try {
            String host = URI.create(current).getHost();
            if (host != null) label = host;
        } catch (RuntimeException ignored) {
            // Keep the empty label; the dialog asks for one.
        }
        String[] entered = FavoriteDialog.open(getShell(), "Add favorite", label, current);
        if (entered == null) return;
        owner().getBrowserFavorites().add(entered[0], entered[1]);
        owner().browserFavoritesChanged();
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

    private void script(String script) {
        if (!webViewReady || webView == null || webView.isDisposed()) return;
        webView.executeScript(script, null);
    }

    private void setStatus(String text) {
        if (statusLabel == null || statusLabel.isDisposed()) return;
        statusLabel.setText(text);
        toolbar.requestLayout();
    }

    @Override
    public void onAppConfigChanged() {
        if (toolbar != null && !toolbar.isDisposed()) toolbar.updateFont(getApp().getAppFontDataCfg().toFontData());
        rebuildFavoritesBar();
    }
}
