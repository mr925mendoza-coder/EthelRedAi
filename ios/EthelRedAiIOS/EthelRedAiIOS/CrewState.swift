import Foundation
import Combine

struct ShadowState: Sendable {
    var latitude = 0.0
    var longitude = 0.0
    var horizontalUncertaintyMeters = 0.0
    var windMetersPerSecond = 0.0
    var linkHealthy = false
    var batteryPercent: Int? = nil
}

enum LightMode: String, CaseIterable, Sendable { case idle = "IDLE", hold = "HOLD", returning = "RETURN" }
enum MapLayer: String, CaseIterable, Sendable { case vector = "VECTOR", topo = "TOPO", satellite = "SAT", threeD = "3D" }

@MainActor
final class CrewState: ObservableObject {
    @Published private(set) var shadow = ShadowState()
    @Published var lightMode: LightMode = .idle
    @Published var selectedLayer: MapLayer = .vector
    @Published var lighting = 0.35
    @Published var commandStatus = "Local crew ready"
    @Published var apiKeyConfigured = false
    @Published var cameraSenseEnabled = false
    @Published var screenSenseEnabled = false
    @Published var continuousVoiceEnabled = false
    @Published var overlapMarginMeters = 0.0

    func updateShadow(_ state: ShadowState) { shadow = state; recalculateBubbleMargin() }
    func recalculateBubbleMargin() {
        let phoneRadius = max(5.0, shadow.horizontalUncertaintyMeters)
        let droneRadius = max(5.0, shadow.horizontalUncertaintyMeters + 2.0)
        overlapMarginMeters = phoneRadius + droneRadius
    }

    func executeLocalCommand(_ raw: String) {
        let words = raw.lowercased()
        if words.contains("emergency") { commandStatus = "Light: emergency command accepted" }
        else if words.contains("takeoff") { commandStatus = "Light: takeoff requires pilot-armed link" }
        else if words.contains("land") { commandStatus = "Light: landing" }
        else if words.contains("return") || words.contains("rtl") { lightMode = .returning; commandStatus = "Light: return requested" }
        else if words.contains("hover") || words.contains("hold") { lightMode = .hold; commandStatus = "Light: hold requested" }
        else if words.contains("look") || words.contains("show me") { commandStatus = "Looker: one named eye requested" }
        else { commandStatus = "Talker: I did not understand that local flight command" }
    }
}
