import MapKit
import SwiftUI

public struct TripListView: View {
    @Environment(AppState.self) private var appState
    @State private var selectedFilter: String = "ALL"
    let onOpenTrip: (TripDetail) -> Void
    let onStartNewAIPlan: () -> Void

    private var filteredTrips: [TripDetail] {
        if selectedFilter == "ALL" { return appState.trips }
        return appState.trips.filter { $0.state.uppercased() == selectedFilter }
    }

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                HStack {
                    Text("我的行程")
                        .font(AppFont.headlineLg)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    AppButton("新建计划", icon: "plus", variant: .primary) {
                        onStartNewAIPlan()
                    }
                }

                // Clean filter bar across trip states
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach([("ALL", "全部"), ("ACTIVE", "进行中"), ("READY", "待出发"), ("COMPLETED", "已完成")], id: \.0) { code, label in
                            let active = selectedFilter == code
                            Button {
                                selectedFilter = code
                            } label: {
                                Text(label)
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(active ? .white : AppColor.textSecondary)
                                    .padding(.horizontal, 14)
                                    .frame(height: 32)
                                    .background(active ? AppColor.primary : Color.white)
                                    .clipShape(Capsule())
                                    .overlay(
                                        Capsule().stroke(active ? Color.clear : AppColor.borderSubtle, lineWidth: 0.75)
                                    )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if filteredTrips.isEmpty {
                    AppCard(padding: 20, style: .standard) {
                        VStack(spacing: 12) {
                            Image(systemName: "suitcase.rolling")
                                .font(.system(size: 32))
                                .foregroundStyle(AppColor.textTertiary)
                            Text(selectedFilter == "ALL" ? "还没有旅行计划" : "该状态下暂无行程")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Text("告诉 AI 想去的城市与天数，快速生成可比较的路线方案")
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                                .multilineTextAlignment(.center)
                            AppButton("去生成旅行计划", variant: .primary) {
                                onStartNewAIPlan()
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                    }
                } else {
                    ForEach(filteredTrips) { trip in
                        AppCard(padding: 16, style: .standard) {
                            VStack(alignment: .leading, spacing: 10) {
                                HStack(alignment: .firstTextBaseline) {
                                    Text(trip.title)
                                        .font(AppFont.headlineMd)
                                        .foregroundStyle(AppColor.textPrimary)
                                    Spacer()
                                    if let minB = trip.budgetMin {
                                        Text("¥\(Int(minB))起")
                                            .font(AppFont.monoMd)
                                            .foregroundStyle(AppColor.primary)
                                    }
                                }

                                HStack(spacing: 8) {
                                    AppTag(
                                        trip.state == "ACTIVE" ? "进行中" : (trip.state == "COMPLETED" ? "已完成" : "待出发"),
                                        tone: trip.state == "ACTIVE" ? .success : .neutral
                                    )
                                    Text("\(trip.startDate ?? "灵活日期") · 共 \(trip.totalDays) 天")
                                        .font(AppFont.bodySm)
                                        .foregroundStyle(AppColor.textSecondary)
                                }

                                HStack(spacing: 6) {
                                    Image(systemName: "tram.fill")
                                        .font(.system(size: 11))
                                        .foregroundStyle(AppColor.textTertiary)
                                    Text(trip.routeSummary)
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(AppColor.textPrimary)
                                        .lineLimit(1)
                                    Spacer()
                                    Image(systemName: "chevron.right")
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundStyle(AppColor.textTertiary)
                                }
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(AppColor.bgSoft)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                            }
                        }
                        .contentShape(Rectangle())
                        .onTapGesture { onOpenTrip(trip) }
                    }
                }
            }
            .padding(AppSpacing.pageMargin)
            .padding(.bottom, 108)
        }
        .background(AppColor.bgPage)
        .refreshable {
            await appState.refreshTrips()
        }
        .task {
            await appState.refreshTrips()
        }
    }
}

public struct TripDetailView: View {
    let trip: TripDetail
    @State private var cameraPosition: MapCameraPosition = .automatic

