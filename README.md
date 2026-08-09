# 🛡️ Smart Home IoT Security Console — Telegram Bot Intruder Photo Alerts

An end-to-end, dependency-free Java IoT application that transforms your device into an **Automated Smart Security Hub with Real-Time Edge Analytics, Face Recognition, Embedded H2 Database, and Telegram Bot Photo Alerts**.

- **✈️ Automated Telegram Photo Notifications (`sendPhoto` API)**: Whenever an intruder (an unrecognized face or unverified presence) is detected while armed, the system captures a live JPEG photo snapshot, overlays a CCTV timestamp banner, and dispatches it directly to your Telegram chat!
- **👤 Face Recognition & Authorized User Profiles**: Compares detected face crops against stored authorized profiles in `known_faces/` using spatial feature fingerprinting. Authorized individuals are tagged with a green bounding box (no alarm), while unrecognized individuals trigger a red warning box, audio alarm, and Telegram alert.
- **🗄️ Embedded H2 Database Persistence**: Asynchronously logs security incidents and registered authorized users to an embedded H2 database (`./db/security_db`) with an interactive in-app DB viewer.
- **🚀 1-Click Unified Launch**: Run `java -jar target/iot-camera-network.jar` to open the webcam stream, start real-time analytics, auto-arm security monitoring, and launch the security console.

---

## 📸 System Overview & Capabilities

```mermaid
flowchart TD
    A[Webcam Feed ~20 FPS] --> B[Rule-Based Detector]
    B --> C{Face / Motion Detected?}
    C -- No --> D[Continue Monitoring]
    C -- Yes --> E[Crop & Extract Features]
    E --> F{Face Recognizer}
    F -- Authorized Face --> G[Label: Authorized - Green Box]
    F -- Unknown / Intruder --> H[Label: Intruder - Red Box]
    H --> I{Security System Armed?}
    I -- Armed --> J[Trigger Siren & Log H2 DB]
    J --> K[Capture Annotated Snapshot JPG]
    K --> L[Telegram Bot API - sendPhoto]
    L --> M[Telegram Phone Alert Received]
```

---

## 1. Key Features

- **✈️ Automated Telegram Bot Photo Alerts**:
  - Sends high-resolution snapshot photos to your Telegram chat using `POST https://api.telegram.org/bot<TOKEN>/sendPhoto`.
  - Pure Java `HttpURLConnection` with automatic text fallback (`sendMessage`) if network connection drops.
  - Detailed caption format:
    ```text
    🚨 INTRUDER DETECTED!
    Status: intruder
    Frame #: 147
    Confidence: 90%
    Time: 2026-08-06 01:17:24 PM
    ```
  - **Telegram Config GUI**: Enter and test your **Bot Token** and **Chat ID** directly inside the application GUI. Credentials automatically persist in `telegram_config.properties`.

- **👤 Face Recognition & Enrollment**:
  - **`known_faces/` Directory**: Reads reference JPEG/PNG profile photos.
  - **📸 1-Click Face Registration**: Enroll new authorized faces straight from the live video feed into the database and filesystem.
  - **Mean-Centered Spatial Fingerprinting**: Normalizes spatial color grid features to make face verification invariant to minor head tilt or lighting changes.

- **🗄️ Embedded H2 Database**:
  - Stores security incident history and authorized user accounts in `./db/security_db`.
  - **"🗄️ View H2 DB" GUI Viewer**: Search and review incident logs and user registration records inside a tabbed table window.

- **🛡️ Automated Security System & Rate-Limiting**:
  - **Auto-Arming on Launch**: System automatically arms and begins monitoring upon startup.
  - **🔊 Audio Siren**: Plays a local alert tone when an unauthorized presence is detected.
  - **⏱️ 5-Second Cooldown**: Rate-limits alerts to prevent spamming your Telegram bot during continuous motion.

---

## 2. Quick Start Guide

### Prerequisites
* **Java 17 JDK** or higher installed
* **Apache Maven** installed
* USB or Built-in Webcam

### Build & Run
```bash
# 1. Clone the repository and navigate to folder
git clone https://github.com/your-username/iot-camera-network.git
cd iot-camera-network

# 2. Build the shaded executable JAR
mvn clean package

# 3. Launch the Security Console
java -jar target/iot-camera-network.jar
```

---

## 3. How to Configure Telegram Photo Alerts

1. Open **Telegram** and search for `@BotFather` to create a bot and get your **Bot Token** (e.g. `1234567890:ABCdefGHIjklMNOpqrsTUVwxyz...`).
2. Search for `@userinfobot` or `@GetChatID_Bot` to get your numeric **Chat ID** (e.g. `123456789`).
3. Start the application (`java -jar target/iot-camera-network.jar`).
4. Click **`✈️ Telegram Alert`** on the top menu bar.
5. Paste your **Bot Token** and **Chat ID**, then click **"Test Message"**.
6. Click **"Save & Apply"**. Credentials will be saved to `telegram_config.properties`.

---

## 4. Configuration Reference

All detector thresholds can be tuned in [Constants.java](file:///c:/Users/mzntu/Downloads/iot-camera-network/iot-camera-network/src/main/java/com/iotcamera/utils/Constants.java):

| Parameter | Default Value | Description |
| :--- | :--- | :--- |
| `MOTION_PIXEL_THRESHOLD` | `20` | Minimum per-pixel brightness delta to count as motion |
| `MOTION_AREA_RATIO` | `0.015` (1.5%) | Fraction of frame changed to flag motion |
| `ALERT_COOLDOWN_MS` | `5000` (5s) | Rate-limiting cooldown window between alerts |
| `SKIN_TONE_TOLERANCE` | `5` | Tolerance for skin-tone blob detection |

---

## 5. Troubleshooting & FAQ

* **Q: Why am I getting intruder alerts when I stand in front of the camera?**
  * Click **"📸 Register Face"** in the GUI while facing the camera to enroll your face as **Owner**. Once registered, the system tags you in **Green** (`Authorized: Owner`) and suppresses intruder alarms.
* **Q: Why are snapshots saved with clean filenames?**
  * Filenames are sanitized (e.g. `Authorized_Owner_20260806_131138_frame51.jpg`) to avoid Windows path restriction issues with colons or special characters.
* **Q: What happens if internet is disconnected?**
  * Incident logs and snapshots continue to be saved locally to the embedded H2 database (`./db/security_db`) and `./snapshots` folder.
