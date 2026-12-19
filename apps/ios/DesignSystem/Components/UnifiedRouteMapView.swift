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

    @State private var expanded = false
    @State private var trajectories: [String: IntercityTrajectory]
    @State private var isResolvingRoutes = false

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
        self._trajectories = State(initialValue: [:])
    }

    public var body: some View {
        mapCanvas(isInteractive: interactive)
            .frame(height: height)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous)
                    .stroke(AppColor.borderSubtle.opacity(0.65), lineWidth: 1)
            )
            .overlay(alignment: .bottomLeading) {
                if isResolvingRoutes {
                    HStack(spacing: 5) {
                        ProgressView().scaleEffect(0.65)
                        Text("加载路线")
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    .padding(.horizontal, 9)
                    .padding(.vertical, 5)
                    .background(.ultraThinMaterial, in: Capsule())
                    .padding(10)
                }
            }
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

    private func resolveTrajectories() async {
        // 1. Check synchronous cache hits first — if all legs are cached, render immediately in 1 shot (zero jumps!)
        var batch: [String: IntercityTrajectory] = [:]
        var missing: [UnifiedMapSegment] = []
        for seg in segments {
            let kind = IntercityTrajectoryKind.from(mode: seg.mode)
            let useReturnArc = seg.isReturnArc && (kind == .flight || kind == .ferry)
            if let hit = RoutePolylineCache.shared.cachedIntercityLeg(
                id: seg.id,
                from: seg.start,
                to: seg.end,
                mode: seg.mode,
                isReturnArc: useReturnArc
            ) {
                batch[seg.id] = hit
            } else {
                missing.append(seg)
            }
        }

        if missing.isEmpty {
            isResolvingRoutes = false
            trajectories = batch
            return
        }

        // 2. Resolve all uncached legs concurrently and commit ONCE atomically (zero multi-step route jumping!)
        isResolvingRoutes = true
        defer { isResolvingRoutes = false }

        let fetched: [(String, IntercityTrajectory)] = await withTaskGroup(of: (String, IntercityTrajectory).self) { group in
            for seg in missing {
                let kind = IntercityTrajectoryKind.from(mode: seg.mode)
                let useReturnArc = seg.isReturnArc && (kind == .flight || kind == .ferry)
                group.addTask {
                    let res = await RoutePolylineCache.shared.resolveIntercityLeg(
                        id: seg.id,
                        from: seg.start,
                        to: seg.end,
                        mode: seg.mode,
                        isReturnArc: useReturnArc
                    )
                    return (seg.id, res)
                }
            }
            var out: [(String, IntercityTrajectory)] = []
            for await pair in group {
                out.append(pair)
            }
            return out
        }

        guard !Task.isCancelled else { return }
        for (id, traj) in fetched {
            batch[id] = traj
        }
        trajectories = batch
    }

    private func mapCanvas(isInteractive: Bool) -> some View {
        IntercityMKMapView(
            stops: stops,
            segments: segments,
            trajectories: trajectories,
            isInteractive: isInteractive
        )
    }
}
