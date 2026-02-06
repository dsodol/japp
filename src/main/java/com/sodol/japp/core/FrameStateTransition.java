package com.sodol.japp.core;

/**
 * Encapsulates a frame state transition with pre-computed visibility flags.
 * Passed to {@link ContentFrame#onFrameStateChanged(FrameStateTransition)}.
 */
public record FrameStateTransition(
    FrameState oldState,
    FrameState newState,
    boolean becameVisible,
    boolean becameHidden
) {
    public FrameStateTransition(FrameState oldState, FrameState newState) {
        this(
            oldState,
            newState,
            newState.isVisible() && !oldState.isVisible(),
            !newState.isVisible() && oldState.isVisible()
        );
    }

    public boolean isVisible() {
        return newState.isVisible();
    }

    public boolean gainedFocus() {
        return newState == FrameState.ACTIVE_FOCUS && oldState != FrameState.ACTIVE_FOCUS;
    }

    public boolean lostFocus() {
        return oldState == FrameState.ACTIVE_FOCUS && newState != FrameState.ACTIVE_FOCUS;
    }
}
