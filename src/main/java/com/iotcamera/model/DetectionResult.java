package com.iotcamera.model;

import java.awt.Rectangle;
import java.time.Instant;
import java.util.Collections;
import java.util.List;

/**
 * Result of running the analytics engine on a single frame.
 * Kept intentionally generic (objectCount + confidence + label) so the
 * underlying detector can later be swapped for a real ML model (e.g. a
 * TensorFlow/ONNX face detector) without touching any GUI or network code.
 */
public final class DetectionResult {

    private final int objectCount;
    private final double confidence;      // 0.0 - 1.0, average confidence across detections
    private final String label;           // e.g. "motion", "face-region", "none"
    private final long processingTimeMs;
    private final Instant timestamp;
    private final long frameNumber;
    private final List<Rectangle> boundingBoxes;

    public DetectionResult(int objectCount, double confidence, String label,
                            long processingTimeMs, Instant timestamp, long frameNumber) {
        this(objectCount, confidence, label, processingTimeMs, timestamp, frameNumber, Collections.emptyList());
    }

    public DetectionResult(int objectCount, double confidence, String label,
                            long processingTimeMs, Instant timestamp, long frameNumber,
                            List<Rectangle> boundingBoxes) {
        this.objectCount = objectCount;
        this.confidence = confidence;
        this.label = label;
        this.processingTimeMs = processingTimeMs;
        this.timestamp = timestamp;
        this.frameNumber = frameNumber;
        this.boundingBoxes = boundingBoxes != null ? boundingBoxes : Collections.emptyList();
    }

    public int getObjectCount() {
        return objectCount;
    }

    public double getConfidence() {
        return confidence;
    }

    public String getLabel() {
        return label;
    }

    public long getProcessingTimeMs() {
        return processingTimeMs;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public long getFrameNumber() {
        return frameNumber;
    }

    public List<Rectangle> getBoundingBoxes() {
        return boundingBoxes;
    }

    @Override
    public String toString() {
        return String.format("Frame #%d | %s | count=%d | confidence=%.2f | %dms",
                frameNumber, label, objectCount, confidence, processingTimeMs);
    }
}
