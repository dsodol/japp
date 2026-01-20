package com.sodol.dscw;

/**
 * Registration info for a subapp.
 * Holds metadata (display name, description) alongside the class.
 * Allows Options dialog to show subapp info without instantiation.
 */
public class SubappInfo {
    public final Class<? extends Subapp> clazz;
    public final String displayName;
    public final String description;
    public final boolean canDisable;

    public SubappInfo(Class<? extends Subapp> clazz, String displayName, String description) {
        this(clazz, displayName, description, true);
    }

    public SubappInfo(Class<? extends Subapp> clazz, String displayName, String description, boolean canDisable) {
        this.clazz = clazz;
        this.displayName = displayName;
        this.description = description;
        this.canDisable = canDisable;
    }
}
