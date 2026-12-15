package com.qinglv.trip.planning.routing;

import org.springframework.stereotype.Component;

@Component
public class CheapestRouteObjective implements RouteObjectiveStrategy {
    @Override
    public String strategyCode() {
        return "CHEAPEST";
    }

    @Override
    public String defaultLabel() {
        return "极致省钱";
    }

    @Override
    public int priority() {
        return 30;
    }

    @Override
    public boolean budgetOptimized() {
        return true;
    }

    @Override
    public double edgeWeight(MultiModalEdge edge, MultiModalGraph graph) {
        double normTime = edge.doorToDoorMinutes() / graph.avgEdgeMinutes();
        double normCost = edge.effectiveCost() / graph.avgEdgeCost();
        return 0.10 * normTime + 0.86 * normCost + 0.04 * edge.fatigueScore();
    }
}
