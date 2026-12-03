import SwiftUI
import UIKit

struct ContentView: View {
    @EnvironmentObject private var flight: FlightController
    @EnvironmentObject private var crew: CrewState
    @StateObject private var tcpBridge = TCPBridge()
    @StateObject private var bleBridge = BLEBridge()
    @State private var showPlatformNotes = false
    @State private var showSettings = false

    private let navy = Color(red: 0.02, green: 0.08, blue: 0.30)
    private let red = Color(red: 1.0, green: 0.23, blue: 0.18)
    private let green = Color(red: 0.16, green: 0.91, blue: 0.36)

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    header
                    linkCard
                    telemetry
                    controller
                    flightCommands
                    crewPanel
                    platformNotes
                }
                .padding(16)
            }
            .background(navy.ignoresSafeArea())
            .navigationTitle("ETHEL RED AI")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) { Button("SETTINGS") { showSettings = true } }
                ToolbarItem(placement: .topBarTrailing) { Button("About") { showPlatformNotes = true } }
            }
            .sheet(isPresented: $showPlatformNotes) { platformNotesSheet }
            .sheet(isPresented: $showSettings) { settingsPanel }
        }
    }

    private var header: some View {
        HStack {
            VStack(alignment: .leading, spacing: 3) {
                Text("ETHEL RED AI").font(.title2.bold()).foregroundStyle(red)
                Text("v38 iOS port • standalone identity").font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            Circle().fill(flight.connected ? green : .gray).frame(width: 14, height: 14)
        }
        .padding(.horizontal, 4)
    }

    private var linkCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("FLIGHT LINK").font(.headline)
            Text(flight.status).font(.subheadline).foregroundStyle(.secondary)
            HStack {
                Button(flight.connected ? "DISCONNECT" : "CONNECT") { flight.connected ? flight.disconnect() : flight.connect() }
                    .buttonStyle(.borderedProminent).tint(flight.connected ? .gray : red)
                Button("PAIR / WI‑FI") { UIApplication.shared.open(URL(string: "App-Prefs:root=WIFI")!) }.buttonStyle(.bordered)
            }
        }
        .cardStyle()
    }

    private var telemetry: some View {
        HStack(spacing: 10) {
            metric("BATTERY", flight.batteryText == "--" ? "--" : flight.batteryText)
            metric("AIRBORNE", flight.inAir ? "YES" : "NO")
            metric("REPLY", flight.lastReply.isEmpty ? "—" : flight.lastReply)
        }
    }

    private func metric(_ title: String, _ value: String) -> some View {
        VStack(spacing: 4) { Text(title).font(.caption2).foregroundStyle(.secondary); Text(value).font(.headline.monospaced()) }
            .frame(maxWidth: .infinity).padding(10).background(.black.opacity(0.2)).clipShape(RoundedRectangle(cornerRadius: 10))
    }

    private var controller: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack { Text("MANUAL CONTROLLER").font(.headline); Spacer(); Toggle("FAST", isOn: $flight.fastSpeed).labelsHidden() }
            axis("ROLL / LEFT-RIGHT", value: Binding(get: { Double(flight.leftRight) }, set: { flight.leftRight = Int($0) }), range: -100...100)
            axis("PITCH / FORWARD-BACK", value: Binding(get: { Double(flight.forwardBack) }, set: { flight.forwardBack = Int($0) }), range: -100...100)
            axis("THROTTLE / UP-DOWN", value: Binding(get: { Double(flight.upDown) }, set: { flight.upDown = Int($0) }), range: -100...100)
            axis("YAW / TURN", value: Binding(get: { Double(flight.yaw) }, set: { flight.yaw = Int($0) }), range: -100...100)
            Button("HOVER / CENTER STICKS") { flight.hover() }.buttonStyle(.bordered)
        }
        .cardStyle()
    }

    private func axis(_ label: String, value: Binding<Double>, range: ClosedRange<Double>) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack { Text(label).font(.caption); Spacer(); Text("\(Int(value.wrappedValue))").font(.caption.monospaced()) }
            Slider(value: value, in: range, step: 1)
        }
    }

    private var flightCommands: some View {
        VStack(spacing: 10) {
            HStack(spacing: 10) {
                command("TAKEOFF", enabled: flight.connected && !flight.inAir) { flight.takeoff() }
                command("LAND", enabled: flight.connected) { flight.land() }
            }
            HStack(spacing: 10) {
                command("CALIBRATE", enabled: flight.connected && !flight.inAir) { flight.calibrate() }
                command("EMERGENCY", enabled: flight.connected) { flight.emergency() }.tint(.red)
            }
        }
    }

    private func command(_ title: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(title, action: action).buttonStyle(.borderedProminent).tint(title == "EMERGENCY" ? .red : red).frame(maxWidth: .infinity).disabled(!enabled)
    }

    private var crewPanel: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("CREW / SHADOW + LIGHT").font(.headline)
            HStack { Text("SHADOW"); Spacer(); Text(crew.shadow.linkHealthy ? "LINKED" : "LOCAL / WAITING").foregroundStyle(crew.shadow.linkHealthy ? green : .secondary) }
            HStack { Text("LIGHT"); Spacer(); Text(crew.lightMode.rawValue).foregroundStyle(red) }
            HStack { Text("BUBBLE OVERLAP"); Spacer(); Text(String(format: "%.1f m", crew.overlapMarginMeters)).font(.caption.monospaced()) }
            Text(crew.commandStatus).font(.caption).foregroundStyle(.secondary)
        }
        .cardStyle()
    }

    private var settingsPanel: some View {
        NavigationStack {
            Form {
                Section("AGENT") {
                    Toggle("API key configured (optional)", isOn: $crew.apiKeyConfigured)
                    Text("Gemini is reserved for optional open conversation and looks; local flight commands stay on-device.").font(.caption)
                }
                Section("LINK") {
                    Text("TCP NDJSON port: 37642")
                    Button(tcpBridge.connected ? "Disconnect TCP" : "Connect TCP") {
                        if tcpBridge.connected { tcpBridge.disconnect() } else { tcpBridge.connect(host: "192.168.10.2") }
                    }
                    Text(tcpBridge.status).font(.caption)
                    Button("Scan BLE bridge") { bleBridge.scan() }
                    Text(bleBridge.status).font(.caption)
                    if !bleBridge.discoveredNames.isEmpty { Text(bleBridge.discoveredNames.joined(separator: ", ")).font(.caption) }
                }
                Section("SENSES") {
                    Toggle("Phone camera eye", isOn: $crew.cameraSenseEnabled)
                    Toggle("Screen eye", isOn: $crew.screenSenseEnabled)
                    Toggle("Continuous voice", isOn: $crew.continuousVoiceEnabled)
                }
                Section("LAYERS — PILOT VIEW") {
                    Picker("Map layer", selection: $crew.selectedLayer) { ForEach(MapLayer.allCases, id: \.self) { Text($0.rawValue).tag($0) } }
                    Slider(value: $crew.lighting, in: 0...1) { Text("Lighting") }
                }
            }
            .navigationTitle("SETTINGS")
            .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showSettings = false } } }
        }
    }

    private var platformNotes: some View {
        Text("Direct Tello UDP, TCP NDJSON bridge, BLE GATT picker, local crew state, and one-interface settings are included. Camera/video/map decoding still require native device validation.")
            .font(.caption).foregroundStyle(.secondary).padding(.horizontal, 4)
    }

    private var platformNotesSheet: some View {
        NavigationStack { ScrollView { Text("This project is a native SwiftUI port of the v38 Android control workflow. The iOS bridge uses TCP NDJSON on port 37642 first, with BLE GATT service 7D4F2A10-9C3B-4E8A-B5D1-2F6A8C0E5D42 as the picker-based fallback. The project requires macOS with Xcode or a macOS CI runner to build, package, sign, and install an iOS app.").padding() }.navigationTitle("iOS port notes") }
    }
}

private extension View {
    func cardStyle() -> some View {
        self.padding(14).frame(maxWidth: .infinity, alignment: .leading).background(Color.white.opacity(0.08)).clipShape(RoundedRectangle(cornerRadius: 14))
    }
}
