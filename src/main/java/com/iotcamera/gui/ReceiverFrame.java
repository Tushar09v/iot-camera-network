package com.iotcamera.gui;

import com.iotcamera.analytics.AnalyticsEngine;
import com.iotcamera.analytics.Detector;
import com.iotcamera.analytics.RuleBasedDetector;
import com.iotcamera.model.AnalyticsData;
import com.iotcamera.model.DetectionResult;
import com.iotcamera.model.FrameData;
import com.iotcamera.network.ImageClient;
import com.iotcamera.network.NetworkListener;
import com.iotcamera.utils.Constants;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Receiver window: connects to the sender's IP/port, displays the incoming
 * live image stream, and runs its own local analytics pass on each received
 * frame (so both ends demonstrate the AI + threading requirements
 * independently, and the receiver isn't just a dumb image viewer).
 */
public class ReceiverFrame extends JFrame {

    private final JLabel imageLabel = new JLabel();
    private final JLabel statusLabel = new JLabel("Not connected");
    private final JTextField hostField = new JTextField("192.168.1.100", 14);
    private final JSpinner portSpinner = new JSpinner(new SpinnerNumberModel(Constants.DEFAULT_PORT, 1, 65535, 1));
    private final JButton connectButton = new JButton("Connect");
    private final JButton disconnectButton = new JButton("Disconnect");

    private final JLabel framesReceivedLabel = new JLabel("0");
    private final JLabel latencyLabel = new JLabel("0.0 ms");
    private final JLabel detectionLabel = new JLabel("none");
    private final JLabel detectionCountLabel = new JLabel("0");

    private final AnalyticsData analyticsData = new AnalyticsData();
    private final BlockingQueue<FrameData> analyticsQueue = new ArrayBlockingQueue<>(Constants.MAX_QUEUE_CAPACITY);

    private ImageClient imageClient;
    private AnalyticsEngine analyticsEngine;
    private Thread clientThread, analyticsThread;
    private volatile DetectionResult lastDetectionResult;

    private BufferedImage annotateImage(BufferedImage original, DetectionResult result) {
        if (original == null) return null;
        BufferedImage copy = new BufferedImage(original.getWidth(), original.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = copy.createGraphics();
        g2.drawImage(original, 0, 0, null);

        if (result != null && result.getBoundingBoxes() != null && !result.getBoundingBoxes().isEmpty()) {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean isFace = "face-region".equalsIgnoreCase(result.getLabel());
            Color boxColor = isFace ? new Color(0, 230, 118) : new Color(0, 229, 255);
            g2.setColor(boxColor);
            g2.setStroke(new BasicStroke(3.0f));

            for (Rectangle rect : result.getBoundingBoxes()) {
                g2.drawRect(rect.x, rect.y, rect.width, rect.height);
                String tag = String.format("%s (%.0f%%)", result.getLabel(), result.getConfidence() * 100);
                g2.setFont(new Font("SansSerif", Font.BOLD, 13));
                FontMetrics fm = g2.getFontMetrics();
                int textW = fm.stringWidth(tag);
                int textH = fm.getHeight();

                g2.setColor(new Color(0, 0, 0, 180));
                g2.fillRect(rect.x, Math.max(0, rect.y - textH - 2), textW + 8, textH + 4);
                g2.setColor(boxColor);
                g2.drawString(tag, rect.x + 4, Math.max(textH, rect.y - 4));
            }
        }
        g2.dispose();
        return copy;
    }

    public ReceiverFrame() {
        super("IoT Camera Network — Receiver");
        buildUi();
        wireActions();
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                stopPipeline();
                dispose();
                System.exit(0);
            }
        });
        pack();
        setLocationRelativeTo(null);
    }

    private void buildUi() {
        setLayout(new BorderLayout(10, 10));

        imageLabel.setPreferredSize(new Dimension(Constants.CAMERA_WIDTH, Constants.CAMERA_HEIGHT));
        imageLabel.setHorizontalAlignment(SwingConstants.CENTER);
        imageLabel.setOpaque(true);
        imageLabel.setBackground(Color.BLACK);
        imageLabel.setForeground(Color.LIGHT_GRAY);
        imageLabel.setText("Waiting for stream...");
        add(imageLabel, BorderLayout.CENTER);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT));
        controls.add(new JLabel("Sender IP:"));
        controls.add(hostField);
        controls.add(new JLabel("Port:"));
        controls.add(portSpinner);
        controls.add(connectButton);
        controls.add(disconnectButton);
        disconnectButton.setEnabled(false);
        add(controls, BorderLayout.NORTH);

        JPanel statusPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        statusPanel.setBorder(BorderFactory.createTitledBorder("Connection Status"));
        statusPanel.add(statusLabel);

        JPanel analyticsPanel = new JPanel(new GridLayout(0, 2, 8, 4));
        analyticsPanel.setBorder(BorderFactory.createTitledBorder("Analytics"));
        analyticsPanel.add(new JLabel("Frames received:"));
        analyticsPanel.add(framesReceivedLabel);
        analyticsPanel.add(new JLabel("Approx. latency:"));
        analyticsPanel.add(latencyLabel);
        analyticsPanel.add(new JLabel("Last detection:"));
        analyticsPanel.add(detectionLabel);
        analyticsPanel.add(new JLabel("Detection count:"));
        analyticsPanel.add(detectionCountLabel);

        JPanel south = new JPanel(new GridLayout(2, 1));
        south.add(statusPanel);
        south.add(analyticsPanel);
        add(south, BorderLayout.SOUTH);
    }

    private void wireActions() {
        connectButton.addActionListener(e -> startPipeline());
        disconnectButton.addActionListener(e -> stopPipeline());
    }

    private void startPipeline() {
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Enter the sender's IP address.",
                    "Invalid IP", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int port = (Integer) portSpinner.getValue();

        Detector detector = new RuleBasedDetector();
        analyticsEngine = new AnalyticsEngine(analyticsQueue, detector, analyticsData, this::onDetectionResult);

        NetworkListener networkListener = new NetworkListener() {
            @Override
            public void onStatusChanged(String status) {
                SwingUtilities.invokeLater(() -> statusLabel.setText(status));
            }

            @Override
            public void onFrameReceived(FrameData frame) {
                analyticsQueue.offer(frame); // non-blocking: drop if analytics is falling behind
                BufferedImage annotated = annotateImage(frame.getImage(), lastDetectionResult);
                SwingUtilities.invokeLater(() -> {
                    imageLabel.setIcon(new ImageIcon(annotated));
                    imageLabel.setText(null);
                    framesReceivedLabel.setText(String.valueOf(analyticsData.getFramesReceived()));
                    latencyLabel.setText(String.format("%.1f ms", analyticsData.getCurrentLatencyMs()));
                });
            }

            @Override
            public void onError(String message) {
                SwingUtilities.invokeLater(() -> statusLabel.setText("Error: " + message));
            }
        };

        imageClient = new ImageClient(host, port, analyticsData, networkListener);

        clientThread = new Thread(imageClient, "image-client-thread");
        analyticsThread = new Thread(analyticsEngine, "receiver-analytics-thread");
        clientThread.setDaemon(true);
        analyticsThread.setDaemon(true);

        clientThread.start();
        analyticsThread.start();

        connectButton.setEnabled(false);
        disconnectButton.setEnabled(true);
        hostField.setEnabled(false);
        portSpinner.setEnabled(false);
    }

    private void stopPipeline() {
        if (imageClient != null) imageClient.stop();
        if (analyticsEngine != null) analyticsEngine.stop();

        connectButton.setEnabled(true);
        disconnectButton.setEnabled(false);
        hostField.setEnabled(true);
        portSpinner.setEnabled(true);
        statusLabel.setText("Disconnected");
    }

    private void onDetectionResult(DetectionResult result) {
        this.lastDetectionResult = result;
        SwingUtilities.invokeLater(() -> {
            detectionLabel.setText(result.getLabel());
            detectionCountLabel.setText(String.valueOf(analyticsData.getTotalDetections()));
        });
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ReceiverFrame().setVisible(true));
    }
}
