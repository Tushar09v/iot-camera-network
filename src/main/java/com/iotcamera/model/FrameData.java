package com.iotcamera.model;

import java.awt.image.BufferedImage;
import java.time.Instant;

/**
 * Wraps a single captured frame along with metadata that travels with it
 * through the capture -> analytics -> network pipeline. Immutable by design
 * so it can be safely handed between threads via BlockingQueue.
 */
public final class FrameData {

    private final BufferedImage image;
    private final byte[] compressedBytes;
    private final long frameNumber;
    private final Instant capturedAt;

    public FrameData(BufferedImage image, byte[] compressedBytes, long frameNumber, Instant capturedAt) {
        this.image = image;
        this.compressedBytes = compressedBytes;
        this.frameNumber = frameNumber;
        this.capturedAt = capturedAt;
    }

    public BufferedImage getImage() {
        return image;
    }

    public byte[] getCompressedBytes() {
        return compressedBytes;
    }

    public long getFrameNumber() {
        return frameNumber;
    }

    public Instant getCapturedAt() {
        return capturedAt;
    }
}
