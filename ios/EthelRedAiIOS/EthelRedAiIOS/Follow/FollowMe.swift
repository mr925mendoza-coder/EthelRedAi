import Foundation
import Vision
import CoreImage
import Combine

enum FollowPhase: String { case idle = "IDLE", pick = "PICK", tracking = "TRACKING", searching = "SEARCHING", sweep = "SWEEP" }
struct FollowState { var phase = FollowPhase.idle; var message = ""; var cx: Float = 0; var cy: Float = 0; var w: Float = 0; var h: Float = 0; var score: Float = 0 }
struct FollowProfile { let maxYaw: Float; let maxFwd: Float; let maxBack: Float; let yawGain: Float; let yawDeadband: Float; let startBattery: Int; let stopBattery: Int }

@MainActor
final class FollowMe: ObservableObject {
    static let telloProfile = FollowProfile(maxYaw: 28, maxFwd: 20, maxBack: 10, yawGain: 80, yawDeadband: 0.06, startBattery: 30, stopBattery: 20)
    @Published private(set) var state = FollowState(); @Published private(set) var lastEnd = ""; @Published var distanceHold = true
    private(set) var targetRatio: Float?; private var profile = telloProfile; private var startedAt = Date(); private var lostAt: Date?
    func begin(connected: Bool, airborne: Bool, battery: Int?) -> String { guard connected else { return "Follow Me: no drone is connected." }; guard airborne else { return "Follow Me: take off first, then tap FOLLOW." }; if let battery, battery < profile.startBattery { return "Follow Me: battery is \(battery)%, too low." }; startedAt = Date(); lostAt = nil; state = FollowState(phase: .pick, message: "Vision is live: tap the person on the camera picture."); return "FOLLOW ME armed. Tap the person on the live camera picture. It follows by local video only." }
    func lock(nx: Float, ny: Float, frameW: Float, frameH: Float) { guard state.phase == .pick else { return }; state = FollowState(phase: .tracking, message: "Following by local video.", cx: nx, cy: ny, w: 0.16, h: 0.26, score: 1) }
    func stop(_ reason: String = "stopped") -> String { state = FollowState(phase: .idle, message: reason); lastEnd = reason; lostAt = nil; return "Follow Me OFF (\(reason)). The drone hovers." }
    func steering(frameW: Float, frameH: Float) -> (fb: Int, yaw: Int)? { guard state.phase == .tracking else { return nil }; guard Date().timeIntervalSince(startedAt) < 300 else { _ = stop("the 5 minute limit"); return nil }; let err = state.cx - 0.5; let yaw = abs(err) < profile.yawDeadband ? 0 : Int(max(-profile.maxYaw, min(profile.maxYaw, err * profile.yawGain))); return (0, yaw) }
    func noteLost() { if lostAt == nil { lostAt = Date(); state.phase = .searching; state.message = "Lost sight of you. Hovering and looking." }; if Date().timeIntervalSince(lostAt!) > 4 { _ = stop("I lost you for 4 seconds") } }
    func handleCommand(_ text: String, connected: Bool, airborne: Bool, battery: Int?) -> String? { let t = text.lowercased(); if t.range(of: #"\b(stop|cancel|end|quit)\b.{0,15}\b(follow|following|tracking)\b|\bunfollow\b"#, options: .regularExpression) != nil { return stop("pilot said stop following") }; if t.contains("follow distance on") { distanceHold = true; return "Follow distance ON (experimental)." }; if t.contains("follow distance off") { distanceHold = false; return "Follow distance OFF: turning only." }; if t.range(of: #"\b(follow me|start following|track me)\b"#, options: .regularExpression) != nil { return begin(connected: connected, airborne: airborne, battery: battery) }; return nil }
}
