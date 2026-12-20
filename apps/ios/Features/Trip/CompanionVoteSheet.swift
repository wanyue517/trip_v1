import SwiftUI
import UIKit

/// V3.0 Companion Lightweight Voting Sheet:
/// Generates a zero-login H5 voting link for travel companions and displays live tallies & suggestions.
public struct CompanionVoteSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    public let tripId: String
    public let nodeKey: String
    public let cityName: String

    @State private var summary: TripVoteSummary?
    @State private var isLoading = false
    @State private var copied = false

    public init(tripId: String, nodeKey: String, cityName: String) {
        self.tripId = tripId
        self.nodeKey = nodeKey
        self.cityName = cityName
    }

    private var shareURLString: String {
        guard let path = summary?.sharePath else { return "" }
        return appState.apiClient.absolutePublicURLString(path)
    }

    public var body: some View {
        NavigationStack {
            ZStack {
                AppAmbientBackground()

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 14) {
                        if isLoading && summary == nil {
                            ProgressView().frame(maxWidth: .infinity).padding(.top, 48)
                        } else if let s = summary {
                            // Share Link Card
                            AppCard(padding: 14) {
                                VStack(alignment: .leading, spacing: 10) {
                                    HStack {
                                        Text("\(s.cityName) · 同伴投票")
                                            .font(AppFont.cardTitle)
                                            .foregroundStyle(AppColor.textPrimary)
                                        Spacer()
                                        AppTag("\(s.totalVoters) 人已投", tone: .primary)
                                    }

                                    HStack(spacing: 10) {
                                        Button {
                                            UIPasteboard.general.string = shareURLString
                                            copied = true
                                        } label: {
                                            Label(copied ? "已复制链接" : "复制投票链接", systemImage: copied ? "checkmark" : "link")
                                                .font(AppFont.labelMd)
                                                .foregroundStyle(AppColor.primary)
                                                .frame(maxWidth: .infinity)
                                                .frame(height: 40)
                                                .background(AppColor.primaryContainer)
                                                .clipShape(Capsule())
                                        }
                                        .buttonStyle(.plain)

                                        if let url = URL(string: shareURLString) {
                                            ShareLink(item: url, subject: Text(s.title)) {
                                                Label("发给同伴", systemImage: "square.and.arrow.up")
                                                    .font(AppFont.labelMd)
                                                    .foregroundStyle(.white)
                                                    .frame(maxWidth: .infinity)
                                                    .frame(height: 40)
                                                    .background(AppColor.primaryGradient)
                                                    .clipShape(Capsule())
                                            }
                                        }
                                    }
                                }
                            }

                            if !s.suggestions.isEmpty {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text("同伴补充")
                                        .font(AppFont.cardTitle)
                                        .foregroundStyle(AppColor.textPrimary)
                                    ForEach(s.suggestions) { sug in
                                        HStack {
                                            Text(sug.itemTitle)
                                                .font(.system(size: 14, weight: .bold))
                                                .foregroundStyle(AppColor.textPrimary)
                                            Spacer()
                                            Text(sug.voterNickname)
                                                .font(AppFont.caption)
                                                .foregroundStyle(AppColor.textSecondary)
                                        }
                                        .padding(12)
                                        .background(AppColor.surfaceCard)
                                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                    }
                                }
                            }

                            VStack(alignment: .leading, spacing: 8) {
                                Text("投票统计")
                                    .font(AppFont.cardTitle)
                                    .foregroundStyle(AppColor.textPrimary)

                                ForEach(s.items) { item in
                                    HStack(spacing: 10) {
                                        VStack(alignment: .leading, spacing: 3) {
                                            Text(item.title)
                                                .font(.system(size: 14, weight: .bold))
                                                .foregroundStyle(AppColor.textPrimary)
                                                .lineLimit(1)
                                            Text(item.zoneTitle)
                                                .font(AppFont.caption)
                                                .foregroundStyle(AppColor.textSecondary)
                                        }
                                        Spacer()
                                        HStack(spacing: 6) {
                                            Label("\(item.upCount)", systemImage: "hand.thumbsup.fill")
                                                .font(.system(size: 12, weight: .bold))
                                                .foregroundStyle(AppColor.primary)
                                                .padding(.horizontal, 8)
                                                .padding(.vertical, 4)
                                                .background(AppColor.primaryContainer)
                                                .clipShape(Capsule())
                                            if item.downCount > 0 {
                                                Label("\(item.downCount)", systemImage: "hand.thumbsdown.fill")
                                                    .font(.system(size: 12, weight: .bold))
                                                    .foregroundStyle(Color(hex: 0xDC2626))
                                                    .padding(.horizontal, 8)
                                                    .padding(.vertical, 4)
                                                    .background(Color(hex: 0xDC2626).opacity(0.10))
                                                    .clipShape(Capsule())
                                            }
                                        }
                                    }
                                    .padding(12)
                                    .background(AppColor.surfaceCard)
                                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                                }
                            }
                        }
                    }
                    .padding(16)
                }
            }
            .navigationTitle("同伴轻投票")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
                ToolbarItem(placement: .primaryAction) {
                    Button {
                        Task { await load() }
                    } label: {
                        Image(systemName: "arrow.clockwise")
                    }
                }
            }
            .task { await load() }
        }
    }

    private func load() async {
        isLoading = true
        defer { isLoading = false }
        do {
            try await appState.ensureAuthenticated()
            summary = try await appState.apiClient.fetchLatestVoteSession(tripId: tripId, nodeKey: nodeKey)
        } catch {
            // fallback create
            summary = try? await appState.apiClient.createVoteSession(tripId: tripId, nodeKey: nodeKey)
        }
    }
}
