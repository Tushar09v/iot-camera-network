# Architecture Document

## 1. Goals

This project demonstrates five things a college mini project rubric
typically wants to see, all in one working system:

1. IoT-style device-to-device communication over a LAN
2. Real-time media transmission
3. Basic AI/analytics integration
4. Java multithreading with a proper producer-consumer design
5. Clean OOP structure (interfaces, encapsulation, package separation)

## 2. High-Level Design

The system has two independent Java processes (they can be the same JAR
launched with different arguments, or even the same physical machine for
testing — the socket connects to `localhost` in that case):

- **Sender** — owns the webcam, runs analytics, and is the TCP *server*.
- **Receiver** — is the TCP *client*, displays the stream, and (as a bonus)
  runs its own local analytics pass on the frames it receives.

Choosing the sender as the TCP **server** (rather than client) means the
camera-owning device doesn't need to know the receiver's IP in advance —
it just listens, and the receiver initiates the connection. This mirrors
how real IoT edge devices are usually deployed (camera boots up and waits;
the viewing app connects to it).

## 3. Threading Model

Four independent threads run per device, coordinated entirely through
`BlockingQueue` — no shared mutable state is touched without either being
`Atomic*`, `final`/immutable, or queue-passed.

```
Sender process:
  Thread 1: CameraCapture   (producer)     -> analyticsQueue, networkQueue
  Thread 2: AnalyticsEngine (consumer)     <- analyticsQueue
  Thread 3: ImageServer     (consumer)     <- networkQueue  -> socket
  Thread 0 (EDT): SenderFrame               (Swing repaint only)

Receiver process:
  Thread 1: ImageClient     (producer)     <- socket        -> analyticsQueue
  Thread 2: AnalyticsEngine (consumer)     <- analyticsQueue
  Thread 0 (EDT): ReceiverFrame             (Swing repaint only)
```

### Why two separate queues on the sender?

`CameraCapture` pushes every frame into *both* `analyticsQueue` and
`networkQueue`. If a single shared queue were used, a slow network
connection (e.g., Wi-Fi congestion) would delay frames reaching the AI
engine too, and vice versa. Separating the queues means analytics and
network transmission each proceed at their own pace, and a stall in one
never blocks the other.

### Avoiding busy-waiting

- `AnalyticsEngine` and `ImageServer` call `queue.take()`, which **blocks**
  the thread until a frame is available — no polling loop, no `Thread.sleep`
  spin-wait.
- `CameraCapture` uses `queue.offer()` (non-blocking) when *producing*, so a
  full queue (an overloaded consumer) causes a dropped frame instead of
  stalling the camera — this keeps the live preview smooth even under load.
- All cross-thread counters in `AnalyticsData` use `java.util.concurrent.atomic`
  types instead of `synchronized` blocks, avoiding lock contention entirely
  for simple counter updates.

### Touching Swing safely

Every background thread that needs to update a label or image calls
`SwingUtilities.invokeLater(...)`, which queues the update onto the Event
Dispatch Thread. This is required because Swing components are not
thread-safe — updating them directly from a worker thread can cause subtle,
hard-to-reproduce UI bugs.

## 4. Wire Protocol

Frames are streamed as JPEG-compressed bytes with a 4-byte big-endian
length prefix:

```
[ int32 length ][ length bytes of JPEG data ]
```

JPEG (not PNG) is used because it compresses photographic webcam frames far
more aggressively, which matters a lot over Wi-Fi where bandwidth is the
bottleneck. Compression quality is configurable via `Constants.JPEG_QUALITY`.

`DataOutputStream.writeInt` / `DataInputStream.readInt` handle the length
prefix, and `readFully` guarantees the receiver doesn't process a partial
frame even if the OS delivers the bytes across multiple TCP segments.

## 5. The Analytics Engine — Why Rule-Based, Not a Trained Model?

A trained face/object detector (e.g., YOLO, an OpenCV Haar cascade, or an
ONNX model) is a legitimate upgrade path, but it pulls in either native
OpenCV bindings or a Java ML runtime, both of which add significant setup
friction to a mini project meant to `mvn clean package` and run on any lab
machine with zero extra installation steps.

Instead, `RuleBasedDetector` implements two classic, dependency-free
computer-vision techniques:

1. **Motion detection** — downsamples consecutive frames to an 80×60 grid,
   converts to grayscale, and measures how many grid cells changed
   brightness beyond a threshold. If enough of the frame changed, motion is
   flagged.
2. **Skin-tone blob detection** (a face/hand-region proxy) — builds a
   boolean mask of pixels whose RGB values fall in a common skin-tone
   range, then flood-fills connected regions on the downsampled grid.
   Regions above a minimum size are counted as "detected objects."

Both techniques are wrapped behind a single `Detector` interface:

```java
public interface Detector {
    DetectionResult analyze(FrameData current, FrameData previous);
}
```

This means swapping in a real ML model later is a **one-class change** —
implement `Detector`, plug it into `AnalyticsEngine`'s constructor, and
nothing else in the pipeline (network, GUI, threading) needs to change.
This is discussed further in `FUTURE_ENHANCEMENTS.md`.

## 6. Error Handling Summary

| Failure | Where handled | Behavior |
|---|---|---|
| No webcam found | `CameraCapture.openWebcam()` | Throws `WebcamUnavailableException`, shown as a dialog, pipeline never starts |
| Webcam frame briefly null | `CameraCapture.run()` | Skips the cycle, retries after 200ms |
| Client disconnects mid-stream | `ImageServer.streamFramesToClient()` | Catches `IOException`, returns server to "waiting for receiver" state |
| Invalid/empty IP entered | `ReceiverFrame.startPipeline()` | Validation dialog, connection never attempted |
| Corrupted frame length on wire | `ImageClient.run()` | Throws `IOException` with a sanity-check guard (rejects absurd lengths), triggers reconnect flow |
| Thread interrupted during shutdown | All `Runnable`s | Catch `InterruptedException`, call `Thread.currentThread().interrupt()`, exit loop cleanly |

## 7. Package Responsibilities (OOP separation)

| Package | Responsibility |
|---|---|
| `camera` | Owns the webcam device and the capture loop only |
| `network` | Owns socket I/O and the wire protocol only |
| `analytics` | Owns frame analysis; knows nothing about sockets or Swing |
| `model` | Plain immutable/thread-safe data carriers, no logic |
| `gui` | Swing windows; orchestrates the other packages but contains no business logic itself |
| `utils` | Stateless helpers (image conversion, constants) |

No class reaches into another package's internals — every cross-package
interaction goes through a small, explicit interface (`Detector`,
`FrameListener`, `NetworkListener`) or a plain data object (`FrameData`,
`DetectionResult`, `AnalyticsData`).
