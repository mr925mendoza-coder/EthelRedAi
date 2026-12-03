import Foundation
import Network
import Combine

@MainActor
final class FlightController: ObservableObject {
    @Published private(set) var status = "Join TELLO-xxxxxx Wi‑Fi, then tap CONNECT."
    @Published private(set) var connected = false
    @Published private(set) var flying = false
    @Published private(set) var lastReply = ""
    @Published private(set) var batteryText = "--"
    @Published var leftRight = 0
    @Published var forwardBack = 0
    @Published var upDown = 0
    @Published var yaw = 0
    @Published var fastSpeed = false

    private let droneHost = NWEndpoint.Host("192.168.10.1")
    private let commandPort = NWEndpoint.Port(rawValue: 8889)!
    private var connection: NWConnection?
    private var rcTimer: DispatchSourceTimer?
    private let queue = DispatchQueue(label: "ethelredai.tello.udp")
    private let slowScale = 0.40

    var inAir: Bool { flying }

    func connect() {
        guard connection == nil else { return }
        status = "Connecting to 192.168.10.1…"
        let c = NWConnection(host: droneHost, port: commandPort, using: .udp)
        connection = c
        c.stateUpdateHandler = { [weak self] state in
            Task { @MainActor in
                guard let self else { return }
                switch state {
                case .ready:
                    self.connected = true
                    self.status = "Connected — command link ready"
                    self.send("command")
                    self.startRCHeartbeat()
                case .failed(let error):
                    self.status = "Connection failed: \(error.localizedDescription)"
                    self.disconnect()
                case .cancelled:
                    self.connected = false
                default: break
                }
            }
        }
        c.start(queue: queue)
    }

    func disconnect() {
        stopRCHeartbeat()
        connection?.cancel()
        connection = nil
        connected = false
        flying = false
        status = "Disconnected"
    }

    func takeoff() {
        guard connected, !flying, safetyBatteryOK else { return }
        send("takeoff")
        flying = true
    }

    func land() {
        guard connected else { return }
        send("land")
        flying = false
        clearSticks()
    }

    func emergency() {
        guard connected else { return }
        send("emergency")
        flying = false
        clearSticks()
    }

    func hover() { clearSticks(); send("rc 0 0 0 0") }

    func calibrate() {
        guard connected, !inAir else { return }
        send("motoron")
        status = "Calibration command sent only while grounded"
    }

    func clearSticks() {
        leftRight = 0; forwardBack = 0; upDown = 0; yaw = 0
    }

    func setStickValues(lr: Int, fb: Int, ud: Int, yaw: Int) {
        let scale = fastSpeed ? 1.0 : slowScale
        leftRight = Int(Double(lr) * scale)
        forwardBack = Int(Double(fb) * scale)
        upDown = Int(Double(ud) * scale)
        self.yaw = Int(Double(yaw) * scale)
    }

    private var safetyBatteryOK: Bool { batteryText == "--" || ((Int(batteryText.dropLast()) ?? 100) >= 30) }

    private func startRCHeartbeat() {
        stopRCHeartbeat()
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: .milliseconds(50))
        timer.setEventHandler { [weak self] in
            guard let self else { return }
            let line = "rc \(self.leftRight) \(self.forwardBack) \(self.upDown) \(self.yaw)"
            self.send(line)
        }
        rcTimer = timer
        timer.resume()
    }

    private func stopRCHeartbeat() {
        rcTimer?.cancel()
        rcTimer = nil
    }

    private func send(_ command: String) {
        guard let connection else { return }
        let data = Data((command + "\r\n").utf8)
        connection.send(content: data, completion: .contentProcessed { [weak self] error in
            if let error { Task { @MainActor in self?.status = "Send error: \(error.localizedDescription)" } }
        })
        receiveReply(on: connection)
    }

    private func receiveReply(on connection: NWConnection) {
        connection.receiveMessage { [weak self] data, _, _, error in
            guard let self else { return }
            if let data, let text = String(data: data, encoding: .utf8) {
                Task { @MainActor in
                    self.lastReply = text.trimmingCharacters(in: .whitespacesAndNewlines)
                    self.status = "Drone: \(self.lastReply)"
                }
            } else if let error {
                Task { @MainActor in self.status = "Reply error: \(error.localizedDescription)" }
            }
        }
    }
}
