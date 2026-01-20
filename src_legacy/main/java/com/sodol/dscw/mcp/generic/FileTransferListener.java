package com.sodol.dscw.mcp.generic;

import java.nio.file.Path;

/**
 * Notified when file transfers complete.
 */
public interface FileTransferListener {
    void onDownload(String virtualPath, Path realPath, long bytes);
    void onUpload(String virtualPath, Path realPath, long bytes);
}
