// swift-tools-version: 6.0

import PackageDescription

let package = Package(
    name: "QingLvTrip",
    platforms: [.iOS(.v17)],
    products: [
        .executable(
            name: "QingLvTrip",
            targets: ["QingLvTrip"]
        ),
    ],
    targets: [
        .executableTarget(
            name: "QingLvTrip",
            path: ".",
            exclude: [
                "project.yml",
                "xcross_project.yaml",
                "Resources/Info.plist",
            ],
            sources: [
                "App",
                "Core",
                "DesignSystem",
                "Domain",
                "Features",
            ],
            resources: [
                .process("Resources/Assets.xcassets"),
                .process("Resources/china_provinces.json"),
            ],
            swiftSettings: [
                .swiftLanguageMode(.v5),
                .unsafeFlags([
                    "-Xfrontend", "-disable-callee-allocated-coro-abi",
                    "-Xfrontend", "-disable-emit-type-malloc-for-coro-frame",
                ]),
            ]
        ),
    ]
)
