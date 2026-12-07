package com.aztlan.antigravity.data.tello

/**
 * v1.4.18: the Tello knowledge pack for the AI agent. Facts come from the Ryze "Tello User Manual v1.4" (2018.09)
 * and the Tello SDK guides (1.3 / 2.0 / 3.0), plus what THIS app really does. Nothing here is invented: when the manual does not say
 * something (for example the unit of the speed readings) the pack leaves it out.
 *
 * Two tiers, so the prompt stays small:
 *  - [CARD] is sent with every command while a Tello is connected.
 *  - [lookup] adds the detailed topic only when the pilot's words match it (LED colors, flip space, Wi-Fi reset ...).
 */
object TelloKnowledge {

    const val CARD: String =
        "DRONE: DJI Tello (TLW004), 87 g, about 13 min of flight. The app reads its battery %, height, flight time and " +
            "temperature, so you may quote those. It never reports its position or distance. " +
            "Limits: height 30 m, distance 100 m. " +
            "Positioning (camera plus infrared under the nose) only works from 0.3 m to 30 m and best under 6 m. Over plain " +
            "one-color, shiny, wet, dark, moving or repeating-pattern ground, in dim light, or when flying fast below 0.5 m, " +
            "it falls back to Attitude mode: it cannot hold position and drifts in any breeze, so the pilot should land " +
            "as soon as possible (the nose light blinks yellow slowly). " +
            "Speed: SLOW is the default (about 10.8 km/h max); FAST is about 28.8 km/h and needs the pilot's confirmation. " +
            "Flips and 360 turns need at least 50% battery and a free area; the app refuses them otherwise. " +
            "The app refuses takeoff under 30% battery and lands by itself at 10% or less. " +
            "Take off and land only on flat ground, never from the palm, and never over water, grass or sand. " +
            "There is no return-to-home: return means land. If the app stops sending commands the Tello lands itself after about 15 seconds. " +
            "The app has: takeoff, land, hover, SLOW/FAST, 4-direction flips, 360 turn, photo from the live view, video recording of the live stream (MP4, no sound), Mode 1 / Mode 2 sticks, " +
            "and three signature moves of its own - Up & Away, Circle and Bounce - rebuilt from SDK go / curve commands (they are not DJI commands). The pilot starts them from the MOVES chips; " +
            "they need at least 50% battery, confirmed axes (the AXIS TEST flown and AXES_CONFIRMED set) and the free space in the SPECIAL MOVES detail. Do not start them yourself, and do not promise them before the axes are confirmed. " +
            "It does NOT have: palm landing, Throw & Go, 8D flips, IMU calibration. " +
            "Do not offer those; say they are in the official Tello app."

    private class Topic(val keys: List<String>, val text: String)

