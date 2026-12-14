import SwiftUI

/// V2.0 Native SwiftUI vector travel illustration system (轻盈漫游).
/// Renders crisp, resolution-independent travel scenes matching the V2.0 design system,
/// and seamlessly layers real DB/CDN artwork (`imageURL`) when available.
public enum TravelIllustrationScene: String, CaseIterable, Sendable {
    case river      // 江南水乡
    case train      // 高铁漫游
    case city       // 城市天际线
    case panda      // 竹林熊猫（川渝）
    case mountain   // 山野古建（山西/西北/西南）
    case coast      // 滨海山海（胶东/海南/青岛/威海）
    case flight     // 云端直飞

    /// Automatically picks the best matching scene from theme name, cities, or primary transport mode.
    public static func resolve(
        themeName: String? = nil,
        routeSummary: String? = nil,
        primaryMode: String? = nil
    ) -> TravelIllustrationScene {
        let haystack = [themeName ?? "", routeSummary ?? ""].joined(separator: " ")
        if haystack.contains("江南") || haystack.contains("苏州") || haystack.contains("杭州") || haystack.contains("南京") || haystack.contains("无锡") || haystack.contains("扬州") {
            return .river
        }
        if haystack.contains("巴蜀") || haystack.contains("成都") || haystack.contains("重庆") || haystack.contains("乐山") || haystack.contains("四川") {
            return .panda
        }
        if haystack.contains("山海") || haystack.contains("胶东") || haystack.contains("威海") || haystack.contains("青岛") || haystack.contains("烟台") || haystack.contains("三亚") || haystack.contains("厦门") || haystack.contains("大连") {
            return .coast
        }
        if haystack.contains("三晋") || haystack.contains("古建") || haystack.contains("山西") || haystack.contains("大同") || haystack.contains("平遥") || haystack.contains("太原") || haystack.contains("盛唐") || haystack.contains("西安") || haystack.contains("洛阳") || haystack.contains("云南") {
            return .mountain
        }
        if haystack.contains("上海") || haystack.contains("北京") || haystack.contains("深圳") || haystack.contains("广州") {
            return .city
        }
        if let mode = primaryMode?.uppercased() {
            if mode == "FLIGHT" { return .flight }
            if mode == "HSR" || mode == "TRAIN" { return .train }
        }
        return .train
    }
}

public struct TravelIllustrationView: View {
    public let scene: TravelIllustrationScene
    public let remoteURL: URL?

    public init(scene: TravelIllustrationScene, remoteURL: URL? = nil) {
        self.scene = scene
        self.remoteURL = remoteURL
    }

