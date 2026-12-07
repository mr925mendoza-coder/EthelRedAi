# ETHELREDAI v1.4.23 - NOT COMPILED, NOT FLOWN
v1.4.23 = the compiled v1.4.22 routes build (planner on the SuperMap screen, plan kept in RoutePlanStore, one compile fix in RoutePlanner.kt) PLUS the map-screen layout fixes at the bottom of these notes. Manus: build it, fix only compile errors, record checksums. The text below is the v1.4.22 notes, kept as written.

# ETHELREDAI v1.4.22 "routes" — build notes for Manus

Base: the RETURNED v1.4.21 source (ETHELREDAI-v1_4_21-moves, the build with the hardened
TelloPilotManager — setSticks-level move abort, rcPaused held between chained steps,
stop-after-silent-timeout). This tree starts from that source, not from the pre-hardening draft.

State of the code: WRITTEN, NOT COMPILED, NOT FLOWN. (Merlin's box still cannot run the Gradle
build; the compile is Manus's, same as v1.4.21.) Merlin read the full diff against the returned
v1.4.21 tree before sealing this package.

## What this build is

Mar's order (2026-11-26): use the map the app already has, plus what the manuals actually say,
to draw routes inside each drone's signal radius — ONE Route Disc for the DJI Tello and ONE for
the LH-X77PRO. The pilot is the tower: both drones link to the phone by Wi-Fi, so home is the
phone's GPS fix and the disc is centred there.

## The numbers, with their sources

- TELLO disc: 80 m. Ryze "Tello User Manual v1.4": max distance 100 m, max height 30 m.
  Planning keeps a margin under the manual's number.
- LH-X77PRO disc: 50 m — MAR'S RULING ("we can get away with 50"). The published ~60 m figure
  (Lead Honor catalog DT019287, exact box model LH-X77PRO) is the 2.4 GHz HAND REMOTE's distance.
  The Wi-Fi link this app flies has NO published figure anywhere: Mar's own manual was read page
  by page (Drive folder "AAA", 32 photos) and prints no range number of any kind. So the disc is
  a planning fence around an unmeasured link, and the RANGE TEST (below) is what refines it.
- A disc is convex: a straight leg between two in-disc points never leaves the disc, so the
  fence check is simply each waypoint's distance from home.

## New code

1. `data/routes/RouteDisc.kt` (new)
   - `RouteDiscProfile` + `RouteDiscProfiles` (TELLO 80 m / LHX77PRO 50 m), mirroring the
     FollowProfiles pattern: the screen AND the AI agent's card are generated from the same
     numbers (`agentCard`, wired into `ActiveDrone.card` next to FollowProfiles').
   - `RouteGeo`: flat-earth local frame (east/north metres) around home — the same approximation
     the map screen already uses; at 50–80 m the error is centimetres. Disc polygon for drawing.
   - `checkRoute`: builds legs home → waypoints → home (routes always close at home), rotates
     each leg into the body frame for a nose pointing NORTH at takeoff, and judges every waypoint
     against the disc.
   - `compileTelloRoute`: legs → SDK `go` steps (cm). Splits legs so no axis exceeds 500 cm;
     a per-axis error carry folds sub-20 cm slivers into the next step instead of dropping them
     (the SDK rejects axis values between −20 and 20 except 0). Cap: 48 steps.
   - `compileProRoute`: legs → the app's own mission JSON (forward/back + left/right MOVE steps,
     pre-split at the profile's step cap so the parser never shortens and silently loses
     distance; components under 0.3 m dropped as drift noise, with notes), then judged by
     `MissionParser.validate` ITSELF. The parser's verdict reaches the pilot word for word.
   - `LinkMeter`: reads the connected Wi-Fi network's RSSI via WifiManager
     (ACCESS_WIFI_STATE is already in the manifest) and labels it STRONG / GOOD / THIN / EDGE.

2. `data/tello/TelloPilotManager.kt` — `flyRoute(goStepsCm)`: flies the compiled Tello route on
   the same maneuver rail as the signature moves (moveRefusal incl. AXES_CONFIRMED and the clash
   guards, moveStep, moveStillSafe between steps, abortMove), following the hardened pattern
   (rcPaused held during the chain, flags reset in finally). 30 cm/s. Status messages narrate
   progress and say plainly that the position is an estimate.

3. `ui/map/RouteDiscScreen.kt` (new) — the ROUTE DISC screen:
   - MapLibre map (same style + layer idioms as SuperMapScreen): orange disc (fill + edge),
     home pin, waypoint pins, green route line closing back at home. Tap the map to add a
     waypoint; UNDO / CLEAR; SET HOME re-pins home to the current GPS fix.
   - Drone chips: DJI TELLO / LH-X77PRO (defaults to the connected family).
   - Panel: the profile's radius + source + nav note, the leg table (bearing · metres ·
     forward/left), total path, every fence problem in the pilot's words, the compile verdict
     (Tello: step count; X77PRO: the mission plan summary or the parser's rejection reasons),
     and the live LINK meter.
   - RANGE TEST toggle: while on, the screen tracks the weakest RSSI seen — fly out and back and
     that reading is today's measured edge of the link.
   - FLY THIS ROUTE sits behind a confirm dialog that states the conditions (airborne, nose
     NORTH, axes confirmed / mission limits, abort paths). Tello: launches flyRoute. X77PRO:
     hands the accepted plan to MissionExecutor.start, which re-checks everything live.
   - "Point the nose NORTH before takeoff, or the whole route flies rotated" is printed on the
     panel and in the confirm dialog. Neither drone has GPS; nothing on this screen claims a
     measured position.

4. `ui/dashboard/MasterDashboardActivity.kt` — a ROUTES button on the left tool rail (Timeline
   icon) opens the Route Disc in place of the map branch; MAP closes it again. LeftToolRail
   gains an onRouteDisc callback.

5. `data/tello/TelloKnowledge.kt` — a ROUTES topic (disc 80 m, go chain, axes confirmed, nose
   north, estimate warning, agent cannot draw or start routes). The X77PRO's route facts ride in
   RouteDiscProfiles.agentCard.

6. `app/build.gradle.kts` — versionCode 24, versionName "1.4.22-routes".

## Known follow-ups (not in this build, on purpose)

- The app's older labels still say "LH-X70 Pro" (FollowProfile, ActiveDrone base card, the
  DroneFamily enum). Mar's correction stands — the aircraft is the LH-X77PRO (box label) — and
  all NEW code in this build uses LH-X77PRO. Renaming the older labels is a separate sweep so
  this build's diff stays about routes.
