# ETHELREDAI v1.4.15 AI-confirm update

This app uses the exact v1.4.15 AI-confirm source retrieved from the Manitas Google Drive folder.

## AI behavior

- On the ground, AI TAKEOFF and missions wait for CONFIRM. One CONFIRM calls `armAndTakeoff()`, which sends ARM pulse #1, waits the specified one-second settle interval, then sends TAKEOFF pulse #2.
- In the air, direct LAND and RTL commands execute without CONFIRM unless the wording is negated or hedged.
- Airborne missions start immediately.
- ABORT MISSION, manual LAND, EMERGENCY, and joystick takeover remain live.
- The v1.4.14 one-pulse protocol remains unchanged underneath.

Version metadata is set to version code 17 and version name `1.4.15-ai-confirm`.

Hardware behavior remains unverified in this environment. Test props-off before flight.
