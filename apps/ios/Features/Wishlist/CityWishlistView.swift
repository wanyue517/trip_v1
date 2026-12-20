import SwiftUI
import CoreLocation

/// V3.0 City-grouped Wishlist Inbox (reachable from Profile -> 城市心愿夹)
public struct CityWishlistView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var items: [WishlistItem] = []
    @State private var isLoading = false
    @State private var showImportSheet = false
    @State private var selectedCityFilter: String = "全部"

    private var cities: [String] {
        let grouped = Array(Set(items.map(\.cityName))).sorted()
        return ["全部"] + grouped
    }

    private var filtered: [WishlistItem] {
        selectedCityFilter == "全部" ? items : items.filter { $0.cityName == selectedCityFilter }
    }

    public init() {}

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                HStack {
                    Button { dismiss() } label: {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(AppColor.textPrimary)
                            .frame(width: 36, height: 36)
                            .background(AppColor.surfaceCard)
                            .clipShape(Circle())
                    }
                    .buttonStyle(.plain)

                    Text("城市心愿夹")
                        .font(AppFont.sectionTitle)
                        .foregroundStyle(AppColor.textPrimary)

                    Spacer()

                    Button {
                        showImportSheet = true
                    } label: {
                        Label("贴文案", systemImage: "plus")
                            .font(AppFont.captionBold)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 12)
                            .frame(height: 32)
                            .background(AppColor.primaryGradient)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)

                if cities.count > 1 {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(cities, id: \.self) { c in
                                AppFilterPill(c, isSelected: selectedCityFilter == c) {
                                    selectedCityFilter = c
                                }
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 10)
                    }
                }

                ScrollView(showsIndicators: false) {
                    if isLoading {
                        ProgressView().padding(.top, 48)
                    } else if filtered.isEmpty {
                        VStack(spacing: 12) {
                            Image(systemName: "bookmark.circle")
                                .font(.system(size: 38))
                                .foregroundStyle(AppColor.textTertiary)
                            Text("暂无收藏心愿")
                                .font(AppFont.bodyMd)
                                .foregroundStyle(AppColor.textSecondary)
                            Button {
                                showImportSheet = true
                            } label: {
                                Text("贴文案落图")
                                    .font(AppFont.labelLg)
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 20)
                                    .frame(height: 40)
                                    .background(AppColor.primaryGradient)
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.top, 70)
                    } else {
                        LazyVStack(spacing: 10) {
                            ForEach(filtered) { item in
                                HStack(spacing: 10) {
                                    VStack(alignment: .leading, spacing: 4) {
                                        HStack(spacing: 6) {
                                            Text(item.title)
                                                .font(.system(size: 15, weight: .bold))
                                                .foregroundStyle(AppColor.textPrimary)
                                                .lineLimit(1)
                                            AppTag(item.cityName, tone: .primary)
                                        }
                                        if let note = item.sourceExcerpt, !note.isEmpty {
                                            Text(note)
                                                .font(AppFont.caption)
                                                .foregroundStyle(AppColor.textSecondary)
                                                .lineLimit(1)
                                        }
                                    }
                                    Spacer()
                                    NavigationLink {
                                        InAppNavigationView(
                                            destinationName: item.title,
                                            destinationCoordinate: CLLocationCoordinate2D(latitude: item.latitude, longitude: item.longitude),
                                            subtitle: item.cityName
                                        )
                                    } label: {
                                        Image(systemName: "location.north.line.fill")
                                            .font(.system(size: 13, weight: .semibold))
                                            .foregroundStyle(AppColor.primary)
                                            .frame(width: 32, height: 32)
                                            .background(AppColor.primaryContainer)
                                            .clipShape(Circle())
                                    }
                                    .buttonStyle(.plain)

                                    Button {
                                        Task { await delete(item) }
                                    } label: {
                                        Image(systemName: "trash")
                                            .font(.system(size: 13, weight: .semibold))
                                            .foregroundStyle(AppColor.textTertiary)
                                            .frame(width: 32, height: 32)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(12)
                                .background(AppColor.surfaceCard)
                                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                                .shadow(color: AppColor.shadowCard, radius: 6, x: 0, y: 2)
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 30)
                    }
                }
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .task { await reload() }
        .sheet(isPresented: $showImportSheet) {
            WishlistImportSheet(onImported: { Task { await reload() } })
        }
    }

    private func reload() async {
        isLoading = true
        defer { isLoading = false }
        do {
            try await appState.ensureAuthenticated()
            items = try await appState.apiClient.listWishlist()
        } catch {
            // keep empty
        }
    }

    private func delete(_ item: WishlistItem) async {
        do {
            try await appState.apiClient.deleteWishlistItem(id: item.id)
            items.removeAll { $0.id == item.id }
        } catch {
            // ignore
        }
    }
}
