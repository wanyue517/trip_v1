import SwiftUI

public struct AIVoiceButton: View {
    @Binding var isHolding: Bool
    let onPressDown: () -> Void
    let onRelease: () -> Void

    @State private var breathe = false

    public init(
        isHolding: Binding<Bool>,
        onPressDown: @escaping () -> Void,
        onRelease: @escaping () -> Void
    ) {
        self._isHolding = isHolding
        self.onPressDown = onPressDown
        self.onRelease = onRelease
    }

    public var body: some View {
        VStack(spacing: 6) {
            ZStack {
                Circle()
                    .fill(AppColor.aiGradient01)
                    .frame(width: 84, height: 84)
                    .opacity(isHolding ? 0.52 : (breathe ? 0.22 : 0.42))
                    .scaleEffect(isHolding ? 1.22 : (breathe ? 1.12 : 0.96))
                    .animation(.easeInOut(duration: isHolding ? 0.45 : 2.1).repeatForever(autoreverses: true), value: breathe)

                Circle()
                    .fill(AppColor.aiGradient01)
                    .frame(width: 66, height: 66)
                    .shadow(color: AppColor.skyBlue.opacity(0.36), radius: 14, x: 0, y: 6)
                    .overlay(
                        Image(systemName: isHolding ? "waveform" : "mic.fill")
                            .font(.system(size: 26, weight: .semibold))
                            .foregroundStyle(.white)
                    )
                    .scaleEffect(isHolding ? 0.94 : 1.0)
                    .animation(.spring(response: 0.25, dampingFraction: 0.7), value: isHolding)
            }
            .contentShape(Circle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { _ in
                        if !isHolding {
                            isHolding = true
                            onPressDown()
                        }
                    }
                    .onEnded { _ in
                        if isHolding {
                            isHolding = false
                            onRelease()
                        }
                    }
            )
            .onAppear { breathe = true }

            Text(isHolding ? "聆听中" : "语音")
                .font(AppFont.labelSm)
                .foregroundStyle(AppColor.textSecondary)
                .padding(.horizontal, 12)
                .padding(.vertical, 4)
                .background(Color.white.opacity(0.95))
                .clipShape(Capsule())
                .shadow(color: AppColor.textPrimary.opacity(0.08), radius: 6, x: 0, y: 2)
        }
    }
}

struct VoiceGlow: View {
    var body: some View {
        AppVectorIcon(.mic, size: 22)
            .foregroundStyle(.white)
            .frame(width: 44, height: 44)
            .background(AppColor.aiGradient01, in: Circle())
            .shadow(color: AppColor.softLavender.opacity(0.46), radius: 8, y: 3)
            .accessibilityLabel("语音输入")
    }
}
