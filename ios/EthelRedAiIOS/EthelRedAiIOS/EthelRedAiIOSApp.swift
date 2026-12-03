import SwiftUI

@main
struct EthelRedAiIOSApp: App {
    @StateObject private var flight = FlightController()
    @StateObject private var crew = CrewState()

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(flight)
                .environmentObject(crew)
                .preferredColorScheme(.dark)
        }
    }
}
