# ETHELREDAI v1.4.16 agent-view safety (NOT COMPILED, NOT FLOWN)

Why: in v1.4.15 the green "TAKEOFF" button in the AI agent view fired takeoff on a single tap, and the LAND / RTL
buttons in the same row were squeezed to zero width (three fixed 150dp readouts + three buttons), so they were invisible.

## Changes
- Agent view: readouts now share the row width (weight), so they can never push buttons out.
- New SAFETY STRIP, its own full-width row, big fixed-height buttons: LAND, EMERGENCY, RTL, HOLD 1.5s TAKEOFF.
  - LAND and EMERGENCY are always enabled (the "flying" flag is a guess on the LH-X70, so it must not gate them).
  - TAKEOFF only fires after holding 1.5 s (fill bar). A stray tap cannot launch. Greyed and reads FLYING when airborne.
  - EMERGENCY first calls MissionExecutor.release() so the agent cannot send a land toggle after the cut, then uses the same emergency path as the MANUAL screen.
  - LAND / RTL while a mission runs = abort the mission (which lands). One land only, no second toggle.
- MissionExecutor.release(): agent lets go, sticks zeroed, NOT landing. Used when:
  - switching to MANUAL (CONTROLLER on the side rail),
  - pushing the on-screen joystick in MANUAL,
  - pressing EMERGENCY.
  abort() still lands (unchanged). Gamepad takeover is unchanged (still abort).
- Status line shows what was just sent with a time ("SENT 10:13:05 · TAKEOFF (held)"), 2 lines, so surprises can be traced.
- Version 1.4.16-agent-safety, versionCode 18.

## Test order
Props OFF first. Check on the phone: all four strip buttons visible and not squeezed. Tap TAKEOFF quickly: nothing should happen.
Hold it 1.5 s: it fires. Start a mission, switch to CONTROLLER: mission stops, no land. Then tethered, then outdoors.
