import SwiftUI

/// V2.1 artwork is the local fallback for server-provided covers.
public enum TravelIllustrationScene: String, CaseIterable, Sendable {
    case jiangnan, nanjing, suzhou, shanghai, xian, shanxi, chengdu, chongqing
    case coast, northeast, yunnan, train, plane, food, hotel, journey, museum, road

    public static var river: TravelIllustrationScene { .jiangnan }
    public static var city: TravelIllustrationScene { .shanghai }
    public static var mountain: TravelIllustrationScene { .shanxi }
    public static var panda: TravelIllustrationScene { .chengdu }
    public static var flight: TravelIllustrationScene { .plane }
    public var assetName: String {
        switch self {
        case .chengdu: return "illus_panda"
        case .xian, .shanxi, .chongqing, .coast, .northeast, .yunnan: return "illus_journey"
        default: return "illus_\(rawValue)"
        }
    }

    public static func resolve(
        themeName: String? = nil,
        routeSummary: String? = nil,
        primaryMode: String? = nil
    ) -> TravelIllustrationScene {
        let haystack = [themeName ?? "", routeSummary ?? ""].joined(separator: " ")
        if haystack.contains("哈尔滨") || haystack.contains("黑龙江") || haystack.contains("漠河") || haystack.contains("牡丹江") || haystack.contains("东北") || haystack.contains("吉林") || haystack.contains("长春") || haystack.contains("沈阳") {
            return .northeast
        }
        if haystack.contains("山西") || haystack.contains("平遥") || haystack.contains("大同") || haystack.contains("太原") || haystack.contains("晋") || haystack.contains("运城") || haystack.contains("晋中") {
            return .shanxi
        }
        if haystack.contains("西安") || haystack.contains("长安") || haystack.contains("陕西") || haystack.contains("洛阳") || haystack.contains("盛唐") {
            return .xian
        }
        if haystack.contains("重庆") || haystack.contains("山城") || haystack.contains("洪崖洞") {
            return .chongqing
        }
        if haystack.contains("成都") || haystack.contains("四川") || haystack.contains("巴蜀") || haystack.contains("乐山") || haystack.contains("熊猫") {
            return .chengdu
        }
        if haystack.contains("南京") || haystack.contains("金陵") {
            return .nanjing
        }
        if haystack.contains("苏州") || haystack.contains("园林") || haystack.contains("扬州") || haystack.contains("无锡") {
            return .suzhou
        }
        if haystack.contains("上海") || haystack.contains("外滩") || haystack.contains("深圳") || haystack.contains("广州") || haystack.contains("香港") {
            return .shanghai
        }
        if haystack.contains("威海") || haystack.contains("青岛") || haystack.contains("烟台") || haystack.contains("大连") || haystack.contains("胶东") || haystack.contains("三亚") || haystack.contains("厦门") || haystack.contains("海") {
            return .coast
        }
        if haystack.contains("云南") || haystack.contains("大理") || haystack.contains("丽江") || haystack.contains("昆明") || haystack.contains("洱海") {
            return .yunnan
        }
        if haystack.contains("江南") || haystack.contains("杭州") || haystack.contains("乌镇") || haystack.contains("绍兴") {
            return .jiangnan
        }
        if haystack.contains("北京") || haystack.contains("故宫") || haystack.contains("博物") || haystack.contains("美术馆") || haystack.contains("遗址") {
            return .museum
        }
        if haystack.contains("美食") || haystack.contains("小吃") || haystack.contains("火锅") || haystack.contains("餐厅") || haystack.contains("夜市") {
            return .food
        }
        if haystack.contains("酒店") || haystack.contains("住宿") || haystack.contains("民宿") {
            return .hotel
        }
        if let mode = primaryMode?.uppercased() {
            if mode == "DRIVE" { return .road }
            if mode == "FLIGHT" { return .plane }
            if mode == "HSR" || mode == "TRAIN" || mode == "RAIL" { return .train }
        }
        return .journey
    }

    public static func resolveForCity(_ cityName: String) -> TravelIllustrationScene {
        resolve(themeName: cityName, routeSummary: cityName, primaryMode: nil)
    }

    public static func resolveForPlanItem(type: String, title: String, cityName: String) -> TravelIllustrationScene? {
        switch type.uppercased() {
        case "FOOD":
            return .food
        case "HOTEL", "TRANSPORT", "TRANSFER":
            return nil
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
        .contentShape(Rectangle())
        .allowsHitTesting(false)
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
