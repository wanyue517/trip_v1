import MapKit
import SwiftUI

struct PlanRouteMap: View {
    let plan: PlanCandidate
    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var expanded = false

    private struct LegSegment: Identifiable {
        let id: String
        let mode: String
        let start: CLLocationCoordinate2D
        let end: CLLocationCoordinate2D
        let isReturnArc: Bool

        var pathCoordinates: [CLLocationCoordinate2D] {
            guard isReturnArc else { return [start, end] }
            // Offset midpoint perpendicularly so outbound & return legs are clearly distinct arcs on the map
            let dLat = end.latitude - start.latitude
            let dLon = end.longitude - start.longitude
            let midLat = (start.latitude + end.latitude) / 2.0 + dLon * 0.14
            let midLon = (start.longitude + end.longitude) / 2.0 - dLat * 0.14
            return [start, CLLocationCoordinate2D(latitude: midLat, longitude: midLon), end]
        }

        var midpoint: CLLocationCoordinate2D {
            if isReturnArc {
                return pathCoordinates[1]
            }
            return CLLocationCoordinate2D(
                latitude: (start.latitude + end.latitude) / 2.0,
                longitude: (start.longitude + end.longitude) / 2.0
            )
        }
    }

    private var legSegments: [LegSegment] {
        let nodeByKey = Dictionary(plan.payload.nodes.map { ($0.key, $0) }, uniquingKeysWith: { first, _ in first })
        let legs = plan.payload.legs
        let isTrueOutAndBack = plan.payload.routeTopology == "OUT_AND_BACK"
            || (legs.count == 2 && legs[0].fromKey == legs[1].toKey && legs[0].toKey == legs[1].fromKey)

        return Array(legs.enumerated()).compactMap { idx, leg in
            guard let fromNode = nodeByKey[leg.fromKey], let toNode = nodeByKey[leg.toKey] else { return nil }
            // Always connect city nodes seamlessly on the intercity overview map so air-to-rail transfers
            // never split into disconnected lines or drift to erroneous distant POI coordinates.
            let start = CLLocationCoordinate2D(latitude: fromNode.latitude, longitude: fromNode.longitude)
            let end = CLLocationCoordinate2D(latitude: toNode.latitude, longitude: toNode.longitude)
            return LegSegment(
                id: leg.id,
                mode: leg.mode,
                start: start,
                end: end,
                isReturnArc: isTrueOutAndBack && idx == 1
            )
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            VStack(alignment: .leading, spacing: AppSpacing.sm) {
                Text("城际路线总览")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)
                FlowLayout(spacing: AppSpacing.sm) {
                    ForEach(Array(Set(plan.payload.legs.map(\.mode))).sorted(), id: \.self) { mode in
                        TransportModeBadge(mode: mode)
                    }
                }
            }

            routeMap
                .frame(height: 220)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl))
                .overlay(alignment: .topTrailing) {
                    Button { expanded = true } label: {
                        Image(systemName: "arrow.up.left.and.arrow.down.right")
                            .frame(width: 44, height: 44)
                            .background(AppColor.surfaceCard, in: Circle())
                    }
                    .accessibilityLabel("全屏地图")
                    .padding(AppSpacing.sm)
                }
        }
        .fullScreenCover(isPresented: $expanded) {
            NavigationStack {
                VStack(spacing: AppSpacing.sm) {
                    routeMap
                    ScrollView {
                        CurvedCityRouteFlow(planNodes: plan.payload.nodes, legs: plan.payload.legs)
                            .padding(AppSpacing.md)
                    }
                    .frame(maxHeight: 240)
                }
                .navigationTitle("路线地图")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("关闭") { expanded = false }
                    }
                }
            }
        }
    }

    private var routeMap: some View {
        Map(position: $cameraPosition) {
            ForEach(legSegments) { seg in
                let style = TransportModeVisual.from(seg.mode)
                MapPolyline(coordinates: seg.pathCoordinates)
                    .stroke(
                        seg.isReturnArc ? AppColor.secondary : style.color,
                        style: (style.isDashed || seg.isReturnArc)
                            ? StrokeStyle(lineWidth: 3.5, dash: [7, 5])
                            : StrokeStyle(lineWidth: 3.5)
                    )

                Annotation("", coordinate: seg.midpoint) {
                    Image(systemName: style.symbol)
                        .font(.system(size: 11, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 24, height: 24)
                        .background(style.color)
                        .clipShape(Circle())
                        .overlay(Circle().stroke(.white, lineWidth: 1.5))
                }
            }

            ForEach(Array(plan.payload.nodes.enumerated()), id: \.element.id) { idx, node in
                Annotation("", coordinate: CLLocationCoordinate2D(latitude: node.latitude, longitude: node.longitude)) {
                    VStack(spacing: 3) {
                        Text("\(idx + 1)")
                            .font(.system(size: 11, weight: .bold).monospacedDigit())
                            .foregroundStyle(.white)
                            .frame(width: 22, height: 22)
                            .background(node.source == "ai_recommended" ? AppColor.secondary : AppColor.primary)
                            .clipShape(Circle())
                            .overlay(Circle().stroke(.white, lineWidth: 2))
                            .shadow(color: AppColor.textPrimary.opacity(0.18), radius: 4, x: 0, y: 2)

                        Text(node.primaryTitle)
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)

                        if let cityLabel = node.anchorCityLabel {
                            Text(cityLabel)
                                .font(.system(size: 9, weight: .medium))
                                .foregroundStyle(AppColor.textSecondary)
                                .lineLimit(1)
                        }
                    }
                    .accessibilityElement(children: .combine)
                    .accessibilityLabel("\(idx + 1). \(node.primaryTitle)\(node.anchorCityLabel.map { " \($0)" } ?? "")")
                }
            }
        }
    }
}
