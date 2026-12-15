import SwiftUI

/// Unified Design Tokens (轻旅 Light Blue Gradient System)
/// Strictly enforces consistent colors, typography, radii, spacing, and borderless elevation.
public enum AppColor {
    // Decorative Accent Palette
    public static let skyBlue = Color(hex: 0x3B82F6)
    public static let skyBlueHover = Color(hex: 0x1D4ED8)
    public static let mintTeal = Color(hex: 0x10B981)
    public static let sunlightOrange = Color(hex: 0xEA580C)
    public static let softLavender = Color(hex: 0x7C6AF6)
    public static let warmSun = Color(hex: 0xF59E0B)

    // Semantic Colors
    public static let primary = Color(hex: 0x2563EB)
    public static let primaryPressed = Color(hex: 0x1D4ED8)
    public static let primaryContainer = Color(hex: 0xEFF6FF)
    public static let onPrimaryContainer = Color(hex: 0x1D4ED8)

    public static let secondary = Color(hex: 0x0D9488)
    public static let secondaryContainer = Color(hex: 0xE6F7F2)
    public static let onSecondaryContainer = Color(hex: 0x0F766E)

    public static let emeraldAction = Color(hex: 0x10A37F)
    public static let emeraldActionEnd = Color(hex: 0x0D9488)

    public static let orange = Color(hex: 0xEA580C)
    public static let orangeContainer = Color(hex: 0xFFF3EB)

    public static let lavenderContainer = Color(hex: 0xF3F0FF)
    public static let onLavenderContainer = Color(hex: 0x6D28D9)

    // Neutrals (Airy Ice-Blue Canvas)
    public static let textPrimary = Color(hex: 0x0F172A)
    public static let textSecondary = Color(hex: 0x64748B)
    public static let textTertiary = Color(hex: 0x94A3B8)
    public static let borderSubtle = Color(hex: 0xE2E8F0)
    public static let controlBorder = Color(hex: 0xCBD5E1)
    public static let surfaceCard = Color.white
    public static let bgPage = Color(hex: 0xF3F7FD)
    public static let bgSoft = Color(hex: 0xEEF4FC)
    public static let userBubble = Color(hex: 0xD6E9FF)

    // Functional
    public static let success = Color(hex: 0x0D9488)
    public static let successContainer = Color(hex: 0xE6F7F2)
    public static let warning = Color(hex: 0xB45309)
    public static let warningContainer = Color(hex: 0xFEF3C7)
    public static let error = Color(hex: 0xDC2626)
    public static let errorContainer = Color(hex: 0xFEE2E2)

    // Elevation Shadows (Soft borderless depth)
    public static let shadowCard = Color(hex: 0x1E3A5F).opacity(0.055)
    public static let shadowControl = Color(hex: 0x0F172A).opacity(0.07)
    public static let shadowPrimary = Color(hex: 0x2563EB).opacity(0.24)
    public static let shadowEmerald = Color(hex: 0x0D9488).opacity(0.24)

    // Gradients
    public static let primaryGradient = LinearGradient(
        colors: [Color(hex: 0x3B82F6), Color(hex: 0x1D4ED8)],
        startPoint: .leading,
        endPoint: .trailing
    )

    public static let emeraldGradient = LinearGradient(
        colors: [Color(hex: 0x10B981), Color(hex: 0x0D9488)],
        startPoint: .leading,
        endPoint: .trailing
    )

    public static let aiGradient01 = LinearGradient(
        colors: [Color(hex: 0x3B82F6), Color(hex: 0x2563EB)],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )

    public static let aiHeroBackground = LinearGradient(
        stops: [
            .init(color: Color(hex: 0xE4F0FF), location: 0.0),
            .init(color: Color(hex: 0xEEF5FF), location: 0.55),
            .init(color: Color(hex: 0xF3F7FD), location: 1.0)
        ],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )

    public static let homeBannerGradient = LinearGradient(
        stops: [
            .init(color: Color(hex: 0xDFEEFF), location: 0.0),
            .init(color: Color(hex: 0xC4DFFF), location: 0.58),
            .init(color: Color(hex: 0xAED2FF), location: 1.0)
        ],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )

    public static let illustrationSky = LinearGradient(
        stops: [
            .init(color: Color(hex: 0xD8EBFF), location: 0.0),
            .init(color: Color(hex: 0xECF4FF), location: 0.55),
            .init(color: Color(hex: 0xE6F7F2), location: 1.0)
        ],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )
}

/// Strict Unified Typography System — NEVER use ad-hoc `.font(.system(...))` in views.
public enum AppFont {
    public static let brand = Font.system(size: 25, weight: .bold, design: .rounded)
    public static let hero = Font.system(size: 26, weight: .bold)
    public static let headlineLg = Font.system(size: 22, weight: .bold)
    public static let headlineMd = Font.system(size: 19, weight: .bold)
    public static let sectionTitle = Font.system(size: 18, weight: .bold)
    public static let navTitle = Font.system(size: 17, weight: .semibold)
    public static let titleLg = Font.system(size: 17, weight: .bold)
    public static let cardTitle = Font.system(size: 16, weight: .semibold)
    public static let bodyLg = Font.system(size: 15, weight: .medium)
    public static let bodyMd = Font.system(size: 15, weight: .regular)
    public static let bodySm = Font.system(size: 13.5, weight: .regular)
    public static let labelLg = Font.system(size: 15, weight: .semibold)
    public static let labelMd = Font.system(size: 13.5, weight: .semibold)
    public static let labelSm = Font.system(size: 12.5, weight: .medium)
    public static let caption = Font.system(size: 12, weight: .regular)
    public static let captionBold = Font.system(size: 12, weight: .semibold)
    public static let micro = Font.system(size: 11, weight: .semibold)
    public static let monoMd = Font.system(size: 18, weight: .bold, design: .rounded).monospacedDigit()
    public static let priceMd = Font.system(size: 16, weight: .bold, design: .rounded).monospacedDigit()
    public static let priceLg = Font.system(size: 23, weight: .bold, design: .rounded).monospacedDigit()
    public static let amountHero = Font.system(size: 28, weight: .bold, design: .rounded).monospacedDigit()
}

public enum AppRadius {
    public static let sm: CGFloat = 10
    public static let md: CGFloat = 14
    public static let lg: CGFloat = 18
    public static let xl: CGFloat = 22
    public static let xxl: CGFloat = 26
}

public enum AppSpacing {
    public static let xs: CGFloat = 4
    public static let sm: CGFloat = 8
    public static let md: CGFloat = 12
    public static let lg: CGFloat = 16
    public static let pageMargin: CGFloat = 16
    public static let xl: CGFloat = 20
    public static let section: CGFloat = 24
}

public extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }

    static func fromHexString(_ raw: String?, fallback: Color = AppColor.primary) -> Color {
        guard let raw else { return fallback }
        let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "#", with: "")
        guard cleaned.count == 6, let val = UInt32(cleaned, radix: 16) else { return fallback }
        return Color(hex: val)
    }
}
