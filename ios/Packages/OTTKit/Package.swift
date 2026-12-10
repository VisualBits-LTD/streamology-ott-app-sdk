// swift-tools-version:6.0
import PackageDescription

// Hand-written wrapper over the generated client. Config-agnostic: the app passes baseUrl and a token provider.
let package = Package(
    name: "OTTKit",
    platforms: [.iOS(.v16), .macOS(.v13)],
    products: [.library(name: "OTTKit", targets: ["OTTKit"])],
    dependencies: [.package(path: "../../generated/OTTGeneratedAPI")],
    targets: [
        .target(
            name: "OTTKit",
            dependencies: [.product(name: "OTTGeneratedAPI", package: "OTTGeneratedAPI")],
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
        .testTarget(
            name: "OTTKitTests",
            dependencies: ["OTTKit"],
            swiftSettings: [.swiftLanguageMode(.v5)]
        ),
    ]
)
