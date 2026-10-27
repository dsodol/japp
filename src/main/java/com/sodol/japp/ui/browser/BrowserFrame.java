package com.sodol.japp.ui.browser;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CLabel;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * A browser tab in the style of Chrome: toolbar (back, forward, reload/stop, address field, the
 * subclass's buttons, the menu), a loading line, a message bar, the page, and the address of the link
 * under the mouse at the bottom left. The tab shows the page's title and favicon.
 *
 * <p>Works on its own; subclasses add address field buttons, toolbar buttons, rows under the toolbar
 * and menu items through the protected methods, and decide where new tabs open. Subclass constructors
 * call {@link #createContent()} once their own fields are set. Pinned tabs restore their URL.
 *
 * <p>Keys: Ctrl+L and Alt+D focus the address field, Ctrl+T opens a new tab. WebView2 itself handles
 * F5/Ctrl+R, Alt+Left/Right, Esc, Ctrl+F and F12.
 */
public class BrowserFrame extends ContentFrame implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static final String NEW_TAB_URL = "about:blank";
    private static final String SEARCH_URL = "https://www.google.com/search?q=";

    @DS_ORM protected String url;

    protected AddressBar addressBar;
    protected MessageBar messageBar;
    protected DS_WebView2 webView;
    protected boolean webViewReady;

    private BrowserButton backButton;
    private BrowserButton forwardButton;
    private BrowserButton reloadButton;
    private BrowserButton menuButton;
    private LoadingLine loadingLine;
    private CLabel linkPreview;
    private String pendingUrl;
    /** The page's title; null until the page reports one. */
    private String documentTitle;
    /** The page's favicon; ours to dispose. Null while the tab shows the generic globe. */
    private Image favicon;
    private boolean loading;
    private long createdNanos;
    private long navigationStartedNanos;

    protected BrowserFrame(Subapp owner, String url) {
        super(owner);
        this.url = url == null || url.isBlank() ? NEW_TAB_URL : url;
    }

    // =========================================================================
    // For subclasses
    // =========================================================================

    /** The WebView2 user data folder: cookies, cache, logins. Tabs sharing it share their sessions. */
    protected Path userDataDirectory() {
        return getApp().getWorkingDirectory().toAbsolutePath().resolve("data_runtime/webview2_browser");
    }

    /** True to create the WebView2 with browser extensions enabled; needs a user data folder of its own. */
    protected boolean browserExtensions() {
        return false;
    }

    /** Buttons inside the address field, at its right end (the star). */
    protected void addAddressBarButtons(AddressBar bar) {}

    /** Buttons between the address field and the menu button; {@link #toolbarButton} makes one. */
    protected void addToolbarButtons(Composite parent) {}

    /** Rows under the toolbar (a favorites bar); {@code parent} has a one-column GridLayout. */
    protected void addRows(Composite parent) {}

    /** Items of the menu button, between "New tab" and "Developer tools". */
    protected void fillMenu(Menu menu) {}

    /** Where a new tab opens (Ctrl+T, a link that asks for a new window). Here: in this tab. */
    protected void openInNewTab(String url) {
        navigate(url);
    }

    /** The page's address changed (navigation, history, same-document change). */
    protected void urlChanged(String url) {}

    /** Called once WebView2 is ready; overrides call this first. */
    protected void onWebViewReady() {
        webViewReady = true;
        log.debug("Browser: WebView2 ready in {} ms", (System.nanoTime() - createdNanos) / 1_000_000);
        webView.setSourceChangedListener(this::sourceChanged);
        webView.setPageListener(pageListener);
        webView.setNewWindowHandler(this::openInNewTab);
        webView.setAcceleratorKeyFilter(this::acceleratorKey);
        String target = pendingUrl;
        pendingUrl = null;
        navigate(target);
        if (NEW_TAB_URL.equals(target)) addressBar.focusAndSelectAll();
    }

    /** A square toolbar button with a grey icon from {@link BrowserTheme}. */
    protected BrowserButton toolbarButton(Composite parent, String icon, String tooltip, Runnable action) {
        return new BrowserButton(parent, BrowserTheme.icon(getDisplay(), icon), tooltip, action);
    }

    /** A pop-up menu filled by {@code fill}, opened under {@code anchor} and disposed after it closes. */
    protected void showMenu(BrowserButton anchor, Consumer<Menu> fill) {
        Menu menu = new Menu(getShell(), SWT.POP_UP);
        fill.accept(menu);
        menu.addListener(SWT.Hide, e -> getDisplay().asyncExec(menu::dispose));
        anchor.showMenuBelow(menu);
    }

    protected static MenuItem menuItem(Menu menu, String text, Runnable action) {
        MenuItem item = new MenuItem(menu, SWT.PUSH);
        item.setText(text);
        item.addListener(SWT.Selection, e -> action.run());
        return item;
    }

    // =========================================================================
    // Frame
    // =========================================================================

    /** Longer page titles are cut on the tab, so one page does not make its tab half the window wide. */
    private static final int MAX_TAB_TITLE = 40;

    /** The tab text; subclasses may add to it (DS_Money's prefix). */
    @Override
    public String getTitle() {
        return pageTitle();
    }

    /** The page's title for people: the document title, else the host, else the URL; "New tab" for a blank tab. */
    protected String pageTitle() {
        // ContentFrame's constructor asks for the title (DSPanel.addFrame) before this class's fields
        // are assigned: documentTitle and url can be null here.
        if (documentTitle != null && !documentTitle.isBlank()) {
            return documentTitle.length() <= MAX_TAB_TITLE ? documentTitle
                    : documentTitle.substring(0, MAX_TAB_TITLE - 3) + "...";
        }
        if (url == null || NEW_TAB_URL.equals(url)) return "New tab";
        try {
            String host = URI.create(url).getHost();
            if (host != null && !host.isBlank()) return host;
        } catch (RuntimeException ignored) {
            // Not a parseable URL; the URL itself is the best title.
        }
        return url;
    }

    @Override
    public PanelName getDefaultPanel() { return PanelName.CENTER_LEFT; }

    @Override
    public void createContent() {
        BrowserTheme.init(getDisplay(), getApp().getWorkingDirectory().toAbsolutePath(), getApp().getDpiScaleX());
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);
        setBackground(BrowserTheme.TOOLBAR);

        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setBackground(BrowserTheme.TOOLBAR);
        toolbar.setBackgroundMode(SWT.INHERIT_FORCE);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        GridLayout toolbarLayout = new GridLayout(6, false);
        toolbarLayout.marginWidth = BrowserTheme.px(6);
        toolbarLayout.marginHeight = BrowserTheme.px(4);
        toolbarLayout.horizontalSpacing = BrowserTheme.px(2);
        toolbar.setLayout(toolbarLayout);

        backButton = toolbarButton(toolbar, BrowserTheme.BACK, "Back (Alt+Left)", () -> webView.goBack());
        forwardButton = toolbarButton(toolbar, BrowserTheme.FORWARD, "Forward (Alt+Right)", () -> webView.goForward());
        reloadButton = toolbarButton(toolbar, BrowserTheme.RELOAD, "Reload this page (F5)", this::reloadOrStop);
        backButton.setEnabled(false);
        forwardButton.setEnabled(false);

        addressBar = new AddressBar(toolbar, this::navigateTyped, this::focusPage);
        GridData addressData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        addressData.horizontalIndent = BrowserTheme.px(4);
        addressBar.setLayoutData(addressData);
        addAddressBarButtons(addressBar);

        Composite extra = new Composite(toolbar, SWT.NONE);
        RowLayout extraLayout = new RowLayout(SWT.HORIZONTAL);
        extraLayout.marginLeft = BrowserTheme.px(4);
        extraLayout.marginRight = extraLayout.marginTop = extraLayout.marginBottom = 0;
        extraLayout.spacing = BrowserTheme.px(2);
        extraLayout.center = true;
        extra.setLayout(extraLayout);
        extra.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, false, false));
        addToolbarButtons(extra);
        if (extra.getChildren().length == 0) {
            ((GridData) extra.getLayoutData()).exclude = true;
            extra.setVisible(false);
        }

        menuButton = toolbarButton(toolbar, BrowserTheme.MENU, "Menu", this::showMainMenu);

        addRows(this);
        loadingLine = new LoadingLine(this);
        loadingLine.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        messageBar = new MessageBar(this);

        createdNanos = System.nanoTime();
        pendingUrl = url;
        webView = new DS_WebView2(this, SWT.NONE, this::onWebViewReady, userDataDirectory(), false, browserExtensions());
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        linkPreview = new CLabel(this, SWT.NONE);
        linkPreview.setMargins(BrowserTheme.px(8), BrowserTheme.px(3), BrowserTheme.px(8), BrowserTheme.px(3));
        linkPreview.setBackground(BrowserTheme.ADDRESS_FIELD);
        linkPreview.setForeground(BrowserTheme.TEXT);
        linkPreview.addListener(SWT.Paint, e -> {
            Point size = linkPreview.getSize();
            e.gc.setForeground(BrowserTheme.SEPARATOR);
            e.gc.drawRectangle(0, 0, size.x - 1, size.y - 1);
        });
        GridData previewData = new GridData();
        previewData.exclude = true;
        linkPreview.setLayoutData(previewData);
        linkPreview.setVisible(false);
        webView.addListener(SWT.Resize, e -> {
            if (linkPreview.getVisible()) placeLinkPreview();
        });

        setTabIcon(BrowserTheme.icon(getDisplay(), BrowserTheme.GLOBE));
        addListener(SWT.Dispose, e -> {
            if (favicon != null) favicon.dispose();
        });
        addressBar.setUrl(url);
    }

    // =========================================================================
    // Navigation
    // =========================================================================

    public void navigate(String target) {
        url = target;
        addressBar.setUrl(target);
        if (!webViewReady) {
            pendingUrl = target;
            return;
        }
        log.debug("Browser: navigating to {}", target);
        webView.navigate(target);
    }

    /**
     * Typed text as an address: a URL as it is, something that looks like a host name with https://
     * (http:// for localhost), anything else a web search.
     */
    public static String resolveTyped(String typed) {
        if (typed.contains("://") || typed.startsWith("about:") || typed.startsWith("data:")) return typed;
        if (typed.contains(" ")) return SEARCH_URL + URLEncoder.encode(typed, StandardCharsets.UTF_8);
        if (typed.startsWith("localhost")) return "http://" + typed;
        if (typed.contains(".")) return "https://" + typed;
        return SEARCH_URL + URLEncoder.encode(typed, StandardCharsets.UTF_8);
    }

    private void navigateTyped(String typed) {
        navigate(resolveTyped(typed));
        focusPage();
    }

    private void focusPage() {
        webView.setFocusInBrowser();
    }

    private void reloadOrStop() {
        if (loading) webView.stop();
        else webView.reload();
    }

    private void sourceChanged(String newUrl) {
        if (isDisposed()) return;
        url = newUrl;
        addressBar.setUrl(newUrl);
        urlChanged(newUrl);
    }

    private void setLoading(boolean loading) {
        this.loading = loading;
        loadingLine.setLoading(loading);
        reloadButton.setIcon(BrowserTheme.icon(getDisplay(), loading ? BrowserTheme.STOP : BrowserTheme.RELOAD));
        reloadButton.setToolTipText(loading ? "Stop loading this page (Esc)" : "Reload this page (F5)");
    }

    private void updateHistoryButtons() {
        backButton.setEnabled(webView.canGoBack());
        forwardButton.setEnabled(webView.canGoForward());
    }

    private final DS_WebView2.PageListener pageListener = new DS_WebView2.PageListener() {
        @Override
        public void navigationStarting(String uri) {
            navigationStartedNanos = System.nanoTime();
            setLoading(true);
        }

        @Override
        public void navigationCompleted(boolean success, int webErrorStatus) {
            log.debug("Browser: {} in {} ms ({})", success ? "loaded" : "failed, web error status " + webErrorStatus,
                    (System.nanoTime() - navigationStartedNanos) / 1_000_000, url);
            setLoading(false);
            updateHistoryButtons();
        }

        @Override
        public void historyChanged() {
            updateHistoryButtons();
        }

        @Override
        public void documentTitleChanged(String title) {
            documentTitle = title;
            updateTabText();
        }

        @Override
        public void statusBarTextChanged(String text) {
            showLinkPreview(text);
        }

        @Override
        public void faviconChanged(byte[] png) {
            setFavicon(png);
        }
    };

    /** Keys pressed while the page has focus; returns false for the ones handled here. */
    private boolean acceleratorKey(int virtualKey, boolean ctrl, boolean shift, boolean alt) {
        Runnable action = null;
        if ((ctrl && !alt && !shift && virtualKey == 'L') || (alt && !ctrl && !shift && virtualKey == 'D')) {
            action = addressBar::focusAndSelectAll;
        } else if (ctrl && !alt && !shift && virtualKey == 'T') {
            action = () -> openInNewTab(NEW_TAB_URL);
        }
        if (action == null) return true;
        // Out of WebView2's key event before moving focus or opening tabs.
        Runnable run = action;
        getDisplay().asyncExec(() -> {
            if (!isDisposed()) run.run();
        });
        return false;
    }

    // =========================================================================
    // Menu, link preview, favicon
    // =========================================================================

    private void showMainMenu() {
        showMenu(menuButton, menu -> {
            menuItem(menu, "New tab\tCtrl+T", () -> openInNewTab(NEW_TAB_URL));
            new MenuItem(menu, SWT.SEPARATOR);
            fillMenu(menu);
            // fillMenu may add nothing: one separator between the groups either way.
            if ((menu.getItem(menu.getItemCount() - 1).getStyle() & SWT.SEPARATOR) == 0) new MenuItem(menu, SWT.SEPARATOR);
            menuItem(menu, "Developer tools\tF12", () -> webView.openDevTools());
        });
    }

    /** The link's address at the bottom left of the page, over it, as wide as it needs up to two thirds of the page. */
    private void showLinkPreview(String text) {
        if (text.isEmpty()) {
            linkPreview.setVisible(false);
            return;
        }
        linkPreview.setText(text);
        placeLinkPreview();
        linkPreview.moveAbove(webView);
        linkPreview.setVisible(true);
    }

    private void placeLinkPreview() {
        Rectangle page = webView.getBounds();
        Point size = linkPreview.computeSize(SWT.DEFAULT, SWT.DEFAULT);
        int width = Math.min(size.x, page.width * 2 / 3);
        linkPreview.setBounds(page.x, page.y + page.height - size.y, width, size.y);
    }

    private void setFavicon(byte[] png) {
        Image next = png == null ? null : BrowserTheme.fromPng(getDisplay(), png, BrowserTheme.ICON);
        setTabIcon(next != null ? next : BrowserTheme.icon(getDisplay(), BrowserTheme.GLOBE));
        if (favicon != null) favicon.dispose();
        favicon = next;
    }
}
