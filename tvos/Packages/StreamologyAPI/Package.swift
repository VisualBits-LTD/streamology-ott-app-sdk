// swift-tools-version:5.9
import PackageDescription

// The client types are generated from the curated contract at build time by Apple's
// swift-openapi-generator plugin (openapi.yaml is a synced copy of ../../../contract/openapi.yaml;
// `make validate` fails on drift). Nothing generated is hand-edited.
let package = Package(
    name: "StreamologyAPI",
    platforms: [.tvOS(.v17), .iOS(.v17), .macOS(.v14)],
    products: [.library(name: "StreamologyAPI", targets: ["StreamologyAPI"])],
    dependencies: [
        .package(url: "https://github.com/apple/swift-openapi-generator", exact: "1.10.3"),
        .package(url: "https://github.com/apple/swift-openapi-runtime", exact: "1.8.3"),
        .package(url: "https://github.com/apple/swift-openapi-urlsession", exact: "1.0.2"),
        .package(url: "https://github.com/apple/swift-http-types", from: "1.3.0"),
    ],
    targets: [
        .target(
            name: "StreamologyAPI",
            dependencies: [
                .product(name: "OpenAPIRuntime", package: "swift-openapi-runtime"),
                .product(name: "OpenAPIURLSession", package: "swift-openapi-urlsession"),
                .product(name: "HTTPTypes", package: "swift-http-types"),
            ],
            plugins: [.plugin(name: "OpenAPIGenerator", package: "swift-openapi-generator")]
        ),
    ]
)
