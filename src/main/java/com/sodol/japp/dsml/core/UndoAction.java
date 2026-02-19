package com.sodol.japp.dsml.core;

public abstract class UndoAction {
    public abstract void restore(DsmlGenericDocument doc);
}
