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
}

public struct TripPrepView: View {
    @Environment(AppState.self) private var appState
    let trip: TripDetail
    @State private var selectedTab: TripPrepTab

    // Checklist state
    @State private var checklist: [ChecklistItem] = []
    @State private var newItemTitle = ""
    @State private var newItemCategory = "DOCS"

    // Expense state
    @State private var expenseSummary: ExpenseSummary?
    @State private var aaSettlement: AaSettlementItem?
    @State private var newExpenseTitle = ""
    @State private var newExpenseAmount = ""
    @State private var newExpenseCategory = "FOOD"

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
        VStack(spacing: 0) {
            Picker("行程准备", selection: $selectedTab) {
                ForEach(TripPrepTab.allCases, id: \.self) { tab in
                    Text(tab.title).tag(tab)
                }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, AppSpacing.pageMargin)
            .padding(.vertical, 10)
            .background(Color.white)
            .overlay(alignment: .bottom) { Divider().background(AppColor.borderSubtle) }

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: AppSpacing.lg) {
                    if let toastMsg {
                        Text(toastMsg)
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.success)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(AppColor.successContainer)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                    }

                    preparationHeader
                    switch selectedTab {
                    case .checklist:
                        checklistSection
                    case .expenses:
                        expensesSection
                    case .sharing:
                        sharingSection
                    }
                }
                .padding(AppSpacing.pageMargin)
                .padding(.bottom, 60)
            }
            .background(AppColor.bgPage)
        }
        .navigationTitle(trip.title)
        .navigationBarTitleDisplayMode(.inline)
        .task {
            await loadAll()
        }
    }

    private var preparationHeader: some View {
        HStack(spacing: AppSpacing.md) {
            VStack(alignment: .leading, spacing: AppSpacing.sm) {
                switch selectedTab {
                case .checklist:
                    let completed = checklist.filter { $0.checked }.count
                    Text("行前清单").font(AppFont.titleLg)
                    if !checklist.isEmpty {
                        Text("已备好 \(completed) / \(checklist.count)")
                            .font(AppFont.labelMd).foregroundStyle(AppColor.secondary)
                        ProgressView(value: Double(completed), total: Double(checklist.count))
                            .tint(AppColor.secondary)
                            .accessibilityLabel("准备进度")
                    }
                case .expenses:
                    Label("旅行账本", systemImage: "wallet.pass").font(AppFont.titleLg)
                case .sharing:
                    Label("同行伙伴", systemImage: "person.2").font(AppFont.titleLg)
                }
                Text(trip.routeSummary).font(AppFont.bodySm).lineLimit(2)
            }
            .foregroundStyle(AppColor.textPrimary)
            .padding(.leading, AppSpacing.lg)
            .padding(.vertical, AppSpacing.md)
            .frame(maxWidth: .infinity, alignment: .leading)
            TravelIllustrationView(scene: selectedTab == .checklist ? .train : .journey)
                .frame(width: 118)
        }
        .frame(minHeight: 100)
        .background(AppColor.primaryContainer)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg))
    }

    // MARK: - Checklist
    private var checklistSection: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            AppCard(padding: 14, style: .standard) {
                VStack(spacing: 10) {
                    HStack(spacing: 8) {
                        TextField("添加物品", text: $newItemTitle)
                            .font(AppFont.bodyMd)
                            .padding(10)
                            .background(AppColor.bgSoft)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))

                        Button {
                            Task { await addChecklist() }
                        } label: {
                            Image(systemName: "plus")
                                .font(.system(size: 16, weight: .bold))
                                .foregroundStyle(.white)
                                .frame(width: 44, height: 44)
                                .background(AppColor.primary)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("添加物品")
                        .disabled(newItemTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }

                    Picker("分类", selection: $newItemCategory) {
                        Text("证件").tag("DOCS")
                        Text("衣物").tag("CLOTHES")
                        Text("数码").tag("GEAR")
                        Text("其他").tag("OTHER")
                    }
                    .pickerStyle(.segmented)
                }
            }

            if checklist.isEmpty {
                AppCard(padding: 20, style: .standard) {
                    Text("暂无清单项")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textSecondary)
                        .frame(maxWidth: .infinity)
                }
            } else {
                ForEach(checklist) { item in
                    AppCard(padding: 12, style: .standard) {
                        HStack(spacing: 12) {
                            Button {
                                Task { await toggleChecklist(item.itemId) }
                            } label: {
                                Image(systemName: item.checked ? "checkmark.circle.fill" : "circle")
                                    .font(.system(size: 20))
                                    .foregroundStyle(item.checked ? AppColor.success : AppColor.textTertiary)
                            }
                            .buttonStyle(.plain)

                            Text(item.title)
                                .font(AppFont.bodyMd)
                                .strikethrough(item.checked)
                                .foregroundStyle(item.checked ? AppColor.textTertiary : AppColor.textPrimary)

                            AppTag(checklistCategoryLabel(item.category), tone: .neutral)
                            Spacer()

                            Button {
                                Task { await removeChecklist(item.itemId) }
                            } label: {
                                Image(systemName: "trash")
                                    .font(.system(size: 14))
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
    }

    // MARK: - Expenses
    private var expensesSection: some View {
        let total = expenseSummary?.totalSpent ?? 0
        let budget = expenseSummary?.budgetMax ?? trip.budgetMax ?? 0

        return VStack(alignment: .leading, spacing: AppSpacing.md) {
            AppCard(padding: 16, style: .elevated) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("已支出")
                            .font(AppFont.labelSm)
                            .foregroundStyle(AppColor.textSecondary)
                        Text("¥\(String(format: "%.0f", total))")
                            .font(AppFont.headlineLg)
                            .foregroundStyle(AppColor.primary)
                    }
                    Spacer()
                    if budget > 0 {
                        VStack(alignment: .trailing, spacing: 4) {
                            Text("预算上限")
                                .font(AppFont.labelSm)
                                .foregroundStyle(AppColor.textSecondary)
                            Text("¥\(Int(budget))")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                        }
                    }
                }
            }

            if let aa = aaSettlement, aa.totalSpent > 0 {
                AppCard(padding: 14, style: .standard) {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Label("AA 结算", systemImage: "person.2.fill")
                                .font(AppFont.labelLg)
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
                                        .font(AppFont.monoMd)
                                        .foregroundStyle(AppColor.warning)
                                }
                            }
                        }
                    }
                }
            }

            AppCard(padding: 14, style: .standard) {
                VStack(spacing: 10) {
                    HStack(spacing: 8) {
                        TextField("项目（如：高铁票）", text: $newExpenseTitle)
                            .font(AppFont.bodyMd)
                            .padding(10)
                            .background(AppColor.bgSoft)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                        TextField("金额", text: $newExpenseAmount)
                            .keyboardType(.decimalPad)
                            .font(AppFont.bodyMd)
                            .frame(width: 96)
                            .padding(10)
                            .background(AppColor.bgSoft)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                    }

                    HStack(spacing: 8) {
                        Picker("分类", selection: $newExpenseCategory) {
                            Text("交通").tag("TRANSPORT")
                            Text("住宿").tag("HOTEL")
                            Text("餐饮").tag("FOOD")
                            Text("门票").tag("TICKET")
                            Text("其他").tag("OTHER")
                        }
                        .pickerStyle(.segmented)

                        Button {
                            Task { await addExpense() }
                        } label: {
                            Text("记一笔")
                                .font(AppFont.labelMd)
                                .foregroundStyle(.white)
                                .padding(.horizontal, 14)
                                .frame(height: 32)
                                .background(AppColor.primary)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            let items = expenseSummary?.items ?? []
            if items.isEmpty {
                AppCard(padding: 20, style: .standard) {
                    Text("暂无支出记录")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textSecondary)
                        .frame(maxWidth: .infinity)
                }
            } else {
                ForEach(items) { exp in
                    AppCard(padding: 12, style: .standard) {
                        HStack {
                            VStack(alignment: .leading, spacing: 3) {
                                HStack(spacing: 6) {
                                    Text(exp.title)
                                        .font(AppFont.labelLg)
                                        .foregroundStyle(AppColor.textPrimary)
                                    AppTag(expenseCategoryLabel(exp.category), tone: .neutral)
                                }
                            }
                            Spacer()
                            Text("¥\(String(format: "%.2f", exp.amount))")
                                .font(AppFont.monoMd)
                                .foregroundStyle(AppColor.textPrimary)
                            Button {
                                Task { await removeExpense(exp.expenseId) }
                            } label: {
                                Image(systemName: "trash")
                                    .font(.system(size: 13))
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
    }

    // MARK: - Sharing
    private var sharingSection: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            AppCard(padding: 16, style: .standard) {
                VStack(spacing: 12) {
                    AppButton("生成好友协作口令", icon: "person.badge.plus", variant: .primary, fullWidth: true) {
                        Task { await createShare() }
                    }

                    HStack(spacing: 8) {
                        TextField("输入好友分享口令（TRIP-XXXX）", text: $joinTokenInput)
                            .textInputAutocapitalization(.characters)
                            .autocorrectionDisabled()
                            .font(AppFont.bodySm)
                            .padding(10)
                            .background(AppColor.bgSoft)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))

                        Button("加入") {
                            Task { await joinShare() }
                        }
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.primary)
                        .padding(.horizontal, 14)
                        .frame(height: 38)
                        .background(AppColor.primaryContainer)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                        .buttonStyle(.plain)
                    }
                }
            }

            ForEach(shares) { share in
                AppCard(padding: 14, style: .standard) {
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Text(share.inviteToken)
                                    .font(AppFont.monoMd)
                                    .foregroundStyle(AppColor.textPrimary)
                                AppTag(share.joined ? (share.memberName ?? "已加入") : "待加入", tone: share.joined ? .success : .neutral)
                            }
                            Text(share.role == "EDITOR" ? "可协作编辑" : "仅查看")
                                .font(AppFont.labelSm)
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
