// swift-tools-version:5.5
import PackageDescription

let package = Package(
    name: "NowPlayingEvents",
    platforms: [
        .macOS(.v11)
    ],
    products: [
        .executable(name: "NowPlayingEvents", targets: ["NowPlayingEvents"])
    ],
    targets: [
        .executableTarget(
            name: "NowPlayingEvents",
            path: "Sources/NowPlayingEvents"
        )
    ]
)
