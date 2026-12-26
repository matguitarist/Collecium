// swift-tools-version: 6.2
import PackageDescription

let package = Package(
    name: "ColleciumKit",
    platforms: [.macOS(.v26), .iOS(.v26)],
    products: [.library(name: "ColleciumKit", targets: ["ColleciumKit"])],
    dependencies: [
        .package(url: "https://github.com/groue/GRDB.swift", from: "7.12.0"),
        // How covers are made small, stored and read, shared by the owner's apps.
        .package(url: "https://github.com/matguitarist/PictureKit", from: "0.5.2"),
        // Sync through Google Drive or a bucket, shared by the owner's apps.
        .package(url: "https://github.com/matguitarist/SyncKit", from: "0.1.0"),
    ],
    targets: [
        // The library and its rules, with no SwiftUI: the Mac and the iPhone share all of it.
        .target(name: "ColleciumKit", dependencies: [.product(name: "GRDB", package: "GRDB.swift"),
                                                    .product(name: "PictureKit", package: "PictureKit"), "SyncKit"]),
        .testTarget(name: "ColleciumKitTests", dependencies: ["ColleciumKit", .product(name: "GRDB", package: "GRDB.swift")]),
    ]
)
