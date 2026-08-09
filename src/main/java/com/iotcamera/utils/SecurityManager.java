package com.iotcamera.utils;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Thread-safe manager for the IoT Security System state, rate-limited alert cooldowns,
 * and intruder verification logic.
 */
public class SecurityManager {

    private static final SecurityManager INSTANCE = new SecurityManager();
    private final AtomicBoolean armed = new AtomicBoolean(false);
    private final AtomicLong lastAlertTimeMs = new AtomicLong(0);

    // 5-second cooldown period between automated alerts to avoid notification spam
    private static final long ALERT_COOLDOWN_MS = Constants.ALERT_COOLDOWN_MS;

    private SecurityManager() {
    }

    public static SecurityManager getInstance() {
        return INSTANCE;
    }

    public boolean isArmed() {
        return armed.get();
    }

    public void setArmed(boolean state) {
        armed.set(state);
    }

    /**
     * Checks if an alert can be triggered based on current armed state and rate-limiting cooldown.
     * Returns true and updates cooldown timestamp if alert is allowed.
     */
    public boolean tryTriggerAlert() {
        if (!armed.get()) {
            return false;
        }

        long now = System.currentTimeMillis();
        long last = lastAlertTimeMs.get();
        if (now - last >= ALERT_COOLDOWN_MS) {
            if (lastAlertTimeMs.compareAndSet(last, now)) {
                return true;
            }
        }
        return false;
    }
}
