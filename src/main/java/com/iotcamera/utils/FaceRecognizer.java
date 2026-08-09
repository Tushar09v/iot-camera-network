package com.iotcamera.utils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe utility for managing authorized face profiles in `known_faces/`
 * and performing feature similarity verification on detected face crops.
 */
public class FaceRecognizer {

    private static final File KNOWN_FACES_DIR = new File("known_faces");
    private static final FaceRecognizer INSTANCE = new FaceRecognizer();
    private final Map<String, double[]> profileHistograms = new ConcurrentHashMap<>();

    private FaceRecognizer() {
        if (!KNOWN_FACES_DIR.exists()) {
            KNOWN_FACES_DIR.mkdirs();
        }
        reloadProfiles();
    }

    public static FaceRecognizer getInstance() {
        return INSTANCE;
    }

    public synchronized void reloadProfiles() {
        profileHistograms.clear();
        File[] files = KNOWN_FACES_DIR.listFiles((dir, name) -> name.toLowerCase().endsWith(".jpg") || name.toLowerCase().endsWith(".png"));
        if (files == null) return;

        for (File file : files) {
            try {
                BufferedImage img = ImageIO.read(file);
                if (img != null) {
                    String name = file.getName().substring(0, file.getName().lastIndexOf('.'));
                    profileHistograms.put(name, computeSpatialFingerprint(img));
                }
            } catch (Exception e) {
                System.err.println("[FaceRecognizer] Failed to load profile: " + file.getName());
            }
        }
    }

    /**
     * Verifies a cropped face image against stored authorized profiles.
     * Uses Mean-Centered Spatial Feature Distance.
     * Returns profile name if distance <= 0.0650, otherwise null.
     */
    public String verifyFace(BufferedImage faceCrop) {
        if (faceCrop == null || profileHistograms.isEmpty()) {
            return null;
        }

        double[] sampleFeatures = computeSpatialFingerprint(faceCrop);
        String bestMatch = null;
        double lowestDistance = Double.MAX_VALUE;

        for (Map.Entry<String, double[]> entry : profileHistograms.entrySet()) {
            double distance = calculateFeatureDistance(sampleFeatures, entry.getValue());
            if (distance < lowestDistance) {
                lowestDistance = distance;
                bestMatch = entry.getKey();
            }
        }

        System.out.println("👤 [FaceRecognizer] Match candidate: " + bestMatch + " (Distance: " + String.format("%.4f", lowestDistance) + ")");
        System.out.flush();

        // Feature distance threshold: <= 0.1200 means authorized person, > 0.1200 means intruder
        if (lowestDistance <= 0.1200) {
            return bestMatch;
        }
        return null;
    }

    /**
     * Registers a new authorized face profile and saves it to `known_faces/<name>.jpg`.
     */
    public synchronized boolean registerFace(BufferedImage faceCrop, String name) {
        if (faceCrop == null || name == null || name.trim().isEmpty()) {
            return false;
        }

        String safeName = name.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        File targetFile = new File(KNOWN_FACES_DIR, safeName + ".jpg");

        try {
            ImageIO.write(faceCrop, "JPG", targetFile);
            profileHistograms.put(safeName, computeSpatialFingerprint(faceCrop));
            DatabaseManager.getInstance().saveAuthorizedUserAsync(safeName, targetFile.getPath());
            System.out.println("✅ Registered new authorized face profile: " + safeName);
            return true;
        } catch (IOException e) {
            System.err.println("[FaceRecognizer] Failed to save face profile: " + e.getMessage());
            return false;
        }
    }

    private double[] computeSpatialFingerprint(BufferedImage img) {
        // 4x4 Spatial Grid (16 cells x 4 features: R, G, B, Gray) = 64 features
        double[] features = new double[64];
        int w = img.getWidth();
        int h = img.getHeight();

        int cellW = Math.max(1, w / 4);
        int cellH = Math.max(1, h / 4);

        int featIdx = 0;
        double sumAll = 0.0;

        for (int gy = 0; gy < 4; gy++) {
            for (int gx = 0; gx < 4; gx++) {
                long sumR = 0, sumG = 0, sumB = 0, sumGray = 0;
                int count = 0;

                int startX = gx * cellW;
                int startY = gy * cellH;
                int endX = Math.min(w, (gx + 1) * cellW);
                int endY = Math.min(h, (gy + 1) * cellH);

                for (int py = startY; py < endY; py++) {
                    for (int px = startX; px < endX; px++) {
                        int rgb = img.getRGB(px, py);
                        int r = (rgb >> 16) & 0xFF;
                        int g = (rgb >> 8) & 0xFF;
                        int b = rgb & 0xFF;
                        int gray = (int) (0.299 * r + 0.587 * g + 0.114 * b);

                        sumR += r;
                        sumG += g;
                        sumB += b;
                        sumGray += gray;
                        count++;
                    }
                }

                if (count > 0) {
                    double rVal = (sumR / (double) count) / 255.0;
                    double gVal = (sumG / (double) count) / 255.0;
                    double bVal = (sumB / (double) count) / 255.0;
                    double grayVal = (sumGray / (double) count) / 255.0;

                    features[featIdx++] = rVal;
                    features[featIdx++] = gVal;
                    features[featIdx++] = bVal;
                    features[featIdx++] = grayVal;

                    sumAll += rVal + gVal + bVal + grayVal;
                } else {
                    featIdx += 4;
                }
            }
        }

        // Mean-centering zero-normalization to make spatial feature structure invariant
        double mean = sumAll / 64.0;
        for (int i = 0; i < 64; i++) {
            features[i] -= mean;
        }

        return features;
    }

    private double calculateFeatureDistance(double[] vec1, double[] vec2) {
        double sumAbsDiff = 0.0;
        int len = Math.min(vec1.length, vec2.length);

        for (int i = 0; i < len; i++) {
            sumAbsDiff += Math.abs(vec1[i] - vec2[i]);
        }
        return sumAbsDiff / len;
    }
}
