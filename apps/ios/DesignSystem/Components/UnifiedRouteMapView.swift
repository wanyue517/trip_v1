import MapKit
import SwiftUI

/// Unified Route Map Stop model shared across Route Detail, All Plans, Trip Detail, and City Guide.
public struct UnifiedMapStop: Identifiable, Hashable {
    public let id: String
    public let index: Int
    public let title: String
    public let subtitle: String?
    public let latitude: Double
    public let longitude: Double
    public let isHighlighted: Bool

    public init(
        id: String,
        index: Int,
        title: String,
        subtitle: String? = nil,
        latitude: Double,
        longitude: Double,
        isHighlighted: Bool = false
    ) {
        self.id = id
        self.index = index
        self.title = title
        self.subtitle = subtitle
        self.latitude = latitude
        self.longitude = longitude
        self.isHighlighted = isHighlighted
    }
}

/// Unified Route Map Segment model.
public struct UnifiedMapSegment: Identifiable {
    public let id: String
    public let mode: String
    public let start: CLLocationCoordinate2D
    public let end: CLLocationCoordinate2D
    public let isReturnArc: Bool

    public init(
        id: String,
        mode: String,
        start: CLLocationCoordinate2D,
        end: CLLocationCoordinate2D,
        isReturnArc: Bool = false
    ) {
        self.id = id
        self.mode = mode
        self.start = start
        self.end = end
        self.isReturnArc = isReturnArc
    }

    public var pathCoordinates: [CLLocationCoordinate2D] {
        guard isReturnArc else { return [start, end] }
        let dLat = end.latitude - start.latitude
        let dLon = end.longitude - start.longitude
        let midLat = (start.latitude + end.latitude) / 2.0 + dLon * 0.14
        let midLon = (start.longitude + end.longitude) / 2.0 - dLat * 0.14
        return [start, CLLocationCoordinate2D(latitude: midLat, longitude: midLon), end]
    }

    public var midpoint: CLLocationCoordinate2D {
        if isReturnArc { return pathCoordinates[1] }
        return CLLocationCoordinate2D(
            latitude: (start.latitude + end.latitude) / 2.0,
            longitude: (start.longitude + end.longitude) / 2.0
        )
    }
}

/// Unified, crisp, consistent route map used across the entire app:
/// - Clean flat basemap without cluttered native POI noise.
/// - Auto-fitted camera bounding box with balanced padding so pins never clip at edges.
/// - Consistent numbered circle pins + crisp dark labels with subtle white halo + province/city subtitle.
/// - Built-in optional fullscreen expand button.
public struct UnifiedRouteMapView: View {
    public let stops: [UnifiedMapStop]
    public let segments: [UnifiedMapSegment]
    public let height: CGFloat
    public let interactive: Bool
    public let allowExpand: Bool
    public let fullScreenTitle: String

    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var expanded = false
    @State private var trajectories: [String: IntercityTrajectory] = [:]

    private var segmentTaskKey: String {
        segments.map {
            String(
                format: "%@:%@:%.3f,%.3f->%.3f,%.3f:%d",
                $0.id, $0.mode,
                $0.start.latitude, $0.start.longitude,
                $0.end.latitude, $0.end.longitude,
                $0.isReturnArc ? 1 : 0
            )
        }.joined(separator: "|")
    }

    public init(
        stops: [UnifiedMapStop],
        segments: [UnifiedMapSegment],
        height: CGFloat = 210,
        interactive: Bool = true,
        allowExpand: Bool = true,
        fullScreenTitle: String = "路线地图"
    ) {
        self.stops = stops
        self.segments = segments
        self.height = height
        self.interactive = interactive
        self.allowExpand = allowExpand
        self.fullScreenTitle = fullScreenTitle
        self._cameraPosition = State(initialValue: Self.fittedCamera(for: stops))
    }

