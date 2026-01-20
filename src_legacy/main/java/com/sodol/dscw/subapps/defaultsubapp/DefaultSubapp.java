package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.settings2.SettingsCopier;
import com.sodol.dscw.subapps.defaultsubapp.mcp_inspector.MCPInspectorFrame;
import com.sodol.dscw.subapps.defaultsubapp.snippets.SnippetsFrame;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Manages the core singleton frames that are always available.
 * This subapp cannot be disabled.
 *
 * Also owns settings that control other subapps (DefaultSubappSettings).
 */
public abstract class DefaultSubapp extends SubappManagerAbstract implements Subapp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Settings owned by this subapp
    protected DefaultSubappSettings defaultSubappSettings;

    // Shared favorites settings (used by all file panels)
    private FavoritesSettings favoritesSettings;

    protected AppInfoFrame appInfoFrame;
    protected LogFrame logFrame;
    protected FileBrowser2Frame fileBrowserFrame;
    protected QuickViewFrame quickViewFrame;
    protected SnippetsFrame snippetsFrame;
    protected MCPInspectorFrame mcpInspectorFrame;
    protected ReferenceSingletonContentFrame referenceFrame;
    protected CursorInfoFrame cursorInfoFrame;
    protected IconGeneratorFrame iconGeneratorFrame;
    protected TestChatInputFrame testChatInputFrame;
    protected TOCFrame tocFrame;
    protected DiffViewerFrame diffViewerFrame;

    public DefaultSubapp() {
        // Empty - initialization happens in init()
    }

    @Override
    public void initSubapp() {
        createFrames();
        log.debug("DefaultSubapp initialized");
    }

    /**
     * Get the subapp settings.
     * Used by SubappManager to determine which subapps to activate.
     */
    public DefaultSubappSettings getDefaultSubappSettings() {
        return defaultSubappSettings;
    }

    /**
     * Get shared favorites settings.
     * Lazy-loaded on first access. Used by all file panels (FileBrowser2, Far).
     */
    public FavoritesSettings getFavoritesSettings() {
        if (favoritesSettings == null) {
            favoritesSettings = new FavoritesSettings();
            AppSettings2.load(favoritesSettings);
        }
        return favoritesSettings;
    }

    private void createFrames() {
        FrameManager fm = this.getApp().getFrameManager();

        appInfoFrame = new AppInfoFrame(this);
        fm.register(appInfoFrame);

        logFrame = new LogFrame(this);
        fm.register(logFrame);

        fileBrowserFrame = new FileBrowser2Frame(this);
        fm.register(fileBrowserFrame);

        // QuickViewFrame - reactive file preview (registers itself as listener when visible)
        quickViewFrame = new QuickViewFrame(this);
        fm.register(quickViewFrame);

        snippetsFrame = new SnippetsFrame(this);
        fm.register(snippetsFrame);

        mcpInspectorFrame = new MCPInspectorFrame(this);
        fm.register(mcpInspectorFrame);

        referenceFrame = new ReferenceSingletonContentFrame(this);
        fm.register(referenceFrame);

        cursorInfoFrame = new CursorInfoFrame(this);
        fm.register(cursorInfoFrame);

        iconGeneratorFrame = new IconGeneratorFrame(this);
        fm.register(iconGeneratorFrame);

        testChatInputFrame = new TestChatInputFrame(this);
        fm.register(testChatInputFrame);

        tocFrame = new TOCFrame(this);
        fm.register(tocFrame);

        diffViewerFrame = new DiffViewerFrame(this);
        fm.register(diffViewerFrame);
    }

    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        // Singleton frames always exist, return existing instance
        return findExistingFrame(frameId);
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        Class<?> frameClass = frameId.getFrameClass();
        if (frameClass == AppInfoFrame.class) return appInfoFrame;
        if (frameClass == LogFrame.class) return logFrame;
        if (frameClass == FileBrowser2Frame.class) return fileBrowserFrame;
        if (frameClass == QuickViewFrame.class) return quickViewFrame;
        if (frameClass == SnippetsFrame.class) return snippetsFrame;
        if (frameClass == MCPInspectorFrame.class) return mcpInspectorFrame;
        if (frameClass == ReferenceSingletonContentFrame.class) return referenceFrame;
        if (frameClass == CursorInfoFrame.class) return cursorInfoFrame;
        if (frameClass == IconGeneratorFrame.class) return iconGeneratorFrame;
        if (frameClass == TestChatInputFrame.class) return testChatInputFrame;
        if (frameClass == TOCFrame.class) return tocFrame;
        if (frameClass == DiffViewerFrame.class) return diffViewerFrame;
        return null;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        // Singleton frames hide on close, they don't actually close
    }

    @Override
    public void saveSubapp() {
        // 1. Save own settings (fonts, window, tray, layout weights)
        AppSettings2.save(defaultSubappSettings);

        // 2. Save shared favorites (if loaded)
        if (favoritesSettings != null) {
            AppSettings2.save(favoritesSettings);
        }

        // 3. Save all frames' inner UI settings
        for (ContentFrame frame : this.getApp().getFrameManager().getAllFrames()) {
            frame.saveInnerUISettings();
        }

        // 4. Save all other enabled subapps
        for (Subapp subapp : this.getApp().getSubappManager().getEnabledSubapps()) {
            if (subapp != this) {
                subapp.saveSubapp();
            }
        }

        log.debug("DefaultSubapp save cascade complete");
    }

    @Override
    public void updateSettings(DS_Settings settings) {
        if (settings instanceof DefaultSubappSettings incoming) {
            SettingsCopier.copy(defaultSubappSettings, incoming);
            applyRuntimeChanges();
            AppSettings2.save(defaultSubappSettings);
            log.debug("DefaultSubapp settings updated from dialog");
        }
    }

    /**
     * Apply runtime changes after settings are updated.
     * Called by updateSettings() when dialog commits changes.
     */
    private void applyRuntimeChanges() {
        // Queue old fonts (they may still be referenced by frames)
        DisposeQueue.add(this.getApp().getAppFont());
        DisposeQueue.add(this.getApp().getChatInputFont());

        // Reinitialize fonts from updated settings
        this.getApp().initFontsFromSettings();

        // Notify frames about font change
        for (ContentFrame frame : this.getApp().getFrameManager().getAllFrames()) {
            frame.onGlobalFontChanged(this.getApp().getAppFont());
        }
    }

    @Override
    public void stopSubapp() {
        // DefaultSubapp cannot be disabled, but implement for interface compliance
    }

    @Override
    public boolean canCreateNew() {
        return false;
    }

    @Override
    public String getMenuLabel() {
        return null;
    }

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        return null;
    }
}
