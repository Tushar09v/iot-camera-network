package com.iotcamera.model;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe running counters for the analytics panels. Multiple threads
 * (capture, network, receiver) update this concurrently, so every field
 * uses an atomic type instead of plain ints/longs guarded by locks.
 */
public final class AnalyticsData {

    private final AtomicLong framesSent = new AtomicLong(0);
    private final AtomicLong framesReceived = new AtomicLong(0);
    private final AtomicLong totalDetections = new AtomicLong(0);
    private final AtomicLong totalProcessingTimeMs = new AtomicLong(0);
    private final AtomicLong processedFrameCount = new AtomicLong(0);

    private final AtomicReference<Double> currentFps = new AtomicReference<>(0.0);
    private final AtomicReference<Double> currentLatencyMs = new AtomicReference<>(0.0);
    private final AtomicReference<String> lastLabel = new AtomicReference<>("none");

    public void incrementFramesSent() {
        framesSent.incrementAndGet();
    }

    public void incrementFramesReceived() {
        framesReceived.incrementAndGet();
    }

    public void recordDetection(DetectionResult result) {
        totalDetections.addAndGet(result.getObjectCount());
        totalProcessingTimeMs.addAndGet(result.getProcessingTimeMs());
        processedFrameCount.incrementAndGet();
        lastLabel.set(result.getLabel());
    }

    public void updateFps(double fps) {
        currentFps.set(fps);
    }

    public void updateLatency(double latencyMs) {
        currentLatencyMs.set(latencyMs);
    }

    public long getFramesSent() {
        return framesSent.get();
    }

    public long getFramesReceived() {
        return framesReceived.get();
    }

    public long getTotalDetections() {
        return totalDetections.get();
    }

    public double getAverageProcessingTimeMs() {
        long count = processedFrameCount.get();
        return count == 0 ? 0.0 : (double) totalProcessingTimeMs.get() / count;
    }

    public double getCurrentFps() {
        return currentFps.get();
    }

    public double getCurrentLatencyMs() {
        return currentLatencyMs.get();
    }

    public String getLastLabel() {
        return lastLabel.get();
    }
}
