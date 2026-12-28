import SwiftUI
import SesleCore
import VisionKit
import Vision
import AVFoundation
import CoreImage
import CoreTransferable
import UniformTypeIdentifiers

struct TransferFile: Transferable {
    let data: Data
    static var transferRepresentation: some TransferRepresentation {
        DataRepresentation(exportedContentType: UTType(exportedAs: "app.sesle.copy", conformingTo: .data)) { item in
            item.data
        }.suggestedFileName("Sesle.seslecopy")
    }
}

enum RecentCode {
    static let account = "last.transfer"
    static func remember(_ code: String) throws {
        try Vault.saveSecret(String(Date().timeIntervalSince1970) + ":" + code, name: account)
    }
    static func read() -> String? {
        guard let raw = try? Vault.secret(account) else { return nil }
        let fields = raw.split(separator: ":")
        guard fields.count == 2, let saved = Double(fields[0]),
              (0..<900).contains(Date().timeIntervalSince1970 - saved) else {
            try? Vault.remove(account)
            return nil
        }
        return String(fields[1])
    }
}

struct TransferQR: View {
    let code: String
    private var image: UIImage? {
        let filter = CIFilter(name: "CIQRCodeGenerator")
        filter?.setValue(Data(("sesle-copy-v1:" + code).utf8), forKey: "inputMessage")
        guard let output = filter?.outputImage,
              let image = CIContext().createCGImage(output, from: output.extent) else { return nil }
        return UIImage(cgImage: image)
    }
    var body: some View {
        VStack(spacing: 12) {
            if let image {
                Image(uiImage: image).interpolation(.none).resizable().scaledToFit()
                    .frame(width: 154, height: 154).padding(24).background(.white).accessibilityHidden(true)
            }
            Text(code.enumerated().map { $0.offset > 0 && $0.offset % 5 == 0 ? " " + String($0.element) : String($0.element) }.joined())
                .font(.title.bold().monospacedDigit()).minimumScaleFactor(0.6).lineLimit(1)
        }.frame(maxWidth: .infinity).privacySensitive()
    }
}

struct TransferScanner: UIViewControllerRepresentable {
    var receive: (String?) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(receive) }
    func makeUIViewController(context: Context) -> DataScannerViewController {
        let camera = DataScannerViewController(recognizedDataTypes: [.barcode(symbologies: [.qr])],
                                               recognizesMultipleItems: false)
        camera.delegate = context.coordinator
        Task { @MainActor in
            do { try camera.startScanning() } catch { receive(nil) }
        }
        return camera
    }
    func updateUIViewController(_ controller: DataScannerViewController, context: Context) {}
    static func dismantleUIViewController(_ controller: DataScannerViewController, coordinator: Coordinator) {
        controller.stopScanning()
    }

    @MainActor final class Coordinator: NSObject, DataScannerViewControllerDelegate {
        let receive: (String?) -> Void
        var complete = false
        init(_ receive: @escaping (String?) -> Void) { self.receive = receive }
        func dataScanner(_ scanner: DataScannerViewController, didAdd addedItems: [RecognizedItem],
                         allItems: [RecognizedItem]) {
            for item in addedItems {
                guard !complete, case .barcode(let barcode) = item,
                      let raw = barcode.payloadStringValue, raw.hasPrefix("sesle-copy-v1:") else { continue }
                let code = String(raw.dropFirst("sesle-copy-v1:".count))
                guard LibraryShare.validCode(code) else { continue }
                complete = true
                receive(code)
            }
        }
    }
}
