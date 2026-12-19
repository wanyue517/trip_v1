import CoreLocation
import SwiftUI

// MARK: - Official 34-Province China Vector Data Loader

struct ChinaProvinceFeature: Decodable, Identifiable {
    let adcode: String
    let name: String
    let shortName: String
    let center: [Double]?
    let polygons: [[[Double]]]

    var id: String { adcode.isEmpty ? name : adcode }

    /// Standard ray-casting point-in-polygon test in (lon, lat) space.
    func contains(lon: Double, lat: Double) -> Bool {
        for ring in polygons where ring.count >= 3 {
            var inside = false
            var j = ring.count - 1
            for i in 0..<ring.count {
                let xi = ring[i][0], yi = ring[i][1]
                let xj = ring[j][0], yj = ring[j][1]
                let intersects = ((yi > lat) != (yj > lat))
                    && (lon < (xj - xi) * (lat - yi) / ((yj - yi) == 0 ? 1e-9 : (yj - yi)) + xi)
                if intersects { inside.toggle() }
                j = i
            }
            if inside { return true }
        }
        return false
    }
}

private struct ChinaProvinceDataset: Decodable {
    let provinces: [ChinaProvinceFeature]
}

final class ChinaProvinceStore: @unchecked Sendable {
    static let shared = ChinaProvinceStore()
    let provinces: [ChinaProvinceFeature]

    private init() {
        if let url = Bundle.appAssets.url(forResource: "china_provinces", withExtension: "json"),
           let data = try? Data(contentsOf: url),
           let decoded = try? JSONDecoder().decode(ChinaProvinceDataset.self, from: data) {
            self.provinces = decoded.provinces
        } else {
            self.provinces = []
        }
    }

    /// Resolves which provinces are illuminated by the user's visited cities (point-in-polygon + name fallback).
    func litProvinceIds(for cities: [FootprintCity]) -> Set<String> {
        var lit = Set<String>()
        for city in cities {
            var matched = false
            if let lat = city.latitude, let lon = city.longitude, lat.isFinite, lon.isFinite {
                for prov in provinces {
                    if prov.contains(lon: lon, lat: lat) {
                        lit.insert(prov.id)
                        matched = true
                        break
                    }
                }
            }
            if !matched {
                let clean = city.cityName
                    .replacingOccurrences(of: "市", with: "")
                    .replacingOccurrences(of: "省", with: "")
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                if let byName = provinces.first(where: { $0.shortName == clean || $0.name.contains(clean) }) {
                    lit.insert(byName.id)
                }
            }
        }
        return lit
    }
}

// MARK: - Amap-Style Illuminated China Choropleth Footprint Map

public struct ChinaFootprintMapView: View {
    public let cities: [FootprintCity]
    public var height: CGFloat = 250
    public var allowExpand: Bool = true

    @State private var expanded = false

    public init(cities: [FootprintCity], height: CGFloat = 250, allowExpand: Bool = true) {
        self.cities = cities
        self.height = height
        self.allowExpand = allowExpand
    }

    private var provinces: [ChinaProvinceFeature] { ChinaProvinceStore.shared.provinces }
    private var litIds: Set<String> { ChinaProvinceStore.shared.litProvinceIds(for: cities) }

