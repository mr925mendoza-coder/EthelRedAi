import Foundation
import Vision
import CoreVideo

struct PersonDetection { let normalizedCenter: CGPoint; let normalizedHeight: CGFloat; let confidence: Float }
final class LocalVision {
    private let queue = DispatchQueue(label: "ethelredai.local-vision")
    func detectPeople(in pixelBuffer: CVPixelBuffer, completion: @escaping ([PersonDetection]) -> Void) {
        let request = VNDetectHumanRectanglesRequest { request, _ in
            let results = (request.results as? [VNHumanObservation] ?? []).map { PersonDetection(normalizedCenter: CGPoint(x: $0.boundingBox.midX, y: $0.boundingBox.midY), normalizedHeight: $0.boundingBox.height, confidence: $0.confidence) }
            DispatchQueue.main.async { completion(results) }
        }
        queue.async { try? VNImageRequestHandler(cvPixelBuffer: pixelBuffer, orientation: .up).perform([request]) }
    }
}
