package com.sodol.japp.core;

/**
 * Represents the lifecycle state of a ContentFrame.
 *
 * State transitions:
 * - STAGING: Initial state, frame hidden in staging panel
 * - ROUTED_BACKGROUND: Frame routed to a panel but not the selected tab
 * - ROUTED_FOREGROUND: Frame's tab is selected, content visible (may not have app focus)
 * - ACTIVE_FOCUS: Frame has app-wide focus (owns menus, keyboard input)
 * - DISPOSED: Frame destroyed
 *
 * Key distinction:
 * - ROUTED_FOREGROUND: Tab selected in panel, content visible. Frame should watch/refresh.
 * - ACTIVE_FOCUS: The ONE frame across all panels that has keyboard/menu focus.
 *
 * Multiple frames can be ROUTED_FOREGROUND (one per panel), but only one is ACTIVE_FOCUS.
 *
 * Frames receive onFrameStateChanged() callbacks on each transition.
 */
public enum FrameState {
    /**
     * Frame is hidden in the staging panel.
     * No tab visible to user.
     */
    STAGING,

    /**
     * Frame is routed to a visible panel but another tab is selected.
     * Tab is visible but frame content is not.
     */
    ROUTED_BACKGROUND,

    /**
     * Frame's tab is selected and content is visible to user.
     * Frame should perform its work (watch files, refresh content, etc.).
     * Does NOT have app-wide focus - another frame may have ACTIVE_FOCUS.
     */
    ROUTED_FOREGROUND,

    /**
     * Frame has app-wide focus.
     * Owns menu handlers (Save, Undo, etc.) and receives keyboard input.
     * Only ONE frame across all panels can be in this state.
     */
    ACTIVE_FOCUS,

    /**
     * Frame has been destroyed.
     * Terminal state - no further transitions.
     */
    DISPOSED
}
