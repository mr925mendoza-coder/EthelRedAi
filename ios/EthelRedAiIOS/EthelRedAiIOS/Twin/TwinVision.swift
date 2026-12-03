import Foundation

struct TwinObservation { let bearingDeg: Double; let bearingSigmaDeg: Double; let rangeM: Double?; let rangeSigmaM: Double? }

enum TwinVision {
    static let defaultHFovDeg = 67.0
    static let defaultAspectHW = 0.75
    static let minRangeSizeRatio: Float = 0.01
    static func defaultDroneSizeM(_ family: String) -> Double { family == "TELLO" ? 0.08 : 0.12 }
    static func observe(phoneHeadingDeg: Double, headingAccuracy: Int, errX: Float, sizeRatio: Float, droneSizeM: Double, hFovDeg: Double = defaultHFovDeg, aspectHW: Double = defaultAspectHW, sizeScale: Double = 1) -> TwinObservation? {
        let sigma: Double
        switch headingAccuracy { case 3: sigma = 5; case 2: sigma = 8; case 1: sigma = 12; default: return nil }
        let half = hFovDeg * .pi / 360; let offset = atan(Double(errX) * tan(half)) * 180 / .pi; let bearing = DeadReckoner.normDeg(phoneHeadingDeg + offset); let bearingSigma = sigma + hFovDeg * 0.03
        var range: Double?; var rangeSigma: Double?
        if sizeRatio >= minRangeSizeRatio { let vfov = 2 * atan(tan(half) * aspectHW); let r = (droneSizeM * sizeScale) / (2 * tan(Double(sizeRatio) * vfov / 2)); if (0.5...40).contains(r) { range = r; rangeSigma = 0.4 * r } }
        return TwinObservation(bearingDeg: bearing, bearingSigmaDeg: bearingSigma, rangeM: range, rangeSigmaM: rangeSigma)
    }
    static func solveSizeScale(knownRangeM: Double, sizeRatio: Float, droneSizeM: Double, hFovDeg: Double = defaultHFovDeg, aspectHW: Double = defaultAspectHW) -> Double? {
        guard sizeRatio >= minRangeSizeRatio, knownRangeM > 0, droneSizeM > 0 else { return nil }; let half = hFovDeg * .pi / 360; let vfov = 2 * atan(tan(half) * aspectHW); return (2 * knownRangeM * tan(Double(sizeRatio) * vfov / 2)) / droneSizeM
    }
}

struct WindEstimator {
    private(set) var northMps = 0.0; private(set) var eastMps = 0.0; private(set) var samples = 0; private(set) var updatedAtMs: Int64 = 0
    mutating func noteCorrection(north: Double, east: Double, seconds: Double, nowMs: Int64) { guard seconds >= 1 else { return }; let wn = max(-15, min(15, north / seconds)); let we = max(-15, min(15, east / seconds)); let a = samples == 0 ? 1 : 0.35; northMps += a * (wn - northMps); eastMps += a * (we - eastMps); samples += 1; updatedAtMs = nowMs }
    mutating func reset() { northMps = 0; eastMps = 0; samples = 0; updatedAtMs = 0 }
    var speedMps: Double { hypot(northMps, eastMps) }
    var fromDeg: Double { speedMps < 0.1 ? 0 : DeadReckoner.normDeg(atan2(-eastMps, -northMps) * 180 / .pi) }
    func isFresh(_ nowMs: Int64) -> Bool { samples > 0 && nowMs - updatedAtMs <= 90_000 }
}
