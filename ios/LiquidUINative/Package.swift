// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "LiquidUINative",
    platforms: [.iOS(.v16)],
    products: [.library(name: "LiquidUINative", targets: ["LiquidUINative"])],
    targets: [.target(name: "LiquidUINative", publicHeadersPath: "include")],
    cxxLanguageStandard: .cxx20
)
