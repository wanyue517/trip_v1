package com.qinglv.trip.planning.routing;

import org.springframework.stereotype.Component;

@Component
public class RoadTripRouteObjective implements RouteObjectiveStrategy {
    @Override
    public String strategyCode() {
        return "SELF_DRIVE";
    }

    @Override
    public String defaultLabel() {
        return "自由自驾";
    }

    @Override
    public int priority() {
        return 50;
    }

    @Override
    public boolean acceptsEdge(MultiModalEdge edge) {
        return ("DRIVE".equals(edge.mode()) || "FERRY".equals(edge.mode())) && edge.distanceKm() <= 1400.0;
    }

    @Override
    public double edgeWeight(MultiModalEdge edge, MultiModalGraph graph) {
        return edge.doorToDoorMinutes() / graph.avgEdgeMinutes();
    }
}
