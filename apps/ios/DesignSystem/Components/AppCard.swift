import SwiftUI

public enum AppCardStyle {
    /// Borderless pure white card with soft airy elevation shadow
    case standard
    /// Primary focus / hero card with slightly deeper airy shadow (still borderless)
    case elevated
    /// Flat tonal container for nested rows (borderless)
    case subtle
}

/// Unified borderless card container — NEVER wraps cards in outer border strokes.
public struct AppCard<Content: View>: View {
    private let padding: CGFloat
    private let cornerRadius: CGFloat
    private let style: AppCardStyle
    private let content: Content

    public init(
        padding: CGFloat = AppSpacing.lg,
        cornerRadius: CGFloat = AppRadius.xl,
        style: AppCardStyle = .standard,
        @ViewBuilder content: () -> Content
    ) {
        self.padding = padding
        self.cornerRadius = cornerRadius
        self.style = style
        self.content = content()
    }

    public var body: some View {
        let bg: Color = (style == .subtle) ? AppColor.bgSoft : AppColor.surfaceCard
        content
            .padding(padding)
            .background(bg)
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
            .shadow(
                color: style == .subtle ? .clear : AppColor.shadowCard,
                radius: style == .elevated ? 16 : 12,
                x: 0,
                y: style == .elevated ? 6 : 4
            )
    }
}

/// Selectable card (used in Plan Comparison & My Hotel search list).
/// Unselected: pure borderless white card; Selected: soft blue tint with crisp blue highlight.
public struct AppSelectableCard<Content: View>: View {
    private let isSelected: Bool
    private let padding: CGFloat
    private let cornerRadius: CGFloat
    private let content: Content

    public init(
        isSelected: Bool,
        padding: CGFloat = AppSpacing.md,
        cornerRadius: CGFloat = AppRadius.lg,
        @ViewBuilder content: () -> Content
    ) {
        self.isSelected = isSelected
        self.padding = padding
        self.cornerRadius = cornerRadius
        self.content = content()
    }

    public var body: some View {
        content
            .padding(padding)
            .background(isSelected ? AppColor.primaryContainer.opacity(0.82) : AppColor.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .stroke(isSelected ? AppColor.primary.opacity(0.65) : .clear, lineWidth: 1.25)
            )
            .shadow(color: AppColor.shadowCard, radius: 10, x: 0, y: 4)
    }
}

public enum AppTagTone {
    case primary
    case primarySolid
    case secondary
    case lavender
    case success
    case warning
    case orange
    case neutral
}

public struct AppTag: View {
    private let text: String
    private let icon: String?
    private let tone: AppTagTone

    public init(_ text: String, icon: String? = nil, tone: AppTagTone = .primary) {
        self.text = text
        self.icon = icon
        self.tone = tone
    }

    public var body: some View {
        HStack(spacing: 4) {
            if let icon {
                Image(systemName: icon)
                    .font(AppFont.micro)
            }
            Text(text)
                .font(AppFont.captionBold)
                .lineLimit(1)
        }
        .fixedSize(horizontal: true, vertical: false)
        .foregroundStyle(fgColor)
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(bgColor)
        .clipShape(Capsule())
    }

    private var fgColor: Color {
        switch tone {
        case .primary: return AppColor.onPrimaryContainer
        case .primarySolid: return .white
        case .secondary: return AppColor.onSecondaryContainer
        case .lavender: return AppColor.onLavenderContainer
        case .success: return AppColor.success
        case .warning: return AppColor.warning
        case .orange: return AppColor.orange
        case .neutral: return AppColor.textSecondary
        }
    }

    private var bgColor: Color {
        switch tone {
        case .primary: return AppColor.primaryContainer
        case .primarySolid: return AppColor.primary
        case .secondary: return AppColor.secondaryContainer
        case .lavender: return AppColor.lavenderContainer
        case .success: return AppColor.successContainer
        case .warning: return AppColor.warningContainer
        case .orange: return AppColor.orangeContainer
        case .neutral: return AppColor.bgSoft
        }
    }
}
