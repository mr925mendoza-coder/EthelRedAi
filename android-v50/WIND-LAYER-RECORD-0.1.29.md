# Wind Layer 0.1.29 — RECORD (Merlin, 2026-12-02)

Base: the 0.1.28 twin-wired tree (see TWIN-WIRING-RECORD-0.1.28.md).
Trigger: the first real takeoff (2026-12-02) — she armed and lifted, the
wind took her, the pilot caught her midair. Mar's call: the stack was
missing the weather/wind layer. He was right. This is that layer.

## The honest source problem
There is no wind sensor in the phone and no Android API into the stock
weather app — that app fetches from the internet itself. So the layer
stands on two legs, and only two:

1. **FORECAST (before takeoff) — WindService.kt.** Open-Meteo, a free
   weather service: NO API key, NO account. One small GET at the phone's
   GPS (wind speed / gusts / direction at 10 m), throttled to 10 min,
   cached. Advisory only: no signal = "no forecast", never a blocked
   flight, never an invented number. Briefing line rides in TwinState
   (`forecastNote`); gusts ≥20 km/h warn, ≥30 km/h are spoken as a
   no-go argument at TwinPilot arm time — as a WARNING. The pilot decides.

2. **TRUTH (in the air) — WindEstimator.kt (pure).** Every look-back
   correction moves the pin from believed position to measured position.
   That displacement over the seconds since the last correction is
   unmodelled motion — at drone scale, wind. The estimator low-passes
   those lessons into a wind vector (clamped at 15 m/s, stale after 90 s).

## What the learned wind drives
- **Stick-lane integration (DroneTwin):** commanded-motion lanes now add
  the learned wind — the air moves her whether the sticks say so or not.
  The Tello lane integrates REPORTED ground speed (wind already inside
  it), so nothing is added there — no double-counting.
- **TwinPilot lean:** position sticks + `TwinControl.windLeanSticks()`
  (command the exact opposite of the air's motion), combined cap 50%.
- **TwinPilot hard gate:** measured wind > 5.0 m/s, fresh, mid-flight →
  she zeroes the sticks and says why. Truth beats forecast: only the
  measured wind can let go; the forecast can only warn.

## Verified here (Merlin's bench)
All pure maths compiled with the real Kotlin 2.0.21 compiler and run:
the 0.1.28 harness (24/24) still passes against these files, and the wind
harness passes 21/21 — meteorological conversion (from-north blows
south), estimator learning/blending/clamping/staleness, lean signs in
multiple headings (facing east in a north wind leans LEFT, toward north),
forecast thresholds and compass naming. JUnit versions:
`WindEstimatorTest.kt`.

## NOT verified / limits
- No full Gradle compile on the checker's box (same standing wall);
  compile seat is Manus. Open-Meteo fetch is standard HttpURLConnection +
  org.json, matching the app's existing network code style.
- The learned wind is only as good as the look-back corrections feeding
  it: no corrections (phone eye closed / capture off) = no learned wind,
  and the gate stays silent rather than guessing. Forecast still briefs.
- Wind is learned as a steady vector per flight; gusts faster than the
  correction cadence are felt by the pilot loop, not modelled.

## Files changed vs the 0.1.28 wired tree
Modified: `app/build.gradle.kts` (0.1.29 / vc48), `data/nav/DroneTwin.kt`,
`data/nav/TwinControl.kt`, `data/nav/TwinPilot.kt`.
New: `data/nav/WindEstimator.kt`, `data/nav/WindService.kt`,
`app/src/test/.../WindEstimatorTest.kt`, this record.
Nothing else touched.
