package com.iotcamera;

import com.iotcamera.gui.ReceiverFrame;
import com.iotcamera.gui.SenderFrame;

import javax.swing.*;

/**
 * Application entry point.
 *
 * Usage:
 *   java -jar iot-camera-network.jar sender      -> launches the sender/edge-device window
 *   java -jar iot-camera-network.jar receiver    -> launches the receiver window
 *   java -jar iot-camera-network.jar             -> shows a picker dialog
 *
 * Both roles can also be launched from the same JAR on two different
 * machines on the same Wi-Fi network to demonstrate the full pipeline.
 */
public class Main {

    public static void main(String[] args) {
        String mode = args.length > 0 ? args[0].trim().toLowerCase() : "owner";

        if ("receiver".equals(mode) || "client".equals(mode)) {
            launchReceiver();
        } else {
            launchSender();
        }
    }

    private static void showModePicker() {
        String[] options = {"Sender (Camera + Server)", "Receiver (Client + Viewer)"};
        int choice = JOptionPane.showOptionDialog(
                null,
                "Choose the role for this device:",
                "AI-Enabled IoT Camera Network",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                options,
                options[0]
        );

        if (choice == 0) {
            launchSender();
        } else if (choice == 1) {
            launchReceiver();
        } else {
            System.exit(0);
        }
    }

    private static void launchSender() {
        SwingUtilities.invokeLater(() -> new SenderFrame().setVisible(true));
    }

    private static void launchReceiver() {
        SwingUtilities.invokeLater(() -> new ReceiverFrame().setVisible(true));
    }
}
