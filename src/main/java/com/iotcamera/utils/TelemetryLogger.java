package com.iotcamera.utils;

import com.iotcamera.model.DetectionResult;
import com.iotcamera.model.FrameData;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Thread-safe utility for recording edge telemetry logs in JSON-lines format
 * and saving motion snapshot images to the local filesystem.
 */
public class TelemetryLogger {

    private static final ExecutorService fileWriterPool = Executors.newSingleThreadExecutor();

    private static final File LOG_DIR = new File("logs");
    private static final File SNAPSHOT_DIR = new File("snapshots");

    static {
        if (!LOG_DIR.exists()) LOG_DIR.mkdirs();
        if (!SNAPSHOT_DIR.exists()) SNAPSHOT_DIR.mkdirs();
    }

    public static File logDetection(DetectionResult result, FrameData frame) {
        if (result == null || "none".equalsIgnoreCase(result.getLabel())) {
            return null;
        }

        File snapshotFile = null;
        if (frame != null && frame.getImage() != null) {
            String timestampStr = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss a").format(new Date());
            String fileTimestamp = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS").format(new Date());
            String safeLabel = result.getLabel() != null ? result.getLabel().replaceAll("[^a-zA-Z0-9_-]", "_") : "unknown";
            String filename = String.format("%s_%s_frame%d.jpg",
                    safeLabel, fileTimestamp, result.getFrameNumber());
            snapshotFile = new File(SNAPSHOT_DIR, filename);
            try {
                // Copy frame image & overlay CCTV timestamp banner
                BufferedImage src = frame.getImage();
                BufferedImage annotated = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
                java.awt.Graphics2D g = annotated.createGraphics();
                g.drawImage(src, 0, 0, null);

                // Draw semi-transparent dark banner at the top
                g.setColor(new java.awt.Color(0, 0, 0, 160));
                g.fillRect(0, 0, src.getWidth(), 35);

                // Draw timestamp & alert label in bright yellow text
                g.setColor(java.awt.Color.YELLOW);
                g.setFont(new java.awt.Font("Monospaced", java.awt.Font.BOLD, 16));
                g.drawString("🚨 " + result.getLabel().toUpperCase() + " | TIME: " + timestampStr, 12, 24);
                g.dispose();

                ImageIO.write(annotated, "JPG", snapshotFile);
            } catch (IOException e) {
                System.err.println("[TelemetryLogger] Failed to save snapshot: " + e.getMessage());
            }
        }

        File finalSnapshotFile = snapshotFile;
        fileWriterPool.submit(() -> {
            try (FileWriter fw = new FileWriter(new File(LOG_DIR, "telemetry.jsonl"), true);
                 PrintWriter pw = new PrintWriter(fw)) {
                String json = String.format(
                    "{\"frameNumber\":%d,\"label\":\"%s\",\"objectCount\":%d,\"confidence\":%.2f,\"processingTimeMs\":%d,\"timestamp\":\"%s\"}",
                    result.getFrameNumber(), result.getLabel(), result.getObjectCount(),
                    result.getConfidence(), result.getProcessingTimeMs(), result.getTimestamp().toString()
                );
                pw.println(json);
            } catch (IOException e) {
                System.err.println("[TelemetryLogger] Failed to write telemetry log: " + e.getMessage());
            }

            DatabaseManager.getInstance().saveSecurityIncidentAsync(result, finalSnapshotFile != null ? finalSnapshotFile.getPath() : "");
        });

        return snapshotFile;
    }

    public static void shutdown() {
        fileWriterPool.shutdown();
    }
}