    private val topics: List<Topic> = listOf(
        Topic(
            listOf("led", "light", "blink", "indicator", "color", "colour"),
            "NOSE LIGHT: alternating red/green/yellow = starting self-test. Green blinking twice = positioning active (normal). " +
                "Yellow slow = Attitude mode, positioning unavailable. Yellow fast = control signal lost. Red slow = low battery. " +
                "Red fast = critically low battery. Red solid = critical error. Blue solid = charged, blue slow = charging, blue fast = charging error."
        ),
        Topic(
            listOf("attitude", "atti", "drift", "position", "positioning", "vision", "hover", "floor", "ground", "surface", "carpet", "tile"),
            "POSITIONING: the downward camera and infrared module hold position from 0.3 to 30 m, best 0.3 to 6 m. It is lost over " +
                "single-color, mirror-like, water, transparent, moving, untextured or identical-tile surfaces, under about 10 lux or over " +
                "100000 lux, toward the sun, over small fine objects like branches or wires, and when flying faster than 18 km/h at 1 m or lower. " +
                "Then the Tello switches to Attitude mode: land at once. If positioning fails for 3 s above 6 m the Tello starts landing itself. " +
                "Do not take off if the official app says the ground is too dark (under about 100 lux). Keep the sensors clean."
        ),
        Topic(
            listOf("battery", "charge", "charging", "mah", "flight time", "airline", "plane", "low power"),
            "BATTERY: 3.8 V, 1100 mAh LiPo, about 13 min flight in no wind. Charge with the Tello switched off through its Micro-USB port " +
                "(5 V, 1.5 A or more), about 1 h 30 min. Charge between 5 and 45 C, never right after a flight. For an airline flight discharge " +
                "it to 30% or less. Firmware updates need 50% battery. Flips, 360 and the official intelligent modes need 50%."
        ),
        Topic(
            listOf("flip", "360", "bounce", "throw", "circle", "away", "intelligent", "ez shot", "ezshot", "8d", "trick"),
            "SPECIAL MOVES (manual): need 50% battery and working positioning (green double blink). Flips need 2 m free all around and 3 m above, " +
                "and 1 m between you and the drone. 360 needs 0.5 m around. Circle needs 3 m radius, Up & Away needs 6 m behind and 1 m above. " +
                "Bounce flies up and down 0.5 to 1.2 m over flat ground. Throw & Go launches by a gentle throw (under 2 m/s, under 20 degrees, no flipping). " +
                "THIS APP does 4-direction flips and a plain 360 turn from the manual controller, plus its own rebuilds of three intelligent moves from SDK go / curve: " +
                "Up & Away (one go: back 3 m, up 1.5 m; needs 4 m clear behind and 3 m above), Circle (four curve arcs around the point 2.5 m ahead of the nose; needs 5.5 m clear ahead of the start and 3 m to each side; " +
                "the nose does not track the centre in this version) and Bounce (three hops of 80 cm in place; needs 1 m around and 2.5 m above). The app's moves need at least 50% battery and confirmed axes and are started by the pilot's MOVES chips only. " +
                "Palm landing, Throw & Go and 8D flips remain official-app only."
        ),
        Topic(
            listOf("route", "routes", "disc", "route disc", "map route", "radius", "range test"),
            "ROUTE DISC (Tello): the pilot draws a route on the ROUTE DISC screen inside an 80 m signal disc centred on the phone " +
                "(the manual's max distance is 100 m; planning keeps a margin). The route flies as a chain of SDK go moves and needs the axes " +
                "confirmed, at least 50% battery and the nose pointing north at takeoff, or the whole route flies rotated. The drone has no GPS: " +
                "any position shown during the flight is an estimate from the plan, never a measurement. You cannot draw, start or stop a route."
        ),
        Topic(
            listOf("wifi", "wi-fi", "password", "ssid", "reset", "connect", "network", "hotspot"),
            "WI-FI: the Tello makes its own 2.4 GHz network TELLO-XXXXXX with no password by default. Hold the power button 5 s to reset the name and password; it restarts. " +
                "The phone must join that network, so it has no internet while connected. Turn off other wireless gear while flying; routers, " +
                "Bluetooth, power lines and base stations can disturb the link."
        ),
        Topic(
            listOf("speed", "fast", "slow", "mode 1", "mode 2", "stick", "joystick", "fly manually", "controls", "gamepad", "controller"),
            "SPEED AND STICKS: SLOW (default) tilts up to 9 degrees, max 10.8 km/h. FAST tilts up to 25 degrees, max 28.8 km/h. Mode 2 (default): left stick " +
                "up/down = altitude, left/right = turn; right stick = forward/back and left/right. Mode 1: left stick = forward/back and turn; right stick = altitude " +
                "and left/right. Centered sticks = hover. Push gently. The official app supports the Gamesir T1D gamepad."
        ),
        Topic(
            listOf("weather", "wind", "rain", "outdoor", "indoor", "outside", "inside", "temperature", "hot", "cold", "environment", "where", "altitude"),
            "WHERE TO FLY: indoors or outdoors with no wind. Never in rain, snow, fog, wind, smog or storms. Keep 10 m from people, animals, buildings, trees and water. " +
                "Operating temperature 0 to 40 C. Do not fly where the ground level changes abruptly (building to outside). Be careful above 1000 m altitude. " +
                "Height limit 30 m, distance limit 100 m."
        ),
        Topic(
            listOf("propeller", "prop", "guard", "motor", "blade"),
            "PROPELLERS: model 3044P, two kinds that spin opposite ways. Marked props go on the marked arms, unmarked on the unmarked ones. Use only the " +
                "original ones and never mix, and remove them only with the removal tool. Do not fly with chipped, aged or loose props. Propeller guards clip " +
                "onto the legs under the motors and cut the harm of bumps."
        ),
        Topic(
            listOf("failsafe", "fail safe", "lost signal", "signal lost", "connection lost", "disconnect"),
            "FAILSAFE: the official Tello app lands the aircraft if the signal is weak or lost for 50 s or the app crashes. In SDK mode (this app) the Tello lands by itself after about 15 s " +
                "without any command, and this app sends a stick packet every 50 ms to keep the link alive; if telemetry goes stale it zeroes the sticks. " +
                "Leaving the screen or tapping DISCONNECT while airborne sends LAND (not emergency)."
        ),
        Topic(
            listOf("camera", "photo", "picture", "video", "record", "resolution", "stabiliz", "stabilis"),
            "CAMERA: 5 megapixel photos (2592x1936), 720p 30 fps video (MP4) with electronic image stabilization. In THIS app the live view runs and a photo is a still " +
                "taken from that view (saved to Pictures/ETHELREDAI); the pilot can also record the live stream to an MP4 (no sound) with the REC button or by saying so; the official Tello app records with its own settings."
        ),
        Topic(
            listOf("firmware", "update", "version"),
            "FIRMWARE: the official Tello app tells you when an update exists. It needs internet on the phone, a battery of at least 50%, and takes about 5 minutes."
        ),
        Topic(
            listOf("takeoff", "take off", "landing", "palm", "launch"),
            "TAKEOFF AND LANDING: take off only from flat ground, never from the palm. Land only on flat ground, not over water, grass or sand. Palm landing and " +
                "Throw & Go exist in the official Tello app, not in this one. Place the aircraft with the battery side toward you before the first test flight."
        )
    )

    /** Detail paragraphs for what the pilot just asked, or null. At most three, so the prompt stays small. */
    fun lookup(question: String): String? {
        val q = question.lowercase()
        val hits = topics.filter { t -> t.keys.any { q.contains(it) } }.take(3)
        if (hits.isEmpty()) return null
        return hits.joinToString(" ") { it.text }
    }
}
