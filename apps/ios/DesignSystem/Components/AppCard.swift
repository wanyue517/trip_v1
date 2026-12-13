import SwiftUI

public struct AppCard<Content: View>: View {
    private let padding: CGFloat
    private let cornerRadius: CGFloat
    private let content: Content

    public init(
        padding: CGFloat = AppSpacing.lg,
        cornerRadius: CGFloat = AppRadius.xl,
        @ViewBuilder content: () -> Content
    ) {
        self.padding = padding
        self.cornerRadius = cornerRadius
        self.content = content()
    }

    public var body: some View {
        content
            .padding(padding)
            .background(AppColor.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
            .shadow(color: AppColor.textPrimary.opacity(0.07), radius: 14, x: 0, y: 6)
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
                    .font(.system(size: 12, weight: .semibold))
            }
            Text(text)
                .font(AppFont.labelMd)
                .lineLimit(1)
        }
        .foregroundStyle(fgColor)
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
        .background(bgColor)
        .clipShape(Capsule())
    }

    private var fgColor: Color {
        switch tone {
        case .primary: return AppColor.onPrimaryContainer
        case .secondary: return AppColor.onSecondaryContainer
        case .lavender: return AppColor.onLavenderContainer
        case .success: return AppColor.success
        case .warning: return AppColor.warning
        case .neutral: return AppColor.textPrimary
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
