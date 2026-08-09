package com.iotcamera.network;

import com.iotcamera.model.FrameData;

/**
 * Callbacks the GUI layer implements to stay informed about connection
 * state and incoming frames without polling the network classes.
 */
public interface NetworkListener {

    /** Fired when connection state changes (e.g. client connected, disconnected). */
    void onStatusChanged(String status);

    /** Fired on the receiver side whenever a full frame has been decoded. */
    default void onFrameReceived(FrameData frame) {
        // Default no-op so senders that only care about status don't need to override this.
    }

    /** Fired when a recoverable network error occurs (frame dropped, retrying, etc.). */
    default void onError(String message) {
    }
}
