import Foundation
import Combine
import CoreBluetooth

@MainActor
final class BLEBridge: NSObject, ObservableObject {
    static let serviceUUID = CBUUID(string: "7D4F2A10-9C3B-4E8A-B5D1-2F6A8C0E5D42")
    static let txUUID = CBUUID(string: "7D4F2A11-9C3B-4E8A-B5D1-2F6A8C0E5D42")
    static let rxUUID = CBUUID(string: "7D4F2A12-9C3B-4E8A-B5D1-2F6A8C0E5D42")

    @Published private(set) var status = "BLE bridge idle"
    @Published private(set) var connected = false
    @Published private(set) var discoveredNames: [String] = []

    private var central: CBCentralManager!
    private var peripheral: CBPeripheral?
    private var tx: CBCharacteristic?
    private var rx: CBCharacteristic?
    private var buffer = ""

    override init() {
        super.init()
        central = CBCentralManager(delegate: self, queue: nil)
    }

    func scan() {
        guard central.state == .poweredOn else { status = "Bluetooth is not available"; return }
        discoveredNames.removeAll()
        status = "Scanning for Ethel Red bridge…"
        central.scanForPeripherals(withServices: [Self.serviceUUID], options: [CBCentralManagerScanOptionAllowDuplicatesKey: false])
    }

    func stopScan() { central.stopScan() }

    func disconnect() {
        if let peripheral { central.cancelPeripheralConnection(peripheral) }
        self.peripheral = nil; tx = nil; rx = nil; connected = false; status = "BLE bridge disconnected"
    }

    func sendJSON(_ line: String) {
        guard let tx else { return }
        let payload = Data((line.hasSuffix("\n") ? line : line + "\n").utf8)
        let type: CBCharacteristicWriteType = tx.properties.contains(.writeWithoutResponse) ? .withoutResponse : .withResponse
        peripheral?.writeValue(payload, for: tx, type: type)
    }

    func sendSticks(lr: Int, fb: Int, ud: Int, yaw: Int) { sendJSON("{\"lr\":\(lr),\"fb\":\(fb),\"ud\":\(ud),\"yaw\":\(yaw)}") }
    func sendCommand(_ command: String) { sendJSON("{\"cmd\":\"\(command)\"}") }

    private func drain(_ data: Data) {
        buffer += String(decoding: data, as: UTF8.self)
        while let end = buffer.firstIndex(of: "\n") {
            buffer.removeSubrange(...end)
        }
    }
}

extension BLEBridge: CBCentralManagerDelegate {
    nonisolated func centralManagerDidUpdateState(_ central: CBCentralManager) {
        Task { @MainActor in self.status = central.state == .poweredOn ? "BLE ready — tap scan" : "Bluetooth unavailable" }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral, advertisementData: [String : Any], rssi RSSI: NSNumber) {
        Task { @MainActor in
            if !self.discoveredNames.contains(peripheral.name ?? "Unnamed bridge") { self.discoveredNames.append(peripheral.name ?? "Unnamed bridge") }
            self.stopScan(); self.peripheral = peripheral; peripheral.delegate = self; self.central.connect(peripheral, options: nil)
        }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        Task { @MainActor in self.status = "BLE connected — discovering bridge characteristics"; peripheral.discoverServices([Self.serviceUUID]) }
    }

    nonisolated func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        Task { @MainActor in self.connected = false; self.status = "BLE bridge disconnected" }
    }
}

extension BLEBridge: CBPeripheralDelegate {
    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard let service = peripheral.services?.first(where: { $0.uuid == Self.serviceUUID }) else { return }
        peripheral.discoverCharacteristics([Self.txUUID, Self.rxUUID], for: service)
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        Task { @MainActor in
            self.tx = service.characteristics?.first(where: { $0.uuid == Self.txUUID })
            self.rx = service.characteristics?.first(where: { $0.uuid == Self.rxUUID })
            if let rx = self.rx { peripheral.setNotifyValue(true, for: rx) }
            self.connected = self.tx != nil
            self.status = self.connected ? "BLE bridge ready" : "BLE characteristics missing"
        }
    }

    nonisolated func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        if let data = characteristic.value { Task { @MainActor in self.drain(data) } }
    }
}