    public var body: some View {
        ZStack {
            vectorScene

            if let remoteURL {
                AsyncImage(url: remoteURL) { phase in
                    if case .success(let image) = phase {
                        image
                            .resizable()
                            .scaledToFill()
                    }
                }
            }
        }
        .clipped()
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private var vectorScene: some View {
        switch scene {
        case .river:
            riverTownArtwork
        case .train:
            highSpeedTrainArtwork
        case .city:
            citySkylineArtwork
        case .panda:
            bambooPandaArtwork
        case .mountain:
            ancientMountainArtwork
        case .coast:
            coastalSeaArtwork
        case .flight:
            cloudFlightArtwork
        }
    }

    // MARK: - 1. 江南水乡 (02_home / 07_trips river)
    private var riverTownArtwork: some View {
        Canvas { ctx, size in
            let w = size.width
            let h = size.height
            let sx = w / 320.0
            let sy = h / 150.0

            // Sky gradient
            ctx.fill(
                Path(CGRect(origin: .zero, size: size)),
                with: .linearGradient(
                    Gradient(colors: [Color(hex: 0xC9E9FF), Color(hex: 0xF3EEFF), Color(hex: 0xE3F7EC)]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: w, y: h)
                )
            )
            // Warm sun
            ctx.fill(
                Path(ellipseIn: CGRect(x: 230 * sx, y: 11 * sy, width: 34 * sx, height: 34 * sy)),
                with: .color(Color(hex: 0xFFE6A1))
            )
            // Far hills
            var far = Path()
            far.move(to: CGPoint(x: 0, y: 75 * sy))
            far.addLine(to: CGPoint(x: 46 * sx, y: 35 * sy))
            far.addLine(to: CGPoint(x: 92 * sx, y: 72 * sy))
            far.addLine(to: CGPoint(x: 141 * sx, y: 23 * sy))
            far.addLine(to: CGPoint(x: 208 * sx, y: 72 * sy))
            far.addLine(to: CGPoint(x: 268 * sx, y: 36 * sy))
            far.addLine(to: CGPoint(x: w, y: 78 * sy))
            far.addLine(to: CGPoint(x: w, y: h))
            far.addLine(to: CGPoint(x: 0, y: h))
            far.closeSubpath()
            ctx.fill(far, with: .color(Color(hex: 0xB9DED2)))

            // Mid hills
            var mid = Path()
            mid.move(to: CGPoint(x: 0, y: 88 * sy))
            mid.addLine(to: CGPoint(x: 64 * sx, y: 57 * sy))
            mid.addLine(to: CGPoint(x: 111 * sx, y: 93 * sy))
            mid.addLine(to: CGPoint(x: 191 * sx, y: 51 * sy))
            mid.addLine(to: CGPoint(x: 250 * sx, y: 90 * sy))
            mid.addLine(to: CGPoint(x: w, y: 56 * sy))
            mid.addLine(to: CGPoint(x: w, y: h))
            mid.addLine(to: CGPoint(x: 0, y: h))
            mid.closeSubpath()
            ctx.fill(mid, with: .color(Color(hex: 0x91C6B3)))

            // Canal water
            var water = Path()
            water.move(to: CGPoint(x: 0, y: 109 * sy))
            water.addQuadCurve(to: CGPoint(x: 124 * sx, y: 101 * sy), control: CGPoint(x: 64 * sx, y: 90 * sy))
            water.addQuadCurve(to: CGPoint(x: w, y: 96 * sy), control: CGPoint(x: 220 * sx, y: 112 * sy))
            water.addLine(to: CGPoint(x: w, y: h))
            water.addLine(to: CGPoint(x: 0, y: h))
            water.closeSubpath()
            ctx.fill(
                water,
                with: .linearGradient(
                    Gradient(colors: [Color(hex: 0xB6E9DF), Color(hex: 0x64BEB9)]),
                    startPoint: CGPoint(x: 0, y: 95 * sy),
                    endPoint: CGPoint(x: 0, y: h)
                )
            )

            // White-wall dark-tile houses
            let houses: [(CGFloat, CGFloat)] = [(8, 76), (76, 84), (144, 76), (212, 84)]
            for (hx, hy) in houses {
                ctx.fill(Path(CGRect(x: hx * sx, y: hy * sy, width: 55 * sx, height: 35 * sy)), with: .color(Color(hex: 0xFFF8E8)))
                var roof = Path()
                roof.move(to: CGPoint(x: (hx - 5) * sx, y: (hy + 1) * sy))
                roof.addLine(to: CGPoint(x: (hx + 27) * sx, y: (hy - 16) * sy))
                roof.addLine(to: CGPoint(x: (hx + 60) * sx, y: (hy + 1) * sy))
                roof.closeSubpath()
                ctx.fill(roof, with: .color(Color(hex: 0x46636E)))
                ctx.fill(Path(CGRect(x: (hx + 9) * sx, y: (hy + 12) * sy, width: 10 * sx, height: 14 * sy)), with: .color(Color(hex: 0x91AAAC)))
                ctx.fill(Path(CGRect(x: (hx + 31) * sx, y: (hy + 10) * sy, width: 9 * sx, height: 17 * sy)), with: .color(Color(hex: 0xA06C57)))
            }

            // Stone arch bridge
            var bridge = Path()
            bridge.move(to: CGPoint(x: 108 * sx, y: 118 * sy))
            bridge.addQuadCurve(to: CGPoint(x: 212 * sx, y: 118 * sy), control: CGPoint(x: 160 * sx, y: 62 * sy))
            bridge.addLine(to: CGPoint(x: 198 * sx, y: 118 * sy))
            bridge.addQuadCurve(to: CGPoint(x: 122 * sx, y: 118 * sy), control: CGPoint(x: 160 * sx, y: 80 * sy))
            bridge.closeSubpath()
            ctx.fill(bridge, with: .color(Color(hex: 0xE7D4B5)))
            ctx.stroke(bridge, with: .color(Color(hex: 0xB7AD91)), lineWidth: 1.2)
        }
    }

    // MARK: - 2. 高铁漫游 (03_ai_chat train)
    private var highSpeedTrainArtwork: some View {
        Canvas { ctx, size in
            let w = size.width
            let h = size.height
            let sx = w / 320.0
            let sy = h / 150.0

            ctx.fill(
                Path(CGRect(origin: .zero, size: size)),
                with: .linearGradient(
                    Gradient(colors: [Color(hex: 0xC9E9FF), Color(hex: 0xF3EEFF), Color(hex: 0xE3F7EC)]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: w, y: h)
                )
            )
            ctx.fill(Path(ellipseIn: CGRect(x: 235 * sx, y: 12 * sy, width: 30 * sx, height: 30 * sy)), with: .color(Color(hex: 0xFFE6A1)))

            var far = Path()
            far.move(to: CGPoint(x: 0, y: 78 * sy))
            far.addLine(to: CGPoint(x: 52 * sx, y: 36 * sy))
            far.addLine(to: CGPoint(x: 108 * sx, y: 74 * sy))
            far.addLine(to: CGPoint(x: 165 * sx, y: 26 * sy))
            far.addLine(to: CGPoint(x: 235 * sx, y: 74 * sy))
            far.addLine(to: CGPoint(x: w, y: 46 * sy))
            far.addLine(to: CGPoint(x: w, y: h))
            far.addLine(to: CGPoint(x: 0, y: h))
            far.closeSubpath()
            ctx.fill(far, with: .color(Color(hex: 0xB9DED2)))

            // Meadow & rail track
            ctx.fill(Path(CGRect(x: 0, y: 112 * sy, width: w, height: 38 * sy)), with: .color(Color(hex: 0xA7CEB9)))
            var rail = Path()
            rail.move(to: CGPoint(x: 0, y: 132 * sy))
            rail.addLine(to: CGPoint(x: w, y: 132 * sy))
            ctx.stroke(rail, with: .color(Color(hex: 0x6C8D94)), lineWidth: 2.5)

            // Sleek HSR train body
            var body = Path()
            body.move(to: CGPoint(x: 24 * sx, y: 106 * sy))
            body.addLine(to: CGPoint(x: 222 * sx, y: 106 * sy))
            body.addQuadCurve(to: CGPoint(x: 290 * sx, y: 126 * sy), control: CGPoint(x: 262 * sx, y: 106 * sy))
            body.addLine(to: CGPoint(x: 18 * sx, y: 126 * sy))
            body.closeSubpath()
            ctx.fill(body, with: .color(.white))
            ctx.stroke(body, with: .color(Color(hex: 0x7495B9)), lineWidth: 1.2)

            // Nose windshield
            var nose = Path()
            nose.move(to: CGPoint(x: 224 * sx, y: 109 * sy))
            nose.addQuadCurve(to: CGPoint(x: 274 * sx, y: 120 * sy), control: CGPoint(x: 254 * sx, y: 109 * sy))
            nose.addLine(to: CGPoint(x: 234 * sx, y: 120 * sy))
            nose.closeSubpath()
            ctx.fill(nose, with: .color(Color(hex: 0x517DA6)))

            // Signature blue stripe
            var stripe = Path()
            stripe.move(to: CGPoint(x: 26 * sx, y: 120 * sy))
            stripe.addLine(to: CGPoint(x: 272 * sx, y: 120 * sy))
            ctx.stroke(stripe, with: .color(Color(hex: 0x3478F6)), lineWidth: 2.8)

            // Windows
            for i in 0..<8 {
                let wx = (36 + CGFloat(i) * 22) * sx
                ctx.fill(Path(roundedRect: CGRect(x: wx, y: 110 * sy, width: 13 * sx, height: 6 * sy), cornerRadius: 2), with: .color(Color(hex: 0x719BBE)))
            }
        }
    }

    // MARK: - 3. 城市天际线 (07_trips city)
    private var citySkylineArtwork: some View {
        Canvas { ctx, size in
            let w = size.width
            let h = size.height
            let sx = w / 320.0
            let sy = h / 150.0

            ctx.fill(
                Path(CGRect(origin: .zero, size: size)),
                with: .linearGradient(
                    Gradient(colors: [Color(hex: 0xF8CDBA), Color(hex: 0xE9E5FC)]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: 0, y: h)
                )
            )
            ctx.fill(Path(ellipseIn: CGRect(x: 230 * sx, y: 14 * sy, width: 32 * sx, height: 32 * sy)), with: .color(Color(hex: 0xFFE6A1)))
            ctx.fill(Path(CGRect(x: 0, y: 104 * sy, width: w, height: 46 * sy)), with: .linearGradient(Gradient(colors: [Color(hex: 0xB6E9DF), Color(hex: 0x64BEB9)]), startPoint: CGPoint(x: 0, y: 104 * sy), endPoint: CGPoint(x: 0, y: h)))

            let towers: [(CGFloat, CGFloat, CGFloat, UInt32)] = [
                (16, 72, 24, 0x6B99B7), (48, 48, 24, 0x8790B9), (82, 62, 24, 0xB2A8CB),
                (116, 36, 24, 0x6B99B7), (150, 20, 24, 0x8790B9), (186, 60, 24, 0xB2A8CB),
                (220, 42, 24, 0x6B99B7), (254, 52, 24, 0x8790B9), (286, 74, 22, 0xB2A8CB)
            ]
            for (tx, ty, tw, hex) in towers {
                ctx.fill(Path(roundedRect: CGRect(x: tx * sx, y: ty * sy, width: tw * sx, height: (106 - ty) * sy), cornerRadius: 2), with: .color(Color(hex: hex)))
            }

            // Pearl tower accent
            var spire = Path()
            spire.move(to: CGPoint(x: 162 * sx, y: 8 * sy))
            spire.addLine(to: CGPoint(x: 162 * sx, y: 106 * sy))
            ctx.stroke(spire, with: .color(Color(hex: 0xA2679F)), lineWidth: 2.5)
            ctx.fill(Path(ellipseIn: CGRect(x: 151 * sx, y: 34 * sy, width: 22 * sx, height: 22 * sy)), with: .color(Color(hex: 0xD78DB2)))
            ctx.fill(Path(ellipseIn: CGRect(x: 155 * sx, y: 68 * sy, width: 14 * sx, height: 14 * sy)), with: .color(Color(hex: 0xD78DB2)))
        }
    }

    // MARK: - 4. 竹林熊猫 (07_trips panda / 川渝)
    private var bambooPandaArtwork: some View {
        Canvas { ctx, size in
            let w = size.width
            let h = size.height
            let sx = w / 320.0
            let sy = h / 150.0

            ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .linearGradient(Gradient(colors: [Color(hex: 0xC9E9FF), Color(hex: 0xE3F7EC)]), startPoint: .zero, endPoint: CGPoint(x: w, y: h)))
            ctx.fill(Path(CGRect(x: 0, y: 106 * sy, width: w, height: 44 * sy)), with: .color(Color(hex: 0xA0CD91)))

            // Bamboo stalks
            for i in 0..<7 {
                let bx = (22 + CGFloat(i) * 46) * sx
                var stalk = Path()
                stalk.move(to: CGPoint(x: bx, y: 6 * sy))
                stalk.addLine(to: CGPoint(x: bx - 8 * sx, y: 132 * sy))
                ctx.stroke(stalk, with: .color(Color(hex: 0x6DA66F)), lineWidth: 3.5)
            }

            // Cute minimal panda head
            ctx.fill(Path(ellipseIn: CGRect(x: 122 * sx, y: 42 * sy, width: 28 * sx, height: 28 * sy)), with: .color(Color(hex: 0x233644)))
            ctx.fill(Path(ellipseIn: CGRect(x: 184 * sx, y: 42 * sy, width: 28 * sx, height: 28 * sy)), with: .color(Color(hex: 0x233644)))
            ctx.fill(Path(ellipseIn: CGRect(x: 130 * sx, y: 44 * sy, width: 74 * sx, height: 70 * sy)), with: .color(.white))
            ctx.fill(Path(ellipseIn: CGRect(x: 142 * sx, y: 68 * sy, width: 18 * sx, height: 18 * sy)), with: .color(Color(hex: 0x233644)))
            ctx.fill(Path(ellipseIn: CGRect(x: 174 * sx, y: 68 * sy, width: 18 * sx, height: 18 * sy)), with: .color(Color(hex: 0x233644)))
            ctx.fill(Path(ellipseIn: CGRect(x: 148 * sx, y: 74 * sy, width: 5 * sx, height: 5 * sy)), with: .color(.white))
            ctx.fill(Path(ellipseIn: CGRect(x: 180 * sx, y: 74 * sy, width: 5 * sx, height: 5 * sy)), with: .color(.white))
            ctx.fill(Path(ellipseIn: CGRect(x: 162 * sx, y: 86 * sy, width: 10 * sx, height: 7 * sy)), with: .color(Color(hex: 0x233644)))
        }
    }

