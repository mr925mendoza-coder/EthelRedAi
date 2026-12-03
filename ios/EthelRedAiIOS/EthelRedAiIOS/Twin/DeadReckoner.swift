import Foundation

struct DeadReckoner {
    private(set) var started = false
    private(set) var lat = 0.0
    private(set) var lon = 0.0
    private(set) var sigmaM = 0.0
    private(set) var travelledM = 0.0
    private(set) var startLat = 0.0
    private(set) var startLon = 0.0

    static let mPerDegLat = 111_320.0
    static let baseDriftMps = 0.05
    static let driftFraction = 0.12
    static let unknownMotionMps = 1.0
    static let maxStepS = 1.0
    static let minSigmaM = 0.5

    mutating func reset() { started = false; sigmaM = 0; travelledM = 0 }
    mutating func start(lat: Double, lon: Double, gpsAccuracyM: Double) { self.lat = lat; self.lon = lon; startLat = lat; startLon = lon; sigmaM = max(gpsAccuracyM, 2) + 1; travelledM = 0; started = true }
    mutating func stepBody(dtS: Double, forwardMps: Double, rightMps: Double, headingDeg: Double, driftFraction: Double = DeadReckoner.driftFraction) {
        let h = headingDeg * .pi / 180
        stepWorld(dtS: dtS, northMps: forwardMps * cos(h) - rightMps * sin(h), eastMps: forwardMps * sin(h) + rightMps * cos(h), driftFraction: driftFraction)
    }
    mutating func stepWorld(dtS: Double, northMps: Double, eastMps: Double, driftFraction: Double = DeadReckoner.driftFraction) {
        guard started, dtS > 0 else { return }
        if dtS > Self.maxStepS { noteUnknownGap(dtS); return }
        let n = northMps * dtS; let e = eastMps * dtS
        let p = Self.offset(lat: lat, lon: lon, northM: n, eastM: e); lat = p.lat; lon = p.lon
        let d = hypot(n, e); travelledM += d; sigmaM += dtS * Self.baseDriftMps + d * driftFraction
    }
    mutating func noteUnknownGap(_ dtS: Double) { if started && dtS > 0 { sigmaM += dtS * Self.unknownMotionMps } }
    mutating func correctPosition(measLat: Double, measLon: Double, measSigmaM: Double) {
        guard started else { return }; let ms = max(measSigmaM, Self.minSigmaM); let k = (sigmaM * sigmaM) / (sigmaM * sigmaM + ms * ms)
        lat += k * (measLat - lat); lon += k * (measLon - lon); sigmaM = max(sqrt((1 - k) * sigmaM * sigmaM), Self.minSigmaM)
    }
    mutating func correctRange(anchorLat: Double, anchorLon: Double, rangeM: Double, rangeSigmaM: Double) {
        guard started else { return }; let v = Self.vectorM(aLat: anchorLat, aLon: anchorLon, bLat: lat, bLon: lon); let r = hypot(v.north, v.east); guard r >= 0.5 else { return }
        let rs = max(rangeSigmaM, Self.minSigmaM); let k = (sigmaM * sigmaM) / (sigmaM * sigmaM + rs * rs); let scale = (r + k * (rangeM - r)) / r
        let p = Self.offset(lat: anchorLat, lon: anchorLon, northM: v.north * scale, eastM: v.east * scale); lat = p.lat; lon = p.lon; sigmaM = max(sigmaM * sqrt(1 - 0.5 * k), Self.minSigmaM)
    }
    mutating func correctBearing(anchorLat: Double, anchorLon: Double, bearingDeg: Double, bearingSigmaDeg: Double) {
        guard started else { return }; let v = Self.vectorM(aLat: anchorLat, aLon: anchorLon, bLat: lat, bLon: lon); let r = hypot(v.north, v.east); let b = bearingDeg * .pi / 180; let un = cos(b); let ue = sin(b)
        let along = v.north * un + v.east * ue; let perpN = v.north - along * un; let perpE = v.east - along * ue; let ms = max(max(r, 1) * tan(max(bearingSigmaDeg, 0.5) * .pi / 180), Self.minSigmaM); let k = (sigmaM * sigmaM) / (sigmaM * sigmaM + ms * ms)
        let p = Self.offset(lat: lat, lon: lon, northM: -k * perpN, eastM: -k * perpE); lat = p.lat; lon = p.lon; sigmaM = max(sigmaM * sqrt(1 - 0.5 * k), Self.minSigmaM)
    }
    var distanceFromStartM: Double { Self.distanceM(aLat: startLat, aLon: startLon, bLat: lat, bLon: lon) }

    static func normDeg(_ d: Double) -> Double { let m = d.truncatingRemainder(dividingBy: 360); return m < 0 ? m + 360 : m }
    static func offset(lat: Double, lon: Double, northM: Double, eastM: Double) -> (lat: Double, lon: Double) { (lat + northM / mPerDegLat, lon + eastM / (mPerDegLat * max(cos(lat * .pi / 180), 0.01))) }
    static func vectorM(aLat: Double, aLon: Double, bLat: Double, bLon: Double) -> (north: Double, east: Double) { ((bLat - aLat) * mPerDegLat, (bLon - aLon) * mPerDegLat * cos(((aLat + bLat) / 2) * .pi / 180)) }
    static func distanceM(aLat: Double, aLon: Double, bLat: Double, bLon: Double) -> Double { let v = vectorM(aLat: aLat, aLon: aLon, bLat: bLat, bLon: bLon); return hypot(v.north, v.east) }
    static func bearingDeg(aLat: Double, aLon: Double, bLat: Double, bLon: Double) -> Double { let v = vectorM(aLat: aLat, aLon: aLon, bLat: bLat, bLon: bLon); return normDeg(atan2(v.east, v.north) * 180 / .pi) }
}
