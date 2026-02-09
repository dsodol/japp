package com.sodol.japp.dsml.core;

/**
 * Context object passed through the checkIntegrity tree walk.
 * Carries verification state that needs to be tracked across the entire traversal.
 */
public class VerificationContext {

    boolean focusedSoftParFound = false;

}