    // MARK: - 5. 山野古建 (山西/西安/古建)
    private var ancientMountainArtwork: some View {
        Canvas { ctx, size in
            let w = size.width
            let h = size.height
            let sx = w / 320.0
            let sy = h / 150.0

            ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .linearGradient(Gradient(colors: [Color(hex: 0xFBE4D2), Color(hex: 0xF4EEFC), Color(hex: 0xE3F3FF)]), startPoint: .zero, endPoint: CGPoint(x: w, y: h)))
            ctx.fill(Path(ellipseIn: CGRect(x: 238 * sx, y: 16 * sy, width: 32 * sx, height: 32 * sy)), with: .color(Color(hex: 0xF5C65C)))

            var m1 = Path()
            m1.move(to: CGPoint(x: 0, y: 90 * sy))
            m1.addLine(to: CGPoint(x: 70 * sx, y: 36 * sy))
            m1.addLine(to: CGPoint(x: 150 * sx, y: 84 * sy))
            m1.addLine(to: CGPoint(x: 235 * sx, y: 30 * sy))
            m1.addLine(to: CGPoint(x: w, y: 86 * sy))
            m1.addLine(to: CGPoint(x: w, y: h))
            m1.addLine(to: CGPoint(x: 0, y: h))
            m1.closeSubpath()
            ctx.fill(m1, with: .color(Color(hex: 0xCBB5A4)))

            var m2 = Path()
            m2.move(to: CGPoint(x: 0, y: 112 * sy))
            m2.addLine(to: CGPoint(x: 96 * sx, y: 70 * sy))
            m2.addLine(to: CGPoint(x: 210 * sx, y: 108 * sy))
            m2.addLine(to: CGPoint(x: w, y: 78 * sy))
            m2.addLine(to: CGPoint(x: w, y: h))
            m2.addLine(to: CGPoint(x: 0, y: h))
            m2.closeSubpath()
            ctx.fill(m2, with: .color(Color(hex: 0x9C7E69)))

            // Ancient pagoda silhouette
            ctx.fill(Path(CGRect(x: 142 * sx, y: 66 * sy, width: 36 * sx, height: 54 * sy)), with: .color(Color(hex: 0x6E3F30)))
            for tier in 0..<3 {
                let ty = (68 + CGFloat(tier) * 16) * sy
                let tw = (46 + CGFloat(tier) * 10) * sx
                var eave = Path()
                eave.move(to: CGPoint(x: 160 * sx - tw / 2, y: ty))
                eave.addLine(to: CGPoint(x: 160 * sx, y: ty - 11 * sy))
                eave.addLine(to: CGPoint(x: 160 * sx + tw / 2, y: ty))
                eave.closeSubpath()
                ctx.fill(eave, with: .color(Color(hex: 0x4A2E25)))
            }
        }
    }

    // MARK: - 6. 滨海山海 (胶东/威海/青岛/海南)
    private var coastalSeaArtwork: some View {
        Canvas { ctx, size in
            let w = size.width
            let h = size.height
            let sx = w / 320.0
            let sy = h / 150.0

            ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .linearGradient(Gradient(colors: [Color(hex: 0xC6E8FF), Color(hex: 0xE7F6FF)]), startPoint: .zero, endPoint: CGPoint(x: 0, y: h)))
            ctx.fill(Path(ellipseIn: CGRect(x: 242 * sx, y: 14 * sy, width: 32 * sx, height: 32 * sy)), with: .color(Color(hex: 0xFFE6A1)))

            // Deep turquoise sea
            ctx.fill(
                Path(CGRect(x: 0, y: 88 * sy, width: w, height: 62 * sy)),
                with: .linearGradient(Gradient(colors: [Color(hex: 0x62C4D4), Color(hex: 0x2F85C8)]), startPoint: CGPoint(x: 0, y: 88 * sy), endPoint: CGPoint(x: 0, y: h))
            )

            // Coastal headland + lighthouse
            var cliff = Path()
            cliff.move(to: CGPoint(x: 0, y: 102 * sy))
            cliff.addQuadCurve(to: CGPoint(x: 118 * sx, y: 104 * sy), control: CGPoint(x: 60 * sx, y: 62 * sy))
            cliff.addLine(to: CGPoint(x: 0, y: 120 * sy))
            cliff.closeSubpath()
            ctx.fill(cliff, with: .color(Color(hex: 0x89C4A8)))

            ctx.fill(Path(CGRect(x: 56 * sx, y: 50 * sy, width: 12 * sx, height: 36 * sy)), with: .color(.white))
            ctx.fill(Path(CGRect(x: 54 * sx, y: 46 * sy, width: 16 * sx, height: 6 * sy)), with: .color(Color(hex: 0xE0604A)))

            // Sailboat
            var sail = Path()
            sail.move(to: CGPoint(x: 205 * sx, y: 98 * sy))
            sail.addLine(to: CGPoint(x: 222 * sx, y: 66 * sy))
            sail.addLine(to: CGPoint(x: 236 * sx, y: 98 * sy))
            sail.closeSubpath()
            ctx.fill(sail, with: .color(.white))
        }
    }

    // MARK: - 7. 云端直飞 (航空)
    private var cloudFlightArtwork: some View {
        Canvas { ctx, size in
            let w = size.width
            let h = size.height
            let sx = w / 320.0
            let sy = h / 150.0

            ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .linearGradient(Gradient(colors: [Color(hex: 0xC9E7FF), Color(hex: 0xEDE8FF), Color(hex: 0xFDF2EB)]), startPoint: .zero, endPoint: CGPoint(x: w, y: h)))

            // Fluffy clouds
            let clouds: [(CGFloat, CGFloat, CGFloat)] = [(46, 98, 44), (96, 106, 52), (220, 96, 48), (274, 108, 44)]
            for (cx, cy, r) in clouds {
                ctx.fill(Path(ellipseIn: CGRect(x: (cx - r / 2) * sx, y: (cy - r / 2) * sy, width: r * sx, height: r * 0.7 * sy)), with: .color(.white.opacity(0.88)))
            }

            // Dotted flight arc
            var arc = Path()
            arc.move(to: CGPoint(x: 34 * sx, y: 112 * sy))
            arc.addQuadCurve(to: CGPoint(x: 256 * sx, y: 54 * sy), control: CGPoint(x: 145 * sx, y: 38 * sy))
            ctx.stroke(arc, with: .color(Color(hex: 0x2865DA).opacity(0.55)), style: StrokeStyle(lineWidth: 2, dash: [5, 4]))

            // Minimal paper plane
            var plane = Path()
            plane.move(to: CGPoint(x: 244 * sx, y: 56 * sy))
            plane.addLine(to: CGPoint(x: 278 * sx, y: 44 * sy))
            plane.addLine(to: CGPoint(x: 256 * sx, y: 68 * sy))
            plane.closeSubpath()
            ctx.fill(plane, with: .color(Color(hex: 0x2865DA)))
        }
    }
}
