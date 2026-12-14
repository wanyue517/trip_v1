import SwiftUI

/// V2.1 Official Travel Illustration Asset Catalog bindings (`stitch_ui/qinglv-light-roaming-v2/assets/illustrations/`).
/// Uses Xcode's native vector SVG asset compilation (`preserves-vector-representation: true`)
/// with `.aspectRatio(contentMode: .fill)` center cropping and optional real-photo `AsyncImage` overlay.
public enum TravelIllustrationScene: String, CaseIterable, Sendable {
    case jiangnan   // illus_jiangnan (江南水巷)
    case nanjing    // illus_nanjing  (金陵古城)
    case suzhou     // illus_suzhou   (苏州园林)
    case shanghai   // illus_shanghai (上海天际线)
    case train      // illus_train    (高铁漫游)
    case plane      // illus_plane    (云端飞行)
    case panda      // illus_panda    (竹林熊猫)
    case food       // illus_food     (旅行美食)
    case hotel      // illus_hotel    (旅途小住)
    case journey    // illus_journey  (一起出发)
    case road       // illus_road     (沿途自驾)
    case museum     // illus_museum   (人文博物馆)

    // Semantic aliases preserved for existing callers
    public static var river: TravelIllustrationScene { .jiangnan }
    public static var city: TravelIllustrationScene { .shanghai }
    public static var mountain: TravelIllustrationScene { .nanjing }
    public static var coast: TravelIllustrationScene { .jiangnan }
    public static var flight: TravelIllustrationScene { .plane }

    public var assetName: String {
        "illus_\(rawValue)"
    }

    /// Automatically resolves the exact semantic V2.1 illustration for any city, theme, or transport mode.
    public static func resolve(
        themeName: String? = nil,
        routeSummary: String? = nil,
        primaryMode: String? = nil
    ) -> TravelIllustrationScene {
        let haystack = [themeName ?? "", routeSummary ?? ""].joined(separator: " ")
        if haystack.contains("南京") || haystack.contains("金陵") || haystack.contains("西安") || haystack.contains("洛阳") || haystack.contains("太原") || haystack.contains("大同") || haystack.contains("平遥") || haystack.contains("山西") || haystack.contains("古建") || haystack.contains("古城") {
            return .nanjing
        }
        if haystack.contains("苏州") || haystack.contains("园林") || haystack.contains("扬州") || haystack.contains("无锡") {
            return .suzhou
        }
        if haystack.contains("上海") || haystack.contains("北京") || haystack.contains("深圳") || haystack.contains("广州") || haystack.contains("香港") {
            return .shanghai
        }
        if haystack.contains("江南") || haystack.contains("杭州") || haystack.contains("乌镇") || haystack.contains("绍兴") || haystack.contains("大连") || haystack.contains("青岛") || haystack.contains("威海") || haystack.contains("三亚") || haystack.contains("厦门") {
            return .jiangnan
        }
        if haystack.contains("成都") || haystack.contains("重庆") || haystack.contains("乐山") || haystack.contains("巴蜀") || haystack.contains("四川") || haystack.contains("熊猫") {
            return .panda
        }
        if haystack.contains("博物馆") || haystack.contains("美术馆") || haystack.contains("纪念馆") || haystack.contains("遗址") {
            return .museum
        }
        if haystack.contains("美食") || haystack.contains("小吃") || haystack.contains("火锅") || haystack.contains("餐厅") || haystack.contains("夜市") {
            return .food
        }
        if haystack.contains("酒店") || haystack.contains("住宿") || haystack.contains("民宿") {
            return .hotel
        }
        if let mode = primaryMode?.uppercased() {
            if mode == "FLIGHT" { return .plane }
            if mode == "DRIVE" { return .road }
            if mode == "HSR" || mode == "TRAIN" || mode == "RAIL" { return .train }
        }
        return .jiangnan
    }

    public static func resolveForCity(_ cityName: String) -> TravelIllustrationScene {
        resolve(themeName: cityName, routeSummary: cityName, primaryMode: nil)
    }

    public static func resolveForPlanItem(type: String, title: String, cityName: String) -> TravelIllustrationScene? {
        switch type.uppercased() {
        case "FOOD":
            return .food
        case "HOTEL", "TRANSPORT", "TRANSFER":
            return nil // V2.1 S21 rule: do not force thumbnails on hotel/transport items
        default:
            if title.contains("博物") || title.contains("纪念馆") || title.contains("美术馆") || title.contains("遗址") {
                return .museum
            }
            return resolveForCity(cityName)
        }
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
        GeometryReader { geo in
            ZStack {
                Image(scene.assetName)
                    .resizable()
                    .aspectRatio(contentMode: .fill)
                    .frame(width: geo.size.width, height: geo.size.height)
                    .clipped()

                if let remoteURL {
                    AsyncImage(url: remoteURL) { phase in
                        if case .success(let image) = phase {
                            image
                                .resizable()
                                .aspectRatio(contentMode: .fill)
                                .frame(width: geo.size.width, height: geo.size.height)
                                .clipped()
                        }
                    }
                }
            }
        }
        .clipped()
        .accessibilityHidden(true)
    }
}

/// V2.1 Official 16 Linear Functional Icons (`stitch_ui/qinglv-light-roaming-v2/assets/icons/`).
public enum AppIconName: String, Sendable {
    case train, plane, bed, food, pin, camera, wallet, list, share, spark, mic, nav, car, cloud, lock, check

    public var assetName: String { "ic_\(rawValue)" }
}

public struct AppVectorIcon: View {
    public let name: AppIconName
    public let size: CGFloat

    public init(_ name: AppIconName, size: CGFloat = 20) {
        self.name = name
        self.size = size
    }

    public var body: some View {
        Image(name.assetName)
            .renderingMode(.template)
            .resizable()
            .aspectRatio(contentMode: .fit)
            .frame(width: size, height: size)
    }
}
