import Foundation
import CoreLocation
import Combine

struct MissionWaypoint: Identifiable, Codable { let id = UUID(); var latitude: Double; var longitude: Double; var altitudeM: Double = 3 }
@MainActor
final class Mission: ObservableObject {
    @Published private(set) var waypoints: [MissionWaypoint] = []
    @Published private(set) var running = false
    @Published private(set) var status = "No mission programmed"
    func add(_ coordinate: CLLocationCoordinate2D, altitudeM: Double = 3) { waypoints.append(MissionWaypoint(latitude: coordinate.latitude, longitude: coordinate.longitude, altitudeM: altitudeM)); status = "\(waypoints.count) waypoint(s) programmed" }
    func clear() { stop(); waypoints.removeAll(); status = "No mission programmed" }
    func start(airborne: Bool) -> String { guard !waypoints.isEmpty else { return "Mission refused: no waypoints." }; guard airborne else { return "Mission refused: pilot must take off first." }; running = true; status = "Mission running — pilot can stop it at any time"; return status }
    func stop() { running = false; if !waypoints.isEmpty { status = "Mission stopped; sticks released" } }
}
