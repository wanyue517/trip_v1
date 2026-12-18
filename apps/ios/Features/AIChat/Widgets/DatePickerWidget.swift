import SwiftUI

/// TravelDatePicker aligned with `Qinglv-AI-Chat-V1-Design-Kit` (`04-date.png` & `UI-SPEC.md`).
public struct DatePickerWidget: View {
    let field: String
    let title: String
    let subtitle: String
    let presets: [DatePreset]
    let onSubmit: ([String: Any], String) -> Void

    @State private var startDate: Date = Calendar.current.date(byAdding: .day, value: 4, to: Date()) ?? Date()
    @State private var endDate: Date = Calendar.current.date(byAdding: .day, value: 8, to: Date()) ?? Date()
    @State private var showCalendarPickers = false
    @State private var isSubmitted = false
    @State private var submittedLabel = ""

    private let brandDark = AppColor.primary
    private let inkPrimary = AppColor.textPrimary
    private let inkMuted = AppColor.textSecondary

    private static let apiFormatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "yyyy-MM-dd"
        return df
    }()

    private static let cnDateFormatter: DateFormatter = {
        let df = DateFormatter()
        df.locale = Locale(identifier: "zh_CN")
        df.dateFormat = "M月d日"
        return df
    }()

    private static let weekdayFormatter: DateFormatter = {
        let df = DateFormatter()
        df.locale = Locale(identifier: "zh_CN")
        df.dateFormat = "EEE"
        return df
    }()

    private var computedDays: Int {
        let diff = Calendar.current.dateComponents(
            [.day],
            from: Calendar.current.startOfDay(for: startDate),
            to: Calendar.current.startOfDay(for: endDate)
        ).day ?? 0
        return max(1, diff + 1)
    }

    private var quickTiles: [(days: Int, tag: String)] {
        [
            (2, "周末"),
            (3, "小长假"),
            (5, "经典"),
            (7, "深度")
        ]
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 11) {
            Text(title.isEmpty ? "选择出行日期" : title)
                .font(AppFont.cardTitle)
                .foregroundStyle(inkPrimary)

            // Compact 4-Column Quick Duration Chips
            HStack(spacing: 6) {
                ForEach(quickTiles, id: \.days) { tile in
                    let active = computedDays == tile.days
                    Button {
                        withAnimation(.easeInOut(duration: 0.15)) {
                            endDate = Calendar.current.date(byAdding: .day, value: max(0, tile.days - 1), to: startDate) ?? startDate
                        }
                    } label: {
                        VStack(spacing: 2) {
                            Text("\(tile.days)天")
                                .font(AppFont.labelMd)
                                .foregroundStyle(active ? .white : inkPrimary)
                            Text(tile.tag)
                                .font(AppFont.micro)
                                .foregroundStyle(active ? .white.opacity(0.88) : inkMuted)
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .background(active ? brandDark : AppColor.bgSoft)
                        .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(active ? .isSelected : [])
                    .disabled(isSubmitted)
                }
            }

            // Directly Tappable Start → End Span Box (tap to expand/collapse calendar pickers, no redundant button)
            Button {
                if !isSubmitted {
                    withAnimation(.easeInOut(duration: 0.2)) {
                        showCalendarPickers.toggle()
                    }
                }
            } label: {
                HStack(alignment: .center, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(Self.cnDateFormatter.string(from: startDate))
                            .font(AppFont.cardTitle)
                            .foregroundStyle(inkPrimary)
                            .monospacedDigit()
                        Text(Self.weekdayFormatter.string(from: startDate))
                            .font(AppFont.micro)
                            .foregroundStyle(inkMuted)
                    }

                    Spacer(minLength: 4)

                    HStack(spacing: 4) {
                        Text("\(computedDays)天")
                            .font(AppFont.captionBold)
                            .foregroundStyle(brandDark)
                        Image(systemName: "arrow.right")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(brandDark)
                    }
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(AppColor.primaryContainer)
                    .clipShape(Capsule())

                    Spacer(minLength: 4)

                    VStack(alignment: .trailing, spacing: 2) {
                        Text(Self.cnDateFormatter.string(from: endDate))
                            .font(AppFont.cardTitle)
                            .foregroundStyle(inkPrimary)
                            .monospacedDigit()
                        Text(Self.weekdayFormatter.string(from: endDate))
                            .font(AppFont.micro)
                            .foregroundStyle(inkMuted)
                    }

                    Image(systemName: showCalendarPickers ? "chevron.up" : "calendar")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(brandDark)
                        .padding(.leading, 4)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            .buttonStyle(.plain)
            .disabled(isSubmitted)

            if showCalendarPickers && !isSubmitted {
                VStack(spacing: 8) {
                    HStack {
                        Text("出发")
                            .font(AppFont.bodySm)
                            .foregroundStyle(inkMuted)
                        Spacer()
                        DatePicker("", selection: $startDate, in: Date()..., displayedComponents: .date)
                            .labelsHidden()
                            .onChange(of: startDate) { _, newStart in
                                if endDate < newStart {
                                    endDate = Calendar.current.date(byAdding: .day, value: 4, to: newStart) ?? newStart
                                }
                            }
                    }
                    Divider().background(AppColor.borderSubtle)
                    HStack {
                        Text("返程")
                            .font(AppFont.bodySm)
                            .foregroundStyle(inkMuted)
                        Spacer()
                        DatePicker("", selection: $endDate, in: startDate..., displayedComponents: .date)
                            .labelsHidden()
                    }
                }
                .padding(10)
                .background(AppColor.bgPage)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            }

            if isSubmitted {
                HStack(spacing: 6) {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundStyle(brandDark)
                    Text("已确认：\(submittedLabel)")
                        .font(AppFont.labelMd)
                        .foregroundStyle(brandDark)
                }
            } else {
                HStack(spacing: 8) {
                    Button {
                        submittedLabel = "待定，按 \(computedDays) 天"
                        isSubmitted = true
                        onSubmit(
                            ["field": field, "days": computedDays, "flexible": true],
                            "日期还没确定，先按 \(computedDays) 天规划"
                        )
                    } label: {
                        Text("日期待定")
                            .font(AppFont.labelMd)
                            .foregroundStyle(inkMuted)
                            .frame(height: 40)
                            .padding(.horizontal, 14)
                            .background(AppColor.bgSoft)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .buttonStyle(.plain)

                    Button {
                        let startStr = Self.apiFormatter.string(from: startDate)
                        let endStr = Self.apiFormatter.string(from: endDate)
                        submittedLabel = "\(Self.cnDateFormatter.string(from: startDate)) - \(Self.cnDateFormatter.string(from: endDate))（\(computedDays)天）"
                        isSubmitted = true
                        onSubmit(
                            ["field": field, "startDate": startStr, "endDate": endStr, "days": computedDays],
                            "出行日期：\(startStr) 至 \(endStr)，共 \(computedDays) 天"
                        )
                    } label: {
                        Text("确认日期")
                            .font(AppFont.labelLg)
                            .foregroundStyle(.white)
                            .frame(maxWidth: .infinity)
                            .frame(height: 40)
                            .background(AppColor.primaryGradient)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .padding(14)
        .background(AppColor.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous)
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
        .shadow(color: AppColor.shadowCard, radius: 8, x: 0, y: 3)
    }
}
