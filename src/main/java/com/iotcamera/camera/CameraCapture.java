package com.iotcamera.camera;

import com.github.sarxos.webcam.Webcam;
import com.github.sarxos.webcam.WebcamResolution;
import com.iotcamera.model.FrameData;
import com.iotcamera.utils.Constants;
import com.iotcamera.utils.ImageUtils;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Producer thread: grabs frames from the default webcam every
 * {@link Constants#CAPTURE_INTERVAL_MS} and fans each frame out to two
 * independent bounded BlockingQueues — one feeding the AI analytics
 * consumer thread, one feeding the network-transmission consumer thread —
 * plus an optional direct callback for the live GUI preview.
 *
 * Runs as a dedicated Thread rather than being driven by a Timer so it can
 * block cleanly on webcam I/O without tying up the Swing Event Dispatch
 * Thread or a shared thread pool.
 */
public class CameraCapture implements Runnable {

    private final BlockingQueue<FrameData> analyticsQueue;
    private final BlockingQueue<FrameData> networkQueue;
    private final FrameListener previewListener; // may be null
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong frameCounter = new AtomicLong(0);

    private Webcam webcam;

    public CameraCapture(BlockingQueue<FrameData> analyticsQueue, BlockingQueue<FrameData> networkQueue,
                          FrameListener previewListener) {
        this.analyticsQueue = analyticsQueue;
        this.networkQueue = networkQueue;
        this.previewListener = previewListener;
    }

    /** Opens the default system webcam. Throws if none is available. */
    public void openWebcam() throws WebcamUnavailableException {
        webcam = Webcam.getDefault();
        if (webcam == null) {
            throw new WebcamUnavailableException("No webcam detected on this device.");
        }
        webcam.setViewSize(WebcamResolution.VGA.getSize());
        try {
            webcam.open();
        } catch (Exception e) {
            throw new WebcamUnavailableException("Failed to open webcam: " + e.getMessage(), e);
        }
    }

    public boolean isWebcamOpen() {
        return webcam != null && webcam.isOpen();
    }

    @Override
    public void run() {
        if (webcam == null || !webcam.isOpen()) {
            throw new IllegalStateException("Webcam must be opened via openWebcam() before starting capture.");
        }
        running.set(true);

        while (running.get()) {
            try {
                BufferedImage image = webcam.getImage();
                if (image == null) {
                    // Webcam returned no frame this cycle (e.g. still warming up); skip.
                    Thread.sleep(200);
                    continue;
                }

                byte[] compressed = ImageUtils.toByteArray(image);
                FrameData frame = new FrameData(image, compressed, frameCounter.incrementAndGet(), Instant.now());

                // Non-blocking offer: if a queue is full we simply drop this frame
                // for that consumer rather than blocking the capture loop
                // indefinitely (keeps the live preview responsive). Each queue is
                // independent so a slow network link never stalls AI analytics
                // and vice versa.
                analyticsQueue.offer(frame);
                networkQueue.offer(frame);

                if (previewListener != null) {
                    previewListener.onFrameCaptured(frame);
                }

                Thread.sleep(Constants.CAPTURE_INTERVAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                running.set(false);
            } catch (IOException e) {
                System.err.println("[CameraCapture] Failed to encode frame: " + e.getMessage());
            } catch (Exception e) {
                System.err.println("[CameraCapture] Unexpected capture error: " + e.getMessage());
            }
        }
    }

    /** Signals the capture loop to stop and releases the webcam device. */
    public void stop() {
        running.set(false);
        if (webcam != null && webcam.isOpen()) {
            webcam.close();
        }
    }

    public long getFramesCaptured() {
        return frameCounter.get();
    }

    /** Checked exception raised when the webcam cannot be found or opened. */
    public static class WebcamUnavailableException extends Exception {
        public WebcamUnavailableException(String message) {
            super(message);
        }

        public WebcamUnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
