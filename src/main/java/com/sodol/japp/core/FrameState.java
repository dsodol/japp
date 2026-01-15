package com.sodol.japp.core;

/**
 * Represents the lifecycle state of a ContentFrame.
 *
 * State transitions:
 * - STAGING: Initial state, frame hidden in staging panel
 * - ROUTED_BACKGROUND: Frame routed to a panel but not the selected tab
 * - ROUTED_VISIBLE: Frame's tab is selected, content visible to user
 * - DISPOSED: Frame destroyed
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
     * This is the "active" state - frame should perform its work.
     */
    ROUTED_VISIBLE,

    /**
     * Frame has been destroyed.
     * Terminal state - no further transitions.
     */
    DISPOSED
}
