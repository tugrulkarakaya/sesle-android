// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "SesleCore",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [.library(name: "SesleCore", targets: ["SesleCore"])],
    targets: [
        .target(name: "SesleCore"),
        .testTarget(name: "SesleCoreTests", dependencies: ["SesleCore"])
    ]
)
