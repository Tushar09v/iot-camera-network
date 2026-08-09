package com.iotcamera.network;

import com.iotcamera.model.AnalyticsData;
import com.iotcamera.model.FrameData;
import com.iotcamera.utils.Constants;
import com.iotcamera.utils.ImageUtils;

import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Receiver-side networking: connects to the sender's IP/port and continuously
 * reads length-prefixed JPEG frames, decodes them, and hands them to a
 * {@link NetworkListener} for display. Runs on its own thread so decoding
 * and the Swing repaint it triggers never block socket reads.
 */
public class ImageClient implements Runnable {

    private final String host;
    private final int port;
    private final AnalyticsData analyticsData;
    private final NetworkListener listener;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong frameCounter = new AtomicLong(0);
    private Socket socket;

    public ImageClient(String host, int port, AnalyticsData analyticsData, NetworkListener listener) {
        this.host = host;
        this.port = port;
        this.analyticsData = analyticsData;
        this.listener = listener;
    }

    @Override
    public void run() {
        running.set(true);
        try {
            socket = new Socket();
            notifyStatus("Connecting to " + host + ":" + port + "...");
            socket.connect(new InetSocketAddress(host, port), Constants.SOCKET_TIMEOUT_MS);
            socket.setTcpNoDelay(true);
            notifyStatus("Connected to " + host + ":" + port);

            DataInputStream in = new DataInputStream(socket.getInputStream());

            while (running.get()) {
                long receiveStart = System.currentTimeMillis();

                int length = in.readInt();
                if (length <= 0 || length > 20_000_000) {
                    // Sanity guard against a corrupted stream.
                    throw new IOException("Received invalid frame length: " + length);
                }

                byte[] data = new byte[length];
                in.readFully(data);

                BufferedImage image = ImageUtils.toBufferedImage(data);
                FrameData frame = new FrameData(image, data, frameCounter.incrementAndGet(), Instant.now());

                analyticsData.incrementFramesReceived();
                analyticsData.updateLatency(System.currentTimeMillis() - receiveStart);

                if (listener != null) {
                    listener.onFrameReceived(frame);
                }
            }
        } catch (IOException e) {
            if (running.get()) {
                notifyError("Connection lost: " + e.getMessage());
                notifyStatus("Disconnected");
            }
        } finally {
            closeQuietly();
        }
    }

    public void stop() {
        running.set(false);
        closeQuietly();
    }

    private void closeQuietly() {
        if (socket != null && !socket.isClosed()) {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }

    private void notifyStatus(String status) {
        if (listener != null) {
            listener.onStatusChanged(status);
        }
    }

    private void notifyError(String message) {
        if (listener != null) {
            listener.onError(message);
        }
    }
}
