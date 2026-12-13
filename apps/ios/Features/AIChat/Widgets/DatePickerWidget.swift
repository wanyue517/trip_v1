import SwiftUI

public struct DatePickerWidget: View {
    let field: String
    let title: String
    let subtitle: String
    let presets: [DatePreset]
    let onSubmit: ([String: Any], String) -> Void

    @State private var startDate: Date = Calendar.current.date(byAdding: .day, value: 5, to: Date()) ?? Date()
    @State private var endDate: Date = Calendar.current.date(byAdding: .day, value: 9, to: Date()) ?? Date()
    @State private var isSubmitted = false
    @State private var submittedLabel = ""

    private static let formatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "yyyy-MM-dd"
        return df
    }()

    private var computedDays: Int {
        let diff = Calendar.current.dateComponents([.day], from: Calendar.current.startOfDay(for: startDate), to: Calendar.current.startOfDay(for: endDate)).day ?? 0
        return max(1, diff + 1)
    }

    public var body: some View {
        AppCard {
            VStack(alignment: .leading, spacing: AppSpacing.md) {
                HStack(spacing: 8) {
                    Image(systemName: "calendar.badge.clock")
                        .font(.system(size: 20))
                        .foregroundStyle(AppColor.mintTeal)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title)
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.textPrimary)
                        Text(subtitle)
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                }

                // Quick duration presets (1-tap!)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(presets) { preset in
                            Button(action: {
                                endDate = Calendar.current.date(byAdding: .day, value: max(0, preset.days - 1), to: startDate) ?? startDate
                            }) {
                                Text(preset.label)
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(computedDays == preset.days ? .white : AppColor.onPrimaryContainer)
                                    .padding(.horizontal, 12)
                                    .frame(height: 36)
                                    .background(computedDays == preset.days ? AppColor.primary : AppColor.primaryContainer)
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                            .disabled(isSubmitted)
                        }
                    }
                }

                // Native compact DatePickers inside custom soft container
                VStack(spacing: 10) {
                    HStack {
                        Text("出发日期")
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.textSecondary)
                        Spacer()
                        DatePicker("", selection: $startDate, in: Date()..., displayedComponents: .date)
                            .labelsHidden()
                            .onChange(of: startDate) { _, newStart in
                                if endDate < newStart {
                                    endDate = Calendar.current.date(byAdding: .day, value: 4, to: newStart) ?? newStart
                                }
                            }
                    }
                    Divider()
                    HStack {
                        Text("结束日期")
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.textSecondary)
                        Spacer()
                        DatePicker("", selection: $endDate, in: startDate..., displayedComponents: .date)
                            .labelsHidden()
                    }
                }
                .padding(14)
                .background(AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
                .disabled(isSubmitted)

                if isSubmitted {
                    Label("已确认：\(submittedLabel)", systemImage: "checkmark.circle.fill")
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.success)
                } else {
                    AppButton("确认日期（共 \(computedDays) 天）", icon: "checkmark", variant: .primary, fullWidth: true) {
                        let startStr = Self.formatter.string(from: startDate)
                        let endStr = Self.formatter.string(from: endDate)
                        submittedLabel = "\(startStr) 至 \(endStr)（\(computedDays)天）"
                        isSubmitted = true
                        onSubmit(
                            ["field": field, "startDate": startStr, "endDate": endStr, "days": computedDays],
                            "出行日期：\(startStr) 至 \(endStr)，共 \(computedDays) 天"
                        )
                    }
                }
            }
        }
    }
}
