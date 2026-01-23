package com.sodol.japp.core;

/**
 * Base class for singleton frames that cannot be disposed mid-session.
 * Close button hides instead of disposing.
 *
 * Use this for:
 * - App singletons (created by DSBaseApp.createSingletonFrames)
 * - Subapp singletons (one instance per subapp, lives while enabled)
 *
 * Pinning is NOT set by default - each frame decides its own policy.
 * Visibility is controlled by getDefaultPanel():
 *   - Return a visible panel → visible on first run
 *   - Return HIDDEN → hidden on first run
 *
 * Subclasses can override handleCloseRequest() to add behavior before/after hiding.
 */
public abstract class SingletonFrame extends ContentFrame {

    protected SingletonFrame(Subapp owner) {
        super(owner);
    }

    @Override
    public void handleCloseRequest() {
        this.getApp().hide(this);
    }

    /**
     * Singleton frames hide instead of disposing.
     */
    @Override
    public void close() {
        getApp().hide(this);
    }
}
