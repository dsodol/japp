package com.sodol.dscw;

import org.eclipse.swt.graphics.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Parking lot for orphaned SWT resources that cannot be safely disposed.
 *
 * When global resources (like appFont) are replaced, old resources may still
 * be referenced by frames that haven't handled the change notification.
 * Instead of risking crashes by disposing immediately, we queue them here.
 *
 * The queue never drains during runtime. At shutdown, we log the size
 * and let process exit clean up.
 */
public class DisposeQueue {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final List<Resource> queue = new ArrayList<>();

    /**
     * Add a resource to the dispose queue.
     * Does nothing if resource is null or already disposed.
     */
    public static void add(Resource resource) {
        if (resource != null && !resource.isDisposed()) {
            queue.add(resource);
            log.trace("Queued resource: {} (queue size: {})", resource.getClass().getSimpleName(), queue.size());
        }
    }

    /**
     * Get current queue size.
     */
    public static int size() {
        return queue.size();
    }

    /**
     * Log queue size at shutdown and clear.
     * No actual disposal — process exit handles cleanup.
     */
    public static void logAndClear() {
        log.info("Dispose queue size at exit: {}", queue.size());
        queue.clear();
    }
}
