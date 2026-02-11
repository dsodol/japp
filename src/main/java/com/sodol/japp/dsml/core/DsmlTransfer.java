package com.sodol.japp.dsml.core;

import org.eclipse.swt.dnd.ByteArrayTransfer;
import org.eclipse.swt.dnd.TransferData;

import java.nio.charset.StandardCharsets;

/**
 * Custom clipboard transfer type for DSML content.
 * Allows paste to detect content originated from DSML editor.
 */
public class DsmlTransfer extends ByteArrayTransfer {

    private static final String TYPE_NAME = "application/x-dsml";
    private static final int TYPE_ID = registerType(TYPE_NAME);
    private static final DsmlTransfer INSTANCE = new DsmlTransfer();

    private DsmlTransfer() {}

    public static DsmlTransfer getInstance() {
        return INSTANCE;
    }

    @Override
    protected int[] getTypeIds() {
        return new int[]{TYPE_ID};
    }

    @Override
    protected String[] getTypeNames() {
        return new String[]{TYPE_NAME};
    }

    @Override
    protected void javaToNative(Object object, TransferData transferData) {
        if (object instanceof String s) {
            super.javaToNative(s.getBytes(StandardCharsets.UTF_8), transferData);
        }
    }

    @Override
    protected Object nativeToJava(TransferData transferData) {
        byte[] bytes = (byte[]) super.nativeToJava(transferData);
        return bytes != null ? new String(bytes, StandardCharsets.UTF_8) : null;
    }
}