    public var body: some View {
        mapCanvas(isInteractive: interactive)
            .frame(height: height)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous)
                    .stroke(AppColor.borderSubtle.opacity(0.65), lineWidth: 1)
            )
            .overlay(alignment: .topTrailing) {
                if allowExpand {
                    Button { expanded = true } label: {
                        Image(systemName: "arrow.up.left.and.arrow.down.right")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(AppColor.textPrimary)
                            .frame(width: 34, height: 34)
                            .background(.ultraThinMaterial, in: Circle())
                            .shadow(color: Color.black.opacity(0.12), radius: 4, x: 0, y: 2)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("全屏地图")
                    .padding(10)
                }
            }
            .onChange(of: stops) { _, next in
                cameraPosition = Self.fittedCamera(for: next)
            }
            .task(id: segmentTaskKey) {
                await resolveTrajectories()
            }
            .fullScreenCover(isPresented: $expanded) {
                NavigationStack {
                    mapCanvas(isInteractive: true)
                        .ignoresSafeArea(edges: .bottom)
                        .navigationTitle(fullScreenTitle)
                        .navigationBarTitleDisplayMode(.inline)
                        .toolbar {
                            ToolbarItem(placement: .confirmationAction) {
                                Button("关闭") { expanded = false }
                            }
                        }
                }
            }
    }

    private func trajectory(for seg: UnifiedMapSegment) -> IntercityTrajectory {
        if let resolved = trajectories[seg.id] {
            return resolved
        }
        return RoutePolylineCache.shared.placeholderIntercityLeg(
            id: seg.id,
            from: seg.start,
            to: seg.end,
            mode: seg.mode,
            isReturnArc: seg.isReturnArc
        )
    }

    private func resolveTrajectories() async {
        // Seed instant placeholders / cache hits synchronously so there is zero blank flash
        var initial: [String: IntercityTrajectory] = [:]
        for seg in segments {
            initial[seg.id] = RoutePolylineCache.shared.placeholderIntercityLeg(
                id: seg.id,
                from: seg.start,
                to: seg.end,
                mode: seg.mode,
                isReturnArc: seg.isReturnArc
            )
        }
        trajectories = initial

        // Resolve real highway / rail corridors asynchronously via cached MKDirections
        for seg in segments {
            if Task.isCancelled { return }
            let resolved = await RoutePolylineCache.shared.resolveIntercityLeg(
                id: seg.id,
                from: seg.start,
                to: seg.end,
                mode: seg.mode,
                isReturnArc: seg.isReturnArc
            )
            if !Task.isCancelled {
                trajectories[seg.id] = resolved
            }
        }
    }

    private func mapCanvas(isInteractive: Bool) -> some View {
        Map(position: $cameraPosition, interactionModes: isInteractive ? .all : []) {
            ForEach(segments) { seg in
                let style = TransportModeVisual.from(seg.mode)
                let traj = trajectory(for: seg)
                let baseColor = seg.isReturnArc ? AppColor.secondary : style.color

                switch traj.kind {
                case .flight:
                    // Flight: soft sky-blue halo + thin dashed great-circle arc + tangent-rotated airplane
                    MapPolyline(coordinates: traj.coordinates)
                        .stroke(
                            AppColor.skyBlue.opacity(0.20),
                            style: StrokeStyle(lineWidth: 5.0, lineCap: .round, lineJoin: .round)
                        )
                    MapPolyline(coordinates: traj.coordinates)
                        .stroke(
                            seg.isReturnArc ? AppColor.secondary : AppColor.skyBlue,
                            style: StrokeStyle(lineWidth: 2.2, lineCap: .round, dash: [5, 5])
                        )

                    Annotation("", coordinate: traj.midpoint) {
                        Image(systemName: "airplane")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(.white)
                            .rotationEffect(.degrees(traj.midBearingDegrees - 90))
                            .frame(width: 26, height: 26)
                            .background(seg.isReturnArc ? AppColor.secondary : AppColor.skyBlue)
                            .clipShape(Circle())
                            .overlay(Circle().stroke(.white, lineWidth: 1.8))
                            .shadow(color: Color.black.opacity(0.20), radius: 4, x: 0, y: 2)
                    }

                case .ferry:
                    MapPolyline(coordinates: traj.coordinates)
                        .stroke(
                            Color(hex: 0x0EA5E9),
                            style: StrokeStyle(lineWidth: 2.8, lineCap: .round, dash: [6, 5])
                        )

                    Annotation("", coordinate: traj.midpoint) {
                        Image(systemName: "ferry.fill")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 24, height: 24)
                            .background(Color(hex: 0x0EA5E9))
                            .clipShape(Circle())
                            .overlay(Circle().stroke(.white, lineWidth: 1.6))
                            .shadow(color: Color.black.opacity(0.18), radius: 3, x: 0, y: 1)
                    }

                case .rail:
                    // Dual-layer railway track: solid colored base + crisp white railway-tie dashes
                    MapPolyline(coordinates: traj.coordinates)
                        .stroke(
                            baseColor,
                            style: StrokeStyle(lineWidth: 4.4, lineCap: .round, lineJoin: .round)
                        )
                    MapPolyline(coordinates: traj.coordinates)
                        .stroke(
                            Color.white.opacity(0.88),
                            style: StrokeStyle(lineWidth: 1.8, lineCap: .butt, dash: [5, 7])
                        )

                    ForEach(traj.directionArrows) { arrow in
                        Annotation("", coordinate: arrow.coordinate) {
                            Image(systemName: "location.north.fill")
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(.white)
                                .rotationEffect(.degrees(arrow.bearingDegrees))
                                .frame(width: 18, height: 18)
                                .background(baseColor)
                                .clipShape(Circle())
                                .overlay(Circle().stroke(.white, lineWidth: 1.3))
                                .shadow(color: Color.black.opacity(0.16), radius: 2, x: 0, y: 1)
                        }
                    }

                    Annotation("", coordinate: traj.midpoint) {
                        Image(systemName: style.symbol)
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 22, height: 22)
                            .background(baseColor)
                            .clipShape(Circle())
                            .overlay(Circle().stroke(.white, lineWidth: 1.6))
                            .shadow(color: Color.black.opacity(0.18), radius: 3, x: 0, y: 1)
                    }

                case .drive, .bus:
                    // Real highway corridor: white casing + crisp solid emerald/orange road stroke + direction arrows
                    MapPolyline(coordinates: traj.coordinates)
                        .stroke(
                            Color.white.opacity(0.85),
                            style: StrokeStyle(lineWidth: 6.0, lineCap: .round, lineJoin: .round)
                        )
                    MapPolyline(coordinates: traj.coordinates)
                        .stroke(
                            baseColor,
                            style: seg.isReturnArc
                                ? StrokeStyle(lineWidth: 3.4, lineCap: .round, dash: [7, 5])
                                : StrokeStyle(lineWidth: 3.8, lineCap: .round, lineJoin: .round)
                        )

                    ForEach(traj.directionArrows) { arrow in
                        Annotation("", coordinate: arrow.coordinate) {
                            Image(systemName: "location.north.fill")
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(.white)
                                .rotationEffect(.degrees(arrow.bearingDegrees))
                                .frame(width: 18, height: 18)
                                .background(baseColor)
                                .clipShape(Circle())
                                .overlay(Circle().stroke(.white, lineWidth: 1.3))
                                .shadow(color: Color.black.opacity(0.16), radius: 2, x: 0, y: 1)
                        }
                    }

                    Annotation("", coordinate: traj.midpoint) {
                        Image(systemName: style.symbol)
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 22, height: 22)
                            .background(baseColor)
                            .clipShape(Circle())
                            .overlay(Circle().stroke(.white, lineWidth: 1.6))
                            .shadow(color: Color.black.opacity(0.18), radius: 3, x: 0, y: 1)
                    }
                }
            }

            ForEach(stops) { stop in
                Annotation("", coordinate: CLLocationCoordinate2D(latitude: stop.latitude, longitude: stop.longitude)) {
                    VStack(spacing: 3) {
                        Circle()
                            .fill(stop.isHighlighted ? AppColor.secondary : AppColor.primary)
                            .frame(width: stop.isHighlighted ? 14 : 12, height: stop.isHighlighted ? 14 : 12)
                            .overlay(Circle().stroke(.white, lineWidth: 2.5))
                            .shadow(color: Color.black.opacity(0.24), radius: 4, x: 0, y: 2)

                        Text(stop.title)
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                            .shadow(color: .white, radius: 1.8)
                            .shadow(color: .white, radius: 1.8)
                            .lineLimit(1)

                        if let sub = stop.subtitle, !sub.isEmpty {
                            Text(sub)
                                .font(.system(size: 9, weight: .semibold))
                                .foregroundStyle(AppColor.textSecondary)
                                .shadow(color: .white, radius: 1.5)
                                .lineLimit(1)
                        }
                    }
                    .accessibilityElement(children: .combine)
                    .accessibilityLabel("\(stop.title)\(stop.subtitle.map { " \($0)" } ?? "")")
                }
            }
        }
        .mapStyle(.standard(elevation: .flat, pointsOfInterest: .excludingAll))
    }

    private static func fittedCamera(for stops: [UnifiedMapStop]) -> MapCameraPosition {
        let valid = stops.filter { $0.latitude != 0 || $0.longitude != 0 }
        guard !valid.isEmpty else { return .automatic }
        if valid.count == 1, let only = valid.first {
            return .region(MKCoordinateRegion(
                center: CLLocationCoordinate2D(latitude: only.latitude, longitude: only.longitude),
                span: MKCoordinateSpan(latitudeDelta: 0.45, longitudeDelta: 0.45)
            ))
        }
        let lats = valid.map(\.latitude)
        let lngs = valid.map(\.longitude)
        let minLat = lats.min() ?? 0
        let maxLat = lats.max() ?? 0
        let minLng = lngs.min() ?? 0
        let maxLng = lngs.max() ?? 0
        let center = CLLocationCoordinate2D(latitude: (minLat + maxLat) / 2.0, longitude: (minLng + maxLng) / 2.0)
        let latSpan = max((maxLat - minLat) * 1.55, 0.35)
        let lngSpan = max((maxLng - minLng) * 1.55, 0.35)
        return .region(MKCoordinateRegion(
            center: center,
            span: MKCoordinateSpan(latitudeDelta: min(latSpan, 60), longitudeDelta: min(lngSpan, 60))
        ))
    }
}
