package com.sodol.dscw.subapps.headlessrider;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Session metadata for JSON serialization.
 * Represents a single conversation session within a HeadlessRider frame.
 *
 * Raw JSON messages are stored in separate numbered files (0001.json, 0002.json, etc.)
 * in the session directory. This class only holds metadata.
 *
 * Lifecycle:
 * - Created when user starts Claude Code (startTime set, endTime null)
 * - Messages saved to individual files as conversation progresses
 * - Closed when user stops (endTime set) or starts new session
 * - Becomes "previous session" when endTime is not null
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class HeadlessRiderSession {

    private String sessionId;      // Claude's session ID from system/init message
    private long startTime;        // Epoch millis
    private Long endTime;          // Epoch millis, null if active
    private int messageCount;      // Number of message files in session directory

    // Jackson requires no-arg constructor
    public HeadlessRiderSession() {
    }

    public HeadlessRiderSession(String sessionId, long startTime) {
        this.sessionId = sessionId;
        this.startTime = startTime;
        this.endTime = null;
        this.messageCount = 0;
    }

    // Getters and setters
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }

    public long getStartTime() { return startTime; }
    public void setStartTime(long startTime) { this.startTime = startTime; }

    public Long getEndTime() { return endTime; }
    public void setEndTime(Long endTime) { this.endTime = endTime; }

    public int getMessageCount() { return messageCount; }
    public void setMessageCount(int messageCount) { this.messageCount = messageCount; }

    public boolean isActive() { return endTime == null; }

    public void incrementMessageCount() { this.messageCount++; }

    public void close() { this.endTime = System.currentTimeMillis(); }
}