    public var body: some View {
        ZStack {
            ChinaChoroplethCanvas(
                provinces: provinces,
                litIds: litIds,
                cities: cities,
                interactive: false
            )

            // Top-left illuminated HUD pill
            VStack {
                HStack {
                    HStack(spacing: 6) {
                        Circle()
                            .fill(Color(hex: 0xFCD34D))
                            .frame(width: 7, height: 7)
                            .shadow(color: Color(hex: 0xFBBF24), radius: 5)
                        Text("已点亮 \(litIds.count) 省 · \(cities.count) 城")
                            .font(.system(size: 11.5, weight: .bold).monospacedDigit())
                            .foregroundStyle(Color(hex: 0xFEFCE8))
                    }
                    .padding(.horizontal, 11)
                    .padding(.vertical, 6)
                    .background(Color(hex: 0x0B1528).opacity(0.78))
                    .clipShape(Capsule())
                    .overlay(
                        Capsule().stroke(Color(hex: 0xFBBF24).opacity(0.45), lineWidth: 0.75)
                    )

                    Spacer()

                    if allowExpand {
                        Button { expanded = true } label: {
                            Image(systemName: "arrow.up.left.and.arrow.down.right")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(Color(hex: 0xE2E8F0))
                                .frame(width: 32, height: 32)
                                .background(Color(hex: 0x0B1528).opacity(0.75), in: Circle())
                                .overlay(Circle().stroke(Color(hex: 0x475569).opacity(0.6), lineWidth: 0.75))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("全屏足迹地图")
                    }
                }
                .padding(11)

                Spacer()

                HStack {
                    Spacer()
                    let pct = Int((Double(litIds.count) / 34.0 * 100.0).rounded())
                    Text("足迹覆盖 \(pct)%")
                        .font(.system(size: 10.5, weight: .semibold).monospacedDigit())
                        .foregroundStyle(Color(hex: 0x94A3B8))
                        .padding(.horizontal, 9)
                        .padding(.vertical, 4)
                        .background(Color(hex: 0x0B1528).opacity(0.68))
                        .clipShape(Capsule())
                }
                .padding(11)
            }
        }
        .frame(height: height)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous)
                .stroke(Color(hex: 0x334155).opacity(0.75), lineWidth: 1)
        )
        .shadow(color: Color(hex: 0x0B132B).opacity(0.24), radius: 14, x: 0, y: 6)
        .fullScreenCover(isPresented: $expanded) {
            NavigationStack {
                ZStack {
                    ChinaChoroplethCanvas(
                        provinces: provinces,
                        litIds: litIds,
                        cities: cities,
                        interactive: true
                    )
                    .ignoresSafeArea()

                    VStack {
                        Spacer()
                        HStack(spacing: 14) {
                            HStack(spacing: 6) {
                                Circle()
                                    .fill(Color(hex: 0xFCD34D))
                                    .frame(width: 8, height: 8)
                                    .shadow(color: Color(hex: 0xFBBF24), radius: 5)
                                Text("已点亮 \(litIds.count) / 34 省级行政区 · \(cities.count) 座城市")
                                    .font(.system(size: 13, weight: .bold).monospacedDigit())
                                    .foregroundStyle(Color(hex: 0xFEFCE8))
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(Color(hex: 0x0B1528).opacity(0.84))
                        .clipShape(Capsule())
                        .overlay(Capsule().stroke(Color(hex: 0xFBBF24).opacity(0.45), lineWidth: 0.75))
                        .padding(.bottom, 24)
                    }
                }
                .navigationTitle("中国点亮足迹")
                .navigationBarTitleDisplayMode(.inline)
                .toolbarColorScheme(.dark, for: .navigationBar)
                .toolbarBackground(Color(hex: 0x0A1328).opacity(0.92), for: .navigationBar)
                .toolbarBackground(.visible, for: .navigationBar)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("关闭") { expanded = false }
                            .foregroundStyle(Color(hex: 0xFCD34D))
                    }
                }
            }
        }
    }
}

// MARK: - Core China Vector Canvas with Pinch-to-Zoom & Pan

private struct ChinaChoroplethCanvas: View {
    let provinces: [ChinaProvinceFeature]
    let litIds: Set<String>
    let cities: [FootprintCity]
    let interactive: Bool

    @State private var zoom: CGFloat = 1.0
    @State private var lastZoom: CGFloat = 1.0
    @State private var offset: CGSize = .zero
    @State private var lastOffset: CGSize = .zero

    // Geographic bounds covering mainland China + Taiwan + Hainan with authentic latitude aspect ratio
    private let minLon: Double = 73.0
    private let maxLon: Double = 135.5
    private let minLat: Double = 17.8
    private let maxLat: Double = 53.8
    private let cosCenterLat: Double = 0.819 // cos(35°)

