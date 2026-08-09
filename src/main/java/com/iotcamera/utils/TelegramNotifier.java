package com.iotcamera.utils;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Utility for dispatching automated Telegram photo & text alerts
 * via Telegram Bot API (sendPhoto & sendMessage endpoints).
 */
public class TelegramNotifier {

    private static final File CONFIG_FILE = new File("telegram_config.properties");
    private static final TelegramNotifier INSTANCE = new TelegramNotifier();
    private final ExecutorService executor = Executors.newCachedThreadPool();

    private String botToken = Constants.DEFAULT_TELEGRAM_BOT_TOKEN;
    private String chatId = Constants.DEFAULT_TELEGRAM_CHAT_ID;

    private TelegramNotifier() {
        loadConfig();
    }

    public static TelegramNotifier getInstance() {
        return INSTANCE;
    }

    public synchronized void loadConfig() {
        if (CONFIG_FILE.exists()) {
            Properties props = new Properties();
            try (FileInputStream fis = new FileInputStream(CONFIG_FILE)) {
                props.load(fis);
                String t = props.getProperty("bot_token", "").trim();
                String c = props.getProperty("chat_id", "").trim();
                if (!t.isEmpty()) this.botToken = t;
                if (!c.isEmpty()) this.chatId = c;
            } catch (IOException e) {
                System.err.println("[TelegramNotifier] Failed to load config: " + e.getMessage());
            }
        }

        if (this.botToken == null || this.botToken.isEmpty()) {
            this.botToken = Constants.DEFAULT_TELEGRAM_BOT_TOKEN;
        }
        if (this.chatId == null || this.chatId.isEmpty()) {
            this.chatId = Constants.DEFAULT_TELEGRAM_CHAT_ID;
        }
    }

    public synchronized void saveConfig(String botToken, String chatId) {
        this.botToken = botToken != null ? botToken.trim() : "";
        this.chatId = chatId != null ? chatId.trim() : "";
        Properties props = new Properties();
        props.setProperty("bot_token", this.botToken);
        props.setProperty("chat_id", this.chatId);

        try (FileOutputStream fos = new FileOutputStream(CONFIG_FILE)) {
            props.store(fos, "Telegram Bot API Configuration");
            System.out.println("✈️ Saved Telegram configuration.");
        } catch (IOException e) {
            System.err.println("[TelegramNotifier] Failed to save config: " + e.getMessage());
        }
    }

    public String getBotToken() {
        return botToken;
    }

    public String getChatId() {
        return chatId;
    }

    public boolean isConfigured() {
        return botToken != null && !botToken.isEmpty() && chatId != null && !chatId.isEmpty();
    }

    public void sendTextMessageAsync(String textMessage, Runnable onSuccess, java.util.function.Consumer<String> onError) {
        executor.submit(() -> {
            try {
                sendTextMessageSync(textMessage);
                if (onSuccess != null) onSuccess.run();
            } catch (Exception e) {
                if (onError != null) onError.accept(e.getMessage());
            }
        });
    }

