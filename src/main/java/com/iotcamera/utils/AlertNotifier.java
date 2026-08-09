package com.iotcamera.utils;

import com.iotcamera.model.DetectionResult;

import java.awt.*;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Thread-safe utility to handle audio sirens/alarms and dispatch automated
 * push notifications/webhooks when an intruder is detected.
 */
public class AlertNotifier {

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static String webhookUrl = null; // optional configurable webhook URL

    public static void setWebhookUrl(String url) {
        webhookUrl = url;
    }

    /** Triggers local system audio alarm and dispatches webhook & Telegram alerts asynchronously. */
    public static void notifyIntruder(DetectionResult result, java.io.File photoFile) {
        executor.submit(() -> {
            // 1. Play local audible alarm sound (in background thread so it doesn't delay alerts)
            new Thread(() -> {
                try {
                    for (int i = 0; i < 3; i++) {
                        Toolkit.getDefaultToolkit().beep();
                        Thread.sleep(100);
                    }
                } catch (Exception ignored) {
                }
            }).start();

            // 2. Print system alert console message
            System.out.println("\n🚨 [SECURITY ALERT] Intruder detected! " + result.toString() + "\n");
            System.out.flush();

            // 3. Dispatch HTTP Webhook payload if configured
            if (webhookUrl != null && !webhookUrl.trim().isEmpty()) {
                sendHttpWebhook(result);
            }

            // 4. Dispatch Telegram photo notification if configured
            if (TelegramNotifier.getInstance().isConfigured()) {
                if (photoFile != null && photoFile.exists()) {
                    TelegramNotifier.getInstance().sendIntruderSnapshotAsync(photoFile, result.getLabel(), result.getFrameNumber(), result.getConfidence());
                } else {
                    TelegramNotifier.getInstance().sendTextMessageAsync("🚨 INTRUDER DETECTED! Status: " + result.getLabel() + " (Frame #" + result.getFrameNumber() + ")", null, null);
                }
            } else {
                System.err.println("⚠️ [AlertNotifier] Telegram is not configured! Token or Chat ID missing.");
            }
        });
    }

    private static void sendHttpWebhook(DetectionResult result) {
        try {
            URL url = new URL(webhookUrl);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);

            String jsonPayload = String.format(
                "{\"content\": \"🚨 **INTRUDER ALERT!** Detected %s (Frame #%d) at %s\"}",
                result.getLabel(), result.getFrameNumber(), result.getTimestamp().toString()
            );

            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonPayload.getBytes(StandardCharsets.UTF_8));
            }
            conn.getResponseCode(); // Execute connection
        } catch (Exception e) {
            System.err.println("[AlertNotifier] Webhook failed: " + e.getMessage());
        }
    }
}
