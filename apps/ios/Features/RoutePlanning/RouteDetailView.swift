import SwiftUI

/// Compatibility wrapper forwarding legacy RouteDetailView call sites to the unified TripDetailView preview mode.
public struct RouteDetailView: View {
    let plan: PlanCandidate
    let onConfirmed: (TripDetail) -> Void

    public init(plan: PlanCandidate, onConfirmed: @escaping (TripDetail) -> Void = { _ in }) {
        self.plan = plan
        self.onConfirmed = onConfirmed
    }

    public var body: some View {
        TripDetailView(previewPlan: plan, onTripCreated: onConfirmed)
    }
}
