import Foundation
import Combine
import Network

@MainActor
final class TCPBridge: ObservableObject {
    static let defaultPort: NWEndpoint.Port = NWEndpoint.Port(rawValue: 37642)!
    @Published private(set) var connected = false
    @Published private(set) var status = "TCP bridge idle"
    @Published private(set) var receivedLines: [String] = []

    private var connection: NWConnection?
    private var receiveBuffer = ""
    private let queue = DispatchQueue(label: "ethelredai.bridge.tcp")

    func connect(host: String, port: UInt16 = 37642) {
        disconnect()
        guard let endpointPort = NWEndpoint.Port(rawValue: port) else {
            status = "Invalid TCP port"
            return
        }
        let c = NWConnection(host: NWEndpoint.Host(host), port: endpointPort, using: .tcp)
        connection = c
        c.stateUpdateHandler = { [weak self] state in
            Task { @MainActor in
                switch state {
                case .ready:
                    self?.connected = true
                    self?.status = "TCP bridge connected"
                    self?.receiveLoop()
                    self?.sendHeartbeat()
                case .failed(let error):
                    self?.status = "TCP bridge failed: \(error.localizedDescription)"
                    self?.disconnect()
                case .cancelled:
                    self?.connected = false
                default: break
                }
            }
        }
        c.start(queue: queue)
    }

    func disconnect() {
        connection?.cancel()
        connection = nil
        connected = false
        status = "TCP bridge disconnected"
    }

    func sendJSON(_ jsonLine: String) {
        guard let connection else { return }
        let line = jsonLine.hasSuffix("\n") ? jsonLine : jsonLine + "\n"
        connection.send(content: Data(line.utf8), completion: .contentProcessed { [weak self] error in
            if let error { Task { @MainActor in self?.status = "TCP send error: \(error.localizedDescription)" } }
        })
    }

    func sendSticks(lr: Int, fb: Int, ud: Int, yaw: Int) {
        sendJSON("{\"lr\":\(lr),\"fb\":\(fb),\"ud\":\(ud),\"yaw\":\(yaw)}")
    }

    func sendCommand(_ command: String) {
        let escaped = command.replacingOccurrences(of: "\\", with: "\\\\").replacingOccurrences(of: "\"", with: "\\\"")
        sendJSON("{\"cmd\":\"\(escaped)\"}")
    }

    private func sendHeartbeat() { sendJSON("{\"hb\":1}") }

    private func receiveLoop() {
        connection?.receive(minimumIncompleteLength: 1, maximumLength: 65_536) { [weak self] data, _, isComplete, error in
            Task { @MainActor in
                guard let self else { return }
                if let data { self.receiveBuffer += String(decoding: data, as: UTF8.self); self.drainLines() }
                if let error { self.status = "TCP receive error: \(error.localizedDescription)" }
                if !isComplete && error == nil { self.receiveLoop() }
            }
        }
    }

    private func drainLines() {
        while let newline = receiveBuffer.firstIndex(of: "\n") {
            let line = String(receiveBuffer[..<newline]).trimmingCharacters(in: .whitespacesAndNewlines)
            receiveBuffer.removeSubrange(...newline)
            guard !line.isEmpty else { continue }
            receivedLines.append(line)
            if receivedLines.count > 50 { receivedLines.removeFirst() }
        }
    }
}
