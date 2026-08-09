package com.iotcamera.analytics;

import com.iotcamera.model.DetectionResult;
import com.iotcamera.model.FrameData;

/**
 * Contract for any frame analytics implementation. The mini project ships
 * with a lightweight rule-based detector (see {@link RuleBasedDetector}),
 * but any real ML model (ONNX/TensorFlow face or object detector) can be
 * dropped in later just by implementing this interface — nothing else in
 * the pipeline needs to change.
 */
public interface Detector {
    DetectionResult analyze(FrameData current, FrameData previous);
}
