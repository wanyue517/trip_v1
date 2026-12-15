package com.qinglv.trip.bootstrap;

import com.qinglv.trip.infrastructure.model.TransportOption;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.routing.ComfortHsrObjective;
import com.qinglv.trip.planning.routing.FastestRouteObjective;
import com.qinglv.trip.planning.routing.HeldKarpMultiModalSolver;
import com.qinglv.trip.planning.routing.MultiModalEdge;
import com.qinglv.trip.planning.routing.MultiModalGraph;
import com.qinglv.trip.planning.routing.SolvedMultiModalRoute;
import com.qinglv.trip.planning.service.CityHubService;
import com.qinglv.trip.planning.service.RouteOptimizerService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("local")
class MultiModalRoutingSolverTest {

    @Autowired
    private HeldKarpMultiModalSolver solver;

    @Autowired
    private RouteOptimizerService routeOptimizerService;

    @Test
    void testJointOrderAndMixedModeOptimization() {
        // Build a synthetic 4-city graph: Origin A (0), B (1), C (2), D (3)
        // - If taking HSR: A -> B -> C -> D is smooth & cheap (120m each)
        // - If taking FLIGHT: A -> C has a super-fast 80m direct flight, then HSR C -> D (60m) -> B (60m) = 200m total!
        List<String> cities = List.of("A", "B", "C", "D");
        List<List<List<MultiModalEdge>>> adj = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            List<List<MultiModalEdge>> row = new ArrayList<>();
            for (int j = 0; j < 4; j++) row.add(new ArrayList<>());
            adj.add(row);
        }

        // Default slow/expensive edges between all pairs
        for (int u = 0; u < 4; u++) {
            for (int v = 0; v < 4; v++) {
                if (u == v) continue;
                adj.get(u).get(v).add(mockEdge(u, v, cities.get(u), cities.get(v), "HSR", 400, 400, 2.5));
            }
        }
        // Smooth HSR chain: A -> B -> C -> D (120m, 150 CNY, low fatigue 1.1)
        adj.get(0).get(1).add(mockEdge(0, 1, "A", "B", "HSR", 120, 150, 1.1));
        adj.get(1).get(2).add(mockEdge(1, 2, "B", "C", "HSR", 120, 150, 1.1));
        adj.get(2).get(3).add(mockEdge(2, 3, "C", "D", "HSR", 120, 150, 1.1));

        // Fast mixed-mode shortcut: A --FLIGHT--> C (80m, 650 CNY, higher fatigue 2.4) -> D (HSR 60m) -> B (HSR 60m)
        adj.get(0).get(2).add(mockEdge(0, 2, "A", "C", "FLIGHT", 80, 650, 2.4));
        adj.get(2).get(3).add(mockEdge(2, 3, "C", "D", "HSR", 60, 120, 1.1));
        adj.get(3).get(1).add(mockEdge(3, 1, "D", "B", "HSR", 60, 120, 1.1));

        MultiModalGraph graph = new MultiModalGraph(cities, adj, 180.0, 250.0);

        SolvedMultiModalRoute fastest = solver.solve(graph, new FastestRouteObjective(), false, Set.of()).orElseThrow();
        assertEquals(List.of("C", "D", "B"), fastest.orderedCities(), "Fastest objective should reorder to A->C->D->B");
        assertEquals("FLIGHT", fastest.legs().get(0).mode());
        assertEquals("HSR", fastest.legs().get(1).mode());
        assertEquals("HSR", fastest.legs().get(2).mode());
        assertTrue(fastest.isMixedMode());

        SolvedMultiModalRoute comfort = solver.solve(graph, new ComfortHsrObjective(), false, Set.of()).orElseThrow();
        assertEquals(List.of("B", "C", "D"), comfort.orderedCities(), "Comfort HSR objective should pick A->B->C->D");
        assertEquals(Set.of("HSR"), comfort.distinctModes());
    }

    @Test
    void testRouteOptimizerGeneratesMultiModalCandidates() {
        TravelIntent intent = new TravelIntent();
        intent.setOrigin("西安");
        intent.setMustVisit(List.of("成都", "重庆", "昆明"));
        intent.setDays(7);
        intent.setReturnMode("ROUND_TRIP");
        intent.setTravelers(2);

        List<PlanPayload> plans = routeOptimizerService.generateCandidates(intent, 1);
        assertFalse(plans.isEmpty());
        assertTrue(plans.size() >= 2, "Should generate multiple distinct Pareto-optimal multi-modal plans");
        for (PlanPayload p : plans) {
            assertEquals("西安", p.getNodes().get(0).getName());
            assertFalse(p.getLegs().isEmpty());
        }
    }

    private MultiModalEdge mockEdge(int u, int v, String from, String to, String mode, int min, double cost, double fatigue) {
        CityHubService.ResolvedHub hubFrom = new CityHubService.ResolvedHub(from + "站", mode, "CORE", 34.0, 108.0, "地铁", 15, BigDecimal.TEN, 15, BigDecimal.TEN, 0.0);
        CityHubService.ResolvedHub hubTo = new CityHubService.ResolvedHub(to + "站", mode, "CORE", 35.0, 109.0, "地铁", 15, BigDecimal.TEN, 15, BigDecimal.TEN, 0.0);
        TransportOption opt = TransportOption.builder()
                .mode(mode)
                .fromStation(from + "站")
                .toStation(to + "站")
                .durationMinutes(min)
                .transferBufferMinutes(20)
                .priceMin(BigDecimal.valueOf(cost))
                .priceMax(BigDecimal.valueOf(cost + 50))
                .verification("ESTIMATED")
                .geometryType("GREAT_CIRCLE")
                .build();
        return new MultiModalEdge(u, v, from, to, mode, opt, hubFrom, hubTo, 500.0, min, cost, cost, fatigue, false);
    }
}
