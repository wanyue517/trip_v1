package com.qinglv.trip.planning.routing;

import java.util.Collections;
import java.util.List;

/**
 * Directed multigraph over Origin (index 0) and Destination Cities (indices 1..N-1).
 * Between any pair (u, v), multiple parallel edges exist (one per available transport mode).
 */
public class MultiModalGraph {
    private final List<String> cityNames;
    private final List<List<List<MultiModalEdge>>> adjacency;
    private final double avgEdgeMinutes;
    private final double avgEdgeCost;

    public MultiModalGraph(List<String> cityNames,
                           List<List<List<MultiModalEdge>>> adjacency,
                           double avgEdgeMinutes,
                           double avgEdgeCost) {
        this.cityNames = List.copyOf(cityNames);
        this.adjacency = adjacency;
        this.avgEdgeMinutes = Math.max(60.0, avgEdgeMinutes);
        this.avgEdgeCost = Math.max(100.0, avgEdgeCost);
    }

    public int nodeCount() {
        return cityNames.size();
    }

    public String cityName(int index) {
        return cityNames.get(index);
    }

    public List<String> cityNames() {
        return cityNames;
    }

    public List<MultiModalEdge> edgesBetween(int u, int v) {
        if (u < 0 || v < 0 || u >= adjacency.size() || v >= adjacency.size()) {
            return Collections.emptyList();
        }
        return adjacency.get(u).get(v);
    }

    public double avgEdgeMinutes() {
        return avgEdgeMinutes;
    }

    public double avgEdgeCost() {
        return avgEdgeCost;
    }
}
