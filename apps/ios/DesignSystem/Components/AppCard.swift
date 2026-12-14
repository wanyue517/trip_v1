import SwiftUI

public enum AppCardStyle {
    /// Clean white card with subtle 0.5pt hairline border and zero heavy shadow (default for lists & secondary sections)
    case standard
    /// Primary focus / hero card with light elevation
    case elevated
    /// Flat tonal container for nested strips or metadata
    case subtle
}

public struct AppCard<Content: View>: View {
    private let padding: CGFloat
    private let cornerRadius: CGFloat
    private let style: AppCardStyle
    private let content: Content

    public init(
        padding: CGFloat = AppSpacing.lg,
        cornerRadius: CGFloat = AppRadius.lg,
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
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .stroke(style == .subtle ? Color.clear : AppColor.borderSubtle.opacity(0.85), lineWidth: 0.75)
            )
            .shadow(
                color: style == .elevated ? AppColor.textPrimary.opacity(0.05) : Color.clear,
                radius: style == .elevated ? 12 : 0,
                x: 0,
                y: style == .elevated ? 4 : 0
            )
    }
}

public enum AppTagTone {
    case primary
    case secondary
    case lavender
    case success
    case warning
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
                    .font(.system(size: 11, weight: .semibold))
            }
            Text(text)
                .font(AppFont.labelSm)
                .lineLimit(1)
        }
        .fixedSize(horizontal: true, vertical: false)
        .foregroundStyle(fgColor)
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(bgColor)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
    }

    private var fgColor: Color {
        switch tone {
        case .primary: return AppColor.onPrimaryContainer
        case .secondary: return AppColor.onSecondaryContainer
        case .lavender: return AppColor.onLavenderContainer
        case .success: return AppColor.success
        case .warning: return AppColor.warning
        case .neutral: return AppColor.textSecondary
        }
    }

    private var bgColor: Color {
        switch tone {
        case .primary: return AppColor.primaryContainer
        case .secondary: return AppColor.secondaryContainer
        case .lavender: return AppColor.lavenderContainer
        case .success: return AppColor.successContainer
        case .warning: return AppColor.warningContainer
        case .neutral: return AppColor.bgSoft
        }
    }
}
