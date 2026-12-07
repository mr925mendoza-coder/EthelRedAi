# TILT REWORK — Fleet 0.1.22 (Merlin, owner's bench verdict 2026-11-30)

The owner, from his bench: the tilt "doesn't do that either" — not on the KY side,
not on the Wi-Fi UAV lane. He is right, and this record says why, in the code.

## What was wrong (traced in the 0.1.21 tree, not asserted)
1. ONE-PACKET PULSE: WifiUavPilotManager.innerCommand() put the tilt bits
   (0x40 / 0x80, cmd byte bits 6-7, from turbodrone) into exactly ONE control
   packet — take(tiltPulses) consumed the pulse. One packet at 25 Hz = 40 ms.
2. IDLE STREAM: the control stream only runs at full rate while flying / armed /
   a pulse is pending; on the ground it falls back to a 2-second heartbeat
   (IDLE_HEARTBEAT_MS). A tilt tap on the ground could wait up to 2 s, then ride
   a single 40 ms packet. A camera servo stepping per key-press does not answer
   that reliably. The code was "wired" the way a wiring diagram is wired; the
   drone never stood a chance of visibly answering.
3. THE KY "TILT" WAS A MISLABEL: DroneCamera.tilt()'s bench branch sent KY bytes
   06 01 / 06 02 under a "TILT PROBE" label. The Nov 27 evidence sheet
   (~/workspace/tilt-check, from the AAA manuals + fallarmydetect decompile)
   established 0x06 = front/bottom LENS SWITCH. It is a lens switch, never tilt.
4. Merlin's part: the tilt work was the donor's/Claude's, reported by Merlin as
   wired; Merlin never put a tilt implementation into a zip of his own and never
   should have let "wired" sound like "works". This zip is the first one where
   the tilt implementation is Merlin's own work, done after the owner's verdict.

## The rework (Wi-Fi UAV lane)
- tiltHold(up): tilt is now a HELD state. Every control packet carries the tilt
  bits for at least TILT_HOLD_MS = 600 ms per tap; the control stream counts a
  live tilt as active, so it runs at the full 25 Hz rate for the whole hold,
  ground or air. One tap = ~15 consecutive packets with the bits set = one
  visible camera step, the way holding the factory key behaves.
- tiltRelease(): the CAM TILT stick centring clears the hold.
- tiltPulse() delegates to tiltHold() — every existing caller (TILT chips, CAM
  TILT stick, AI panel via DroneCamera.tilt) gets the held behaviour unchanged.
- Direction unchanged (state 2 = 0x80 = UP per turbodrone's test); if the
  airframe answers reversed, the two constants swap in one place, as before.

## The KY side, honestly
- The bench branch no longer calls itself tilt: it reports "LENS SWITCH sent
  (06 01/02) — front/bottom camera switch, NOT tilt", because that is what the
  command is. The KY protocol in every decompile we hold (fallarmydetect §6:
  heartbeat, camera switch, screen flip) has NO tilt command. Tilt on this
  drone lives on the Wi-Fi UAV lane (and the factory remote's keys 4/5).
  Nothing fake is shipped under a tilt label.

## Acceptance
Props-off bench, Wi-Fi UAV lane: tap TILT UP, the camera must step up within
the 600 ms hold; TILT DOWN steps it back. If it steps the wrong way, say so —
one swap. If it still does not move, the remaining suspect is the packet
layout itself (124-byte vs native), and the next instrument is the PCAPdroid
capture of the factory app pressing keys 4/5 — Mar captures, Merlin diffs.
Read-verified in source; NOT compiled.
