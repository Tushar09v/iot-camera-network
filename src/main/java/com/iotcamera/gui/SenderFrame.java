package com.iotcamera.gui;

import com.iotcamera.analytics.AnalyticsEngine;
import com.iotcamera.analytics.Detector;
import com.iotcamera.analytics.RuleBasedDetector;
import com.iotcamera.camera.CameraCapture;
import com.iotcamera.model.AnalyticsData;
import com.iotcamera.model.DetectionResult;
import com.iotcamera.model.FrameData;
import com.iotcamera.model.AuthorizedUser;
import com.iotcamera.model.SecurityIncident;
import com.iotcamera.network.ImageServer;
import com.iotcamera.network.NetworkListener;
import com.iotcamera.utils.Constants;
import com.iotcamera.utils.DatabaseManager;
import com.iotcamera.utils.FaceRecognizer;
import com.iotcamera.utils.SecurityManager;

import com.iotcamera.utils.TelegramNotifier;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Owner Dashboard / IoT Security Console window: shows the live camera preview,
 * security controls, face enrollment, H2 database logs, and Telegram alerts.
 */
public class SenderFrame extends JFrame {

    private final JLabel previewLabel = new JLabel();
    private final JLabel statusLabel = new JLabel("Idle");
    private final JButton startButton = new JButton("Start");
    private final JButton stopButton = new JButton("Stop");
    private final JToggleButton armButton = new JToggleButton("🛡️ DISARMED");
    private final JButton registerFaceButton = new JButton("📸 Register Face");
    private final JButton viewDbButton = new JButton("🗄️ View H2 DB");
    private final JButton telegramButton = new JButton("✈️ Telegram Alert");
    private final JSpinner portSpinner = new JSpinner(new SpinnerNumberModel(Constants.DEFAULT_PORT, 1, 65535, 1));
    private final JTextArea logArea = new JTextArea(4, 50);
    private volatile BufferedImage currentFrameImage;

    private final JLabel framesSentLabel = new JLabel("0");
    private final JLabel fpsLabel = new JLabel("0.0");
    private final JLabel detectionLabel = new JLabel("none");
    private final JLabel detectionCountLabel = new JLabel("0");
    private final JLabel avgProcessingLabel = new JLabel("0.0 ms");

    private final AnalyticsData analyticsData = new AnalyticsData();
    private final BlockingQueue<FrameData> analyticsQueue = new ArrayBlockingQueue<>(Constants.MAX_QUEUE_CAPACITY);
    private final BlockingQueue<FrameData> networkQueue = new ArrayBlockingQueue<>(Constants.MAX_QUEUE_CAPACITY);

    private CameraCapture cameraCapture;
    private AnalyticsEngine analyticsEngine;
    private ImageServer imageServer;
    private Thread captureThread, analyticsThread, networkThread;

    private final AtomicLong lastPreviewFrameNumber = new AtomicLong(0);
    private long fpsWindowStart = System.currentTimeMillis();
    private int fpsWindowFrames = 0;

    public SenderFrame() {
        super("Smart Home IoT Security Console — Owner Dashboard");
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

        // Auto-start camera & security server on startup, and ARM security monitoring
        SwingUtilities.invokeLater(() -> {
            startPipeline();
            armButton.setSelected(true);
            SecurityManager.getInstance().setArmed(true);
            armButton.setText("🚨 ARMED & MONITORING");
            armButton.setBackground(new Color(211, 47, 47));
            armButton.setForeground(Color.WHITE);
            appendLog("🚨 Security System auto-armed on launch. Monitoring active.");
        });
    }

