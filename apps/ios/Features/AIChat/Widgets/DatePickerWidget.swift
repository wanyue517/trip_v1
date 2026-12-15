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
        VStack(alignment: .leading, spacing: 16) {
            Text(title.isEmpty ? "什么时候出发？" : title)
                .font(.system(size: 19, weight: .bold))
                .foregroundStyle(inkPrimary)

            // 4-Column Quick Duration Tiles (`04-date.png`)
            HStack(spacing: 8) {
                ForEach(quickTiles, id: \.days) { tile in
                    let active = computedDays == tile.days
                    Button {
                        withAnimation(.easeInOut(duration: 0.15)) {
                            endDate = Calendar.current.date(byAdding: .day, value: max(0, tile.days - 1), to: startDate) ?? startDate
                        }
                    } label: {
                        VStack(spacing: 4) {
                            Text("\(tile.days)天")
                                .font(.system(size: 17, weight: .bold))
                                .foregroundStyle(active ? .white : inkPrimary)
                            Text(tile.tag)
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(active ? .white.opacity(0.9) : inkMuted)
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: 64)
                        .background(active ? brandDark : AppColor.bgSoft)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(active ? .isSelected : [])
                    .disabled(isSubmitted)
                }
            }

            // Start → End Summary Box (`04-date.png`)
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("出发日期")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(inkMuted)
                    Text(Self.cnDateFormatter.string(from: startDate))
                        .font(.system(size: 21, weight: .bold))
                        .foregroundStyle(inkPrimary)
                        .monospacedDigit()
                    Text(Self.weekdayFormatter.string(from: startDate))
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(inkMuted)
                }

                Spacer()

                VStack(spacing: 4) {
                    Image(systemName: "arrow.right")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(brandDark)
                    Text("\(computedDays)天")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(inkMuted)
                }

                Spacer()

                VStack(alignment: .trailing, spacing: 4) {
                    Text("返程日期")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(inkMuted)
                    Text(Self.cnDateFormatter.string(from: endDate))
                        .font(.system(size: 21, weight: .bold))
                        .foregroundStyle(inkPrimary)
                        .monospacedDigit()
                    Text(Self.weekdayFormatter.string(from: endDate))
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(inkMuted)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .background(AppColor.bgSoft)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .onTapGesture {
                if !isSubmitted {
                    withAnimation(.easeInOut(duration: 0.2)) {
                        showCalendarPickers.toggle()
                    }
                }
            }

            if showCalendarPickers && !isSubmitted {
                VStack(spacing: 10) {
                    HStack {
                        Text("选择出发日期")
                            .font(.system(size: 14, weight: .medium))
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
                        Text("选择返程日期")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundStyle(inkMuted)
                        Spacer()
                        DatePicker("", selection: $endDate, in: startDate..., displayedComponents: .date)
                            .labelsHidden()
                    }
                }
                .padding(12)
                .background(AppColor.bgPage)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }

            if isSubmitted {
                HStack(spacing: 6) {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundStyle(brandDark)
                    Text("已确认：\(submittedLabel)")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(brandDark)
                }
            } else {
                Button {
                    withAnimation(.easeInOut(duration: 0.2)) {
                        showCalendarPickers.toggle()
                    }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "calendar")
                            .font(.system(size: 14, weight: .semibold))
                        Text(showCalendarPickers ? "收起日历" : "选择日期")
                            .font(.system(size: 14, weight: .semibold))
                    }
                    .foregroundStyle(brandDark)
                    .frame(maxWidth: .infinity)
                    .frame(minHeight: 44)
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
                    Text("确认出行日期")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 48)
                        .background(brandDark)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .buttonStyle(.plain)

                Button {
                    submittedLabel = "日期暂未确定，共 \(computedDays) 天"
                    isSubmitted = true
                    onSubmit(
                        ["field": field, "days": computedDays, "flexible": true],
                        "日期还没确定，先按 \(computedDays) 天规划"
                    )
                } label: {
                    Text("日期还没确定")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(brandDark)
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: 44)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(18)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
    }
}
