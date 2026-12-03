import Foundation
import AVFoundation
import UIKit
import Combine

enum LookEye { case drone, phone, screen }
@MainActor
final class LookerFrameSource: ObservableObject {
    static let maxSide = 512; static let maxCalls = 60
    @Published private(set) var latestDroneFrame: UIImage?; @Published private(set) var latestPhoneFrame: UIImage?; @Published private(set) var callsUsed = 0
    func setDroneFrame(_ image: UIImage) { latestDroneFrame = image }
    func setPhoneFrame(_ image: UIImage) { latestPhoneFrame = image }
    func resetBudget() { callsUsed = 0 }
    func lookEye(for words: String) -> LookEye { let t = words.lowercased(); if t.range(of: #"\b(phone camera|my camera|around me|through the phone)\b"#, options: .regularExpression) != nil { return .phone }; return .drone }
    func wantsVision(_ words: String) -> Bool { words.range(of: #"\b(what do you see|what can you see|look at|describe the view|see anything|what am i looking at)\b"#, options: .regularExpression) != nil }
    func takeOne(_ eye: LookEye) -> UIImage? { guard callsUsed < Self.maxCalls else { return nil }; callsUsed += 1; return eye == .phone ? latestPhoneFrame : latestDroneFrame }
}
