# EthelRedAi v50 — Update Sheet

**The version with a home.** v50 is the v47 line re-versioned at the owner's
order (the new version is v50) and sealed together with the completed base:
the night the fleet's house on Google Cloud went from an empty address to
occupied — native runtime installed, the resident teacher awake, Miril's
original weights in the vault, and a room for every fleet member.

## What v50 is

- **App code: identical to v47, except the version identity.** The only
  source change in the whole tree is `app/build.gradle.kts`:
  applicationId `com.aztlan.ethelredai.v50`, versionCode **64**,
  versionName `1.4.26-v50.0.1.0`. Every v47 capability stands exactly as
  the V47-UPDATE-SHEET describes (the name set right, the council, the
  five ears, the big sandbox, the flipped wrapper, the untouched
  ELM/EGM/MLM selector).
- **The complete handoff rides inside this zip** at the package root:
  `EthelRedAi-COMPLETE-HANDOFF.txt`, updated the same night with the full
  base build-out (its section 6), the rooms and the armory law (section
  10I), and the native-only / provenance laws of the base (laws 12–13).
  It is the builder's single governing document for this package.

## The base (built 2026-12-06 night — context the builder needs)

- **ai-corp-arm-1** (Google Cloud, t2a-standard-4 ARM, us-central1-f,
  34.61.15.65) is occupied: LiteRT-LM 0.20.1 native runtime installed and
  proven; the resident teacher — official Gemma 4 E4B `.litertlm`
  (3,659,530,240 B, SHA-256 0b2a8980ce155fd9…) — downloaded, verified, and
  **wake-tested in role** on the box.
- **Miril's original weights** (MirilAI/Miril-DroneVLM-2B-2, not gated;
  3 safetensors shards, 10,208,851,838 B) are staged at
  `~/fleet/models-in/miril-original`. Her native conversion is the next
  bench job — conversion changes the container, never the mind.
- **Rooms stand** under `~/fleet/`: miril, tepeu (her own two brains,
  hash-proven bit-identical to the phones'), aicorp (the armory
  manifest — the base's one source of truth), adarle (framed, waiting
  for her own artifact), resident, bench, models-in/out, logs.
- **Base laws:** native formats only (.litertlm / .task — no llama, no
  GGUF on the base); artifacts fleet-made or first-party Google only,
  each listed in the armory with its hash.

## Bench

Full main tree compiled on the project bench (real Kotlin 2.4.0 against
the real dependency artifacts; the org.json A/B proof — stock android.jar
fails at ClayProfile.java:241, filtered jar clean — run as always).
**TESTS: 520 JVM tests passing** (v47's 520 carried; the version
bump changed no test).

## What the builder owes (unchanged discipline)

Zero-source-edit JDK 21 build of the shipped tree, or the verbatim error.
Gradle unit-test count against the bench's 520. The v47 device
checks still stand (Settings opens; Gemini key saves and EGM answers in
the same session; a plain ELM command dispatches with no token error;
one-ear mic path; node OFF until enabled; COUNCIL shows five ears with
MIRIL/RESIDENT honestly unavailable; Drive backup lands in the
"EthelRedAi" folder; a node command files a sandbox entry; label reads
EthelRedAi) — now under the v50 identity: the app installs beside v47 as
`com.aztlan.ethelredai.v50`, versionCode 64.

## Acceptance (unchanged)

v39 remains the flying build and v44 the crashed build (do not fly)
until the owner accepts a later line. v50 supersedes v47 as the forward.
