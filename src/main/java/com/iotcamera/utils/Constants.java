package com.iotcamera.utils;

/**
 * Central place for tunable project constants. Keeping these in one file
 * makes it easy to retune capture rate, network buffers, and detector
 * sensitivity without hunting through every class.
 */
public final class Constants {

    private Constants() {
        // Utility class; no instances.
    }

    // ---- Networking ----
    public static final int DEFAULT_PORT = 5050;
    public static final int SOCKET_TIMEOUT_MS = 5000;
    public static final int MAX_QUEUE_CAPACITY = 10;

    // ---- Camera ----
    public static final int CAPTURE_INTERVAL_MS = 50; // ~20 frames/sec (50ms interval)
    public static final int CAMERA_WIDTH = 640;
    public static final int CAMERA_HEIGHT = 480;

    // ---- Image transmission ----
    public static final String IMAGE_FORMAT = "jpg";
    public static final float JPEG_QUALITY = 0.75f;

    // ---- Analytics / detection ----
    // Motion detector: minimum per-pixel brightness delta to count as "changed"
    public static final int MOTION_PIXEL_THRESHOLD = 20;
    // Fraction of changed pixels required to flag the frame as containing motion
    public static final double MOTION_AREA_RATIO = 0.015;
    // Blob/face-region detector tuning
    public static final int BLOB_MIN_SIZE = 200;   // minimum pixel area to count as a detected region
    public static final int SKIN_TONE_TOLERANCE = 5;

    // ---- GUI ----
    public static final int GUI_REFRESH_MS = 200;

    // ---- Security Alerts ----
    public static final long ALERT_COOLDOWN_MS = 5000; // 5-second alert rate-limiting cooldown

    // ---- Telegram Alerts ----
    public static final String DEFAULT_TELEGRAM_BOT_TOKEN = "YOUR_BOT_TOKEN_HERE";
    public static final String DEFAULT_TELEGRAM_CHAT_ID = "YOUR_CHAT_ID_HERE";
}
