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
    public var photoAssetName: String {
        switch self {
        case .road: return "photo_journey"
        default: return "photo_\(rawValue)"
        }
    }

    public var assetName: String {
        photoAssetName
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
            if mode == "DRIVE" || mode == "CHARTER" || mode == "BUS" { return .road }
            if mode == "FLIGHT" { return .plane }
            if mode == "FERRY" || mode == "SHIP" || mode == "CRUISE" { return .coast }
            if mode == "HSR" || mode == "TRAIN" || mode == "RAIL" || mode == "INTERCITY" { return .train }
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
                localPhotoView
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

    @ViewBuilder
    private var localPhotoView: some View {
        #if canImport(UIKit)
        if let uiImg = UIImage(named: scene.photoAssetName, in: .appAssets, compatibleWith: nil)
            ?? UIImage(named: "photo_journey", in: .appAssets, compatibleWith: nil) {
            Image(uiImage: uiImg)
                .resizable()
                .aspectRatio(contentMode: .fill)
        } else {
            AppColor.homeBannerGradient
        }
        #else
        Image(scene.photoAssetName, bundle: .appAssets)
            .resizable()
            .aspectRatio(contentMode: .fill)
        #endif
    }
}

public extension Bundle {
    /// Resolves Assets.car seamlessly across both Xcode builds (Bundle.main) and SwiftPM/xcross builds (Bundle.module).
    static var appAssets: Bundle {
        #if SWIFT_PACKAGE
        return .module
        #else
        return .main
        #endif
    }
}

/// V2.1 Official 16 Linear Functional Icons (`stitch_ui/qinglv-light-roaming-v2/assets/icons/`).
public enum AppIconName: String, Sendable {
    case train, plane, bed, food, pin, camera, wallet, list, share, spark, mic, nav, car, cloud, lock, check

    public var assetName: String { "ic_\(rawValue)" }

    public var fallbackSymbol: String {
        switch self {
        case .train: return "tram.fill"
        case .plane: return "airplane"
        case .bed: return "bed.double.fill"
        case .food: return "fork.knife"
        case .pin: return "mappin.and.ellipse"
        case .camera: return "camera.fill"
        case .wallet: return "yensign.circle"
        case .list: return "checklist"
        case .share: return "person.2.fill"
        case .spark: return "sparkles"
        case .mic: return "mic.fill"
        case .nav: return "location.north.line.fill"
        case .car: return "car.fill"
        case .cloud: return "cloud.sun.fill"
        case .lock: return "lock.fill"
        case .check: return "checkmark.circle.fill"
        }
    }
}

public struct AppVectorIcon: View {
    public let name: AppIconName
    public let size: CGFloat

    public init(_ name: AppIconName, size: CGFloat = 20) {
        self.name = name
        self.size = size
    }

    public var body: some View {
        if UIImage(named: name.assetName, in: .appAssets, with: nil) != nil {
            Image(name.assetName, bundle: .appAssets)
                .renderingMode(.template)
                .resizable()
                .aspectRatio(contentMode: .fit)
                .frame(width: size, height: size)
        } else {
            Image(systemName: name.fallbackSymbol)
                .font(.system(size: size * 0.85, weight: .medium))
                .frame(width: size, height: size)
        }
    }
}
