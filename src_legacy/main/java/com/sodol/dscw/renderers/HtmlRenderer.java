package com.sodol.dscw.renderers;

import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.ProgressAdapter;
import org.eclipse.swt.browser.ProgressEvent;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * HTML renderer using embedded Browser widget.
 *
 * Displays HTML files in their rendered form.
 * Reusable in any context - knows nothing about QuickView.
 */
public class HtmlRenderer extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Browser browser;

    /**
     * Create an HTML renderer displaying the given file.
     *
     * @param parent Parent composite
     * @param file   HTML file to display
     */
    public HtmlRenderer(Composite parent, Path file) {
        super(parent, SWT.NONE);
        setLayout(new FillLayout());

        browser = new Browser(this, SWT.NONE);

        // Load the file via file:// URL
        String url = file.toUri().toString();
        browser.setUrl(url);

        log.trace("HtmlRenderer created for: {}", file.getFileName());
    }

    /**
     * Navigate to a different URL or file.
     */
    public void setUrl(String url) {
        if (browser.isDisposed()) return;
        browser.setUrl(url);
    }

    /**
     * Get the current URL.
     */
    public String getUrl() {
        if (browser.isDisposed()) return "";
        return browser.getUrl();
    }

    /**
     * Refresh the current page.
     */
    public void refresh() {
        if (browser.isDisposed()) return;
        browser.refresh();
    }

    /**
     * Navigate back in browser history.
     */
    public void back() {
        if (browser.isDisposed()) return;
        browser.back();
    }

    /**
     * Check if back navigation is available.
     */
    public boolean canGoBack() {
        return !browser.isDisposed() && browser.isBackEnabled();
    }

    /**
     * Get current vertical scroll position (pixels from top).
     */
    public int getScrollPosition() {
        if (browser.isDisposed()) return 0;
        Object result = browser.evaluate("return window.scrollY;");
        return result instanceof Number ? ((Number) result).intValue() : 0;
    }

    /**
     * Set vertical scroll position (pixels from top).
     * Waits for page to finish loading before scrolling.
     */
    public void setScrollPosition(int scrollY) {
        if (browser.isDisposed()) return;
        browser.addProgressListener(new ProgressAdapter() {
            @Override
            public void completed(ProgressEvent event) {
                browser.removeProgressListener(this);
                if (!browser.isDisposed()) {
                    browser.execute("window.scrollTo(0, " + scrollY + ");");
                }
            }
        });
    }
}
