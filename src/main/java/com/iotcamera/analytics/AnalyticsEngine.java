package com.iotcamera.analytics;

import com.iotcamera.model.AnalyticsData;
import com.iotcamera.model.DetectionResult;
import com.iotcamera.model.FrameData;
import com.iotcamera.utils.AlertNotifier;
import com.iotcamera.utils.SecurityManager;
import com.iotcamera.utils.TelemetryLogger;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Consumer thread in the producer-consumer pipeline: pulls captured frames
 * off a BlockingQueue, runs the pluggable {@link Detector} on each one, and
 * publishes results both to the shared {@link AnalyticsData} counters and
 * to a listener (typically the sender GUI's analytics panel).
 */
public class AnalyticsEngine implements Runnable {

    private final BlockingQueue<FrameData> inputQueue;
    private final Detector detector;
    private final AnalyticsData analyticsData;
    private final Consumer<DetectionResult> resultListener; // may be null

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile FrameData previousFrame;

    public AnalyticsEngine(BlockingQueue<FrameData> inputQueue, Detector detector,
                            AnalyticsData analyticsData, Consumer<DetectionResult> resultListener) {
        this.inputQueue = inputQueue;
        this.detector = detector;
        this.analyticsData = analyticsData;
        this.resultListener = resultListener;
    }

    @Override
    public void run() {
        running.set(true);
        while (running.get()) {
            try {
                // take() blocks instead of busy-waiting/polling until a frame is available.
                FrameData frame = inputQueue.take();

                DetectionResult result = detector.analyze(frame, previousFrame);
                previousFrame = frame;

                analyticsData.recordDetection(result);
                java.io.File snapshotFile = TelemetryLogger.logDetection(result, frame);

                boolean isIntruderOrMotion = "intruder".equalsIgnoreCase(result.getLabel()) || "motion".equalsIgnoreCase(result.getLabel());
                if (isIntruderOrMotion) {
                    boolean triggered = SecurityManager.getInstance().tryTriggerAlert();
                    if (triggered) {
                        System.out.println("🚨 Intruder Alert Triggered for frame #" + result.getFrameNumber() + " (" + result.getLabel() + ")");
                        AlertNotifier.notifyIntruder(result, snapshotFile);
                    }
                }

                if (resultListener != null) {
                    resultListener.accept(result);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                running.set(false);
            } catch (Exception e) {
                System.err.println("[AnalyticsEngine] Error analyzing frame: " + e.getMessage());
            }
        }
    }

    public void stop() {
        running.set(false);
    }
}
