package com.iotcamera.utils;

import com.iotcamera.model.AuthorizedUser;
import com.iotcamera.model.DetectionResult;
import com.iotcamera.model.SecurityIncident;

import java.io.File;
import java.sql.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Thread-safe Embedded H2 Database Manager that handles table auto-creation
 * and asynchronous persistence for authorized users and security incidents.
 */
public class DatabaseManager {

    private static final DatabaseManager INSTANCE = new DatabaseManager();
    private static final String DB_DIR = "./db";
    private static final String JDBC_URL = "jdbc:h2:" + DB_DIR + "/security_db;DB_CLOSE_DELAY=-1";
    private static final String DB_USER = "sa";
    private static final String DB_PASS = "";

    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();

    private DatabaseManager() {
        File dir = new File(DB_DIR);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        initDatabaseTables();
    }

    public static DatabaseManager getInstance() {
        return INSTANCE;
    }

    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(JDBC_URL, DB_USER, DB_PASS);
    }

    private void initDatabaseTables() {
        try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
            // Authorized Users Table
            stmt.execute("CREATE TABLE IF NOT EXISTS authorized_users (" +
                    "id INT AUTO_INCREMENT PRIMARY KEY, " +
                    "name VARCHAR(255) NOT NULL, " +
                    "image_path VARCHAR(512), " +
                    "registered_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");

            // Security Incidents Table
            stmt.execute("CREATE TABLE IF NOT EXISTS security_incidents (" +
                    "id INT AUTO_INCREMENT PRIMARY KEY, " +
                    "frame_number BIGINT, " +
                    "label VARCHAR(255), " +
                    "confidence DOUBLE, " +
                    "processing_time_ms BIGINT, " +
                    "incident_timestamp TIMESTAMP, " +
                    "snapshot_path VARCHAR(512))");

            System.out.println("🗄️ Embedded H2 Database initialized at " + DB_DIR + "/security_db");
        } catch (SQLException e) {
            System.err.println("[DatabaseManager] Table initialization failed: " + e.getMessage());
        }
    }

    public void saveAuthorizedUserAsync(String name, String imagePath) {
        dbExecutor.submit(() -> {
            String sql = "INSERT INTO authorized_users (name, image_path, registered_at) VALUES (?, ?, ?)";
            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setString(1, name);
                pstmt.setString(2, imagePath);
                pstmt.setTimestamp(3, Timestamp.from(Instant.now()));
                pstmt.executeUpdate();
                System.out.println("🗄️ [H2 DB] Persisted authorized user: " + name);
            } catch (SQLException e) {
                System.err.println("[DatabaseManager] Failed to save user to H2: " + e.getMessage());
            }
        });
    }

    public void saveSecurityIncidentAsync(DetectionResult result, String snapshotPath) {
        if (result == null || "none".equalsIgnoreCase(result.getLabel())) {
            return;
        }

        dbExecutor.submit(() -> {
            String sql = "INSERT INTO security_incidents (frame_number, label, confidence, processing_time_ms, incident_timestamp, snapshot_path) VALUES (?, ?, ?, ?, ?, ?)";
            try (Connection conn = getConnection(); PreparedStatement pstmt = conn.prepareStatement(sql)) {
                pstmt.setLong(1, result.getFrameNumber());
                pstmt.setString(2, result.getLabel());
                pstmt.setDouble(3, result.getConfidence());
                pstmt.setLong(4, result.getProcessingTimeMs());
                pstmt.setTimestamp(5, Timestamp.from(result.getTimestamp()));
                pstmt.setString(6, snapshotPath != null ? snapshotPath : "");
                pstmt.executeUpdate();
            } catch (SQLException e) {
                System.err.println("[DatabaseManager] Failed to save incident to H2: " + e.getMessage());
            }
        });
    }

    public List<AuthorizedUser> getAllUsers() {
        List<AuthorizedUser> users = new ArrayList<>();
        String sql = "SELECT id, name, image_path, registered_at FROM authorized_users ORDER BY id DESC";
        try (Connection conn = getConnection(); Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                users.add(new AuthorizedUser(
                        rs.getLong("id"),
                        rs.getString("name"),
                        rs.getString("image_path"),
                        rs.getTimestamp("registered_at").toInstant()
                ));
            }
        } catch (SQLException e) {
            System.err.println("[DatabaseManager] Query users failed: " + e.getMessage());
        }
        return users;
    }

    public List<SecurityIncident> getAllIncidents() {
        List<SecurityIncident> incidents = new ArrayList<>();
        String sql = "SELECT id, frame_number, label, confidence, processing_time_ms, incident_timestamp, snapshot_path FROM security_incidents ORDER BY id DESC LIMIT 100";
        try (Connection conn = getConnection(); Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                incidents.add(new SecurityIncident(
                        rs.getLong("id"),
                        rs.getLong("frame_number"),
                        rs.getString("label"),
                        rs.getDouble("confidence"),
                        rs.getLong("processing_time_ms"),
                        rs.getTimestamp("incident_timestamp").toInstant(),
                        rs.getString("snapshot_path")
                ));
            }
        } catch (SQLException e) {
            System.err.println("[DatabaseManager] Query incidents failed: " + e.getMessage());
        }
        return incidents;
    }
}
