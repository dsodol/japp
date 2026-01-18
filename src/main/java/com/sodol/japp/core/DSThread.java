package com.sodol.japp.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Thread subclass with owner tracking for debugging visibility.
 * Every DSThread knows its owning frame.
 *
 * Thread names are auto-generated in format: [SubappSimpleName:FrameId] Purpose
 * Example: [ClaudeSubapp:3] Reader
 *
 * All DSThreads are daemon threads by default.
 * All DSThreads are tracked in a static registry for inspection.
 */
public class DSThread extends Thread {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Static registry of all DSThreads
    private static final Set<DSThread> allThreads = ConcurrentHashMap.newKeySet();

    private final Subapp ownerSubapp;
    private final ContentFrame ownerFrame;

    /**
     * Create a thread owned by a frame.
     */
    public DSThread(ContentFrame ownerFrame, Runnable target, String purpose) {
        super(target, buildName(ownerFrame.getOwnerSubapp(), ownerFrame, purpose));
        this.ownerSubapp = ownerFrame.getOwnerSubapp();
        this.ownerFrame = ownerFrame;
        setDaemon(true);
        allThreads.add(this);
        log.trace("Created DSThread: {}", getName());
    }

    public DSThread(Subapp ownerSubapp, Runnable target, String purpose) {
        super(target, buildName(ownerSubapp, null, purpose));
        this.ownerSubapp = ownerSubapp;
        this.ownerFrame = null;
        setDaemon(true);
        allThreads.add(this);
        log.trace("Created DSThread: {}", getName());
    }

    private static String buildName(Subapp subapp, ContentFrame frame, String purpose) {
        StringBuilder sb = new StringBuilder();
        sb.append("[");
        sb.append(subapp.getClass().getSimpleName());
        if (frame != null) {
            // Use frame title for thread identification
            sb.append(":").append(frame.getTitle());
        }
        sb.append("] ");
        sb.append(purpose);
        return sb.toString();
    }

    @Override
    public void run() {
        try {
            super.run();
        } finally {
            allThreads.remove(this);
            log.trace("DSThread completed: {}", getName());
        }
    }

    public Subapp getOwnerSubapp() {
        return ownerSubapp;
    }

    public ContentFrame getOwnerFrame() {
        return ownerFrame;
    }

    // Static access methods

    /**
     * Get all currently running DSThreads.
     * Returns a snapshot copy.
     */
    public static Set<DSThread> getAllThreads() {
        return Set.copyOf(allThreads);
    }

    /**
     * Get all DSThreads owned by a specific subapp.
     */
    public static Set<DSThread> getThreadsForSubapp(Subapp subapp) {
        return allThreads.stream()
            .filter(t -> t.ownerSubapp == subapp)
            .collect(Collectors.toSet());
    }

    /**
     * Get all DSThreads owned by a specific frame.
     */
    public static Set<DSThread> getThreadsForFrame(ContentFrame frame) {
        return allThreads.stream()
            .filter(t -> t.ownerFrame == frame)
            .collect(Collectors.toSet());
    }

    /**
     * Find a DSThread by thread ID.
     */
    public static DSThread findDSThreadById(long threadId) {
        for (DSThread dst : DSThread.getAllThreads()) {
            if (dst.threadId() == threadId) {
                return dst;
            }
        }
        return null;
    }

}
