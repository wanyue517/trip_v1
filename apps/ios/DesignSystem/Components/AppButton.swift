import SwiftUI

public enum AppButtonVariant {
    case primary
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
            HStack(spacing: 8) {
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
                        .font(.system(size: 16, weight: .semibold))
                }
            }
            .foregroundStyle(foregroundColor)
            .frame(maxWidth: fullWidth ? .infinity : nil)
            .frame(minHeight: 48)
            .padding(.horizontal, 18)
            .background(backgroundView)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
            .opacity(isDisabled ? 0.5 : 1.0)
        }
        .buttonStyle(.plain)
        .disabled(isDisabled || isLoading)
    }

    private var foregroundColor: Color {
        switch variant {
        case .primary, .danger, .aiGradient: return .white
        case .secondary: return AppColor.onPrimaryContainer
        case .ghost: return AppColor.textSecondary
        }
    }

    @ViewBuilder
    private var backgroundView: some View {
        switch variant {
        case .primary:
            AppColor.primary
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
