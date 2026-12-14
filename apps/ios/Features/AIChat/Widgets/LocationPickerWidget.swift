import MapKit
import SwiftUI

public struct LocationPickerWidget: View {
    @Environment(AppState.self) private var appState
    let field: String
    let title: String
    let subtitle: String
    let multiSelect: Bool
    let allowCurrentLocation: Bool
    let cities: [PlaceCandidate]
    let onSubmit: ([String: Any], String) -> Void

    @State private var searchText = ""
    @State private var remoteSearchResults: [PlaceCandidate] = []
    @State private var isSearching = false
    @State private var selectedCities: Set<String> = []
    @State private var locationManager = LocationManager()
    @State private var detectedOriginCity: String?
    @State private var dismissedAutoOrigin = false
    @State private var cameraPosition: MapCameraPosition = .region(
        MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: 33.5, longitude: 110.0),
            span: MKCoordinateSpan(latitudeDelta: 18, longitudeDelta: 22)
        )
    )
    @State private var isSubmitted = false

    private let brandDark = Color(hex: 0x21796C)
    private let brandSoft = Color(hex: 0xEDF3EF)
    private let inkPrimary = Color(hex: 0x192D35)
    private let inkMuted = Color(hex: 0x63786F)

    private var displayedCities: [PlaceCandidate] {
        let trimmed = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return cities }
        var seen = Set<String>()
        var merged: [PlaceCandidate] = []
        for item in remoteSearchResults {
            if seen.insert(item.name).inserted { merged.append(item) }
        }
        for item in cities where item.name.contains(trimmed) || item.province.contains(trimmed) {
            if seen.insert(item.name).inserted { merged.append(item) }
        }
        return merged
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                Image(systemName: "mappin.and.ellipse")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(brandDark)
                Text(title)
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(inkPrimary)
            }

            if field == "origin", !isSubmitted, !dismissedAutoOrigin, let detected = detectedOriginCity {
                HStack(spacing: 10) {
                    Image(systemName: "location.fill")
                        .font(.system(size: 14))
                        .foregroundStyle(brandDark)
                    Text("当前位于 \(detected)")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(inkPrimary)
                    Spacer()
                    Button {
                        isSubmitted = true
                        selectedCities = [detected]
                        onSubmit(["field": field, "value": detected], "从\(detected)出发")
                    } label: {
                        Text("设为出发地")
                            .font(.system(size: 13, weight: .semibold))
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 12)
                            .frame(height: 32)
                            .background(brandDark)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .padding(12)
                .background(brandSoft)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }

            // Real-time search bar (Backend + Apple MKLocalSearch)
            HStack(spacing: 8) {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .font(.system(size: 15))
                        .foregroundStyle(inkMuted)

                    TextField("输入城市、省份或地区实时搜索", text: $searchText)
                        .font(.system(size: 15))
                        .foregroundStyle(inkPrimary)
                        .submitLabel(.search)
                        .onSubmit {
                            let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
                            if let first = displayedCities.first {
                                toggleCity(first)
                            } else if !q.isEmpty {
                                selectCustomName(q)
                            }
                        }
                        .task(id: searchText) {
                            await performLiveSearch(query: searchText)
                        }

                    if isSearching {
                        ProgressView().scaleEffect(0.75)
                    } else if !searchText.isEmpty {
                        Button {
                            searchText = ""
                            remoteSearchResults = []
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(inkMuted)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 12)
                .frame(height: 44)
                .background(Color(hex: 0xF6F8F7))
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .stroke(Color(hex: 0xE3EBE6), lineWidth: 1)
                )

                if allowCurrentLocation {
                    Button {
                        Task {
                            if let detected = await locationManager.detectCurrentCity() {
                                selectCustomName(detected)
                            }
                        }
                    } label: {
                        Image(systemName: "location.fill")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(brandDark)
                            .frame(width: 44, height: 44)
                            .background(brandSoft)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .disabled(isSubmitted || locationManager.isLocating)
                }
            }

            // Live vertical search results list when typing
            let trimmed = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty && !isSubmitted {
                VStack(spacing: 0) {
                    if displayedCities.isEmpty && !isSearching {
                        Button {
                            selectCustomName(trimmed)
                        } label: {
                            HStack {
                                Image(systemName: "plus.circle.fill")
                                    .foregroundStyle(brandDark)
                                Text("选择「\(trimmed)」")
                                    .font(.system(size: 15, weight: .semibold))
                                    .foregroundStyle(inkPrimary)
                                Spacer()
                            }
                            .padding(.horizontal, 12)
                            .frame(height: 44)
                        }
                        .buttonStyle(.plain)
                    } else {
                        ForEach(displayedCities.prefix(6)) { city in
                            let selected = selectedCities.contains(city.name)
                            Button {
                                toggleCity(city)
                            } label: {
                                HStack(spacing: 10) {
                                    Image(systemName: "mappin.circle.fill")
                                        .foregroundStyle(selected ? brandDark : inkMuted)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(city.name)
                                            .font(.system(size: 15, weight: .semibold))
                                            .foregroundStyle(inkPrimary)
                                        Text(city.province)
                                            .font(.system(size: 12))
                                            .foregroundStyle(inkMuted)
                                    }
                                    Spacer()
                                    Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                        .foregroundStyle(selected ? brandDark : Color(hex: 0xC6D2CC))
                                }
                                .padding(.horizontal, 12)
                                .frame(height: 48)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            Divider().padding(.leading, 38)
                        }
                    }
                }
                .background(Color(hex: 0xFAFBF9))
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .stroke(Color(hex: 0xE3EBE6), lineWidth: 1)
                )
            } else {
                // Interactive Map + Quick Chips when browsing
                Map(position: $cameraPosition) {
                    ForEach(displayedCities.prefix(12)) { city in
                        Annotation(city.name, coordinate: CLLocationCoordinate2D(latitude: city.latitude, longitude: city.longitude)) {
                            Button(action: { toggleCity(city) }) {
                                Text(city.name)
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(selectedCities.contains(city.name) ? .white : inkPrimary)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 4)
                                    .background(selectedCities.contains(city.name) ? brandDark : Color.white)
                                    .clipShape(Capsule())
                                    .shadow(color: .black.opacity(0.14), radius: 3, x: 0, y: 1)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .frame(height: 156)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .disabled(isSubmitted)

                FlowLayout(spacing: 8, lineSpacing: 8) {
                    ForEach(displayedCities.prefix(10)) { city in
                        let selected = selectedCities.contains(city.name)
                        Button(action: { toggleCity(city) }) {
                            Text(city.name)
                                .font(.system(size: 13, weight: .semibold))
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                                .foregroundStyle(selected ? .white : inkPrimary)
                                .padding(.horizontal, 12)
                                .frame(height: 34)
                                .background(selected ? brandDark : Color(hex: 0xF6F8F7))
                                .clipShape(Capsule())
                                .overlay(
                                    Capsule().stroke(selected ? Color.clear : Color(hex: 0xE3EBE6), lineWidth: 1)
                                )
                        }
                        .buttonStyle(.plain)
                        .disabled(isSubmitted)
                    }
                }
            }

            if isSubmitted {
                Label("已选定：\(selectedCities.sorted().joined(separator: "、"))", systemImage: "checkmark.circle.fill")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(brandDark)
            } else {
                Button {
                    guard !selectedCities.isEmpty else { return }
                    isSubmitted = true
                    let sorted = selectedCities.sorted()
                    if multiSelect {
                        onSubmit(["field": field, "values": sorted], "我想去：\(sorted.joined(separator: "、"))")
                    } else if let first = sorted.first {
                        onSubmit(["field": field, "value": first], "我从 \(first) 出发")
                    }
                } label: {
                    Text(selectedCities.isEmpty ? "请选择城市" : "确认选择（\(selectedCities.sorted().joined(separator: "、"))）")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(selectedCities.isEmpty ? Color(hex: 0xA8BDB6) : brandDark)
                        .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(selectedCities.isEmpty)
            }
        }
        .padding(16)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .stroke(Color(hex: 0xE3EBE6), lineWidth: 1)
        )
        .task {
            guard field == "origin", allowCurrentLocation, !isSubmitted, detectedOriginCity == nil else { return }
            if let city = await locationManager.detectCurrentCity(), !city.isEmpty {
                detectedOriginCity = city
            }
        }
    }

    private func performLiveSearch(query: String) async {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else {
            remoteSearchResults = []
            isSearching = false
            return
        }
        isSearching = true
        defer { isSearching = false }
        try? await Task.sleep(nanoseconds: 200_000_000)
        guard !Task.isCancelled else { return }

        var combined: [PlaceCandidate] = []
        var seen = Set<String>()

        if !appState.useOfflineDemoMode,
           let backendFound = try? await appState.apiClient.searchPlaces(query: q) {
            for item in backendFound where seen.insert(item.name).inserted {
                combined.append(item)
            }
        }

        // Always enrich with Apple native MKLocalSearch so ANY city/county/coastal town in China is found live
        let req = MKLocalSearch.Request()
        req.naturalLanguageQuery = q
        req.region = MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: 35.0, longitude: 105.0),
            span: MKCoordinateSpan(latitudeDelta: 36, longitudeDelta: 48)
        )
        if let resp = try? await MKLocalSearch(request: req).start() {
            for (idx, item) in resp.mapItems.prefix(6).enumerated() {
                let coord = item.placemark.coordinate
                let rawName = item.placemark.locality ?? item.placemark.subAdministrativeArea ?? item.name ?? q
                let cleanName = rawName.replacingOccurrences(of: "市", with: "").trimmingCharacters(in: .whitespacesAndNewlines)
                guard !cleanName.isEmpty, seen.insert(cleanName).inserted else { continue }
                let prov = item.placemark.administrativeArea ?? "中国"
                combined.append(PlaceCandidate(
                    cityCode: "mk_\(idx)_\(cleanName)",
                    name: cleanName,
                    province: prov,
                    region: nil,
                    latitude: coord.latitude,
                    longitude: coord.longitude,
                    crs: "GCJ-02",
                    highlights: nil,
                    tags: nil
                ))
            }
        }

        remoteSearchResults = combined
        if let first = combined.first {
            withAnimation {
                cameraPosition = .region(MKCoordinateRegion(
                    center: CLLocationCoordinate2D(latitude: first.latitude, longitude: first.longitude),
                    span: MKCoordinateSpan(latitudeDelta: 4, longitudeDelta: 4)
                ))
            }
        }
    }

    private func selectCustomName(_ name: String) {
        let cleaned = name.replacingOccurrences(of: "市", with: "").trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleaned.isEmpty else { return }
        if multiSelect {
            selectedCities.insert(cleaned)
        } else {
            selectedCities = [cleaned]
        }
        searchText = ""
    }

    private func toggleCity(_ city: PlaceCandidate) {
        if multiSelect {
            if selectedCities.contains(city.name) {
                selectedCities.remove(city.name)
            } else {
                selectedCities.insert(city.name)
            }
        } else {
            selectedCities = [city.name]
        }
        withAnimation {
            cameraPosition = .region(
                MKCoordinateRegion(
                    center: CLLocationCoordinate2D(latitude: city.latitude, longitude: city.longitude),
                    span: MKCoordinateSpan(latitudeDelta: 6, longitudeDelta: 6)
                )
            )
        }
    }
}
