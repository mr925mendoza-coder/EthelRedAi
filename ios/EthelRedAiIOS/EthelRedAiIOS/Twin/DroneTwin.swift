import Foundation
import Combine

struct TwinState: Sendable { var active = false; var lat = 0.0; var lon = 0.0; var sigmaM = 0.0; var headingDeg = 0.0; var visionCorrections = 0; var visionLive = false; var windSpeedMps = 0.0; var windFromDeg = 0.0; var windSamples = 0; var distFromStartM = 0.0; var breach = false; var note = "Pin: it starts at takeoff, from your phone's GPS." }

@MainActor
final class DroneTwin: ObservableObject {
    @Published private(set) var state = TwinState()
    private var engine = DeadReckoner(); private var wind = WindEstimator(); private var lastTickMs: Int64 = 0; private var lastAirborne = false; private var stick = (lr: 0, fb: 0, ud: 0, yaw: 0); private var stickAt: Int64 = 0; private var heading = 0.0
    private(set) var gps: (lat: Double, lon: Double, accuracy: Double, at: Int64)?
    var maxSigmaM = 8.0
    func noteGPS(lat: Double, lon: Double, accuracyM: Double) { gps = (lat, lon, max(accuracyM, 1), Int64(Date().timeIntervalSince1970 * 1000)) }
    func noteSticks(lr: Int, fb: Int, ud: Int, yaw: Int, held: Bool) { stick = (lr, fb, ud, yaw); stickAt = Int64(Date().timeIntervalSince1970 * 1000) }
    func restart() -> String { guard let gps else { state.note = "Pin: no GPS fix yet. Open MAP and wait for a fix."; return "I have no GPS fix yet. Open the map and let it find you." }; engine.reset(); engine.start(lat: gps.lat, lon: gps.lon, gpsAccuracyM: gps.accuracy); heading = 0; publish(note: "Pin started at your GPS (±\(Int(gps.accuracy)) m), drone nose assumed NORTH."); return "Pin restarted at your GPS, give or take \(Int(gps.accuracy)) metres. Drone nose should point north." }
    func tick(airborne: Bool, telloForwardMps: Double = 0, telloRightMps: Double = 0, telloYawDeg: Double? = nil, nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)) {
        let dt = lastTickMs == 0 ? 0 : Double(nowMs - lastTickMs) / 1000; lastTickMs = nowMs
        if !engine.started && airborne && !lastAirborne { if gps != nil { _ = restart() } else { state.note = "Pin: no GPS fix at takeoff, so no pin this flight." } }
        if engine.started && dt > 0 { if let yaw = telloYawDeg { heading = yaw; engine.stepBody(dtS: min(dt, 1), forwardMps: telloForwardMps, rightMps: telloRightMps, headingDeg: heading) } else { let age = nowMs - stickAt; let s: (lr: Int, fb: Int, ud: Int, yaw: Int) = age > 600 ? (lr: 0, fb: 0, ud: 0, yaw: 0) : stick; let h = heading * .pi / 180; let fb = Double(s.fb) / 100 * 1.0; let lr = Double(s.lr) / 100 * 1.0; heading = DeadReckoner.normDeg(heading + Double(s.yaw) / 100 * 90 * min(dt, 1)); engine.stepBody(dtS: min(dt, 1), forwardMps: fb * cos(h) - lr * sin(h), rightMps: fb * sin(h) + lr * cos(h), headingDeg: heading) } }
        lastAirborne = airborne; publish(note: nil)
    }
    func correctBearing(_ observation: TwinObservation) { guard let gps else { return }; let before = (engine.lat, engine.lon); engine.correctBearing(anchorLat: gps.lat, anchorLon: gps.lon, bearingDeg: observation.bearingDeg, bearingSigmaDeg: observation.bearingSigmaDeg); if let range = observation.rangeM, let sigma = observation.rangeSigmaM { engine.correctRange(anchorLat: gps.lat, anchorLon: gps.lon, rangeM: range, rangeSigmaM: sigma) }; let moved = DeadReckoner.vectorM(aLat: before.0, aLon: before.1, bLat: engine.lat, bLon: engine.lon); wind.noteCorrection(north: moved.north, east: moved.east, seconds: 1, nowMs: Int64(Date().timeIntervalSince1970 * 1000)); publish(note: "Shadow: vision correction landed.") }
    private func publish(note: String?) { state = TwinState(active: engine.started, lat: engine.lat, lon: engine.lon, sigmaM: engine.sigmaM, headingDeg: heading, visionCorrections: state.visionCorrections + (note?.contains("correction") == true ? 1 : 0), visionLive: note?.contains("correction") == true, windSpeedMps: wind.speedMps, windFromDeg: wind.fromDeg, windSamples: wind.samples, distFromStartM: engine.distanceFromStartM, breach: engine.distanceFromStartM + engine.sigmaM > 100, note: note ?? state.note) }
}