    private void appendLog(String msg) {
        String timestamp = new SimpleDateFormat("HH:mm:ss").format(new Date());
        SwingUtilities.invokeLater(() -> {
            logArea.append(String.format("[%s] %s\n", timestamp, msg));
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    private void buildUi() {
        setLayout(new BorderLayout(10, 10));

        previewLabel.setPreferredSize(new Dimension(Constants.CAMERA_WIDTH, Constants.CAMERA_HEIGHT));
        previewLabel.setHorizontalAlignment(SwingConstants.CENTER);
        previewLabel.setBackground(Color.BLACK);
        previewLabel.setOpaque(true);
        previewLabel.setForeground(Color.LIGHT_GRAY);
        previewLabel.setText("Camera preview will appear here");
        add(previewLabel, BorderLayout.CENTER);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT));
        controls.add(new JLabel("Port:"));
        controls.add(portSpinner);
        controls.add(startButton);
        controls.add(stopButton);
        controls.add(Box.createHorizontalStrut(8));
        controls.add(armButton);
        controls.add(Box.createHorizontalStrut(8));
        controls.add(registerFaceButton);
        controls.add(Box.createHorizontalStrut(8));
        controls.add(viewDbButton);
        controls.add(Box.createHorizontalStrut(8));
        controls.add(telegramButton);
        stopButton.setEnabled(false);
        armButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        registerFaceButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        viewDbButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        telegramButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        add(controls, BorderLayout.NORTH);

        JPanel statusPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        statusPanel.setBorder(BorderFactory.createTitledBorder("Connection Status"));
        statusPanel.add(statusLabel);

        JPanel analyticsPanel = new JPanel(new GridLayout(0, 2, 8, 4));
        analyticsPanel.setBorder(BorderFactory.createTitledBorder("Analytics"));
        analyticsPanel.add(new JLabel("Frames captured:"));
        analyticsPanel.add(framesSentLabel);
        analyticsPanel.add(new JLabel("Approx. FPS:"));
        analyticsPanel.add(fpsLabel);
        analyticsPanel.add(new JLabel("Last detection:"));
        analyticsPanel.add(detectionLabel);
        analyticsPanel.add(new JLabel("Detection count:"));
        analyticsPanel.add(detectionCountLabel);
        analyticsPanel.add(new JLabel("Avg. processing time:"));
        analyticsPanel.add(avgProcessingLabel);

        logArea.setEditable(false);
        logArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder("Real-Time Incident Event Log"));

        JPanel south = new JPanel(new BorderLayout(5, 5));
        JPanel metricsPanel = new JPanel(new GridLayout(1, 2, 8, 4));
        metricsPanel.add(statusPanel);
        metricsPanel.add(analyticsPanel);
        south.add(metricsPanel, BorderLayout.NORTH);
        south.add(logScroll, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);
    }

