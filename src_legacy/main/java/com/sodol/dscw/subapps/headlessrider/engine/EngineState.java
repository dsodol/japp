package com.sodol.dscw.subapps.headlessrider.engine;

/**
 * State machine states for HeadlessRiderEngine.
 */
public enum EngineState {

    /** No process running. */
    DISCONNECTED,

    /** Process starting up. */
    CONNECTING,

    /** Ready for user input. */
    READY,

    /** Processing a user message, waiting for response. */
    BUSY
}