    private func project(lon: Double, lat: Double, in size: CGSize) -> CGPoint {
        let padX: CGFloat = interactive ? 18 : 14
        let padTop: CGFloat = interactive ? 90 : 32
        let padBottom: CGFloat = interactive ? 80 : 18
        let availW = max(1, size.width - padX * 2)
        let availH = max(1, size.height - padTop - padBottom)

        let geoW = (maxLon - minLon) * cosCenterLat
        let geoH = (maxLat - minLat)
        let scale = min(availW / CGFloat(geoW), availH / CGFloat(geoH))

        let mapW = CGFloat(geoW) * scale
        let mapH = CGFloat(geoH) * scale
        let originX = (size.width - mapW) / 2.0
        let originY = padTop + (availH - mapH) / 2.0

        let x = originX + CGFloat((lon - minLon) * cosCenterLat) * scale
        let y = originY + CGFloat(maxLat - lat) * scale
        return CGPoint(x: x, y: y)
    }

    private func buildPath(for prov: ChinaProvinceFeature, in size: CGSize) -> Path {
        var path = Path()
        for ring in prov.polygons where ring.count >= 3 {
            let first = project(lon: ring[0][0], lat: ring[0][1], in: size)
            path.move(to: first)
            for i in 1..<ring.count {
                path.addLine(to: project(lon: ring[i][0], lat: ring[i][1], in: size))
            }
            path.closeSubpath()
        }
        return path
    }

