import Foundation

enum FlightAction: String { case takeoff, rtl, land, hover, arm, emergency }
enum WordResult { case action(FlightAction), pulse(lr: Int, fb: Int, ud: Int, yaw: Int, milliseconds: Int), follow, refused(String) }

struct WordParser {
    private let negation = try! NSRegularExpression(pattern: #"\b(don't|dont|do not|never|cannot|can't|cant|unable|won't|not|no)\b"#)
    func parseUserCommand(_ text: String) -> FlightAction? {
        let t = text.lowercased(); guard negation.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)) == nil else { return nil }
        if t.range(of: #"\b(emergency stop|kill (the )?(motors|props|propellers|engines)|cut (the )?(motors|power|props))\b|^\W*emergency\W*$"#, options: .regularExpression) != nil { return .emergency }
        if t.range(of: #"\b(take ?off|launch|lift ?off|get airborne|fly up)\b"#, options: .regularExpression) != nil { return .takeoff }
        if t.range(of: #"\b(rtl|return to (launch|home)|come (back|home)|go home)\b"#, options: .regularExpression) != nil { return .rtl }
        if t.range(of: #"\b(land|touch ?down)\b"#, options: .regularExpression) != nil { return .land }
        if t.range(of: #"\b(arm|unlock)( (the )?(drone|motors|props|propellers))?\b"#, options: .regularExpression) != nil { return .arm }
        return nil
    }
    func hear(_ text: String) -> WordResult {
        let t = text.lowercased(); if let action = parseUserCommand(t) { return .action(action) }
        if t.contains("follow me") || t.contains("start following") || t.contains("track me") { return .follow }
        if t.contains("forward") { return .pulse(lr: 0, fb: 30, ud: 0, yaw: 0, milliseconds: 1500) }
        if t.contains("back") { return .pulse(lr: 0, fb: -30, ud: 0, yaw: 0, milliseconds: 1500) }
        if t.contains("left") { return .pulse(lr: -30, fb: 0, ud: 0, yaw: 0, milliseconds: 1500) }
        if t.contains("right") { return .pulse(lr: 30, fb: 0, ud: 0, yaw: 0, milliseconds: 1500) }
        if t.contains("up") || t.contains("climb") { return .pulse(lr: 0, fb: 0, ud: 30, yaw: 0, milliseconds: 1500) }
        if t.contains("down") || t.contains("descend") { return .pulse(lr: 0, fb: 0, ud: -30, yaw: 0, milliseconds: 1500) }
        if t.contains("turn") || t.contains("spin") || t.contains("rotate") { return .pulse(lr: 0, fb: 0, ud: 0, yaw: 40, milliseconds: 1200) }
        if t.contains("hover") || t.contains("hold") || t.contains("stop") || t.contains("stay") { return .action(.hover) }
        return .refused("I heard you, but I only fly plain words: take off, land, hover, forward, back, left, right, up, down, turn, calibrate, emergency")
    }
}
