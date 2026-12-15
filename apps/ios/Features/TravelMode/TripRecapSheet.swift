import SwiftUI

struct TripRecapSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    let trip: TripDetail
    @State private var tripRecap: TripRecapItem?
    @State private var recapFailed = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: AppSpacing.md) {
                    if let recap = tripRecap {
                        TravelIllustrationView(scene: .journey)
                            .frame(height: 104)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg))
                        Text(recap.title)
                            .font(.system(size: 20, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                        HStack(spacing: 12) {
                            recapBox(label: "总天数", value: "\(recap.totalDays)天")
                            recapBox(label: "累计支出", value: "¥\(Int(recap.totalSpent))")
                            recapBox(label: "记账笔数", value: "\(recap.expenseCount)笔")
                        }
                    } else if recapFailed {
                        ContentUnavailableView("暂无回顾", systemImage: "suitcase")
                        Button("重试") { Task { await loadRecap() } }
                            .frame(maxWidth: .infinity, minHeight: 44)
                    } else {
                        ProgressView("正在整理…")
                            .frame(maxWidth: .infinity, minHeight: 120)
                    }
                }
                .padding(AppSpacing.pageMargin)
            }
            .navigationTitle("旅程回顾")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
        }
        .task { await loadRecap() }
        .presentationDetents([.medium, .large])
    }

    private func loadRecap() async {
        recapFailed = false
        tripRecap = nil
        if !appState.useOfflineDemoMode {
            tripRecap = try? await appState.apiClient.fetchTripRecap(tripId: trip.tripId)
        }
        recapFailed = tripRecap == nil
    }

    private func recapBox(label: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label).font(.system(size: 12)).foregroundStyle(AppColor.textSecondary)
            Text(value).font(.system(size: 18, weight: .bold)).foregroundStyle(AppColor.textPrimary)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(AppColor.bgSoft)
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}
