import SwiftUI
import UIKit

public enum TripPrepTab: Int, CaseIterable {
    case checklist = 0
    case expenses = 1
    case sharing = 2

    public var title: String {
        switch self {
        case .checklist: return "清单"
        case .expenses: return "账本"
        case .sharing: return "共享"
        }
    }

    public var icon: String {
        switch self {
        case .checklist: return "checklist"
        case .expenses: return "wallet.pass"
        case .sharing: return "person.2"
        }
    }
}

/// Refactored Trip Prep screen matching `09_行前清单.png` and `10_旅行账本.png`.
/// Uses ONE unified AppSegmentedCapsuleBar across all tabs, borderless white cards,
/// grouped checklist categories, and native Donut chart for expense distribution.
public struct TripPrepView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let trip: TripDetail
    @State private var selectedTab: TripPrepTab

    // Checklist state
    @State private var checklist: [ChecklistItem] = []
    @State private var showAddChecklistSheet = false
    @State private var newItemTitle = ""
    @State private var newItemCategory = "DOCS"

    // Expense state
    @State private var expenseSummary: ExpenseSummary?
    @State private var aaSettlement: AaSettlementItem?
    @State private var newExpenseTitle = ""
    @State private var newExpenseAmount = ""
    @State private var newExpenseCategory = "TRANSPORT"

    // Share state
    @State private var shares: [TripShare] = []
    @State private var joinTokenInput = ""
    @State private var copiedToken: String?
    @State private var toastMsg: String?

    public init(trip: TripDetail, initialTab: TripPrepTab = .checklist) {
        self.trip = trip
        self._selectedTab = State(initialValue: initialTab)
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: "旅行准备", onBack: { dismiss() })

                AppSegmentedCapsuleBar(
                    selection: $selectedTab,
                    items: TripPrepTab.allCases.map { .init(id: $0, title: $0.title, icon: $0.icon) }
                )
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 4)
                .padding(.bottom, AppSpacing.md)

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.lg) {
                        if let toastMsg {
                            Text(toastMsg)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.onSecondaryContainer)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(AppColor.secondaryContainer)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }

                        switch selectedTab {
                        case .checklist:
                            checklistSection
                        case .expenses:
                            expensesSection
                        case .sharing:
                            sharingSection
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.bottom, 64)
                }
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .task {
            await loadAll()
        }
        .sheet(isPresented: $showAddChecklistSheet) {
            addChecklistSheet
                .compactFormSheet(height: 300, expandable: false)
        }
    }

    // MARK: - Checklist (`09_行前清单.png`)

    private var checklistSection: some View {
        let completed = checklist.filter { $0.checked }.count
        let total = checklist.count
        let ratio = total > 0 ? Double(completed) / Double(total) : 0.0
        let pct = Int(round(ratio * 100))

        let categoryOrder = ["DOCS", "CLOTHES", "GEAR", "OTHER"]
        let grouped = Dictionary(grouping: checklist) { item in
            categoryOrder.contains(item.category) ? item.category : "OTHER"
        }

        return VStack(alignment: .leading, spacing: AppSpacing.lg) {
            // Mint Hero Progress Card
            VStack(alignment: .leading, spacing: 14) {
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 5) {
                        Text("行前清单")
                            .font(AppFont.headlineLg)
                            .foregroundStyle(AppColor.textPrimary)
                        Text(total > 0 ? "已准备 \(completed) / \(total) 项" : "暂未添加物品")
                            .font(AppFont.bodyMd)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    Spacer()
                    VStack(alignment: .trailing, spacing: 4) {
                        Image(systemName: "checklist.checked")
                            .font(AppFont.headlineMd)
                            .foregroundStyle(AppColor.emeraldAction)
                        Text("\(pct)%")
                            .font(AppFont.monoMd)
                            .foregroundStyle(AppColor.emeraldAction)
                    }
                }

                // Capsule Progress Bar
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule()
                            .fill(Color.white.opacity(0.85))
                            .frame(height: 9)
                        Capsule()
                            .fill(AppColor.emeraldGradient)
                            .frame(width: max(ratio > 0 ? 12 : 0, geo.size.width * ratio), height: 9)
                    }
                }
                .frame(height: 9)

                Button {
                    showAddChecklistSheet = true
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "plus")
                            .font(AppFont.labelLg)
                        Text("添加物品")
                            .font(AppFont.labelLg)
                    }
                    .foregroundStyle(AppColor.onSecondaryContainer)
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .background(AppColor.secondaryContainer)
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }
            .padding(AppSpacing.lg)
            .background(
                LinearGradient(
                    colors: [Color(hex: 0xEFFBF6), AppColor.surfaceCard],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
            )
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
            .shadow(color: AppColor.shadowCard, radius: 14, x: 0, y: 5)

            if checklist.isEmpty {
                AppCard(padding: 28, cornerRadius: AppRadius.xl, style: .standard) {
                    VStack(spacing: 10) {
                        Image(systemName: "checklist")
                            .font(.system(size: 32))
                            .foregroundStyle(AppColor.textTertiary)
                        Text("暂无行前清单项")
                            .font(AppFont.bodyLg)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    .frame(maxWidth: .infinity)
                }
            } else {
                ForEach(categoryOrder, id: \.self) { cat in
                    if let items = grouped[cat], !items.isEmpty {
                        AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
                            VStack(alignment: .leading, spacing: 12) {
                                Text("\(checklistCategoryLabel(cat))（\(items.count)）")
                                    .font(AppFont.titleLg)
                                    .foregroundStyle(AppColor.textPrimary)

                                VStack(spacing: 0) {
                                    ForEach(Array(items.enumerated()), id: \.element.id) { idx, item in
                                        if idx > 0 {
                                            Divider().opacity(0.45).padding(.leading, 36)
                                        }
                                        HStack(spacing: 12) {
                                            Button {
                                                Task { await toggleChecklist(item.itemId) }
                                            } label: {
                                                Image(systemName: item.checked ? "checkmark.square.fill" : "square")
                                                    .font(AppFont.headlineMd)
                                                    .foregroundStyle(item.checked ? AppColor.emeraldAction : AppColor.controlBorder)
                                            }
                                            .buttonStyle(.plain)

                                            Text(item.title)
                                                .font(AppFont.bodyLg)
                                                .strikethrough(item.checked)
                                                .foregroundStyle(item.checked ? AppColor.textTertiary : AppColor.textPrimary)

                                            Spacer()

                                            Button {
                                                Task { await removeChecklist(item.itemId) }
                                            } label: {
                                                Image(systemName: "trash")
                                                    .font(AppFont.labelSm)
                                                    .foregroundStyle(AppColor.textTertiary)
                                            }
                                            .buttonStyle(.plain)
                                        }
                                        .padding(.vertical, 11)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private var addChecklistSheet: some View {
        VStack(alignment: .leading, spacing: AppSpacing.lg) {
            Text("添加行前物品")
                .font(AppFont.navTitle)
                .foregroundStyle(AppColor.textPrimary)

            TextField("例如：身份证、充电宝", text: $newItemTitle)
                .font(AppFont.bodyMd)
                .padding(14)
                .background(AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

            HStack(spacing: 8) {
                ForEach([("DOCS", "证件"), ("CLOTHES", "衣物"), ("GEAR", "数码"), ("OTHER", "其他")], id: \.0) { code, label in
                    AppFilterPill(label, isSelected: newItemCategory == code, activeTone: AppColor.emeraldAction) {
                        newItemCategory = code
                    }
                }
            }

            Spacer()

            AppButton("添加到清单", variant: .emerald, fullWidth: true, isDisabled: newItemTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty) {
                Task {
                    await addChecklist()
                    showAddChecklistSheet = false
                }
            }
        }
        .padding(AppSpacing.lg)
        .background(AppColor.surfaceCard)
    }

    // MARK: - Expenses (`10_旅行账本.png`)

    private struct ExpenseSlice: Identifiable {
        let id: String
        let label: String
        let amount: Double
        let ratio: Double
        let color: Color
    }

    private var expensesSection: some View {
        let total = expenseSummary?.totalSpent ?? 0
        let budget = expenseSummary?.budgetMax ?? trip.budgetMax ?? 0
        let remaining = max(0, budget - total)
        let spentRatio = budget > 0 ? min(1.0, total / budget) : 0
        let items = expenseSummary?.items ?? []
        let slices = buildExpenseSlices(items: items, total: total)

        return VStack(alignment: .leading, spacing: AppSpacing.lg) {
            // Budget Summary Hero Card
            AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .elevated) {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(spacing: 12) {
                        AppIconTile(
                            systemName: "wallet.pass",
                            tint: AppColor.primary,
                            background: AppColor.primaryContainer,
                            size: 44,
                            cornerRadius: 13
                        )
                        VStack(alignment: .leading, spacing: 3) {
                            Text("旅行账本")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Text(trip.routeSummary)
                                .font(AppFont.caption)
                                .foregroundStyle(AppColor.textSecondary)
                                .lineLimit(1)
                        }
                        Spacer()
                    }

                    HStack(alignment: .center, spacing: 14) {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("¥\(String(format: "%.2f", total))")
                                .font(AppFont.amountHero)
                                .foregroundStyle(AppColor.textPrimary)
                                .lineLimit(1)
                                .minimumScaleFactor(0.75)

                            if budget > 0 {
                                GeometryReader { geo in
                                    ZStack(alignment: .leading) {
                                        Capsule().fill(AppColor.bgSoft).frame(height: 8)
                                        Capsule()
                                            .fill(AppColor.emeraldGradient)
                                            .frame(width: max(spentRatio > 0 ? 10 : 0, geo.size.width * spentRatio), height: 8)
                                    }
                                }
                                .frame(height: 8)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)

                        if budget > 0 {
                            Rectangle()
                                .fill(AppColor.borderSubtle.opacity(0.6))
                                .frame(width: 1, height: 42)

                            VStack(alignment: .trailing, spacing: 6) {
                                HStack(spacing: 8) {
                                    Text("预算上限")
                                        .font(AppFont.caption)
                                        .foregroundStyle(AppColor.textSecondary)
                                    Text("¥\(Int(budget).formatted())")
                                        .font(AppFont.labelMd.monospacedDigit())
                                        .foregroundStyle(AppColor.textPrimary)
                                }
                                HStack(spacing: 8) {
                                    Text("剩余预算")
                                        .font(AppFont.caption)
                                        .foregroundStyle(AppColor.textSecondary)
                                    Text("¥\(Int(remaining).formatted())")
                                        .font(AppFont.labelMd.monospacedDigit())
                                        .foregroundStyle(AppColor.emeraldAction)
                                }
                            }
                        }
                    }
                }
            }

            // Donut Chart Card (`支出分布`)
            if !slices.isEmpty {
                AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
                    VStack(alignment: .leading, spacing: 14) {
                        Text("支出分布")
                            .font(AppFont.sectionTitle)
                            .foregroundStyle(AppColor.textPrimary)

                        HStack(spacing: 20) {
                            ZStack {
                                ExpenseDonutChart(slices: slices)
                                    .frame(width: 112, height: 112)
                                VStack(spacing: 2) {
                                    Text("¥\(String(format: "%.0f", total))")
                                        .font(AppFont.cardTitle.monospacedDigit())
                                        .foregroundStyle(AppColor.textPrimary)
                                    Text("总支出")
                                        .font(AppFont.micro)
                                        .foregroundStyle(AppColor.textSecondary)
                                }
                            }

                            VStack(spacing: 10) {
                                ForEach(slices) { slice in
                                    HStack(spacing: 8) {
                                        Circle()
                                            .fill(slice.color)
                                            .frame(width: 9, height: 9)
                                        Text(slice.label)
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.textPrimary)
                                        Spacer()
                                        Text("\(Int(round(slice.ratio * 100)))%")
                                            .font(AppFont.caption.monospacedDigit())
                                            .foregroundStyle(AppColor.textSecondary)
                                        Text("¥\(String(format: "%.2f", slice.amount))")
                                            .font(AppFont.labelMd.monospacedDigit())
                                            .foregroundStyle(AppColor.textPrimary)
                                            .frame(minWidth: 68, alignment: .trailing)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if let aa = aaSettlement, aa.totalSpent > 0 {
                AppCard(padding: 14, cornerRadius: AppRadius.xl, style: .standard) {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Label("AA 结算", systemImage: "person.2.fill")
                                .font(AppFont.cardTitle)
                                .foregroundStyle(AppColor.textPrimary)
                            Spacer()
                            Text("\(aa.memberCount)人 · 人均 ¥\(Int(aa.perPerson))")
                                .font(AppFont.labelSm)
                                .foregroundStyle(AppColor.primary)
                        }
                        if aa.transfers.isEmpty {
                            Text("当前已结清")
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.success)
                        } else {
                            ForEach(aa.transfers) { tr in
                                HStack {
                                    Text("\(tr.fromUser) → \(tr.toUser)")
                                        .font(AppFont.bodySm)
                                        .foregroundStyle(AppColor.textPrimary)
                                    Spacer()
                                    Text("¥\(String(format: "%.2f", tr.amount))")
                                        .font(AppFont.priceMd)
                                        .foregroundStyle(AppColor.orange)
                                }
                            }
                        }
                    }
                }
            }

            // Quick Add Expense Card
            AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
                VStack(spacing: 12) {
                    HStack(spacing: 10) {
                        HStack(spacing: 8) {
                            Image(systemName: "pencil")
                                .font(AppFont.captionBold)
                                .foregroundStyle(AppColor.textTertiary)
                            TextField("项目（如：火锅）", text: $newExpenseTitle)
                                .font(AppFont.bodySm)
                        }
                        .padding(.horizontal, 12)
                        .frame(height: 42)
                        .background(AppColor.bgSoft)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                        HStack(spacing: 4) {
                            Text("¥")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textSecondary)
                            TextField("金额", text: $newExpenseAmount)
                                .keyboardType(.decimalPad)
                                .font(AppFont.bodySm)
                        }
                        .padding(.horizontal, 12)
                        .frame(width: 112, height: 42)
                        .background(AppColor.bgSoft)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach([
                                ("TRANSPORT", "交通", "tram.fill"),
                                ("HOTEL", "住宿", "bed.double.fill"),
                                ("FOOD", "餐饮", "fork.knife"),
                                ("TICKET", "门票", "ticket.fill"),
                                ("OTHER", "其他", "ellipsis")
                            ], id: \.0) { code, label, icon in
                                let active = newExpenseCategory == code
                                Button {
                                    newExpenseCategory = code
                                } label: {
                                    HStack(spacing: 5) {
                                        Image(systemName: icon)
                                            .font(AppFont.captionBold)
                                        Text(label)
                                            .font(AppFont.captionBold)
                                    }
                                    .foregroundStyle(active ? .white : AppColor.primary)
                                    .padding(.horizontal, 12)
                                    .frame(height: 34)
                                    .background(active ? AppColor.primary : AppColor.primaryContainer)
                                    .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }

                    AppButton("记一笔", variant: .primary, fullWidth: true) {
                        Task { await addExpense() }
                    }
                }
            }

            // Expense Records Card (`支出明细`)
            AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
                VStack(alignment: .leading, spacing: 12) {
                    Text("支出明细")
                        .font(AppFont.sectionTitle)
                        .foregroundStyle(AppColor.textPrimary)

                    if items.isEmpty {
                        Text("暂无支出记录")
                            .font(AppFont.bodyMd)
                            .foregroundStyle(AppColor.textSecondary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 16)
                    } else {
                        ForEach(Array(items.enumerated()), id: \.element.id) { idx, exp in
                            if idx > 0 {
                                Divider().opacity(0.45).padding(.leading, 56)
                            }
                            let style = expenseCategoryStyle(exp.category)
                            HStack(spacing: 12) {
                                AppIconTile(
                                    systemName: style.icon,
                                    tint: style.color,
                                    background: style.bg,
                                    size: 42,
                                    cornerRadius: 12
                                )

                                VStack(alignment: .leading, spacing: 3) {
                                    Text(exp.title)
                                        .font(AppFont.cardTitle)
                                        .foregroundStyle(AppColor.textPrimary)
                                        .lineLimit(1)
                                    Text(expenseCategoryLabel(exp.category))
                                        .font(AppFont.caption)
                                        .foregroundStyle(AppColor.textSecondary)
                                }

                                Spacer()

                                Text("-¥\(String(format: "%.2f", exp.amount))")
                                    .font(AppFont.priceMd)
                                    .foregroundStyle(AppColor.textPrimary)

                                Button {
                                    Task { await removeExpense(exp.expenseId) }
                                } label: {
                                    Image(systemName: "trash")
                                        .font(AppFont.caption)
                                        .foregroundStyle(AppColor.textTertiary)
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }
            }
        }
    }

    private func buildExpenseSlices(items: [ExpenseItem], total: Double) -> [ExpenseSlice] {
        guard total > 0 else { return [] }
        let grouped = Dictionary(grouping: items, by: \.category)
        return grouped.map { cat, list in
            let sum = list.reduce(0) { $0 + $1.amount }
            let style = expenseCategoryStyle(cat)
            return ExpenseSlice(
                id: cat,
                label: expenseCategoryLabel(cat),
                amount: sum,
                ratio: sum / total,
                color: style.color
            )
        }.sorted { $0.amount > $1.amount }
    }

    private func expenseCategoryStyle(_ code: String) -> (icon: String, color: Color, bg: Color) {
        switch code {
        case "TRANSPORT": return ("tram.fill", AppColor.skyBlue, AppColor.primaryContainer)
        case "HOTEL": return ("bed.double.fill", AppColor.mintTeal, AppColor.secondaryContainer)
        case "FOOD": return ("fork.knife", AppColor.warmSun, AppColor.warningContainer)
        case "TICKET": return ("ticket.fill", AppColor.softLavender, AppColor.lavenderContainer)
        default: return ("ellipsis.circle.fill", AppColor.textSecondary, AppColor.bgSoft)
        }
    }

    // MARK: - Sharing

    private var sharingSection: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
                VStack(spacing: 12) {
                    AppButton("生成好友协作口令", icon: "person.badge.plus", variant: .primary, fullWidth: true) {
                        Task { await createShare() }
                    }

                    HStack(spacing: 8) {
                        TextField("输入好友分享口令（TRIP-XXXX）", text: $joinTokenInput)
                            .textInputAutocapitalization(.characters)
                            .autocorrectionDisabled()
                            .font(AppFont.bodySm)
                            .padding(12)
                            .background(AppColor.bgSoft)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                        Button("加入") {
                            Task { await joinShare() }
                        }
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.primary)
                        .padding(.horizontal, 16)
                        .frame(height: 42)
                        .background(AppColor.primaryContainer)
                        .clipShape(Capsule())
                        .buttonStyle(.plain)
                    }
                }
            }

            ForEach(shares) { share in
                AppCard(padding: 14, cornerRadius: AppRadius.xl, style: .standard) {
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Text(share.inviteToken)
                                    .font(AppFont.monoMd)
                                    .foregroundStyle(AppColor.textPrimary)
                                AppTag(share.joined ? (share.memberName ?? "已加入") : "待加入", tone: share.joined ? .secondary : .neutral)
                            }
                            Text(share.role == "EDITOR" ? "可协作编辑" : "仅查看")
                                .font(AppFont.caption)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                        Spacer()
                        Button(copiedToken == share.inviteToken ? "已复制" : "复制") {
                            UIPasteboard.general.string = share.inviteToken
                            copiedToken = share.inviteToken
                        }
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.primary)
                        .buttonStyle(.plain)

                        Button {
                            Task { await removeShare(share.shareId) }
                        } label: {
                            Image(systemName: "trash")
                                .foregroundStyle(AppColor.textTertiary)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    // MARK: - Native Donut Chart

    private struct ExpenseDonutChart: View {
        let slices: [ExpenseSlice]

        var body: some View {
            Canvas { ctx, size in
                let center = CGPoint(x: size.width / 2, y: size.height / 2)
                let radius = min(size.width, size.height) / 2 - 10
                var startAngle = -Double.pi / 2

                for slice in slices {
                    let endAngle = startAngle + slice.ratio * 2 * Double.pi
                    var path = Path()
                    path.addArc(center: center, radius: radius, startAngle: .radians(startAngle), endAngle: .radians(endAngle), clockwise: false)
                    ctx.stroke(path, with: .color(slice.color), style: StrokeStyle(lineWidth: 18, lineCap: .butt))
                    startAngle = endAngle
                }
            }
        }
    }

    // MARK: - Actions

    private func loadAll() async {
        guard !appState.useOfflineDemoMode else { return }
        if let list = try? await appState.apiClient.listChecklist(tripId: trip.tripId) { checklist = list }
        if let exp = try? await appState.apiClient.getExpenses(tripId: trip.tripId) { expenseSummary = exp }
        if let aa = try? await appState.apiClient.fetchAaSettlement(tripId: trip.tripId) { aaSettlement = aa }
        if let sh = try? await appState.apiClient.listShares(tripId: trip.tripId) { shares = sh }
    }

    private func addChecklist() async {
        let title = newItemTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty else { return }
        newItemTitle = ""
        if let created = try? await appState.apiClient.addChecklistItem(tripId: trip.tripId, title: title, category: newItemCategory) {
            checklist.append(created)
        }
    }

    private func toggleChecklist(_ itemId: String) async {
        if let updated = try? await appState.apiClient.toggleChecklistItem(tripId: trip.tripId, itemId: itemId),
           let idx = checklist.firstIndex(where: { $0.itemId == itemId }) {
            checklist[idx] = updated
        }
    }

    private func removeChecklist(_ itemId: String) async {
        try? await appState.apiClient.deleteChecklistItem(tripId: trip.tripId, itemId: itemId)
        checklist.removeAll { $0.itemId == itemId }
    }

    private func addExpense() async {
        let title = newExpenseTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !title.isEmpty, let amount = Double(newExpenseAmount), amount > 0 else { return }
        newExpenseTitle = ""
        newExpenseAmount = ""
        if (try? await appState.apiClient.addExpense(tripId: trip.tripId, title: title, category: newExpenseCategory, amount: amount, note: nil)) != nil {
            if let summary = try? await appState.apiClient.getExpenses(tripId: trip.tripId) {
                expenseSummary = summary
            }
            if let aa = try? await appState.apiClient.fetchAaSettlement(tripId: trip.tripId) {
                aaSettlement = aa
            }
        }
    }

    private func removeExpense(_ expenseId: String) async {
        try? await appState.apiClient.deleteExpense(tripId: trip.tripId, expenseId: expenseId)
        if let summary = try? await appState.apiClient.getExpenses(tripId: trip.tripId) {
            expenseSummary = summary
        }
        if let aa = try? await appState.apiClient.fetchAaSettlement(tripId: trip.tripId) {
            aaSettlement = aa
        }
    }

    private func createShare() async {
        if let created = try? await appState.apiClient.createShare(tripId: trip.tripId, role: "EDITOR") {
            shares.insert(created, at: 0)
            UIPasteboard.general.string = created.inviteToken
            copiedToken = created.inviteToken
            toastMsg = "已生成并复制口令：\(created.inviteToken)"
        }
    }

    private func joinShare() async {
        let token = joinTokenInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !token.isEmpty else { return }
        if (try? await appState.apiClient.joinShare(token: token)) != nil {
            joinTokenInput = ""
            toastMsg = "已加入共享行程"
            await appState.refreshTrips()
        }
    }

    private func removeShare(_ shareId: String) async {
        try? await appState.apiClient.deleteShare(tripId: trip.tripId, shareId: shareId)
        shares.removeAll { $0.shareId == shareId }
    }

    private func checklistCategoryLabel(_ code: String) -> String {
        switch code {
        case "DOCS": return "证件"
        case "CLOTHES": return "衣物"
        case "GEAR": return "数码"
        default: return "其他"
        }
    }

    private func expenseCategoryLabel(_ code: String) -> String {
        switch code {
        case "TRANSPORT": return "交通"
        case "HOTEL": return "住宿"
        case "FOOD": return "餐饮"
        case "TICKET": return "门票"
        case "SHOPPING": return "购物"
        default: return "其他"
        }
    }
}
