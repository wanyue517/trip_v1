import MapKit
import SwiftUI

struct PlanRouteMap: View {
    let plan: PlanCandidate

    private var mapStops: [UnifiedMapStop] {
        plan.payload.nodes.enumerated().map { idx, node in
            UnifiedMapStop(
                id: node.id,
                index: idx + 1,
                title: node.primaryTitle,
                subtitle: node.anchorCityLabel,
                latitude: node.latitude,
                longitude: node.longitude,
                isHighlighted: node.source == "ai_recommended"
            )
        }
    }

    private var mapSegments: [UnifiedMapSegment] {
        let nodeByKey = Dictionary(plan.payload.nodes.map { ($0.key, $0) }, uniquingKeysWith: { first, _ in first })
        let legs = plan.payload.legs
        let isTrueOutAndBack = plan.payload.routeTopology == "OUT_AND_BACK"
            || (legs.count == 2 && legs[0].fromKey == legs[1].toKey && legs[0].toKey == legs[1].fromKey)

        return Array(legs.enumerated()).compactMap { idx, leg in
            guard let fromNode = nodeByKey[leg.fromKey], let toNode = nodeByKey[leg.toKey] else { return nil }
            return UnifiedMapSegment(
                id: leg.id,
                mode: leg.mode,
                start: CLLocationCoordinate2D(latitude: fromNode.latitude, longitude: fromNode.longitude),
                end: CLLocationCoordinate2D(latitude: toNode.latitude, longitude: toNode.longitude),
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

            UnifiedRouteMapView(
                stops: mapStops,
                segments: mapSegments,
                height: 220,
                interactive: true,
                allowExpand: true,
                fullScreenTitle: "路线地图"
            )
        }
    }
}
