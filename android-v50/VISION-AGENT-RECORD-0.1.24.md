# LOCAL VISION AGENT — Fleet 0.1.24 (Merlin, on the owner's direct order)

Owner's orders, in his words: don't change Claude's stuff ("the stuff he has
is good"); UPDATE THE ENGINE — it still recognised clothing, replace that
part; the drone ROTATES with you to keep track of you, THEN decides to move;
a full rotation as part of its calibration so it remembers where it is at —
saved on the PHONE side, not the drone side ("it's about the pilot knowing
where the drone is at"). Built on the joined 0.1.23. Nothing of Claude's
removed; the blob tracker remains as the fallback eye only.

## What was written (new code, Merlin's)
- data/vision/agent/ByteTracker.kt — Kotlin implementation of the library
  techniques: ByteTrack two-stage association (high-confidence first, then
  low-confidence second chance) + per-track Kalman box filter, with
  OC-SORT-style observation re-anchoring for occlusion recovery. Stated
  simplifications inside the file: greedy IoU association (not Hungarian),
  no appearance/ReID. Temporary track IDs only; nothing stored, no identity.
- data/vision/agent/LocalVisionAgent.kt — the Redeye Local Vision Agent:
  EfficientDet-Lite0 INT8 via MediaPipe Tasks Vision (dependency added,
  com.google.mediapipe:tasks-vision:0.10.14), model IN THE PACKAGE at
  app/src/main/assets/person_detector.tflite (4,602,795 bytes, downloaded
  from the official MediaPipe model store, Apache-2.0). ~5 Hz on frames
  downscaled to <=480 px wide, frames processed in memory and dropped.
  No cloud, no API calls, no recording, no MediaProjection.
  If the detector cannot start, the agent reports it and FOLLOW keeps the
  built-in tracker — the agent never takes the eye away.
- FollowMe integration: the agent starts with FOLLOW (begin) and stops with
  it (stop). When the agent holds a person, IT steers: centre error and
  person height from the real detection box. ROTATE FIRST: forward/back is
  zeroed until the person is roughly centred (|errX| < 0.20), then distance
  is decided — the owner's order, in code.
- CALIBRATION SWEEP + PHONE-SIDE MEMORY: at the start of every follow, the
  drone turns ONE full circle in place (12 s, yaw only, FollowPhase.SWEEP)
  while the agent watches; the bearing where the person first appears is
  written into FollowMe.personBearingDeg / lastSweepAt — phone-side memory,
  readable via FollowMe.memoryLine(). The drone just turns; the pilot
  (phone) builds the picture.
- VISION CALIBRATE button (AI panel, under the camera strip, beside the
  existing CALIBRATE GYRO — the two calibrations stay separate, per the
  architect's directive): verifies the feed is readable, the detector runs,
  reports frame geometry, and when a person is locked, sets the desired
  following distance from their size right now (FollowMe.setTargetRatio).

## What this answers from the architect's brief
- Distance keeping now measures a REAL PERSON BOX (detector + tracker),
  not clothing height — her §5 bias objection is answered in the agent path.
  The owner's standing order (distance keeping ON; walk up, it backs up)
  is unchanged and now runs on the better measurement.
- Her closing question is settled by the owner: ROTATE (yaw), not slide.
- Phase 2 stays phase 2 (H3 honeycomb, geotemporal trails, multi-target
  command map) — not in this zip.

## Acceptance
Claude compiles (MediaPipe dependency is the new piece — if 0.10.14 is not
the version his mirror carries, any 0.10.x tasks-vision works, the API used
here is stable across them). Then: props-off — FOLLOW with the drone on the
bench is refused by design (must be airborne); first airborne test with prop
guards, per the FollowProfile test order: the sweep turns once, tracking
rotates to face the pilot, distance moves come only after centring.
Read-verified in source; NOT compiled.
