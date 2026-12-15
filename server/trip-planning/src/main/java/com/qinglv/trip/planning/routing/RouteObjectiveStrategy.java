package com.qinglv.trip.planning.routing;

/**
 * Pluggable objective function for Multi-Modal Graph shortest-path solving.
 * Adding a new routing preference only requires registering a new @Component implementing this interface.
 */
public interface RouteObjectiveStrategy {
    String strategyCode();

    String defaultLabel();

    int priority();

    default boolean budgetOptimized() {
        return false;
    }

    default boolean acceptsEdge(MultiModalEdge edge) {
        return true;
    }

    double edgeWeight(MultiModalEdge edge, MultiModalGraph graph);
}