    var body: some View {
        GeometryReader { geo in
            ZStack {
                // 1. Deep Amap-style night-sky gradient backdrop + soft cosmic center glow
                LinearGradient(
                    colors: [Color(hex: 0x091122), Color(hex: 0x101E3A), Color(hex: 0x0B152A)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )

                RadialGradient(
                    colors: [
                        Color(hex: 0x1D4ED8).opacity(0.18),
                        Color(hex: 0x0F172A).opacity(0.0)
                    ],
                    center: .center,
                    startRadius: 10,
                    endRadius: max(geo.size.width, geo.size.height) * 0.65
                )

                // 2. Vector China Choropleth Canvas
                Canvas { context, size in
                    // Pass A: Unlit provinces (clean matte deep slate-navy silhouette + crisp boundaries)
                    let unlitFill = GraphicsContext.Shading.linearGradient(
                        Gradient(colors: [Color(hex: 0x1A2B4C), Color(hex: 0x162440)]),
                        startPoint: CGPoint(x: 0, y: 0),
                        endPoint: CGPoint(x: size.width, y: size.height)
                    )
                    let unlitBorder = Color(hex: 0x334E7A).opacity(0.85)

                    for prov in provinces where !litIds.contains(prov.id) {
                        let p = buildPath(for: prov, in: size)
                        context.fill(p, with: unlitFill)
                        context.stroke(p, with: .color(unlitBorder), lineWidth: 0.75)
                    }

                    // Pass B: Lit provinces (vibrant Amap-style luminous warm gold/amber fill + glowing border + outer bloom)
                    let litFill = GraphicsContext.Shading.linearGradient(
                        Gradient(colors: [Color(hex: 0xFCD34D), Color(hex: 0xF59E0B), Color(hex: 0xEA580C)]),
                        startPoint: CGPoint(x: size.width * 0.2, y: size.height * 0.15),
                        endPoint: CGPoint(x: size.width * 0.85, y: size.height * 0.85)
                    )

                    context.drawLayer { layerCtx in
                        layerCtx.addFilter(.shadow(color: Color(hex: 0xFBBF24).opacity(0.55), radius: 9, x: 0, y: 0))
                        for prov in provinces where litIds.contains(prov.id) {
                            let p = buildPath(for: prov, in: size)
                            layerCtx.fill(p, with: litFill)
                            layerCtx.stroke(p, with: .color(Color(hex: 0xFEF08A)), lineWidth: 1.25)
                        }
                    }

                    // Pass C: Subtle glowing golden travel arcs connecting lit cities
                    let validCities = cities.filter {
                        if let lat = $0.latitude, let lon = $0.longitude {
                            return lat.isFinite && lon.isFinite && lat >= 16 && lat <= 55 && lon >= 72 && lon <= 136
                        }
                        return false
                    }

                    if validCities.count >= 2 {
                        for idx in 0..<(validCities.count - 1) {
                            guard let lat1 = validCities[idx].latitude, let lon1 = validCities[idx].longitude,
                                  let lat2 = validCities[idx + 1].latitude, let lon2 = validCities[idx + 1].longitude else { continue }
                            let p1 = project(lon: lon1, lat: lat1, in: size)
                            let p2 = project(lon: lon2, lat: lat2, in: size)
                            let mid = CGPoint(
                                x: (p1.x + p2.x) * 0.5 - (p2.y - p1.y) * 0.16,
                                y: (p1.y + p2.y) * 0.5 + (p2.x - p1.x) * 0.16
                            )
                            var arc = Path()
                            arc.move(to: p1)
                            arc.addQuadCurve(to: p2, control: mid)
                            context.stroke(
                                arc,
                                with: .color(Color(hex: 0xFEF08A).opacity(0.75)),
                                style: StrokeStyle(lineWidth: 1.4, lineCap: .round, dash: [4, 3])
                            )
                        }
                    }

                    // Pass D: Glowing city star beacons & subtle labels
                    for city in validCities {
                        guard let lat = city.latitude, let lon = city.longitude else { continue }
                        let pt = project(lon: lon, lat: lat, in: size)

                        let haloRect = CGRect(x: pt.x - 9, y: pt.y - 9, width: 18, height: 18)
                        context.fill(
                            Path(ellipseIn: haloRect),
                            with: .radialGradient(
                                Gradient(colors: [Color.white.opacity(0.95), Color(hex: 0xFDE047).opacity(0.45), Color.clear]),
                                center: pt,
                                startRadius: 1,
                                endRadius: 9
                            )
                        )

                        let coreRect = CGRect(x: pt.x - 3, y: pt.y - 3, width: 6, height: 6)
                        context.fill(Path(ellipseIn: coreRect), with: .color(.white))
                        context.stroke(Path(ellipseIn: coreRect), with: .color(Color(hex: 0xD97706)), lineWidth: 1)

                        let label = Text(city.cityName)
                            .font(.system(size: interactive ? 11 : 9.5, weight: .bold))
                            .foregroundStyle(Color(hex: 0xFEFCE8))
                        context.draw(label, at: CGPoint(x: pt.x, y: pt.y - 11), anchor: .bottom)
                    }

                    // Pass E: Subtle lit province short-name labels in fullscreen mode
                    if interactive {
                        for prov in provinces where litIds.contains(prov.id) {
                            if let c = prov.center, c.count >= 2 {
                                let pt = project(lon: c[0], lat: c[1], in: size)
                                let txt = Text(prov.shortName)
                                    .font(.system(size: 10, weight: .semibold))
                                    .foregroundStyle(Color(hex: 0x1E293B).opacity(0.78))
                                context.draw(txt, at: pt, anchor: .center)
                            }
                        }
                    }
                }
                .scaleEffect(zoom)
                .offset(offset)
                .gesture(
                    SimultaneousGesture(
                        MagnificationGesture()
                            .onChanged { val in
                                zoom = min(3.8, max(1.0, lastZoom * val))
                            }
                            .onEnded { _ in
                                lastZoom = zoom
                                if zoom <= 1.02 {
                                    withAnimation(.spring(response: 0.3, dampingFraction: 0.85)) {
                                        zoom = 1.0
                                        lastZoom = 1.0
                                        offset = .zero
                                        lastOffset = .zero
                                    }
                                }
                            },
                        DragGesture()
                            .onChanged { val in
                                guard zoom > 1.02 else { return }
                                offset = CGSize(
                                    width: lastOffset.width + val.translation.width,
                                    height: lastOffset.height + val.translation.height
                                )
                            }
                            .onEnded { _ in
                                lastOffset = offset
                            }
                    ),
                    including: interactive ? .all : .none
                )
            }
        }
    }
}
