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
    @State private var selectedCities: Set<String> = []
    @State private var locationManager = LocationManager()
    @State private var detectedOriginCity: String?
    @State private var dismissedAutoOrigin = false
    @State private var cameraPosition: MapCameraPosition = .region(
        MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: 31.8, longitude: 109.5),
            span: MKCoordinateSpan(latitudeDelta: 18, longitudeDelta: 22)
        )
    )
    @State private var isSubmitted = false

    private var filteredCities: [PlaceCandidate] {
        let trimmed = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return cities }
        if !remoteSearchResults.isEmpty { return remoteSearchResults }
        return cities.filter { $0.name.contains(trimmed) || $0.province.contains(trimmed) }
    }

    public var body: some View {
        AppCard {
            VStack(alignment: .leading, spacing: AppSpacing.md) {
                HStack(spacing: 8) {
                    Image(systemName: "map.circle.fill")
                        .font(.system(size: 20))
                        .foregroundStyle(AppColor.skyBlue)
                    Text(title)
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
                }

                // Humanized auto-located origin confirmation prompt
                if field == "origin", !isSubmitted, !dismissedAutoOrigin {
                    if let detected = detectedOriginCity {
                        VStack(alignment: .leading, spacing: 10) {
                            HStack(spacing: 6) {
                                Image(systemName: "location.circle.fill")
                                    .foregroundStyle(AppColor.primary)
                                Text("定位到你当前在「\(detected)」，是否直接设为出发地？")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textPrimary)
                            }
                            HStack(spacing: 10) {
                                Button {
                                    isSubmitted = true
                                    selectedCities = [detected]
                                    onSubmit(["field": field, "value": detected], "从\(detected)出发")
                                } label: {
                                    Text("就从\(detected)出发")
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(.white)
                                        .padding(.horizontal, 14)
                                        .frame(height: 34)
                                        .background(AppColor.primary)
                                        .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)

                                Button {
                                    dismissedAutoOrigin = true
                                } label: {
                                    Text("换其他城市")
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(AppColor.textSecondary)
                                        .padding(.horizontal, 12)
                                        .frame(height: 34)
                                        .background(Color.white)
                                        .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(AppColor.primaryContainer)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                    } else if locationManager.isLocating {
                        ProgressView().scaleEffect(0.8)
                    }
                }

                // Interactive MapKit selector
                Map(position: $cameraPosition) {
                    ForEach(filteredCities) { city in
                        Annotation(city.name, coordinate: CLLocationCoordinate2D(latitude: city.latitude, longitude: city.longitude)) {
                            Button(action: { toggleCity(city) }) {
                                VStack(spacing: 2) {
                                    Text(city.name)
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundStyle(selectedCities.contains(city.name) ? .white : AppColor.textPrimary)
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 4)
                                        .background(selectedCities.contains(city.name) ? AppColor.primary : Color.white)
                                        .clipShape(Capsule())
                                        .shadow(color: .black.opacity(0.15), radius: 4, x: 0, y: 2)
                                    Circle()
                                        .fill(selectedCities.contains(city.name) ? AppColor.primary : AppColor.skyBlue)
                                        .frame(width: 10, height: 10)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .frame(height: 190)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
                .disabled(isSubmitted)

                // Search bar + optional current location
                HStack(spacing: 8) {
                    HStack(spacing: 6) {
                        Image(systemName: "magnifyingglass")
                            .foregroundStyle(AppColor.textTertiary)
                        TextField("搜索任意城市或景点…", text: $searchText)
                            .font(AppFont.bodySm)
                            .task(id: searchText) {
                                let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
                                guard !q.isEmpty else {
                                    remoteSearchResults = []
                                    return
                                }
                                try? await Task.sleep(nanoseconds: 250_000_000)
                                var combined: [PlaceCandidate] = []
                                if !appState.useOfflineDemoMode,
                                   let found = try? await appState.apiClient.searchPlaces(query: q) {
                                    combined.append(contentsOf: found)
                                }
                                // Apple native MKLocalSearch fallback so ANY city/county/scenic spot in China is selectable!
                                if combined.isEmpty {
                                    let req = MKLocalSearch.Request()
                                    req.naturalLanguageQuery = q
                                    req.region = MKCoordinateRegion(
                                        center: CLLocationCoordinate2D(latitude: 35.0, longitude: 105.0),
                                        span: MKCoordinateSpan(latitudeDelta: 35, longitudeDelta: 45)
                                    )
                                    if let resp = try? await MKLocalSearch(request: req).start() {
                                        combined = resp.mapItems.prefix(6).enumerated().map { idx, item in
                                            let coord = item.placemark.coordinate
                                            let rawName = item.placemark.locality ?? item.name ?? q
                                            let cleanName = rawName.replacingOccurrences(of: "市", with: "")
                                            let prov = item.placemark.administrativeArea ?? "中国"
                                            return PlaceCandidate(
                                                cityCode: "mk_\(idx)_\(cleanName)",
                                                name: cleanName,
                                                province: prov,
                                                region: nil,
                                                latitude: coord.latitude,
                                                longitude: coord.longitude,
                                                crs: "GCJ-02",
                                                highlights: nil,
                                                tags: nil
                                            )
                                        }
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
                    }
                    .padding(.horizontal, 12)
                    .frame(height: 40)
                    .background(AppColor.bgSoft)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                    if allowCurrentLocation {
                        Button(action: {
                            Task {
                                if let detected = await locationManager.detectCurrentCity() {
                                    if let matched = cities.first(where: { $0.name == detected || detected.contains($0.name) }) {
                                        toggleCity(matched)
                                    } else {
                                        selectedCities = [detected]
                                    }
                                }
                            }
                        }) {
                            HStack(spacing: 4) {
                                if locationManager.isLocating {
                                    ProgressView().scaleEffect(0.75)
                                } else {
                                    Image(systemName: "location.fill")
                                }
                                Text(locationManager.isLocating ? "定位中" : "定位")
                            }
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.primary)
                            .padding(.horizontal, 12)
                            .frame(height: 40)
                            .background(AppColor.primaryContainer)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .disabled(isSubmitted || locationManager.isLocating)
                    }
                }

                // Quick city chips
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(filteredCities.prefix(10)) { city in
                            let selected = selectedCities.contains(city.name)
                            Button(action: { toggleCity(city) }) {
                                Text(city.name)
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(selected ? .white : AppColor.textPrimary)
                                    .padding(.horizontal, 12)
                                    .frame(height: 36)
                                    .background(selected ? AppColor.primary : AppColor.bgSoft)
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                            .disabled(isSubmitted)
                        }
                    }
                }

                if isSubmitted {
                    Label("已选定：\(selectedCities.sorted().joined(separator: "、"))", systemImage: "checkmark.circle.fill")
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.success)
                } else {
                    AppButton(
                        selectedCities.isEmpty ? "请先在地图或上方点选城市" : "确认选择（\(selectedCities.sorted().joined(separator: "、"))）",
                        icon: "checkmark",
                        variant: .primary,
                        fullWidth: true,
                        isDisabled: selectedCities.isEmpty
                    ) {
                        isSubmitted = true
                        let sorted = selectedCities.sorted()
                        if multiSelect {
                            onSubmit(["field": field, "values": sorted], "我想去：\(sorted.joined(separator: "、"))")
                        } else if let first = sorted.first {
                            onSubmit(["field": field, "value": first], "我从 \(first) 出发")
                        }
                    }
                }
            }
        }
        .task {
            guard field == "origin", allowCurrentLocation, !isSubmitted, detectedOriginCity == nil else { return }
            if let city = await locationManager.detectCurrentCity(), !city.isEmpty {
                detectedOriginCity = city
            }
        }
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
