import SwiftUI
import UIKit

struct ContentView: View {
    @EnvironmentObject private var flight: FlightController
    @EnvironmentObject private var crew: CrewState
    @StateObject private var tcpBridge = TCPBridge()
    @StateObject private var bleBridge = BLEBridge()
    @StateObject private var twin = DroneTwin()
    @StateObject private var light = Light()
    @StateObject private var follow = FollowMe()
    @StateObject private var voice = TalkerVoice()
    @StateObject private var mission = Mission()
    @State private var localCommand = ""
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
                    crewControls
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

    private var crewControls: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("LOCAL CREW / TALKER • SHADOW • LIGHT • FOLLOW ME").font(.headline)
            HStack {
                TextField("say: take off, hover, follow me…", text: $localCommand)
                    .textFieldStyle(.roundedBorder)
                Button("SEND") { handleLocalCommand() }.buttonStyle(.borderedProminent).tint(red)
            }
            HStack {
                Button(voice.listening ? "STOP LISTENING" : "LISTEN") {
                    voice.toggleListening { text in localCommand = text; handleLocalCommand() }
                }.buttonStyle(.bordered)
                Button("PIN GPS") { crew.commandStatus = twin.restart() }.buttonStyle(.bordered)
                Button(light.armed ? "STOP LIGHT" : "HOLD ON PIN") {
                    if light.armed { light.release("pilot stopped Light", flight: flight) }
                    else { crew.commandStatus = light.hold(twin, flight: flight) }
                }.buttonStyle(.bordered)
            }
            HStack {
                Text("SHADOW").font(.caption).foregroundStyle(.secondary)
                Text(twin.state.active ? "LIVE ±\(Int(twin.state.sigmaM))m" : "WAITING FOR GPS / TAKEOFF")
                Spacer()
                Text("FOLLOW: \(follow.state.phase.rawValue)").font(.caption.monospaced())
            }
            Text(voice.status).font(.caption).foregroundStyle(.secondary)
            if follow.state.phase == .pick || follow.state.phase == .tracking {
                Button(follow.state.phase == .pick ? "FOLLOW ARMED — TAP CAMERA TARGET" : "STOP FOLLOW ME") {
                    crew.commandStatus = follow.state.phase == .pick ? "Follow Me: camera target tap required" : follow.stop("pilot stopped Follow Me")
                }.buttonStyle(.borderedProminent).tint(follow.state.phase == .pick ? .orange : .gray)
            }
            Text("Wind \(String(format: "%.1f", twin.state.windSpeedMps)) m/s • Shadow distance \(String(format: "%.1f", twin.state.distFromStartM)) m • Mission \(mission.running ? "RUNNING" : "STOPPED")")
                .font(.caption2).foregroundStyle(.secondary)
        }
        .cardStyle()
    }

    private func handleLocalCommand() {
        let text = localCommand.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        let battery = flight.batteryText == "--" ? nil : Int(String(flight.batteryText.dropLast()))
        if let followMessage = follow.handleCommand(text, connected: flight.connected, airborne: flight.inAir, battery: battery) {
            crew.commandStatus = followMessage; voice.speak(followMessage); return
        }
        switch WordParser().hear(text) {
        case .action(let action):
            switch action { case .takeoff: flight.takeoff(); case .land: flight.land(); case .hover: flight.hover(); case .emergency: flight.emergency(); case .rtl: crew.commandStatus = light.returnOnPin(twin, flight: flight); case .arm: crew.commandStatus = "Light: pilot arming is available from HOLD ON PIN" }
            crew.commandStatus = crew.commandStatus.isEmpty ? "Talker: \(action.rawValue)" : crew.commandStatus
        case .pulse(let lr, let fb, let ud, let yaw, let milliseconds):
            flight.setStickValues(lr: lr, fb: fb, ud: ud, yaw: yaw); crew.commandStatus = "Talker: local stick pulse accepted"
            Task { try? await Task.sleep(for: .milliseconds(milliseconds)); await MainActor.run { flight.hover() } }
        case .follow: crew.commandStatus = follow.begin(connected: flight.connected, airborne: flight.inAir, battery: battery)
        case .refused(let reason): crew.commandStatus = "Talker: \(reason)"; voice.speak(reason)
        }
        localCommand = ""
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
