import SwiftUI

public enum AppButtonVariant {
    case primary
    case emerald
    case secondary
    case ghost
    case danger
    case aiGradient
}

public struct AppButton: View {
    private let title: String
    private let icon: String?
    private let variant: AppButtonVariant
    private let fullWidth: Bool
    private let isLoading: Bool
    private let isDisabled: Bool
    private let action: () -> Void

    public init(
        _ title: String,
        icon: String? = nil,
        variant: AppButtonVariant = .primary,
        fullWidth: Bool = false,
        isLoading: Bool = false,
        isDisabled: Bool = false,
        action: @escaping () -> Void
    ) {
        self.title = title
        self.icon = icon
        self.variant = variant
        self.fullWidth = fullWidth
        self.isLoading = isLoading
        self.isDisabled = isDisabled
        self.action = action
    }

    public var body: some View {
        Button(action: {
            if !isLoading && !isDisabled {
                action()
            }
        }) {
            HStack(spacing: 6) {
                if isLoading {
                    ProgressView()
                        .tint(foregroundColor)
                        .scaleEffect(0.85)
                }
                Text(title)
                    .font(AppFont.labelLg)
                    .lineLimit(1)
                    .fixedSize(horizontal: !fullWidth, vertical: false)
                if let icon, !isLoading {
                    Image(systemName: icon)
                        .font(AppFont.labelMd)
                }
            }
            .foregroundStyle(foregroundColor)
            .frame(maxWidth: fullWidth ? .infinity : nil)
            .frame(minHeight: 46)
            .padding(.horizontal, 18)
            .background(backgroundView)
            .clipShape(Capsule())
            .shadow(color: shadowColor, radius: 10, x: 0, y: 4)
            .opacity(isDisabled ? 0.5 : 1.0)
        }
        .buttonStyle(.plain)
        .disabled(isDisabled || isLoading)
    }

    private var foregroundColor: Color {
        switch variant {
        case .primary, .emerald, .danger, .aiGradient: return .white
        case .secondary: return AppColor.onPrimaryContainer
        case .ghost: return AppColor.textSecondary
        }
    }

    private var shadowColor: Color {
        switch variant {
        case .primary, .aiGradient: return AppColor.shadowPrimary
        case .emerald: return AppColor.shadowEmerald
        default: return .clear
        }
    }

    @ViewBuilder
    private var backgroundView: some View {
        switch variant {
        case .primary:
            AppColor.primaryGradient
        case .emerald:
            AppColor.emeraldGradient
        case .secondary:
            AppColor.primaryContainer
        case .ghost:
            AppColor.bgSoft
        case .danger:
            AppColor.error
        case .aiGradient:
            AppColor.aiGradient01
        }
    }
}

/// Borderless circular icon button (used in page headers: back, more, history, add, share, bell).
/// Pure white circle + soft elevation shadow, ZERO outer border ring.
public struct AppCircleIconButton: View {
    private let systemName: String
    private let tint: Color
    private let size: CGFloat
    private let action: () -> Void

    public init(
        systemName: String,
        tint: Color = AppColor.textPrimary,
        size: CGFloat = 40,
        action: @escaping () -> Void
    ) {
        self.systemName = systemName
        self.tint = tint
        self.size = size
        self.action = action
    }

    public var body: some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(AppFont.cardTitle)
                .foregroundStyle(tint)
                .frame(width: size, height: size)
                .background(AppColor.surfaceCard)
                .clipShape(Circle())
                .shadow(color: AppColor.shadowControl, radius: 8, x: 0, y: 3)
        }
        .buttonStyle(.plain)
    }
}

/// Borderless soft-tinted icon tile (used in category grids, quick actions, ledger rows).
public struct AppIconTile: View {
    private let systemName: String
    private let tint: Color
    private let background: Color
    private let size: CGFloat
    private let cornerRadius: CGFloat

    public init(
        systemName: String,
        tint: Color = AppColor.primary,
        background: Color = AppColor.primaryContainer,
        size: CGFloat = 44,
        cornerRadius: CGFloat = 14
    ) {
        self.systemName = systemName
        self.tint = tint
        self.background = background
        self.size = size
        self.cornerRadius = cornerRadius
    }

    public var body: some View {
        Image(systemName: systemName)
            .font(AppFont.headlineMd)
            .foregroundStyle(tint)
            .frame(width: size, height: size)
            .background(background)
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
    }
}
