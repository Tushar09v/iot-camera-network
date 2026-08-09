package com.iotcamera.camera;

import com.iotcamera.model.FrameData;

/**
 * Callback for consumers that want to be notified whenever a new frame is
 * captured. Kept as a functional interface so the GUI can attach a simple
 * lambda for live preview without depending on the capture thread's internals.
 */
@FunctionalInterface
public interface FrameListener {
    void onFrameCaptured(FrameData frame);
}
