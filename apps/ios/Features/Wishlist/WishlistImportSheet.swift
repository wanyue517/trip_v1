import SwiftUI
import UIKit

/// V3.0 Text-to-Map Wishlist Importer:
/// Paste Xiaohongshu notes, chat messages, or place lists -> grounded DB/Amap coordinate extraction -> save to Wishlist or merge directly into trip zone.
public struct WishlistImportSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    public let hintCity: String?
    public let activeTripId: String?
    public let activeNodeKey: String?
    public let onImported: (() -> Void)?

    @State private var rawText: String = ""
    @State private var isParsing: Bool = false
    @State private var isSaving: Bool = false
    @State private var parseResult: WishlistParseResult?
    @State private var selectedIds: Set<String> = []
    @State private var errorMsg: String?

    public init(
        hintCity: String? = nil,
        activeTripId: String? = nil,
        activeNodeKey: String? = nil,
        onImported: (() -> Void)? = nil
    ) {
        self.hintCity = hintCity
        self.activeTripId = activeTripId
        self.activeNodeKey = activeNodeKey
        self.onImported = onImported
    }

    private var selectedSpots: [ParsedWishlistSpot] {
        (parseResult?.spots ?? []).filter { selectedIds.contains($0.id) }
    }

    public var body: some View {
        NavigationStack {
            ZStack {
                AppAmbientBackground()

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 14) {
                        inputCard

                        if let errorMsg {
                            Text(errorMsg)
                                .font(AppFont.caption)
                                .foregroundStyle(Color(hex: 0xDC2626))
                                .padding(.horizontal, 4)
                        }

                        if let res = parseResult {
                            parsedResultsSection(res)
                        }
                    }
                    .padding(16)
                }
            }
            .navigationTitle("贴文案落图")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }

    private var inputCard: some View {
        AppCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("粘贴攻略或地点")
                        .font(AppFont.cardTitle)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    Button {
                        if let str = UIPasteboard.general.string, !str.isEmpty {
                            rawText = str
                        }
                    } label: {
                        Label("粘贴剪贴板", systemImage: "doc.on.clipboard")
                            .font(AppFont.captionBold)
                            .foregroundStyle(AppColor.primary)
                            .padding(.horizontal, 10)
                            .frame(height: 28)
                            .background(AppColor.primaryContainer)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }

                TextEditor(text: $rawText)
                    .frame(minHeight: 104, maxHeight: 160)
                    .font(AppFont.bodyMd)
                    .scrollContentBackground(.hidden)
                    .padding(8)
                    .background(Color(hex: 0xF5F7FA))
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                Button {
                    Task { await runParse() }
                } label: {
                    HStack(spacing: 6) {
                        if isParsing {
                            ProgressView().tint(.white).scaleEffect(0.85)
                        } else {
                            Image(systemName: "mappin.and.ellipse")
                        }
                        Text(isParsing ? "识别落图中…" : "识别地点")
                            .font(AppFont.labelLg)
                    }
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .background(AppColor.primaryGradient)
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
                .disabled(isParsing || rawText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
        }
    }

    @ViewBuilder
    private func parsedResultsSection(_ res: WishlistParseResult) -> some View {
        if res.spots.isEmpty {
            AppCard(padding: 20) {
                Text("未识别到有效地点")
                    .font(AppFont.bodyMd)
                    .foregroundStyle(AppColor.textSecondary)
                    .frame(maxWidth: .infinity)
            }
        } else {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text("已落图 \(res.spots.count) 处")
                        .font(AppFont.cardTitle)
                        .foregroundStyle(AppColor.textPrimary)
                    if let city = res.detectedCity, !city.isEmpty {
                        AppTag(city, tone: .primary)
                    }
                    Spacer()
                    Text("已选 \(selectedSpots.count)")
                        .font(AppFont.caption)
                        .foregroundStyle(AppColor.textSecondary)
                }

                ForEach(res.spots) { spot in
                    spotRow(spot)
                }

                actionButtons(res)
            }
        }
    }

    private func spotRow(_ spot: ParsedWishlistSpot) -> some View {
        let isPicked = selectedIds.contains(spot.id)
        return Button {
            if isPicked {
                selectedIds.remove(spot.id)
            } else {
                selectedIds.insert(spot.id)
            }
        } label: {
            HStack(spacing: 10) {
                Image(systemName: isPicked ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 19, weight: .semibold))
                    .foregroundStyle(isPicked ? AppColor.primary : AppColor.textTertiary)

                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(spot.title)
                            .font(.system(size: 14, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                        AppTag(categoryLabel(spot.category), tone: .neutral)
                    }
                    if let zone = spot.nearestZoneTitle, let km = spot.distanceKm {
                        Text("距「\(zone)」\(String(format: "%.1f", km))km")
                            .font(.system(size: 11.5, weight: .semibold))
                            .foregroundStyle(km <= 3.0 ? AppColor.primary : AppColor.textSecondary)
                    } else if let note = spot.note, !note.isEmpty {
                        Text(note)
                            .font(.system(size: 11.5))
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(1)
                    }
                }
                Spacer()
            }
            .padding(12)
            .background(AppColor.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func actionButtons(_ res: WishlistParseResult) -> some View {
        let targetTripId = activeTripId ?? res.matchedTripId
        let targetNodeKey = activeNodeKey ?? res.matchedNodeKey
        return HStack(spacing: 10) {
            Button {
                Task { await saveSelected(importIntoTrip: false) }
            } label: {
                Text("存入心愿夹")
                    .font(AppFont.labelLg)
                    .foregroundStyle(AppColor.primary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 46)
                    .background(AppColor.primaryContainer)
                    .clipShape(Capsule())
            }
            .buttonStyle(.plain)
            .disabled(isSaving || selectedSpots.isEmpty)

            if targetTripId != nil, targetNodeKey != nil {
                Button {
                    Task { await saveSelected(importIntoTrip: true) }
                } label: {
                    Text(isSaving ? "加入中…" : "并入顺路片区")
                        .font(AppFont.labelLg)
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(AppColor.primaryGradient)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)
                .disabled(isSaving || selectedSpots.isEmpty)
            }
        }
        .padding(.top, 6)
    }

    private func runParse() async {
        isParsing = true
        errorMsg = nil
        defer { isParsing = false }
        do {
            try await appState.ensureAuthenticated()
            let res = try await appState.apiClient.parseWishlistText(
                rawText: rawText,
                hintCity: hintCity,
                activeTripId: activeTripId
            )
            parseResult = res
            selectedIds = Set(res.spots.map(\.id))
        } catch {
            errorMsg = error.localizedDescription
        }
    }

    private func saveSelected(importIntoTrip: Bool) async {
        guard !selectedSpots.isEmpty else { return }
        isSaving = true
        errorMsg = nil
        defer { isSaving = false }
        do {
            try await appState.ensureAuthenticated()
            let tripId = importIntoTrip ? (activeTripId ?? parseResult?.matchedTripId) : nil
            let nodeKey = importIntoTrip ? (activeNodeKey ?? parseResult?.matchedNodeKey) : nil
            _ = try await appState.apiClient.batchSaveWishlist(
                spots: selectedSpots,
                sourcePlatform: "TEXT",
                importTripId: tripId,
                importNodeKey: nodeKey
            )
            onImported?()
            dismiss()
        } catch {
            errorMsg = error.localizedDescription
        }
    }

    private func categoryLabel(_ code: String) -> String {
        switch code.uppercased() {
        case "FOOD": return "美食"
        case "CAFE": return "咖啡/茶"
        case "PHOTO": return "机位"
        case "SHOP": return "逛街"
        default: return "景点"
        }
    }
}
