import Foundation

/// A segment slot always belongs to one adjacent pair, even when the payload is incomplete.
struct RoutePresentation {
    let nodes: [PlanNode]
    let segments: [PlanLeg?]

    init(nodes: [PlanNode], legs: [PlanLeg]) {
        self.nodes = nodes
        let departures = Dictionary(grouping: legs, by: \.fromKey)
        segments = zip(nodes, nodes.dropFirst()).map { from, to in
            let matches = departures[from.key]?.filter { $0.toKey == to.key } ?? []
            return matches.count == 1 ? matches.first : nil
        }
    }

    var rowStarts: [Int] {
        Array(stride(from: 0, to: segments.count, by: 2))
    }

    static func stationPair(for leg: PlanLeg) -> String? {
        let departure = leg.fromStation?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let arrival = leg.toStation?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !departure.isEmpty || !arrival.isEmpty else { return nil }
        return "\(departure.isEmpty ? leg.fromName : departure) → \(arrival.isEmpty ? leg.toName : arrival)"
    }
}

enum RouteDuration {
    static func label(_ minutes: Int?) -> String? {
        guard let minutes, minutes > 0 else { return nil }
        let (hours, rest) = minutes.quotientAndRemainder(dividingBy: 60)
        if hours == 0 { return "\(rest)分" }
        return rest == 0 ? "\(hours)小时" : "\(hours)时\(rest)分"
    }
}
