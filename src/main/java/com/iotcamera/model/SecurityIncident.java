package com.iotcamera.model;

import java.time.Instant;

/**
 * Entity model representing a security incident / detection record stored in the H2 Database.
 */
public class SecurityIncident {

    private final long id;
    private final long frameNumber;
    private final String label;
    private final double confidence;
    private final long processingTimeMs;
    private final Instant timestamp;
    private final String snapshotPath;

    public SecurityIncident(long id, long frameNumber, String label, double confidence,
                            long processingTimeMs, Instant timestamp, String snapshotPath) {
        this.id = id;
        this.frameNumber = frameNumber;
        this.label = label;
        this.confidence = confidence;
        this.processingTimeMs = processingTimeMs;
        this.timestamp = timestamp;
        this.snapshotPath = snapshotPath;
    }

    public long getId() {
        return id;
    }

    public long getFrameNumber() {
        return frameNumber;
    }

    public String getLabel() {
        return label;
    }

    public double getConfidence() {
        return confidence;
    }

    public long getProcessingTimeMs() {
        return processingTimeMs;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public String getSnapshotPath() {
        return snapshotPath;
    }

    @Override
    public String toString() {
        return String.format("Incident #%d: Frame %d | %s (%.0f%%) | %s",
                id, frameNumber, label, confidence * 100, timestamp);
    }
}
