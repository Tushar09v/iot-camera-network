package com.iotcamera.network;

import com.iotcamera.model.AnalyticsData;
import com.iotcamera.model.FrameData;

import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Sender-side networking: opens a {@link ServerSocket}, waits for a single
 * receiver to connect, then continuously drains frames from a BlockingQueue
 * (fed by {@link com.iotcamera.camera.CameraCapture}) and streams them over
 * the socket using a simple length-prefixed protocol:
 *
 *      [4-byte big-endian length][JPEG bytes...]
 *
 * This runs as its own thread so a slow or stalled client never blocks
 * webcam capture or AI analytics.
 */
public class ImageServer implements Runnable {

    private final int port;
    private final BlockingQueue<FrameData> inputQueue;
    private final AnalyticsData analyticsData;
    private final NetworkListener listener;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private ServerSocket serverSocket;
    private volatile Socket clientSocket;

    public ImageServer(int port, BlockingQueue<FrameData> inputQueue,
                        AnalyticsData analyticsData, NetworkListener listener) {
        this.port = port;
        this.inputQueue = inputQueue;
        this.analyticsData = analyticsData;
        this.listener = listener;
    }

    @Override
    public void run() {
        running.set(true);
        try {
            serverSocket = new ServerSocket(port);
            notifyStatus("Waiting for receiver on port " + port + "...");

            while (running.get()) {
                try {
                    clientSocket = serverSocket.accept();
                    clientSocket.setTcpNoDelay(true); // send frames immediately, don't batch small writes
                    notifyStatus("Connected: " + clientSocket.getInetAddress().getHostAddress());

                    streamFramesToClient(clientSocket);

                } catch (IOException e) {
                    if (running.get()) {
                        notifyError("Client disconnected: " + e.getMessage());
                        notifyStatus("Waiting for receiver on port " + port + "...");
                    }
                } finally {
                    closeQuietly(clientSocket);
                }
            }
        } catch (IOException e) {
            notifyError("Could not start server on port " + port + ": " + e.getMessage());
            notifyStatus("Server failed to start");
        }
    }

    private void streamFramesToClient(Socket client) throws IOException {
        DataOutputStream out = new DataOutputStream(client.getOutputStream());

        while (running.get() && !client.isClosed()) {
            try {
                // take() blocks until camera capture produces the next frame —
                // no busy-waiting on an empty queue.
                FrameData frame = inputQueue.take();
                byte[] data = frame.getCompressedBytes();

                out.writeInt(data.length);
                out.write(data);
                out.flush();

                analyticsData.incrementFramesSent();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                running.set(false);
            }
        }
    }

    public void stop() {
        running.set(false);
        closeQuietly(clientSocket);
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
            // Best-effort shutdown.
        }
    }

    private void closeQuietly(Socket socket) {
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
