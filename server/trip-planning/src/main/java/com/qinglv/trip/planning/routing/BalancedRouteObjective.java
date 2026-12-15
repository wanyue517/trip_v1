package com.qinglv.trip.planning.routing;

import org.springframework.stereotype.Component;

@Component
public class BalancedRouteObjective implements RouteObjectiveStrategy {
    @Override
    public String strategyCode() {
        return "BALANCED";
    }

    @Override
    public String defaultLabel() {
        return "综合最优";
    }

    @Override
    public int priority() {
        return 10;
    }

    @Override
    public double edgeWeight(MultiModalEdge edge, MultiModalGraph graph) {
        double normTime = edge.doorToDoorMinutes() / graph.avgEdgeMinutes();
        double normCost = edge.effectiveCost() / graph.avgEdgeCost();
        return 0.46 * normTime + 0.44 * normCost + 0.14 * edge.fatigueScore();
    }
}
