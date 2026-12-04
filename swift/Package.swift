// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "ArJustify",
    products: [.library(name: "ArJustify", targets: ["ArJustify"])],
    targets: [
        .target(name: "ArJustify"),
        .testTarget(name: "ArJustifyTests", dependencies: ["ArJustify"]),
    ]
)
