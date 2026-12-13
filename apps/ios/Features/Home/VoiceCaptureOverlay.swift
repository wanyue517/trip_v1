import SwiftUI

public struct VoiceCaptureOverlay: View {
    @Bindable var speechManager: SpeechCaptureManager
    let onCancel: () -> Void
    let onConfirm: (String) -> Void

    public var body: some View {
        ZStack {
            Color.black.opacity(0.42)
                .ignoresSafeArea()
                .onTapGesture {
                    if !speechManager.isListening {
                        onCancel()
                    }
                }

            VStack(spacing: AppSpacing.lg) {
                HStack(spacing: 10) {
                    Circle()
                        .fill(speechManager.isListening ? AppColor.mintTeal : AppColor.primary)
                        .frame(width: 10, height: 10)
                        .scaleEffect(speechManager.isListening ? 1.25 : 1.0)
                        .animation(.easeInOut(duration: 0.6).repeatForever(autoreverses: true), value: speechManager.isListening)

                    Text("语音输入")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)

                    Spacer()

                    Button(action: onCancel) {
                        Image(systemName: "xmark")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(AppColor.textSecondary)
                            .frame(width: 34, height: 34)
                            .background(AppColor.bgSoft)
                            .clipShape(Circle())
                    }
                    .buttonStyle(.plain)
                }

                ZStack(alignment: .topLeading) {
                    RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous)
                        .fill(AppColor.bgSoft)
                        .frame(minHeight: 120, maxHeight: 160)

                    TextEditor(text: $speechManager.transcript)
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textPrimary)
                        .scrollContentBackground(.hidden)
                        .padding(10)
                        .frame(minHeight: 120, maxHeight: 160)
                }

                HStack(spacing: 12) {
                    AppButton("取消", variant: .ghost) {
                        onCancel()
                    }
                    AppButton(
                        "发送",
                        icon: "arrow.right",
                        variant: .primary,
                        fullWidth: true,
                        isDisabled: speechManager.transcript.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                    ) {
                        onConfirm(speechManager.transcript.trimmingCharacters(in: .whitespacesAndNewlines))
                    }
                }
            }
            .padding(AppSpacing.pageMargin)
            .background(Color.white)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xxl, style: .continuous))
            .padding(.horizontal, AppSpacing.pageMargin)
            .padding(.bottom, 80)
        }
        .transition(.opacity.combined(with: .scale(scale: 0.96)))
    }
}