    public void sendTextMessageSync(String textMessage) throws IOException {
        if (!isConfigured()) {
            throw new IOException("Telegram Bot Token or Chat ID is not configured.");
        }

        String urlString = String.format("https://api.telegram.org/bot%s/sendMessage", botToken);
        URL url = new URL(urlString);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(10000);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; utf-8");
        conn.setDoOutput(true);

        String jsonPayload = String.format("{\"chat_id\":\"%s\",\"text\":\"%s\"}", chatId, escapeJson(textMessage));
        try (OutputStream os = conn.getOutputStream()) {
            byte[] input = jsonPayload.getBytes(StandardCharsets.UTF_8);
            os.write(input, 0, input.length);
        }

        int responseCode = conn.getResponseCode();
        if (responseCode != 200) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getErrorStream()))) {
                StringBuilder err = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) err.append(line);
                throw new IOException("HTTP " + responseCode + ": " + err.toString());
            }
        }
        System.out.println("✈️ [Telegram] Text alert dispatched successfully.");
        System.out.flush();
    }

    public void sendIntruderSnapshotAsync(File photoFile, String label, long frameNumber, double confidence) {
        if (!isConfigured()) {
            System.err.println("[TelegramNotifier] Cannot send photo alert - bot credentials missing.");
            return;
        }

        executor.submit(() -> {
            try {
                // Ensure disk write of JPEG file is fully flushed
                File targetPhoto = photoFile;
                if (targetPhoto != null) {
                    int attempts = 0;
                    while ((!targetPhoto.exists() || targetPhoto.length() == 0) && attempts < 10) {
                        Thread.sleep(100);
                        attempts++;
                    }
                }

                String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd hh:mm:ss a"));
                String caption = String.format("🚨 INTRUDER DETECTED!\n\nStatus: %s\nFrame #: %d\nConfidence: %.0f%%\nTime: %s",
                        label, frameNumber, confidence * 100, timestamp);

                if (targetPhoto != null && targetPhoto.exists() && targetPhoto.length() > 0) {
                    System.out.println("✈️ [Telegram] Dispatching intruder snapshot: " + targetPhoto.getName());
                    System.out.flush();
                    try {
                        sendPhotoSync(targetPhoto, caption);
                    } catch (Exception photoErr) {
                        System.err.println("⚠️ [Telegram] Photo upload failed (" + photoErr.getMessage() + "). Falling back to text alert...");
                        sendTextMessageSync("🚨 INTRUDER DETECTED!\n\nStatus: " + label + "\nFrame #: " + frameNumber + "\nTimestamp: " + timestamp);
                    }
                } else {
                    System.out.println("✈️ [Telegram] Dispatching text alert (no snapshot file available)...");
                    System.out.flush();
                    sendTextMessageSync("🚨 INTRUDER DETECTED!\n\nStatus: " + label + "\nFrame #: " + frameNumber + "\nTimestamp: " + timestamp);
                }
            } catch (Exception e) {
                System.err.println("[TelegramNotifier] ❌ Alert Error: " + e.getMessage());
            }
        });
    }

    public void sendPhotoSync(File photoFile, String caption) throws IOException {
        if (!isConfigured()) {
            throw new IOException("Telegram Bot Token or Chat ID is not configured.");
        }

        String url = String.format("https://api.telegram.org/bot%s/sendPhoto", botToken);
        String boundary = "===TelegramBoundary" + System.currentTimeMillis() + "===";
        URL urlObj = new URL(url);
        HttpURLConnection conn = (HttpURLConnection) urlObj.openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(15000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setUseCaches(false);
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

        try (OutputStream os = conn.getOutputStream()) {
            // 1. Chat ID parameter
            String chatIdPart = "--" + boundary + "\r\n" +
                    "Content-Disposition: form-data; name=\"chat_id\"\r\n\r\n" +
                    chatId + "\r\n";
            os.write(chatIdPart.getBytes(StandardCharsets.UTF_8));

            // 2. Caption parameter
            if (caption != null && !caption.isEmpty()) {
                String captionPart = "--" + boundary + "\r\n" +
                        "Content-Disposition: form-data; name=\"caption\"\r\n\r\n" +
                        caption + "\r\n";
                os.write(captionPart.getBytes(StandardCharsets.UTF_8));
            }

            // 3. Photo file parameter
            if (photoFile != null && photoFile.exists() && photoFile.length() > 0) {
                String fileHeader = "--" + boundary + "\r\n" +
                        "Content-Disposition: form-data; name=\"photo\"; filename=\"" + photoFile.getName() + "\"\r\n" +
                        "Content-Type: image/jpeg\r\n\r\n";
                os.write(fileHeader.getBytes(StandardCharsets.UTF_8));
                Files.copy(photoFile.toPath(), os);
                os.write("\r\n".getBytes(StandardCharsets.UTF_8));
            }

            // 4. Closing boundary
            String closingBoundary = "--" + boundary + "--\r\n";
            os.write(closingBoundary.getBytes(StandardCharsets.UTF_8));
            os.flush();
        }

        int responseCode = conn.getResponseCode();
        if (responseCode != 200) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getErrorStream()))) {
                StringBuilder err = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) err.append(line);
                String errResponse = err.toString();
                System.err.println("❌ [Telegram API Error] HTTP " + responseCode + ": " + errResponse);
                throw new IOException("HTTP " + responseCode + ": " + errResponse);
            }
        }
        System.out.println("✈️ [Telegram] Intruder photo alert delivered successfully to Chat ID " + chatId);
        System.out.flush();
    }

    private String escapeJson(String text) {
        if (text == null) return "";
        return text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }
}
