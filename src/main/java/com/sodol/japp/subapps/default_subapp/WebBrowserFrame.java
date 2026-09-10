package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.widgets.Label;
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

        statusLabel = toolbar.getSectionRight().addLabel("Creating WebView2...");
        toolbar.enableWrapping();
        toolbar.requestLayout();

        webViewCreatedNanos = System.nanoTime();
        pendingUrl = url;
        Path userDataPath = getApp().getWorkingDirectory().toAbsolutePath().resolve("data_runtime/webview2_browser");
        webView = new DS_WebView2(this, SWT.NONE, this::onWebViewReady, userDataPath);
        webView.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
    }

    private void onWebViewReady() {
        webViewReady = true;
        long ms = (System.nanoTime() - webViewCreatedNanos) / 1_000_000;
        log.info("WebBrowser: WebView2 controller ready in {} ms", ms);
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
        log.info("WebBrowser: navigating to {}", target);
        webView.navigate(target, this::navigationCompleted);
    }

    private void navigationCompleted() {
        if (isDisposed()) return;
        long ms = (System.nanoTime() - navigationStartedNanos) / 1_000_000;
        log.info("WebBrowser: navigation completed in {} ms ({})", ms, url);
        setStatus("Loaded in " + ms + " ms");
    }

    private void sourceChanged(String newUrl) {
        if (isDisposed() || newUrl == null) return;
        url = newUrl;
        if (!urlText.isDisposed() && !urlText.getText().equals(newUrl)) urlText.setText(newUrl);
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
    }
}
