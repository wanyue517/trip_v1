import SwiftUI

/// App-wide Unified DB-First Place Search Sheet:
/// - Searches local DB first (391 cities + 9,388 POIs/scenic anchors + provinces), falling back to Amap only on zero local hits.
/// - Searching a province automatically expands its cities for 1-tap selection.
/// - Searching a POI/scenic anchor automatically surfaces its owning city (and anchor stop when applicable).
/// - Enforces forbidden names (e.g. origin city cannot be added as a destination stop).
public struct UnifiedPlaceSearchSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(AppState.self) private var appState

    public let title: String
    public let forbiddenNames: Set<String>
    public let existingNames: Set<String>
    public let onSelect: (String, Double?, Double?, String?) -> Void

    @State private var query = ""
    @State private var loading = false
    @State private var result: UnifiedPlaceSearchResponse?
    @State private var searchTask: Task<Void, Never>?

    public init(
        title: String = "添加目的地",
        forbiddenNames: Set<String> = [],
        existingNames: Set<String> = [],
        onSelect: @escaping (String, Double?, Double?, String?) -> Void
    ) {
        self.title = title
        self.forbiddenNames = forbiddenNames
        self.existingNames = existingNames
        self.onSelect = onSelect
    }

    private func normalized(_ raw: String) -> String {
        let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if let idx = t.firstIndex(of: "("), t.hasSuffix(")") {
            let inner = String(t[t.index(after: idx)..<t.index(before: t.endIndex)])
            return inner.replacingOccurrences(of: "市", with: "")
        }
        return t.replacingOccurrences(of: "市", with: "")
    }

    private func isForbidden(_ value: String) -> Bool {
        let n = normalized(value)
        return forbiddenNames.contains { normalized($0) == n }
    }

    private func isExisting(_ value: String) -> Bool {
        let n = normalized(value)
        return existingNames.contains { $0 == value || normalized($0) == n }
    }

    public var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(AppColor.textSecondary)
                    TextField("搜城市、省份或景点", text: $query)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .submitLabel(.search)
                        .onChange(of: query) { _, newValue in
                            scheduleSearch(newValue)
                        }
                    if !query.isEmpty {
                        Button {
                            query = ""
                            scheduleSearch("")
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(AppColor.textTertiary)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 14)
                .frame(height: 44)
                .background(Color(hex: 0xF1F5F9))
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .padding(.horizontal, 16)
                .padding(.vertical, 10)

                if loading && result == nil {
                    Spacer()
                    ProgressView()
                    Spacer()
                } else {
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 18) {
                            if let provinces = result?.provinces, !provinces.isEmpty {
                                ForEach(provinces) { prov in
                                    VStack(alignment: .leading, spacing: 10) {
                                        HStack {
                                            Text(prov.province)
                                                .font(AppFont.cardTitle)
                                                .foregroundStyle(AppColor.textPrimary)
                                            Text("\(prov.cityCount)城")
                                                .font(AppFont.caption)
                                                .foregroundStyle(AppColor.textSecondary)
                                        }
                                        FlowLayout(spacing: 8, lineSpacing: 8) {
                                            ForEach(prov.cities) { city in
                                                cityChip(city)
                                            }
                                        }
                                    }
                                }
                            }

                            if let pois = result?.pois, !pois.isEmpty {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text("景点与地标")
                                        .font(AppFont.captionBold)
                                        .foregroundStyle(AppColor.textSecondary)
                                    ForEach(pois) { poi in
                                        poiRow(poi)
                                    }
                                }
                            }

                            if let cities = result?.cities, !cities.isEmpty {
                                VStack(alignment: .leading, spacing: 8) {
                                    Text(query.trimmingCharacters(in: .whitespaces).isEmpty ? "热门城市" : "城市")
                                        .font(AppFont.captionBold)
                                        .foregroundStyle(AppColor.textSecondary)
                                    ForEach(cities) { city in
                                        cityRow(city)
                                    }
                                }
                            }

                            if let r = result, r.provinces.isEmpty && r.cities.isEmpty && r.pois.isEmpty && !loading {
                                VStack(spacing: 8) {
                                    Image(systemName: "mappin.slash")
                                        .font(.system(size: 28))
                                        .foregroundStyle(AppColor.textTertiary)
                                    Text("未找到匹配地点")
                                        .font(AppFont.bodyMd)
                                        .foregroundStyle(AppColor.textSecondary)
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 48)
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 24)
                    }
                }
            }
            .background(Color(hex: 0xF8FAFC))
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .task {
                await performSearch("")
            }
        }
    }

    private func cityChip(_ city: UnifiedCityResult) -> some View {
        let forbidden = isForbidden(city.cityName)
        let existing = isExisting(city.cityName)
        let disabled = forbidden || existing
        return Button {
            onSelect(city.cityName, city.latitude, city.longitude, city.province)
            dismiss()
        } label: {
            HStack(spacing: 4) {
                Text(city.cityName)
                    .font(AppFont.labelMd)
                if forbidden {
                    Text("出发地")
                        .font(.system(size: 10, weight: .medium))
                } else if existing {
                    Image(systemName: "checkmark")
                        .font(.system(size: 10, weight: .bold))
                }
            }
            .foregroundStyle(disabled ? AppColor.textTertiary : AppColor.textPrimary)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(disabled ? Color(hex: 0xF1F5F9) : AppColor.surfaceCard)
            .clipShape(Capsule())
            .overlay(
                Capsule().stroke(disabled ? Color.clear : AppColor.borderSubtle, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .disabled(disabled)
    }

    private func cityRow(_ city: UnifiedCityResult) -> some View {
        let forbidden = isForbidden(city.cityName)
        let existing = isExisting(city.cityName)
        let disabled = forbidden || existing
        return Button {
            onSelect(city.cityName, city.latitude, city.longitude, city.province)
            dismiss()
        } label: {
            HStack(spacing: 12) {
                Image(systemName: "building.2.fill")
                    .font(.system(size: 15))
                    .foregroundStyle(disabled ? AppColor.textTertiary : AppColor.primary)
                    .frame(width: 34, height: 34)
                    .background((disabled ? Color(hex: 0xF1F5F9) : AppColor.primary.opacity(0.1)))
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(city.cityName)
                            .font(AppFont.bodyMd.weight(.semibold))
                            .foregroundStyle(disabled ? AppColor.textTertiary : AppColor.textPrimary)
                        if let prov = city.province, !prov.isEmpty, prov != city.cityName {
                            Text(prov)
                                .font(AppFont.caption)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                    }
                    if let intro = city.intro, !intro.isEmpty {
                        Text(intro)
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(1)
                    }
                }
                Spacer()
                if forbidden {
                    Text("出发地")
                        .font(AppFont.micro)
                        .foregroundStyle(AppColor.textTertiary)
                } else if existing {
                    Text("已添加")
                        .font(AppFont.micro)
                        .foregroundStyle(AppColor.textTertiary)
                } else {
                    Image(systemName: "plus.circle.fill")
                        .font(.system(size: 20))
                        .foregroundStyle(AppColor.primary)
                }
            }
            .padding(12)
            .background(AppColor.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(disabled)
    }

    private func poiRow(_ poi: UnifiedPoiResult) -> some View {
        let forbidden = isForbidden(poi.cityName)
        let existing = isExisting(poi.selectValue)
        let disabled = forbidden || existing
        let provCity = [poi.province, poi.cityName]
            .compactMap { $0 }
            .filter { !$0.isEmpty }
            .reduce(into: [String]()) { if !$0.contains($1) { $0.append($1) } }
            .joined(separator: "·")

        return HStack(spacing: 10) {
            Button {
                onSelect(poi.selectValue, poi.latitude, poi.longitude, poi.province)
                dismiss()
            } label: {
                HStack(spacing: 12) {
                    Image(systemName: poi.routeAnchor ? "mountain.2.fill" : "mappin.and.ellipse")
                        .font(.system(size: 15))
                        .foregroundStyle(disabled ? AppColor.textTertiary : AppColor.secondary)
                        .frame(width: 34, height: 34)
                        .background(disabled ? Color(hex: 0xF1F5F9) : AppColor.secondary.opacity(0.12))
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                    VStack(alignment: .leading, spacing: 2) {
                        Text(poi.anchorName ?? poi.title)
                            .font(AppFont.bodyMd.weight(.semibold))
                            .foregroundStyle(disabled ? AppColor.textTertiary : AppColor.textPrimary)
                            .lineLimit(1)
                        Text(provCity)
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(1)
                    }
                    Spacer()
                }
            }
            .buttonStyle(.plain)
            .disabled(disabled)

            if forbidden {
                Text("出发地")
                    .font(AppFont.micro)
                    .foregroundStyle(AppColor.textTertiary)
            } else if existing {
                Text("已添加")
                    .font(AppFont.micro)
                    .foregroundStyle(AppColor.textTertiary)
            } else {
                // Allow picking the owning city directly when user searched a POI
                if poi.routeAnchor {
                    Button {
                        onSelect(poi.cityName, poi.latitude, poi.longitude, poi.province)
                        dismiss()
                    } label: {
                        Text(poi.cityName)
                            .font(AppFont.captionBold)
                            .foregroundStyle(AppColor.primary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(AppColor.primary.opacity(0.1))
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
                Button {
                    onSelect(poi.selectValue, poi.latitude, poi.longitude, poi.province)
                    dismiss()
                } label: {
                    Image(systemName: "plus.circle.fill")
                        .font(.system(size: 20))
                        .foregroundStyle(AppColor.secondary)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(12)
        .background(AppColor.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    private func scheduleSearch(_ text: String) {
        searchTask?.cancel()
        searchTask = Task {
            try? await Task.sleep(nanoseconds: 220_000_000)
            guard !Task.isCancelled else { return }
            await performSearch(text)
        }
    }

    @MainActor
    private func performSearch(_ text: String) async {
        loading = true
        defer { loading = false }
        if let resp = try? await appState.apiClient.unifiedSearchPlaces(query: text, limit: 18) {
            result = resp
        }
    }
}