- The X77PRO's mission envelope (MissionLimits: 10 m total path) is what is proven today, so
  most drawn routes will be rejected by the parser at first. That is the app's law working as
  designed: the envelope widens from flight proof (and the RANGE TEST's measured link edge),
  not from a bigger number typed into a file.
- The Tello route's truth is its vision positioning: over plain, shiny, dark or moving ground
  it drifts like any Attitude-mode flight. The route screen's estimate language says so.

## First flights (props on, open space, pilot's call)

1. TELLO: AXIS TEST first (v1.4.21) if not yet flown — routes need confirmed axes. Then a small
   square: four waypoints ~5 m out, nose north, watch her fly the box and close at home.
2. LH-X77PRO: draw a short out-and-back (2–3 m legs) so the mission parser accepts it; watch
   the drift on the return leg — that drift is the number that sizes her real routes.
3. RANGE TEST on either drone: link meter live, fly out slowly until the label reads THIN,
   note the distance by the field, come back. That measurement is what the disc becomes.

## Review fixes (Claude review of the Merlin/Muse/ChatGPT build) - still NOT COMPILED, NOT FLOWN
1. COMPILE ERROR: MasterDashboardActivity used Icons.Default.Timeline but never imported it (the file imports icons one by one). Import added.
2. Tello step timing: the compiler allowed 500 cm PER AXIS (up to 707 cm diagonal) at 30 cm/s = 17 to 24 s per `go`, past the 15 s step timeout and the 15 s no-command failsafe window. A timeout sends `stop`, so long legs would have aborted. Now: steps are split by STRAIGHT-LINE length (ROUTE_MAX_STEP_CM = 350), speed 50 cm/s (ROUTE_GO_SPEED_CMS), so a step is at most about 7 s; step timeout 20 s. Step cap raised 48 -> 90 because steps are shorter.
3. Battery: a route is minutes long. 80 m out and back at 30 cm/s was about 9 min against a 13 min battery, and the between-step floor was 50%, so a route started at 55% would have stopped 80 m out at 49%. Now flyRoute refuses to start unless estimated flight time (path / speed + 3 s per step) fits (battery - 25%) x 7 s per %, the screen shows the estimate and blocks FLY when over, and the between-step floor is the 25% reserve (moveStillSafe takes a floor; default stays 50% for the signature moves). Rule of thumb: the full 80 m out-and-back (about 460 s) needs roughly a 90% battery.
4. Axis quantisation 20 -> 25 cm (the SDK says "between -20 and 20"; 20 is on the boundary).
5. The route screen printed every fence problem twice (RouteCheck problems were copied into the Tello compile problems). The compile list now holds only compiler findings.
6. Name sweep (strings and comments only, no identifiers): "LH-X70", "LH-X70 Pro", "LH-X70 PRO" -> "LH-X77PRO" in every .kt file. DroneFamily.LHX70 and the MissionSpec profile label "LH-X / WiFi UAV" are NOT renamed (identifiers / compared labels; a separate sweep).
7. Checked and fine: disc geometry and the nose-north rotation (forward = bearing, left = bearing - 90), the Pro mission JSON against MissionParser's real rules, tile loading over cellular (CrashCatcher puts MapLibre on the internet lane), location listener (same pattern the map screen compiled with).

## Known limits (not fixed here)
- Nose NORTH is assumed. checkRoute already takes a heading; a 4-way NOSE chip (N/E/S/W) on the screen is the cheap next step.
- The drawn route lives in screen state, so BACK or leaving the screen clears it.
- X77PRO: the parser's 10 m total-path limit (counted as forward+sideways metres, not straight lines) rejects most routes by design; the disc is a plan fence, not what the mission envelope allows.
- A Tello route holds its takeoff height (no altitude control) and has no obstacle sensing.

## Map layer (REWORKED, same v1.4.22) - NOT COMPILED, NOT FLOWN
Mar's correction: the existing SuperMap screen already does address search, GPS puck, OSRM turn-by-turn and the route line, so the planner now lives ON that screen. The separate RouteDiscScreen.kt is deleted.
- New ui/map/RoutePlanner.kt: RoutePlanState (home, pins, drone family, status), RoutePlanEffects, RoutePlanPanel, and the disc/pin map layers.
- SuperMapScreen: NAVIGATE / PLAN FLIGHT buttons. In PLAN FLIGHT the same search box moves HOME (pick a result: disc, camera follow, pins clear) instead of setting a destination; GPS fixes feed home when nothing else has; a map tap drops a pin only inside the disc (refused with its distance otherwise; 20 pins max); the road-route line steps aside. NAVIGATE restores the normal map untouched.
- A drone CONNECTING while the map is open switches to that drone's disc (Tello 80 m, LH-X77PRO 50 m) and opens plan mode (not while navigating). Opening the map with a drone already connected does NOT hijack it.
- ROUTES on the dashboard rail opens this map already in PLAN FLIGHT; MAP opens it in NAVIGATE.
- Panel capped at 40% of screen height, HIDE PANEL / SHOW PANEL. FLY THIS ROUTE is unchanged (confirm dialog, flyRoute / MissionExecutor, activity scope so leaving the map does not cancel a flight).
Not added: dragging pins, removing one pin by tapping it, numbered labels.
- The plan (home, pins, drone choice, range-test reading) is kept in RoutePlanStore for the whole app run, so switching to CAMERA and back no longer clears it. It is still cleared if Android kills the app.

## Layout fix after first install (v1.4.22-routes.2) - NOT COMPILED
Screenshots showed the dashboard's top bar, side rail and flight controls drawn OVER the map screen's panels (unreadable).
- MasterDashboardActivity: the map screen now gets the measured height of the top bar and a 120 dp start margin, so its panels sit below the bar and right of the rail.
- On MAP / ROUTES the big flight controls (BottomFlightPanel / ManualControlOverlay) are not drawn; a small LAND + EMERGENCY strip (bottom right, only while a drone is connected) replaces them, using the same actions as the full panel. CAMERA brings the full controls back.
- SuperMapScreen: new topInset / startInset parameters (default 0, so nothing changes elsewhere); the navigation bar at the bottom also clears the rail.
- versionCode 25, versionName 1.4.22-routes.2.
- Second pass (same build): the search card is foldable (HIDE SEARCH / SEARCH, top right) and starts folded when the map opens in PLAN FLIGHT; a one-to-three-line status strip stays visible when it is folded, and it folds itself after a flight-plan address pick. BACK / NAVIGATE / PLAN FLIGHT are compact. The plan panel starts closed (PANEL button: pin tools, readout, FLY THIS ROUTE) and is capped at 35% of the screen. TELLO 80 / X77PRO 50 / PANEL are one equal-width row.
