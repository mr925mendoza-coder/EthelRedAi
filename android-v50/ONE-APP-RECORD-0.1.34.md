# EthelRedAi 0.1.34 — ONE APP (Mar's correction, 2026-12-02 evening)

Mar compiled Max + Bee and found two mistakes, both owned:

1. **Max's Bluetooth bridge had no face.** The server code WAS in the
   0.1.32 tree and started from DroneHub.init — but nothing on any
   screen showed it, reached it, or proved it was alive. A door you
   can't see is a door you don't have. Fixed here (below).
2. **Bee was a stripped console,** not Ethel. Splitting her in two
   was the mistake. Mar's ruling: **ONE app, installed on both phones.**

## The one app

Same app on the Stylo and the A14. Every phone carries BOTH halves:

- **The ear** (FlightBridgeServer, from 0.1.32, unchanged): always
  listening from app start for the other phone.
- **The mouth** (BridgeClient, ported from Bee): connects OUT to the
  other phone's ear and streams sticks + commands at 10 Hz — the
  stream is the heartbeat; if the ladder phone dies, the far sticks
  expire in 800 ms and the far floors catch the drone.
- **The brain wire** (GeminiBrain + BeeSecrets, ported from Bee): the
  Gemini key goes in on EITHER phone (its own encrypted drawer on each),
  or both — "plug the API key into this phone and into the other phone
  to maximize our shit." SAY IT routes her one action over Bluetooth
  when linked out, or through this phone's own agent door when not.
- **One door for actions** (BridgeApply, new): server packets and the
  local brain both dispatch through the same lane calls — no second
  path around the floors. FlightBridgeServer.apply now delegates.

## The ladder console (NEW — the bridge's face)

A LINK button floats at the top-right of the dashboard and opens
BridgeConsoleActivity, which shows:

- **Ear status, live** (1 s refresh): listening / linked / peer /
  packets / liveness / the server's own note line.
- **PICK THE OTHER PHONE**: the paired-devices list as tappable rows.
  NO typing a Bluetooth name anywhere. Not paired? **PAIR IN
  SETTINGS** opens the phone's own Bluetooth menu. Bluetooth off?
  A button opens the same menu.
- Stick pads (spring-back = hover), command buttons, the key drawer,
  the Gemini switch, type-or-speak SAY IT, and the log.

## Identity

- Label back to **"EthelRedAi"**; applicationId stays
  com.aztlan.ethelredai.max (the newest line — 0.1.34 installs OVER
  Max, so the phone doesn't grow a fourth icon; Fleet and the donor
  stay untouched beside it). vc53, "1.4.26-one.0.1.34".
- Max 0.1.33 and Bee 0.2.0 are superseded by this build. The sealed
  0.1.32 Fleet zip and Bridge 0.1.0 zip remain the untouched base.

## Verified here

- The whole bridge package (9 files) type-checks against the real
  android.jar (API 34), real security-crypto 1.1.0-alpha06, real
  org.json, real kotlinx-coroutines — zero errors. (DroneHub's lane
  surface was stubbed at its real signatures for the check; the lane
  calls themselves are unchanged from the compiled 0.1.32 tree.)
- Brain reply parser: 8/8 bench checks.
- Full Gradle compile remains Manus's seat.
