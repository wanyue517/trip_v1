import SwiftUI

private struct SheetContentHeightKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

/// Automatically sizes a bottom sheet to its exact intrinsic content height (zero wasted bottom whitespace),
/// capped cleanly at `maxFraction` of screen height with a rounded 24pt top radius and drag indicator.
public struct FitContentSheetModifier: ViewModifier {
    let minHeight: CGFloat
    let maxFraction: CGFloat
    @State private var measuredHeight: CGFloat = 0

    public init(minHeight: CGFloat = 220, maxFraction: CGFloat = 0.86) {
        self.minHeight = minHeight
        self.maxFraction = maxFraction
    }

    public func body(content: Content) -> some View {
        let maxHeight = UIScreen.main.bounds.height * maxFraction
        let resolved = measuredHeight > 0
            ? min(max(measuredHeight, minHeight), maxHeight)
            : min(max(340, minHeight), maxHeight)

        content
            .background(
                GeometryReader { geo in
                    Color.clear
                        .preference(key: SheetContentHeightKey.self, value: geo.size.height)
                }
            )
            .onPreferenceChange(SheetContentHeightKey.self) { height in
                if height > 20, abs(height - measuredHeight) > 2 {
                    measuredHeight = height
                }
            }
            .presentationDetents([.height(resolved)])
            .presentationDragIndicator(.visible)
            .presentationCornerRadius(24)
    }
}

public extension View {
    /// Hugs sheet height to its content (for VStack / ScrollView sheets without Form).
    func fitContentSheet(minHeight: CGFloat = 220, maxFraction: CGFloat = 0.86) -> some View {
        modifier(FitContentSheetModifier(minHeight: minHeight, maxFraction: maxFraction))
    }

    /// Compact fixed-fraction detent for NavigationStack+Form sheets so they don't leave giant blank space.
    func compactFormSheet(height: CGFloat = 380, expandable: Bool = true) -> some View {
        let detents: Set<PresentationDetent> = expandable ? [.height(height), .large] : [.height(height)]
        return self
            .presentationDetents(detents)
            .presentationDragIndicator(.visible)
            .presentationCornerRadius(24)
    }
}
