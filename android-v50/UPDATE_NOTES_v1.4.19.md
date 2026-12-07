# ETHELREDAI v1.4.19 "camera" (NOT COMPILED, NOT FLOWN)

Base: v1.4.18-tello-pro (compiled by Manus unchanged). Copy these files over the v1.4.18 project at the same paths
(3 NEW files, 7 CHANGED files), build as v1.4.19, fix only compile errors, do not change safety behavior.

## New files (data/camera/)
- CameraMedia.kt   saves photos (Pictures/ETHELREDAI) and opens MP4 targets (Movies/ETHELREDAI). Android 10+ gallery, older: app folder.
- Mp4Recorders.kt  H264Mp4Recorder (Tello: the drone's H.264 frames go straight into an MP4, no re-encode) and
                   BitmapMp4Recorder (LH-X70: decoded Wi-Fi pictures -> MediaCodec surface encoder -> MP4). Video only, no sound.
- DroneCamera.kt   the "cameraman" layer: takePhoto, startVideo/stopVideo/toggleVideo, tilt, camera intent parser, AI prompt card.

## Changed files
- MasterDashboardActivity.kt  CameraStrip (PHOTO, REC with timer, LH-X70: TILT up/down + TILT BENCH) on the MANUAL controller and
                              the AI agent panel; agent words "take a photo / start recording / stop recording / tilt camera up|down"
                              run at once (no CONFIRM) for either drone; cameraman card added to every AI prompt; old Tello-only PHOTO chip removed.
- TelloPilotManager.kt   telloSps/telloPps now public; frameTap (called with each complete video frame) and onVideoStopped hooks.
- KyUfoPilotManager.kt   cameraProbe(up): BENCH-only, UNVERIFIED (06 01 / 06 02, same form as switchCamera).
- ActiveDrone.kt, TelloKnowledge.kt   cards updated (recording exists now; LH-X70 tilt is remote keys 4/5, never claim a tilt).
- VisionFrameSource.kt   "how is the framing / check the shot / is it in frame" now triggers the existing one-still look.
- app/build.gradle.kts   versionCode 21, versionName 1.4.19-camera.

## Honest limits
- LH-X70 camera tilt: the manual gives it ONLY as remote keys 4 (down) and 5 (up); the app screens show no tilt control.
  No Wi-Fi command is verified. TILT buttons say so. TILT BENCH (off at every start) sends the unverified KY-door probe only.
- Tello camera is fixed: no tilt. Tello photo is the size of the on-screen view, not the official 5 MP.
- LH-X70 on the KY door (video is an ExoPlayer view): photo and recording are not available; the app says so.
- Tello recording needs the CAMERA view on screen. Closing it, link loss, or 10 minutes ends the recording and finishes the file.
- Tello MP4 header assumes 960x720 (same as the decoder setup). LH-X70 encoder uses the first frame's size.
- Missions (AI Corp JSON) unchanged: no PHOTO/VIDEO steps.

## Test order (props OFF first)
1. Tello, CAMERA view up: PHOTO -> Pictures/ETHELREDAI. REC, wait 10 s, STOP -> Movies/ETHELREDAI, file plays, right size.
2. Type "take a photo", "start recording", "stop recording" in the agent panel; same results, no CONFIRM.
3. Leave CAMERA view while recording: file must be saved, status line says so.
4. LH-X70 (FLOW-WIFI door): same photo/record tests. Check the MP4 plays and its speed looks right.
5. LH-X70 TILT with BENCH off: must refuse and point to remote keys 4/5. BENCH on only on the KY door, props off.
6. Last, tethered: record during a low hover. Camera actions must never change flight.
