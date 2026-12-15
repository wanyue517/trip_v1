package com.qinglv.trip.planning.routing;

import org.springframework.stereotype.Component;

@Component
public class ComfortHsrObjective implements RouteObjectiveStrategy {
    @Override
    public String strategyCode() {
        return "COMFORT";
    }

    @Override
    public String defaultLabel() {
        return "少折腾";
    }

    @Override
    public int priority() {
        return 40;
    }

    @Override
    public double edgeWeight(MultiModalEdge edge, MultiModalGraph graph) {
        double normTime = edge.doorToDoorMinutes() / graph.avgEdgeMinutes();
        double normCost = edge.effectiveCost() / graph.avgEdgeCost();
        double hsrBonus = "HSR".equals(edge.mode()) ? -0.18 : 0.0;
        return 0.34 * normTime + 0.18 * normCost + 0.56 * edge.fatigueScore() + hsrBonus;
    }
}
