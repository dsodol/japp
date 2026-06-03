package com.sodol.japp.core;

import java.util.List;

/**
 * Lets a framework subapp deliver a one-line notification to a session owned by some other,
 * app-specific subapp — without depending on that subapp's classes.
 *
 * <p>The provider (e.g. HeadlessRider) implements this interface; consumers (e.g. the TinyMCE
 * editor) discover it via {@link App#findSubapp(Class)} and use it through this type only, so the
 * dependency points provider&rarr;core, never consumer&rarr;provider.
 */
public interface SessionNotifier {

    /** A session the user can pick as a notification target. */
    record Target(String id, String label) {}

    /** Sessions currently available as notification targets. */
    List<Target> listTargets();

    /** Deliver a one-line message to the target with the given id (no-op if it is gone). */
    void notifyTarget(String targetId, String message);
}
