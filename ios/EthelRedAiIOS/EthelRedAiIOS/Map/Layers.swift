import Foundation

enum PilotLayer: String, CaseIterable, Identifiable { case vector = "VECTOR", topo = "TOPO", satellite = "SAT", threeD = "3D"; var id: String { rawValue } }
struct MapLayerDefinition { let layer: PilotLayer; let source: URL?; let description: String }
struct MapLayers {
    static let definitions: [MapLayerDefinition] = [
        .init(layer: .vector, source: URL(string: "https://tiles.openfreemap.org/styles/liberty"), description: "OpenFreeMap Liberty vector style"),
        .init(layer: .topo, source: URL(string: "https://tile.opentopomap.org/{z}/{x}/{y}.png"), description: "OpenTopoMap raster tiles"),
        .init(layer: .satellite, source: URL(string: "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"), description: "Esri World Imagery"),
        .init(layer: .threeD, source: nil, description: "Tilted imagery with terrain and hillshade lighting")
    ]
}
