import SwiftUI

public enum AppColor {
    // Brand & Accent (matching stitch_ui/ai.md & UI Spec V1.0)
    public static let skyBlue = Color(hex: 0x4B8BFF)
    public static let skyBlueHover = Color(hex: 0x3E7BEB)
    public static let mintTeal = Color(hex: 0x3FD6BE)
    public static let sunlightOrange = Color(hex: 0xFFB45A)
    public static let softLavender = Color(hex: 0xB78CFF)

    // Semantic WCAG AA Colors
    public static let primary = Color(hex: 0x0057C0)
    public static let primaryContainer = Color(hex: 0xEDF0FF)
    public static let onPrimaryContainer = Color(hex: 0x004397)

    public static let secondary = Color(hex: 0x006B5D)
    public static let secondaryContainer = Color(hex: 0xB6FFEE)
    public static let onSecondaryContainer = Color(hex: 0x005046)

    public static let lavenderContainer = Color(hex: 0xF7EDFF)
    public static let onLavenderContainer = Color(hex: 0x582C9B)

    // Neutrals
    public static let textPrimary = Color(hex: 0x1F2A37)
    public static let textSecondary = Color(hex: 0x5B677A)
    public static let textTertiary = Color(hex: 0x8994A3)
    public static let borderSubtle = Color(hex: 0xE8EDF5)
    public static let surfaceCard = Color.white
    public static let bgPage = Color(hex: 0xF6F9FC)
    public static let bgSoft = Color(hex: 0xEEF5FF)

    // Functional
    public static let success = Color(hex: 0x1A8257)
    public static let successContainer = Color(hex: 0xC0FFD7)
    public static let warning = Color(hex: 0x946B2D)
    public static let warningContainer = Color(hex: 0xFFEEDC)
    public static let error = Color(hex: 0xAD2E41)
    public static let errorContainer = Color(hex: 0xFFEDEC)

    // AI Gradients
    public static let aiGradient01 = LinearGradient(
        colors: [Color(hex: 0x69A8FF), Color(hex: 0x7B8CFF), Color(hex: 0x65E4D8)],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )

    public static let aiHeroBackground = LinearGradient(
        colors: [primaryContainer, Color.white, secondaryContainer.opacity(0.65)],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )
}

public enum AppFont {
    public static let headlineLg = Font.system(size: 28, weight: .bold)
    public static let headlineMd = Font.system(size: 22, weight: .bold)
    public static let titleLg = Font.system(size: 18, weight: .semibold)
    public static let bodyLg = Font.system(size: 16, weight: .medium)
    public static let bodyMd = Font.system(size: 16, weight: .regular)
    public static let bodySm = Font.system(size: 14, weight: .regular)
    public static let labelLg = Font.system(size: 16, weight: .semibold)
    public static let labelMd = Font.system(size: 14, weight: .medium)
    public static let labelSm = Font.system(size: 13, weight: .regular)
    public static let monoMd = Font.system(size: 16, weight: .semibold, design: .rounded)
}

public enum AppRadius {
    public static let sm: CGFloat = 10
    public static let md: CGFloat = 14
    public static let lg: CGFloat = 18
    public static let xl: CGFloat = 24
    public static let xxl: CGFloat = 28
}

public enum AppSpacing {
    public static let xs: CGFloat = 4
    public static let sm: CGFloat = 8
    public static let md: CGFloat = 12
    public static let lg: CGFloat = 16
    public static let pageMargin: CGFloat = 20
    public static let xl: CGFloat = 24
}

public extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}
