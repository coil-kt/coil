// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "Coil",
    // Match the deployment targets of the Skiko and ICU objects in the native binary.
    platforms: [.iOS("18.5"), .macOS("26.0"), .tvOS("18.5")],
    products: [.library(name: "Coil", targets: ["Coil"])],
    dependencies: [.package(path: "CoilSingleton")],
    targets: [
        .target(
            name: "Coil",
            dependencies: [.product(name: "CoilSingletonLibrary", package: "CoilSingleton")],
            linkerSettings: [.linkedLibrary("c++")]
        ),
        .testTarget(name: "CoilTests", dependencies: ["Coil"])
    ]
)
