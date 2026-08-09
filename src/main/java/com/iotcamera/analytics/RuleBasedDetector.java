package com.iotcamera.analytics;

import com.iotcamera.model.DetectionResult;
import com.iotcamera.model.FrameData;
import com.iotcamera.utils.Constants;
import com.iotcamera.utils.FaceRecognizer;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * A dependency-free, rule-based "AI" analytics engine.
 *
 * It performs two cheap but genuinely useful computer-vision techniques:
 *
 *  1. Motion detection: downsamples the current and previous frame to a
 *     small grid and measures grayscale intensity deltas per cell. If
 *     enough of the frame changed, motion is flagged.
 *
 *  2. Skin-tone blob detection (a crude stand-in for face detection):
 *     builds a boolean mask of pixels whose RGB values fall inside a
 *     common skin-tone range, then flood-fills connected regions on a
 *     downsampled grid. Each connected region above a minimum size is
 *     counted as one "detected object" (a rough proxy for a face/hand).
 *
 * This keeps the project's "AI integration" requirement satisfiable without
 * pulling in a native OpenCV/TensorFlow toolchain, while still exposing the
 * same {@link Detector} interface a real model would use — so swapping in
 * an actual face-detection model later is a drop-in replacement.
 */
public class RuleBasedDetector implements Detector {

    private static final int GRID_W = 80;
    private static final int GRID_H = 60;

    @Override
    public DetectionResult analyze(FrameData current, FrameData previous) {
        long start = System.nanoTime();

        int[][] gray = downsampleGray(current.getImage());
        List<Rectangle> boundingBoxes = new ArrayList<>();

        boolean[][] skinMask = downsampleSkinMask(current.getImage());
        List<Rectangle> blobBoxes = findBlobBoundingBoxes(skinMask, current.getImage().getWidth(), current.getImage().getHeight());

        boolean motion = false;
        if (previous != null) {
            Rectangle motionBox = detectMotionBox(gray, downsampleGray(previous.getImage()), current.getImage().getWidth(), current.getImage().getHeight());
            if (motionBox != null) {
                motion = true;
                if (blobBoxes.isEmpty()) {
                    boundingBoxes.add(motionBox);
                }
            }
        }

        if (!blobBoxes.isEmpty()) {
            boundingBoxes.addAll(blobBoxes);
        }

        int blobCount = blobBoxes.size();
        int objectCount = blobCount;
        String label;
        double confidence;

        if (blobCount > 0) {
            Rectangle primaryBox = blobBoxes.get(0);
            int subX = Math.max(0, primaryBox.x);
            int subY = Math.max(0, primaryBox.y);
            int subW = Math.min(current.getImage().getWidth() - subX, primaryBox.width);
            int subH = Math.min(current.getImage().getHeight() - subY, primaryBox.height);

            BufferedImage faceCrop = (subW > 5 && subH > 5) ? current.getImage().getSubimage(subX, subY, subW, subH) : null;
            String matchedName = FaceRecognizer.getInstance().verifyFace(faceCrop);

            if (matchedName != null) {
                label = "Authorized: " + matchedName;
                confidence = 0.95;
            } else {
                label = "intruder";
                confidence = 0.90;
            }
        } else if (motion) {
            label = "motion";
            objectCount = 1;
            confidence = 0.6;
        } else {
            label = "none";
            objectCount = 0;
            confidence = 0.0;
        }

        long processingTimeMs = (System.nanoTime() - start) / 1_000_000;

        return new DetectionResult(objectCount, confidence, label, processingTimeMs,
                Instant.now(), current.getFrameNumber(), boundingBoxes);
    }

    // ---- Motion detection ----

    private Rectangle detectMotionBox(int[][] currentGray, int[][] previousGray, int imageWidth, int imageHeight) {
        int changed = 0;
        int total = GRID_W * GRID_H;
        int minGX = GRID_W, minGY = GRID_H, maxGX = 0, maxGY = 0;

        for (int y = 0; y < GRID_H; y++) {
            for (int x = 0; x < GRID_W; x++) {
                int delta = Math.abs(currentGray[y][x] - previousGray[y][x]);
                if (delta > Constants.MOTION_PIXEL_THRESHOLD) {
                    changed++;
                    minGX = Math.min(minGX, x);
                    minGY = Math.min(minGY, y);
                    maxGX = Math.max(maxGX, x);
                    maxGY = Math.max(maxGY, y);
                }
            }
        }

        double ratio = (double) changed / total;
        if (ratio > Constants.MOTION_AREA_RATIO && minGX <= maxGX && minGY <= maxGY) {
            int cellW = Math.max(1, imageWidth / GRID_W);
            int cellH = Math.max(1, imageHeight / GRID_H);
            return new Rectangle(minGX * cellW, minGY * cellH, (maxGX - minGX + 1) * cellW, (maxGY - minGY + 1) * cellH);
        }
        return null;
    }

