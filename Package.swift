// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "OurRoute",
    platforms: [.macOS(.v13)],
    products: [.executable(name: "OurRoute", targets: ["OurRoute"])],
    targets: [
        .executableTarget(name: "OurRoute", exclude: ["Resources"]),
        .testTarget(name: "OurRouteTests", dependencies: ["OurRoute"], path: "SwiftTests")
    ]
)
