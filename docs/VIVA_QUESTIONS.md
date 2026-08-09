# Viva Questions & Answers

## General / Concept

**Q1. What problem does this project solve, and how does it relate to IoT?**
A: It simulates an IoT edge-camera scenario — one device (the "camera node")
captures sensor data (video frames) and streams it over a local network to
another device for viewing and analysis, similar to how a real IoT security
camera or smart doorbell streams to a monitoring app. The "AI at the edge"
concept is demonstrated by running analytics on the sender before/while
transmitting, rather than only on the receiver.

**Q2. Why did you choose TCP sockets instead of HTTP or a REST API?**
A: TCP sockets give a persistent, low-overhead, low-latency connection ideal
for a continuous stream of frames. HTTP/REST is request-response and adds
overhead (headers, connection setup) for every single frame, which would
hurt real-time performance. A raw socket with a simple length-prefixed
protocol is the standard approach for custom streaming protocols.

**Q3. Why is the frame length sent before the frame data?**
A: TCP is a byte stream, not a message stream — it doesn't preserve frame
boundaries. Without a length prefix, the receiver wouldn't know where one
JPEG frame ends and the next begins. Sending a fixed-size 4-byte length
first lets the receiver call `readFully()` for exactly that many bytes,
guaranteeing it reads one complete frame at a time.

## Multithreading

**Q4. Why does this project need multiple threads at all?**
A: Capturing from the webcam, running analytics, and doing network I/O are
each potentially slow, blocking operations. If they ran sequentially on one
thread, a slow network write would stall the camera and freeze the GUI.
Separate threads let each stage proceed independently and keep the UI
responsive.

**Q5. What is a BlockingQueue and why did you use it instead of a
synchronized list?**
A: `BlockingQueue` is a thread-safe queue that provides `put()`/`take()`
methods which automatically block the calling thread when the queue is
full/empty, instead of requiring manual `wait()`/`notify()` or busy-loop
polling. It implements the producer-consumer pattern cleanly and safely
without the programmer having to hand-roll synchronization logic.

**Q6. What is the producer-consumer pattern, and where does it appear in
your project?**
A: One or more "producer" threads generate data and place it on a shared
queue; one or more "consumer" threads take data off the queue and process
it, all without either side needing direct knowledge of the other's timing.
In this project: `CameraCapture` is a producer for both `analyticsQueue`
and `networkQueue`; `AnalyticsEngine` and `ImageServer` are the consumers.

**Q7. How did you avoid busy-waiting?**
A: Consumer threads call `queue.take()`, which blocks the thread (releases
the CPU) until an item is available, rather than looping with `Thread.sleep`
and checking repeatedly. This is far more CPU-efficient than polling.

**Q8. Why do you use `offer()` in the producer but `take()` in the
consumer?**
A: `offer()` is non-blocking — if the queue is full, it returns immediately
(dropping the frame) rather than stalling camera capture. `take()` is
blocking and used by consumers because there's nothing else useful for an
idle consumer thread to do while waiting for work, so blocking is both
correct and efficient there.

**Q9. What is `AtomicLong`/`AtomicBoolean` and why not just use a
`synchronized` block?**
A: Atomic classes use lock-free CPU-level compare-and-swap operations for
simple state (counters, flags), which is faster than acquiring a lock for
operations that are already atomic in nature. `AnalyticsData` uses them for
every counter since multiple threads (capture, network, receiver) update
them concurrently.

**Q10. How is the Swing GUI kept thread-safe?**
A: Swing components must only be touched from the Event Dispatch Thread
(EDT). Every background thread that needs to update a label or image wraps
that update in `SwingUtilities.invokeLater(...)`, which safely schedules
the update to run on the EDT instead of the calling thread.

## Networking

**Q11. What happens if the receiver disconnects mid-stream?**
A: `ImageServer` catches the resulting `IOException` from the blocked
`write()`/`flush()` call, logs it via the `NetworkListener`, closes the
socket, and returns to listening for a new connection — the sender doesn't
crash or stop capturing.

**Q12. How would you extend this to support multiple receivers at once?**
A: Replace the single `clientSocket` with a list of connected sockets, and
have `ImageServer` iterate and write each frame to every connected client
(or, for scale, put each client on its own consumer thread reading from a
shared queue — a proper fan-out producer-consumer design, see
`FUTURE_ENHANCEMENTS.md`).

**Q13. Is this stream encrypted?**
A: No — it's a plain TCP socket, suitable for a trusted local network in a
mini-project context. A production version would use TLS (`SSLSocket`) —
see Future Enhancements.

## AI / Analytics

**Q14. Is this "real" AI?**
A: It's rule-based computer vision (frame-differencing for motion,
color-space heuristics + connected-component flood fill for skin-tone
regions), not a trained machine-learning model. It's intentionally
dependency-free so the project runs anywhere with just a JDK and Maven. The
`Detector` interface is designed so a trained model (e.g., an ONNX face
detector) can be substituted later without changing any other code — see
`ARCHITECTURE.md` section 5.

**Q15. How does the motion detector work?**
A: It downsamples the current and previous frame to an 80×60 grid,
converts each cell to grayscale, and compares brightness values cell by
cell. If more than a configurable fraction of cells changed beyond a
threshold, motion is flagged.

**Q16. How does the skin-tone / face-region detector work?**
A: Each downsampled pixel is tested against an RGB-based skin-tone
heuristic (red channel dominant, sufficient channel spread). Pixels that
pass form a boolean mask; a flood-fill (iterative DFS using a `Deque` as an
explicit stack) finds connected regions in that mask. Regions above a
minimum size are counted as detected objects.

**Q17. Why flood-fill instead of, say, a nested loop counting matching
pixels?**
A: A raw pixel count doesn't tell you whether matching pixels form one
coherent region (like a face) or scattered noise. Flood-fill groups
adjacent matching cells into connected components, so the detector counts
distinct blobs rather than just "some skin-colored pixels somewhere."

## Design / Software Engineering

**Q18. Why is there a `Detector` interface instead of just calling
`RuleBasedDetector` directly everywhere?**
A: This follows the Dependency Inversion / Strategy pattern — `AnalyticsEngine`
depends on the `Detector` abstraction, not a concrete implementation. Any
class implementing `Detector` can be swapped in via the constructor, so
extending or replacing the analytics logic never requires touching
`AnalyticsEngine`, the GUI, or the network code.

**Q19. Why is `FrameData` immutable?**
A: It's passed between threads via `BlockingQueue`. Immutable objects are
inherently thread-safe — once constructed, no thread can (accidentally or
otherwise) modify it while another thread is reading it, eliminating a
whole category of concurrency bugs.

**Q20. Why JPEG instead of PNG for transmission?**
A: JPEG's lossy compression produces dramatically smaller files for
photographic content like webcam frames, which keeps the socket stream
closer to real time on typical Wi-Fi bandwidth. PNG's lossless compression
is better suited to graphics/text, not camera frames.
