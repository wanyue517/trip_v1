import SwiftUI

/// Design Tokens V2.0 (轻盈漫游 — Light Roaming)
/// Exact parity with docs/旅行App_DesignTokens_V2.0.json
public enum AppColor {
    // Decorative Accent Palette
    public static let skyBlue = Color(hex: 0x3478F6)
    public static let skyBlueHover = Color(hex: 0x1F50B2)
    public static let mintTeal = Color(hex: 0x36B69A)
    public static let sunlightOrange = Color(hex: 0xFF916B)
    public static let softLavender = Color(hex: 0xA18BEF)
    public static let warmSun = Color(hex: 0xF5C65C)

    // Semantic Colors (V2.0)
    public static let primary = Color(hex: 0x2865DA)
    public static let primaryPressed = Color(hex: 0x1F50B2)
    public static let primaryContainer = Color(hex: 0xE7F2FF)
    public static let onPrimaryContainer = Color(hex: 0x1F50B2)

    public static let secondary = Color(hex: 0x087D68)
    public static let secondaryContainer = Color(hex: 0xE5F6EF)
    public static let onSecondaryContainer = Color(hex: 0x087D68)

    public static let orange = Color(hex: 0xB9512A)
    public static let orangeContainer = Color(hex: 0xFFF0E5)

    public static let lavenderContainer = Color(hex: 0xF1EBFC)
    public static let onLavenderContainer = Color(hex: 0x7251C2)

    // Neutrals (Warm Light Roaming Canvas)
    public static let textPrimary = Color(hex: 0x19304A)
    public static let textSecondary = Color(hex: 0x64758B)
    public static let textTertiary = Color(hex: 0xA0AAB5)
    public static let borderSubtle = Color(hex: 0xE1E8EB)
    public static let controlBorder = Color(hex: 0x8795A3)
    public static let surfaceCard = Color.white
    public static let bgPage = Color(hex: 0xFAFBF9)
    public static let bgSoft = Color(hex: 0xEEF2F3)

    // Functional
    public static let success = Color(hex: 0x087D68)
    public static let successContainer = Color(hex: 0xE5F6EF)
    public static let warning = Color(hex: 0x95630B)
    public static let warningContainer = Color(hex: 0xFFF5D7)
    public static let error = Color(hex: 0xB42335)
    public static let errorContainer = Color(hex: 0xFDECEE)

    // V2.0 Gradients
    public static let aiGradient01 = LinearGradient(
        colors: [Color(hex: 0x2865DA), Color(hex: 0x6155D9)],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )

    public static let aiHeroBackground = LinearGradient(
        stops: [
            .init(color: Color(hex: 0xE3F3FF), location: 0.0),
            .init(color: Color(hex: 0xF1E8FF), location: 0.55),
            .init(color: Color(hex: 0xE1F8EF), location: 1.0)
        ],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )

    public static let illustrationSky = LinearGradient(
        stops: [
            .init(color: Color(hex: 0xC9E9FF), location: 0.0),
            .init(color: Color(hex: 0xF3EEFF), location: 0.55),
            .init(color: Color(hex: 0xE3F7EC), location: 1.0)
        ],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )
}

public enum AppFont {
    public static let hero = Font.system(size: 28, weight: .bold)
    public static let headlineLg = Font.system(size: 24, weight: .bold)
    public static let headlineMd = Font.system(size: 20, weight: .semibold)
    public static let titleLg = Font.system(size: 17, weight: .semibold)
    public static let bodyLg = Font.system(size: 16, weight: .medium)
    public static let bodyMd = Font.system(size: 16, weight: .regular)
    public static let bodySm = Font.system(size: 14, weight: .regular)
    public static let labelLg = Font.system(size: 16, weight: .semibold)
    public static let labelMd = Font.system(size: 14, weight: .medium)
    public static let labelSm = Font.system(size: 13, weight: .medium)
    public static let caption = Font.system(size: 12, weight: .regular)
    public static let monoMd = Font.system(size: 20, weight: .bold, design: .rounded).monospacedDigit()
    public static let priceLg = Font.system(size: 26, weight: .bold, design: .rounded).monospacedDigit()
}

public enum AppRadius {
    public static let sm: CGFloat = 8
    public static let md: CGFloat = 12
    public static let lg: CGFloat = 16
    public static let xl: CGFloat = 20
    public static let xxl: CGFloat = 24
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