    private void wireActions() {
        startButton.addActionListener(e -> startPipeline());
        stopButton.addActionListener(e -> stopPipeline());
        armButton.addActionListener(e -> {
            boolean isArmed = armButton.isSelected();
            SecurityManager.getInstance().setArmed(isArmed);
            if (isArmed) {
                armButton.setText("🚨 ARMED & MONITORING");
                armButton.setBackground(new Color(211, 47, 47));
                armButton.setForeground(Color.WHITE);
                appendLog("🚨 SECURITY SYSTEM ARMED & MONITORING");
            } else {
                armButton.setText("🛡️ DISARMED");
                armButton.setBackground(null);
                armButton.setForeground(Color.BLACK);
                appendLog("🛡️ Security System Disarmed.");
            }
        });
        registerFaceButton.addActionListener(e -> {
            if (currentFrameImage == null) {
                JOptionPane.showMessageDialog(this, "Start the camera stream first to register a face profile.", "Camera Stream Inactive", JOptionPane.WARNING_MESSAGE);
                return;
            }
            String name = JOptionPane.showInputDialog(this, "Enter name for this authorized person (e.g. Owner):", "Register Authorized Face Profile", JOptionPane.QUESTION_MESSAGE);
            if (name != null && !name.trim().isEmpty()) {
                BufferedImage faceToSave = currentFrameImage;
                if (lastDetectionResult != null && lastDetectionResult.getBoundingBoxes() != null && !lastDetectionResult.getBoundingBoxes().isEmpty()) {
                    Rectangle rect = lastDetectionResult.getBoundingBoxes().get(0);
                    int subX = Math.max(0, rect.x);
                    int subY = Math.max(0, rect.y);
                    int subW = Math.min(currentFrameImage.getWidth() - subX, rect.width);
                    int subH = Math.min(currentFrameImage.getHeight() - subY, rect.height);
                    if (subW > 10 && subH > 10) {
                        faceToSave = currentFrameImage.getSubimage(subX, subY, subW, subH);
                    }
                } else {
                    // Fallback to central region if no box detected yet
                    int w = currentFrameImage.getWidth();
                    int h = currentFrameImage.getHeight();
                    faceToSave = currentFrameImage.getSubimage(w / 4, h / 4, w / 2, h / 2);
                }

                boolean success = FaceRecognizer.getInstance().registerFace(faceToSave, name.trim());
                if (success) {
                    appendLog("✅ Registered new authorized face profile: " + name.trim());
                    JOptionPane.showMessageDialog(this, "✅ Authorized face profile saved for: " + name.trim() + "\nSaved in 'known_faces/" + name.trim() + ".jpg'", "Face Registration Successful", JOptionPane.INFORMATION_MESSAGE);
                } else {
                    JOptionPane.showMessageDialog(this, "Failed to save face profile image.", "Registration Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        });
        viewDbButton.addActionListener(e -> showH2DatabaseViewer());
        telegramButton.addActionListener(e -> showTelegramSettingsDialog());
    }

    private void showTelegramSettingsDialog() {
        JDialog dialog = new JDialog(this, "✈️ Telegram Bot Notification Config", true);
        dialog.setLayout(new BorderLayout(10, 10));
        dialog.setSize(520, 260);
        dialog.setLocationRelativeTo(this);

        JPanel panel = new JPanel(new GridLayout(3, 2, 8, 8));
        panel.setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        JTextField tokenField = new JTextField(TelegramNotifier.getInstance().getBotToken(), 30);
        JTextField chatIdField = new JTextField(TelegramNotifier.getInstance().getChatId(), 20);

        panel.add(new JLabel("Telegram Bot Token:"));
        panel.add(tokenField);
        panel.add(new JLabel("Telegram Chat ID:"));
        panel.add(chatIdField);

        JLabel statusLbl = new JLabel(TelegramNotifier.getInstance().isConfigured() ? "✅ Telegram Alerts Active" : "⚠️ Telegram Not Configured");
        statusLbl.setFont(new Font("SansSerif", Font.BOLD, 12));
        panel.add(new JLabel("Status:"));
        panel.add(statusLbl);

        dialog.add(panel, BorderLayout.CENTER);

        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton testBtn = new JButton("Test Message");
        JButton saveBtn = new JButton("Save & Apply");
        JButton cancelBtn = new JButton("Cancel");

        testBtn.addActionListener(ev -> {
            String token = tokenField.getText().trim();
            String chat = chatIdField.getText().trim();
            if (token.isEmpty() || chat.isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "Enter Bot Token and Chat ID first.", "Missing Credentials", JOptionPane.WARNING_MESSAGE);
                return;
            }
            TelegramNotifier.getInstance().saveConfig(token, chat);
            TelegramNotifier.getInstance().sendTextMessageAsync("🔔 Smart Home Security Console: Test Alert Message Connected Successfully!",
                    () -> SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(dialog, "✅ Test notification sent! Check your Telegram chat.", "Telegram Success", JOptionPane.INFORMATION_MESSAGE)),
                    err -> SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(dialog, "Failed to send Telegram message: " + err, "Telegram Connection Error", JOptionPane.ERROR_MESSAGE))
            );
        });

        saveBtn.addActionListener(ev -> {
            TelegramNotifier.getInstance().saveConfig(tokenField.getText().trim(), chatIdField.getText().trim());
            appendLog("✈️ Telegram Bot alert credentials saved.");
            dialog.dispose();
        });

        cancelBtn.addActionListener(ev -> dialog.dispose());

        btnPanel.add(testBtn);
        btnPanel.add(saveBtn);
        btnPanel.add(cancelBtn);
        dialog.add(btnPanel, BorderLayout.SOUTH);

        dialog.setVisible(true);
    }

    private void showH2DatabaseViewer() {
        JDialog dialog = new JDialog(this, "Embedded H2 Security Database Records (db/security_db)", true);
        dialog.setLayout(new BorderLayout(10, 10));
        dialog.setSize(750, 450);
        dialog.setLocationRelativeTo(this);

        JTabbedPane tabbedPane = new JTabbedPane();

        // 1. Incidents Table
        DefaultTableModel incidentModel = new DefaultTableModel(new String[]{"ID", "Frame #", "Label", "Confidence", "Latency (ms)", "Timestamp", "Snapshot Path"}, 0);
        List<SecurityIncident> incidents = DatabaseManager.getInstance().getAllIncidents();
        for (SecurityIncident inc : incidents) {
            incidentModel.addRow(new Object[]{
                    inc.getId(), inc.getFrameNumber(), inc.getLabel(),
                    String.format("%.0f%%", inc.getConfidence() * 100),
                    inc.getProcessingTimeMs(), inc.getTimestamp().toString(), inc.getSnapshotPath()
            });
        }
        JTable incidentTable = new JTable(incidentModel);
        tabbedPane.addTab("🚨 Security Incidents (" + incidents.size() + ")", new JScrollPane(incidentTable));

        // 2. Authorized Users Table
        DefaultTableModel userModel = new DefaultTableModel(new String[]{"ID", "Name", "Registered Timestamp", "Face Image Path"}, 0);
        List<AuthorizedUser> users = DatabaseManager.getInstance().getAllUsers();
        for (AuthorizedUser user : users) {
            userModel.addRow(new Object[]{
                    user.getId(), user.getName(), user.getRegisteredAt().toString(), user.getImagePath()
            });
        }
        JTable userTable = new JTable(userModel);
        tabbedPane.addTab("👤 Authorized Profiles (" + users.size() + ")", new JScrollPane(userTable));

        dialog.add(tabbedPane, BorderLayout.CENTER);

        JPanel closePanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton closeBtn = new JButton("Close");
        closeBtn.addActionListener(ev -> dialog.dispose());
        closePanel.add(closeBtn);
        dialog.add(closePanel, BorderLayout.SOUTH);

        dialog.setVisible(true);
    }

    private void startPipeline() {
        int port = (Integer) portSpinner.getValue();

        cameraCapture = new CameraCapture(analyticsQueue, networkQueue, this::onFrameCaptured);
        try {
            cameraCapture.openWebcam();
        } catch (CameraCapture.WebcamUnavailableException ex) {
            appendLog("⚠️ Webcam error: " + ex.getMessage());
            JOptionPane.showMessageDialog(this,
                    "Webcam error: " + ex.getMessage(),
                    "Webcam Unavailable", JOptionPane.ERROR_MESSAGE);
            return;
        }

        Detector detector = new RuleBasedDetector();
        analyticsEngine = new AnalyticsEngine(analyticsQueue, detector, analyticsData, this::onDetectionResult);

        NetworkListener networkListener = new NetworkListener() {
            @Override
            public void onStatusChanged(String status) {
                SwingUtilities.invokeLater(() -> statusLabel.setText(status));
                appendLog("Network Status: " + status);
            }

            @Override
            public void onError(String message) {
                SwingUtilities.invokeLater(() -> statusLabel.setText("Error: " + message));
                appendLog("⚠️ Network Error: " + message);
            }
        };
        imageServer = new ImageServer(port, networkQueue, analyticsData, networkListener);

        captureThread = new Thread(cameraCapture, "camera-capture-thread");
        analyticsThread = new Thread(analyticsEngine, "analytics-engine-thread");
        networkThread = new Thread(imageServer, "image-server-thread");

        captureThread.setDaemon(true);
        analyticsThread.setDaemon(true);
        networkThread.setDaemon(true);

        captureThread.start();
        analyticsThread.start();
        networkThread.start();

        startButton.setEnabled(false);
        stopButton.setEnabled(true);
        portSpinner.setEnabled(false);
        statusLabel.setText("Starting...");
        appendLog("🚀 Owner Console active. Camera & Security Server initialized on port " + port);
    }

    private void stopPipeline() {
        if (cameraCapture != null) cameraCapture.stop();
        if (analyticsEngine != null) analyticsEngine.stop();
        if (imageServer != null) imageServer.stop();

        startButton.setEnabled(true);
        stopButton.setEnabled(false);
        portSpinner.setEnabled(true);
        statusLabel.setText("Stopped");
        appendLog("⏹️ Camera & Security Server stopped.");
    }

    private volatile DetectionResult lastDetectionResult;

    private BufferedImage annotateImage(BufferedImage original, DetectionResult result) {
        if (original == null) return null;
        BufferedImage copy = new BufferedImage(original.getWidth(), original.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g2 = copy.createGraphics();
        g2.drawImage(original, 0, 0, null);

        if (result != null && result.getBoundingBoxes() != null && !result.getBoundingBoxes().isEmpty()) {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean isAuthorized = result.getLabel() != null && result.getLabel().startsWith("Authorized");
            boolean isIntruder = "intruder".equalsIgnoreCase(result.getLabel());

            Color boxColor = isAuthorized ? new Color(0, 230, 118) : (isIntruder ? new Color(255, 23, 68) : new Color(0, 229, 255));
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

            boolean isIntruderOrMotion = isIntruder || "motion".equalsIgnoreCase(result.getLabel());
            if (SecurityManager.getInstance().isArmed() && isIntruderOrMotion) {
                g2.setColor(new Color(211, 47, 47, 230));
                g2.fillRect(0, 0, original.getWidth(), 36);
                g2.setColor(Color.WHITE);
                g2.setFont(new Font("SansSerif", Font.BOLD, 15));
                g2.drawString("🚨 INTRUDER DETECTED — ALERT DISPATCHED", 14, 24);
            }
        }
        g2.dispose();
        return copy;
    }

    /** Called from the capture thread — hop to the EDT before touching Swing. */
    private void onFrameCaptured(FrameData frame) {
        this.currentFrameImage = frame.getImage();
        long now = System.currentTimeMillis();
        fpsWindowFrames++;
        if (now - fpsWindowStart >= 1000) {
            double fps = fpsWindowFrames * 1000.0 / (now - fpsWindowStart);
            analyticsData.updateFps(fps);
            fpsWindowFrames = 0;
            fpsWindowStart = now;
        }

        BufferedImage annotated = annotateImage(frame.getImage(), lastDetectionResult);
        SwingUtilities.invokeLater(() -> {
            previewLabel.setIcon(new ImageIcon(annotated));
            previewLabel.setText(null);
            framesSentLabel.setText(String.valueOf(analyticsData.getFramesSent()));
            fpsLabel.setText(String.format("%.1f", analyticsData.getCurrentFps()));
        });
        lastPreviewFrameNumber.set(frame.getFrameNumber());
    }

    /** Called from the analytics thread — hop to the EDT before touching Swing. */
    private void onDetectionResult(DetectionResult result) {
        this.lastDetectionResult = result;
        SwingUtilities.invokeLater(() -> {
            detectionLabel.setText(result.getLabel());
            detectionCountLabel.setText(String.valueOf(analyticsData.getTotalDetections()));
            avgProcessingLabel.setText(String.format("%.1f ms", analyticsData.getAverageProcessingTimeMs()));
        });

        if (result != null && !"none".equalsIgnoreCase(result.getLabel())) {
            if ("intruder".equalsIgnoreCase(result.getLabel())) {
                appendLog("🚨 INTRUDER DETECTED! Frame #" + result.getFrameNumber() + " (Confidence: " + String.format("%.0f%%", result.getConfidence() * 100) + ")");
            } else if (result.getLabel().startsWith("Authorized")) {
                appendLog("👤 Verified " + result.getLabel());
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new SenderFrame().setVisible(true));
    }
}
