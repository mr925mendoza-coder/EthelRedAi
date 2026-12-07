# ETHELREDAI Fleet — standalone source starter

This is a separate app fork based on the supplied ETHELREDAI v1.4.26 source. The original app/archive is untouched.

- App label: ETHELREDAI Fleet
- Application ID: `com.aztlan.ethelredai.fleet`
- Project root: `ETHELREDAI_Fleet`
- Existing source/features carried forward: original v1.4.26 source tree
- Fleet design/engineering handoff: `FLEET_HANDOFF.md`

**Not yet implemented:** four live pilot nodes, Fleet UI, manual handoff state machine, full Bluetooth controller mappings, and multi-USB-Wi-Fi radio support. Multi-radio feasibility depends on Android/kernel/chipset/interface testing. See the handoff document for staged validation.

Build using Android Studio with Android SDK 34 and Java 17. Add local API keys via `local.properties` using the template; do not commit secrets.
