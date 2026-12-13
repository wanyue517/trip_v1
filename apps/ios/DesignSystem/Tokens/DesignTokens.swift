import SwiftUI

public enum AppColor {
    // Brand & Accent
    public static let skyBlue = Color(hex: 0x3B82F6)
    public static let skyBlueHover = Color(hex: 0x2563EB)
    public static let mintTeal = Color(hex: 0x10B981)
    public static let sunlightOrange = Color(hex: 0xF59E0B)
    public static let softLavender = Color(hex: 0x8B5CF6)

    // Semantic Colors (clean, restrained contrast)
    public static let primary = Color(hex: 0x1D63ED)
    public static let primaryContainer = Color(hex: 0xEEF4FF)
    public static let onPrimaryContainer = Color(hex: 0x1E40AF)

    public static let secondary = Color(hex: 0x0D7A68)
    public static let secondaryContainer = Color(hex: 0xECFDF5)
    public static let onSecondaryContainer = Color(hex: 0x065F46)

    public static let lavenderContainer = Color(hex: 0xF5F3FF)
    public static let onLavenderContainer = Color(hex: 0x5B21B6)

    // Neutrals (crisp Apple/Meituan-style neutral hierarchy)
    public static let textPrimary = Color(hex: 0x111827)
    public static let textSecondary = Color(hex: 0x6B7280)
    public static let textTertiary = Color(hex: 0x9CA3AF)
    public static let borderSubtle = Color(hex: 0xE5E7EB)
    public static let surfaceCard = Color.white
    public static let bgPage = Color(hex: 0xF5F6F8)
    public static let bgSoft = Color(hex: 0xF3F4F6)

    // Functional
    public static let success = Color(hex: 0x15803D)
    public static let successContainer = Color(hex: 0xDCFCE7)
    public static let warning = Color(hex: 0xB45309)
    public static let warningContainer = Color(hex: 0xFEF3C7)
    public static let error = Color(hex: 0xDC2626)
    public static let errorContainer = Color(hex: 0xFEE2E2)

    // Subtle Accent Gradients (only for primary AI CTA)
    public static let aiGradient01 = LinearGradient(
        colors: [Color(hex: 0x1D63ED), Color(hex: 0x3B82F6)],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )

    public static let aiHeroBackground = LinearGradient(
        colors: [Color.white, Color(hex: 0xF8FAFF)],
        startPoint: .top,
        endPoint: .bottom
    )
}

public enum AppFont {
    public static let headlineLg = Font.system(size: 26, weight: .bold)
    public static let headlineMd = Font.system(size: 21, weight: .bold)
    public static let titleLg = Font.system(size: 17, weight: .semibold)
    public static let bodyLg = Font.system(size: 16, weight: .medium)
    public static let bodyMd = Font.system(size: 15, weight: .regular)
    public static let bodySm = Font.system(size: 13.5, weight: .regular)
    public static let labelLg = Font.system(size: 15, weight: .semibold)
    public static let labelMd = Font.system(size: 13.5, weight: .medium)
    public static let labelSm = Font.system(size: 12, weight: .regular)
    public static let monoMd = Font.system(size: 18, weight: .bold, design: .rounded)
}

public enum AppRadius {
    public static let sm: CGFloat = 8
    public static let md: CGFloat = 12
    public static let lg: CGFloat = 16
    public static let xl: CGFloat = 18
    public static let xxl: CGFloat = 22
}

public enum AppSpacing {
    public static let xs: CGFloat = 4
    public static let sm: CGFloat = 8
    public static let md: CGFloat = 12
    public static let lg: CGFloat = 16
    public static let pageMargin: CGFloat = 16
    public static let xl: CGFloat = 20
}

public extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}
