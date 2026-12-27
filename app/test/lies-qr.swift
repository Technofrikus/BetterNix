import CoreImage
import Foundation
let image = CIImage(contentsOf: URL(fileURLWithPath: CommandLine.arguments[1]))!
let detector = CIDetector(ofType: CIDetectorTypeQRCode, context: nil, options: nil)!
for case let code as CIQRCodeFeature in detector.features(in: image) { print(code.messageString ?? "") }
