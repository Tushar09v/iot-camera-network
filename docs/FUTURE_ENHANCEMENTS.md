# Future Enhancements

Ideas for extending this project beyond the mini-project scope, roughly
ordered from easiest to most involved.

## Near-term (few hours each)

- **Multiple receivers** — maintain a list of connected client sockets in
  `ImageServer` and broadcast each frame to all of them, or dedicate one
  consumer thread per client reading from a shared `BlockingQueue`.
- **Recording mode** — add a toggle that writes received frames to disk
  (`ImageIO.write`) or stitches them into an MP4 using a library like
  JCodec, for later playback.
- **Configurable analytics sensitivity** — expose `MOTION_AREA_RATIO` and
  `BLOB_MIN_SIZE` as GUI sliders instead of static constants, so a demo can
  be tuned live.
- **Frame acknowledgements** — have the receiver send small ACK messages
  back so the sender can compute true round-trip latency instead of only
  local processing time.

## Medium-term

- **TLS encryption** — swap `Socket`/`ServerSocket` for `SSLSocket`/
  `SSLServerSocket` with a self-signed certificate, so the stream isn't
  plaintext even on an untrusted network.
- **Reconnection with exponential backoff** — currently the receiver simply
  reports "Disconnected"; add automatic reconnect attempts with increasing
  delay.
- **Persistent analytics log** — use the existing Gson dependency to
  serialize each `DetectionResult` to a JSON-lines file for later analysis
  or charting.
- **Bandwidth-adaptive quality** — monitor the socket's actual throughput
  and dynamically lower `JPEG_QUALITY` or `CAPTURE_INTERVAL_MS` when the
  network is congested.

## Larger extensions

- **Swap in a real ML model.** Because analytics sits behind the
  `Detector` interface, this is a drop-in change:

  ```java
  public class OnnxFaceDetector implements Detector {
      @Override
      public DetectionResult analyze(FrameData current, FrameData previous) {
          // run an ONNX Runtime session on current.getImage()
      }
  }
  ```

  Then in `SenderFrame`/`ReceiverFrame`, replace `new RuleBasedDetector()`
  with `new OnnxFaceDetector()` — nothing else in the pipeline changes.
  Good candidate libraries: ONNX Runtime Java bindings, or DL4J.

- **Multi-camera mesh** — extend beyond one sender/one receiver to a small
  network of edge devices reporting to a central aggregator, with each
  device's `AnalyticsData` rolled into a shared dashboard.

- **Cloud relay mode** — instead of direct LAN sockets, add an optional
  mode where frames are relayed through a lightweight cloud broker (e.g., a
  WebSocket relay server), so sender and receiver don't need to be on the
  same Wi-Fi network.

- **REST/WebSocket control plane** — add a small HTTP API alongside the
  socket stream for starting/stopping capture, adjusting settings, and
  querying analytics remotely (e.g., from a phone browser), while keeping
  the socket protocol for the actual video stream.
