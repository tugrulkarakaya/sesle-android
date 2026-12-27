// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "SesleCore",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "SesleCore", targets: ["SesleCore"]),
        .library(name: "SesleTelemetry", targets: ["SesleTelemetry"])
    ],
    targets: [
        .target(name: "SesleCore"),
        .target(name: "SesleTelemetry", dependencies: ["SesleCore"]),
        .testTarget(name: "SesleTelemetryTests", dependencies: ["SesleTelemetry"]),
        .testTarget(name: "SesleCoreTests", dependencies: ["SesleCore"])
    ]
)