    private var coords: [CLLocationCoordinate2D] {
        trip.stops.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }
    }

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                AppCard(padding: 16, style: .elevated) {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(alignment: .firstTextBaseline) {
                            Text(trip.title)
                                .font(AppFont.headlineLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Spacer()
                            if let minB = trip.budgetMin {
                                Text("¥\(Int(minB))起")
                                    .font(AppFont.monoMd)
                                    .foregroundStyle(AppColor.primary)
                            }
                        }

                        Text(trip.routeSummary)
                            .font(AppFont.bodyMd)
                            .foregroundStyle(AppColor.textSecondary)

                        HStack(spacing: 12) {
                            AppTag(trip.state == "ACTIVE" ? "进行中" : "已确认", tone: trip.state == "ACTIVE" ? .success : .neutral)
                            Text("\(trip.startDate ?? "灵活日期") · \(trip.totalDays)天")
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                        }

                        NavigationLink {
                            TravelModeView(trip: trip)
                        } label: {
                            HStack {
                                Image(systemName: "figure.walk.motion")
                                Text("开启旅行模式 · 打卡与足迹")
                                    .font(AppFont.labelLg)
                                Spacer()
                                Image(systemName: "chevron.right")
                            }
                            .foregroundStyle(.white)
                            .padding(.horizontal, 16)
                            .frame(height: 44)
                            .background(AppColor.primary)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .padding(.top, 4)
                    }
                }

                Map(position: $cameraPosition) {
                    if coords.count >= 2 {
                        MapPolyline(coordinates: coords)
                            .stroke(AppColor.primary, lineWidth: 3.5)
                    }
                    ForEach(trip.stops) { stop in
                        Annotation(stop.displayName, coordinate: CLLocationCoordinate2D(latitude: stop.latitude, longitude: stop.longitude)) {
                            Text("\(stop.seq). \(stop.displayName)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(stop.source == "ai_recommended" ? AppColor.secondary : AppColor.primary)
                                .clipShape(Capsule())
                        }
                    }
                }
                .frame(height: 210)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))

                Text("城市停留安排")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)

                ForEach(trip.stops) { stop in
                    AppCard(padding: 14) {
                        VStack(alignment: .leading, spacing: 6) {
                            HStack {
                                Text("\(stop.seq). \(stop.displayName)")
                                    .font(AppFont.titleLg)
                                    .foregroundStyle(AppColor.textPrimary)
                                if stop.role == "ORIGIN" {
                                    AppTag("出发地", tone: .neutral)
                                } else if stop.source == "ai_recommended" {
                                    AppTag("顺路推荐", tone: .lavender)
                                }
                                Spacer()
                                if stop.stayNights > 0 {
                                    Text("住 \(stop.stayNights) 晚")
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(AppColor.primary)
                                }
                            }
                            if stop.role != "ORIGIN", let highlights = stop.highlights, !highlights.isEmpty {
                                Text(highlights.joined(separator: " · "))
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                            HStack(spacing: 10) {
                                Spacer()
                                if stop.role != "ORIGIN" {
                                    NavigationLink {
                                        CityGuideView(trip: trip, stop: stop)
                                    } label: {
                                        Label("每日攻略", systemImage: "list.bullet.rectangle.portrait")
                                            .font(AppFont.labelMd)
                                            .foregroundStyle(AppColor.secondary)
                                            .padding(.horizontal, 12)
                                            .frame(height: 34)
                                            .background(AppColor.secondaryContainer)
                                            .clipShape(Capsule())
                                    }
                                    .buttonStyle(.plain)
                                }
                                NavigationLink {
                                    InAppNavigationView(
                                        destinationName: stop.displayName,
                                        destinationCoordinate: CLLocationCoordinate2D(latitude: stop.latitude, longitude: stop.longitude),
                                        subtitle: stop.province
                                    )
                                } label: {
                                    Label("应用内导航", systemImage: "location.north.line.fill")
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(AppColor.primary)
                                        .padding(.horizontal, 12)
                                        .frame(height: 34)
                                        .background(AppColor.primaryContainer)
                                        .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }

                Text("城际交通")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)

                ForEach(trip.legs) { leg in
                    AppCard(padding: 14) {
                        HStack {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("\(leg.fromName) → \(leg.toName)")
                                    .font(AppFont.labelLg)
                                Text("\(leg.fromStation ?? leg.fromName) → \(leg.toStation ?? leg.toName) · 约 \(leg.durationMin ?? 90) 分钟")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                            Spacer()
                            if let minP = leg.priceMin {
                                Text("¥\(Int(minP))起")
                                    .font(AppFont.monoMd)
                                    .foregroundStyle(AppColor.primary)
                            }
                        }
                    }
                }
            }
            .padding(AppSpacing.pageMargin)
            .padding(.bottom, 60)
        }
        .background(AppColor.bgPage)
        .navigationTitle("行程总览")
        .navigationBarTitleDisplayMode(.inline)
    }
}