    private int[][] downsampleGray(BufferedImage image) {
        int[][] grid = new int[GRID_H][GRID_W];
        int w = image.getWidth();
        int h = image.getHeight();

        for (int gy = 0; gy < GRID_H; gy++) {
            int py = Math.min(h - 1, gy * h / GRID_H);
            for (int gx = 0; gx < GRID_W; gx++) {
                int px = Math.min(w - 1, gx * w / GRID_W);
                int rgb = image.getRGB(px, py);
                grid[gy][gx] = toGray(rgb);
            }
        }
        return grid;
    }

    private int toGray(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return (int) (0.299 * r + 0.587 * g + 0.114 * b);
    }

    // ---- Skin-tone blob detection ----

    private boolean[][] downsampleSkinMask(BufferedImage image) {
        boolean[][] mask = new boolean[GRID_H][GRID_W];
        int w = image.getWidth();
        int h = image.getHeight();

        for (int gy = 0; gy < GRID_H; gy++) {
            int py = Math.min(h - 1, gy * h / GRID_H);
            for (int gx = 0; gx < GRID_W; gx++) {
                int px = Math.min(w - 1, gx * w / GRID_W);
                int rgb = image.getRGB(px, py);
                mask[gy][gx] = isSkinTone(rgb);
            }
        }
        return mask;
    }

    /**
     * Simple RGB-space heuristic for human skin tone. Not a substitute for a
     * trained classifier, but effective enough to flag face/hand-shaped
     * regions for a mini-project analytics demo.
     */
    private boolean isSkinTone(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;

        return r > 95 && g > 40 && b > 20
                && (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b))) > 15
                && Math.abs(r - g) > Constants.SKIN_TONE_TOLERANCE
                && r > g && r > b;
    }

    /** Flood-fills the boolean grid and returns bounding boxes for regions above the minimum size. */
    private List<Rectangle> findBlobBoundingBoxes(boolean[][] mask, int imageWidth, int imageHeight) {
        boolean[][] visited = new boolean[GRID_H][GRID_W];
        int minCellArea = Math.max(3, Constants.BLOB_MIN_SIZE / ((Constants.CAMERA_WIDTH / GRID_W) * (Constants.CAMERA_HEIGHT / GRID_H)));
        List<Rectangle> boxes = new ArrayList<>();

        int cellW = Math.max(1, imageWidth / GRID_W);
        int cellH = Math.max(1, imageHeight / GRID_H);

        for (int y = 0; y < GRID_H; y++) {
            for (int x = 0; x < GRID_W; x++) {
                if (mask[y][x] && !visited[y][x]) {
                    int[] bounds = new int[]{x, y, x, y, 0}; // minX, minY, maxX, maxY, area
                    floodFillBounds(mask, visited, x, y, bounds);
                    int area = bounds[4];
                    if (area >= minCellArea) {
                        int rx = bounds[0] * cellW;
                        int ry = bounds[1] * cellH;
                        int rw = (bounds[2] - bounds[0] + 1) * cellW;
                        int rh = (bounds[3] - bounds[1] + 1) * cellH;
                        boxes.add(new Rectangle(rx, ry, rw, rh));
                    }
                }
            }
        }
        return boxes;
    }

    private void floodFillBounds(boolean[][] mask, boolean[][] visited, int startX, int startY, int[] bounds) {
        Deque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[]{startX, startY});
        visited[startY][startX] = true;

        int[] dx = {1, -1, 0, 0};
        int[] dy = {0, 0, 1, -1};

        while (!stack.isEmpty()) {
            int[] cell = stack.pop();
            int cx = cell[0];
            int cy = cell[1];
            bounds[4]++; // area
            bounds[0] = Math.min(bounds[0], cx);
            bounds[1] = Math.min(bounds[1], cy);
            bounds[2] = Math.max(bounds[2], cx);
            bounds[3] = Math.max(bounds[3], cy);

            for (int d = 0; d < 4; d++) {
                int nx = cx + dx[d];
                int ny = cy + dy[d];
                if (nx >= 0 && nx < GRID_W && ny >= 0 && ny < GRID_H
                        && mask[ny][nx] && !visited[ny][nx]) {
                    visited[ny][nx] = true;
                    stack.push(new int[]{nx, ny});
                }
            }
        }
    }
}
