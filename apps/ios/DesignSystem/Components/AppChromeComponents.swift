import SwiftUI

/// Unified borderless page header with circular white back button, centered title/subtitle, and trailing actions.
public struct AppPageHeader<Trailing: View>: View {
    private let title: String
    private let subtitle: String?
    private let showSparkle: Bool
    private let onBack: (() -> Void)?
    private let trailing: Trailing

    public init(
        title: String,
        subtitle: String? = nil,
        showSparkle: Bool = false,
        onBack: (() -> Void)? = nil,
        @ViewBuilder trailing: () -> Trailing = { EmptyView() }
    ) {
        self.title = title
        self.subtitle = subtitle
        self.showSparkle = showSparkle
        self.onBack = onBack
        self.trailing = trailing()
    }

    public var body: some View {
        ZStack {
            HStack(spacing: 4) {
                VStack(spacing: 2) {
                    HStack(spacing: 5) {
                        Text(title)
                            .font(AppFont.navTitle)
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                        if showSparkle {
                            Image(systemName: "sparkle")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.softLavender)
                        }
                    }
                    if let subtitle, !subtitle.isEmpty {
                        Text(subtitle)
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(1)
                    }
                }
            }
            .padding(.horizontal, 68)

            HStack {
                if let onBack {
                    AppCircleIconButton(systemName: "chevron.left", action: onBack)
                } else {
                    Color.clear.frame(width: 40, height: 40)
                }
                Spacer()
                trailing
            }
        }
        .padding(.horizontal, AppSpacing.pageMargin)
        .padding(.vertical, 8)
    }
}

/// Unified 3D transparent transport PNG renderer (backed by the 10 new assets in Assets.xcassets).
/// Supports horizontal flip (`flipped = true`) for right-to-left serpentine route rows.
public struct TransportArtworkView: View {
    public let mode: String
    public var width: CGFloat = 58
    public var height: CGFloat = 28
    public var flipped: Bool = false

    public init(mode: String, width: CGFloat = 58, height: CGFloat = 28, flipped: Bool = false) {
        self.mode = mode
        self.width = width
        self.height = height
        self.flipped = flipped
    }

    public static func assetName(for mode: String) -> String {
        let m = mode.uppercased()
        if m.contains("FLIGHT") || m.contains("AIR") || m.contains("PLANE") || m.contains("飞机") {
            return "transport_plane"
        }
        if m.contains("SLEEPER") || m.contains("NORMAL_TRAIN") || m.contains("TRAIN") && !m.contains("HSR") && !m.contains("HIGH") {
            return "transport_train"
        }
        if m.contains("HSR") || m.contains("RAIL") || m.contains("高铁") {
            return "transport_hsr"
        }
        if m.contains("INTERCITY") || m.contains("METRO") || m.contains("SUBWAY") || m.contains("地铁") || m.contains("城际") {
            return "transport_metro"
        }
        if m.contains("BUS") || m.contains("COACH") || m.contains("大巴") || m.contains("巴士") {
            return "transport_bus"
        }
        if m.contains("CHARTER") || m.contains("CARPOOL") || m.contains("包车") || m.contains("拼车") || m.contains("TAXI") || m.contains("打车") || m.contains("出租") {
            return "transport_taxi"
        }
        if m.contains("DRIVE") || m.contains("CAR") || m.contains("自驾") {
            return "transport_car"
        }
        if m.contains("FERRY") || m.contains("SHIP") || m.contains("CRUISE") || m.contains("渡轮") || m.contains("轮渡") || m.contains("邮轮") || m.contains("船") {
            return "transport_ferry"
        }
        if m.contains("EBIKE") || m.contains("BIKE") || m.contains("电瓶") || m.contains("骑行") {
            return "transport_ebike"
        }
        if m.contains("WALK") || m.contains("步行") {
            return "transport_walk"
        }
        return "transport_hsr"
    }

    public var body: some View {
        let name = Self.assetName(for: mode)
        Group {
            #if canImport(UIKit)
            if let img = UIImage(named: name, in: .appAssets, compatibleWith: nil) {
                Image(uiImage: img)
                    .resizable()
                    .scaledToFit()
            } else {
                fallbackSymbol
            }
            #else
            Image(name, bundle: .appAssets)
                .resizable()
                .scaledToFit()
            #endif
        }
        .frame(width: width, height: height)
        .scaleEffect(x: flipped ? -1 : 1, y: 1)
        .accessibilityHidden(true)
    }

    private var fallbackSymbol: some View {
        let visual = TransportModeVisual.from(mode)
        return Image(systemName: visual.symbol)
            .font(AppFont.labelLg)
            .foregroundStyle(visual.color)
    }
}

/// Unified capsule segmented control (used identically across TripPrep: 清单 | 账本 | 共享).
public struct AppSegmentedCapsuleBar<Selection: Hashable>: View {
    public struct Item: Identifiable {
        public let id: Selection
        public let title: String
        public let icon: String

        public init(id: Selection, title: String, icon: String) {
            self.id = id
            self.title = title
            self.icon = icon
        }
    }

    @Binding private var selection: Selection
    private let items: [Item]

    public init(selection: Binding<Selection>, items: [Item]) {
        self._selection = selection
        self.items = items
    }

    public var body: some View {
        HStack(spacing: 4) {
            ForEach(items) { item in
                let active = selection == item.id
                Button {
                    withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
                        selection = item.id
                    }
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: item.icon)
                            .font(AppFont.labelSm)
                        Text(item.title)
                            .font(AppFont.labelMd)
                            .lineLimit(1)
                    }
                    .foregroundStyle(active ? .white : AppColor.textSecondary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(
                        Group {
                            if active {
                                AppColor.primaryGradient
                            } else {
                                Color.clear
                            }
                        }
                    )
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(4)
        .background(AppColor.surfaceCard.opacity(0.92))
        .clipShape(Capsule())
        .shadow(color: AppColor.shadowCard, radius: 10, x: 0, y: 4)
    }
}

/// Unified borderless filter pill (`全部 4`, `省预算`, `高铁`, `多种交通`).
public struct AppFilterPill: View {
    public let title: String
    public let isSelected: Bool
    public var activeTone: Color = AppColor.secondary
    public let action: () -> Void

    public init(_ title: String, isSelected: Bool, activeTone: Color = AppColor.secondary, action: @escaping () -> Void) {
        self.title = title
        self.isSelected = isSelected
        self.activeTone = activeTone
        self.action = action
    }

    public var body: some View {
        Button(action: action) {
            Text(title)
                .font(AppFont.labelMd)
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)
                .foregroundStyle(isSelected ? .white : AppColor.textPrimary)
                .padding(.horizontal, 16)
                .padding(.vertical, 9)
                .background(isSelected ? activeTone : AppColor.surfaceCard)
                .clipShape(Capsule())
                .shadow(color: isSelected ? activeTone.opacity(0.22) : AppColor.shadowCard, radius: 8, x: 0, y: 3)
        }
        .buttonStyle(.plain)
    }
}
