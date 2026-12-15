package com.qinglv.trip.planning.routing;

import org.springframework.stereotype.Component;

@Component
public class FastestRouteObjective implements RouteObjectiveStrategy {
    @Override
    public String strategyCode() {
        return "FASTEST";
    }

    @Override
    public String defaultLabel() {
        return "最快到达";
    }

    @Override
    public int priority() {
        return 20;
    }

    @Override
    public double edgeWeight(MultiModalEdge edge, MultiModalGraph graph) {
        double normTime = edge.doorToDoorMinutes() / graph.avgEdgeMinutes();
        double normCost = edge.effectiveCost() / graph.avgEdgeCost();
        return 0.88 * normTime + 0.08 * normCost + 0.04 * edge.fatigueScore();
    }
}
