package com.qinglv.trip.planning.routing;

import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.TransportGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.infrastructure.model.TransportOption;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.service.CityHubService;
import com.qinglv.trip.planning.service.CityMasterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MultiModalGraphBuilder {

    private static final double SLEEPER_HOTEL_SAVING_CNY = 240.0;

    private final TransportGateway transportGateway;
    private final CityHubService cityHubService;
    private final CityMasterService cityMasterService;
    private final MapGateway mapGateway;

    private record Coord(double lat, double lng) {
    }

    public MultiModalGraph build(String originName, List<String> destinationCities, List<String> forbiddenModes) {
        List<String> nodes = new ArrayList<>();
        nodes.add(originName);
        for (String city : destinationCities) {
            if (city != null && !city.isBlank() && !nodes.contains(city)) {
                nodes.add(city);
            }
        }
        int n = nodes.size();
        List<Coord> coords = new ArrayList<>(n);
        for (String city : nodes) {
            coords.add(resolveCoord(city));
        }

        List<List<List<MultiModalEdge>>> adj = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            List<List<MultiModalEdge>> row = new ArrayList<>(n);
            for (int j = 0; j < n; j++) {
                row.add(new ArrayList<>());
            }
            adj.add(row);
        }

        double totalMin = 0.0;
        double totalCost = 0.0;
        int edgeCount = 0;

        for (int u = 0; u < n; u++) {
            for (int v = 0; v < n; v++) {
                if (u == v) continue;
                String fromCity = nodes.get(u);
                String toCity = nodes.get(v);
                double distKm = haversineKm(coords.get(u).lat(), coords.get(u).lng(), coords.get(v).lat(), coords.get(v).lng());

                List<TransportOption> rawOptions = transportGateway.queryOptions(fromCity, toCity, forbiddenModes);
                // Deduplicate by mode (keeping best/first option per mode) and filter unrealistic short flights
                Map<String, TransportOption> byMode = new LinkedHashMap<>();
                for (TransportOption opt : rawOptions) {
                    if (opt == null || opt.getMode() == null) continue;
                    String mode = opt.getMode().trim().toUpperCase();
                    if ("FLIGHT".equals(mode) && distKm < 320.0) {
                        continue; // Never fly under 320km
                    }
                    // Normalize RAIL -> HSR for graph consistency
                    String graphMode = "RAIL".equals(mode) ? "HSR" : mode;
                    byMode.putIfAbsent(graphMode, opt);
                }

                boolean railAllowed = forbiddenModes == null || (!forbiddenModes.contains("RAIL") && !forbiddenModes.contains("TRAIN"));
                // Synthesize real-world overnight sleeper TRAIN parallel edge on >= 450km corridors when not already present
                if (railAllowed && distKm >= 450.0 && !byMode.containsKey("TRAIN")) {
                    int sleeperMin = Math.max(420, (int) Math.round(distKm / 105.0 * 60.0));
                    BigDecimal sleeperMinPrice = BigDecimal.valueOf(Math.max(120, Math.round(distKm * 0.24)));
                    BigDecimal sleeperMaxPrice = BigDecimal.valueOf(Math.max(180, Math.round(distKm * 0.34)));
                    byMode.put("TRAIN", TransportOption.builder()
                            .mode("TRAIN")
                            .fromStation(fromCity + "站")
                            .toStation(toCity + "站")
                            .durationMinutes(sleeperMin)
                            .transferBufferMinutes(35)
                            .priceMin(sleeperMinPrice)
                            .priceMax(sleeperMaxPrice)
                            .verification("ESTIMATED")
                            .geometryType("GREAT_CIRCLE")
                            .build());
                }

                // Ensure at least one HSR/TRAIN fallback if gateway returned empty
                if (byMode.isEmpty()) {
                    byMode.put("HSR", TransportOption.builder()
                            .mode("HSR")
                            .fromStation(fromCity + "站")
                            .toStation(toCity + "站")
                            .durationMinutes(Math.max(45, (int) Math.round(distKm / 210.0 * 60.0)))
                            .transferBufferMinutes(30)
                            .priceMin(BigDecimal.valueOf(Math.max(50, Math.round(distKm * 0.42))))
                            .priceMax(BigDecimal.valueOf(Math.max(80, Math.round(distKm * 0.52))))
                            .verification("ESTIMATED")
                            .geometryType("GREAT_CIRCLE")
                            .build());
                }

                List<MultiModalEdge> parallelEdges = new ArrayList<>();
                for (Map.Entry<String, TransportOption> entry : byMode.entrySet()) {
                    String mode = entry.getKey();
                    TransportOption opt = entry.getValue();
                    boolean budgetMode = "TRAIN".equals(mode) || "BUS".equals(mode);

                    CityHubService.ResolvedHub fromHub = cityHubService.selectBestHub(
                            fromCity, mode, budgetMode, opt.getFromStation(), coords.get(u).lat(), coords.get(u).lng());
                    CityHubService.ResolvedHub toHub = cityHubService.selectBestHub(
                            toCity, mode, budgetMode, opt.getToStation(), coords.get(v).lat(), coords.get(v).lng());

                    int accessMin = fromHub.accessMinutes() + toHub.accessMinutes();
                    int bufferMin = opt.getTransferBufferMinutes() != null
                            ? opt.getTransferBufferMinutes()
                            : ("FLIGHT".equals(mode) ? 90 : ("DRIVE".equals(mode) ? 10 : 30));
                    int transitMin = opt.getDurationMinutes() != null ? opt.getDurationMinutes() : 120;
                    int doorToDoorMin = transitMin + bufferMin + accessMin;

                    double fareMin = opt.getPriceMin() != null ? opt.getPriceMin().doubleValue() : 150.0;
                    double fareMax = opt.getPriceMax() != null ? opt.getPriceMax().doubleValue() : fareMin * 1.2;
                    double avgFare = Math.max(30.0, (fareMin + fareMax) / 2.0 + fromHub.fareAdjustment() + toHub.fareAdjustment());
                    double accessCost = fromHub.accessCost().add(toHub.accessCost()).doubleValue();
                    double doorToDoorCost = avgFare + accessCost;

                    boolean overnightSleeper = "TRAIN".equals(mode) && distKm >= 450.0 && transitMin >= 360;
                    double effectiveCost = overnightSleeper
                            ? Math.max(50.0, doorToDoorCost - SLEEPER_HOTEL_SAVING_CNY)
                            : doorToDoorCost;

                    double fatigue = computeFatigue(mode, transitMin, accessMin, distKm);

                    MultiModalEdge edge = new MultiModalEdge(
                            u, v, fromCity, toCity, mode, opt, fromHub, toHub,
                            distKm, doorToDoorMin, doorToDoorCost, effectiveCost, fatigue, overnightSleeper
                    );
                    parallelEdges.add(edge);
                    totalMin += doorToDoorMin;
                    totalCost += effectiveCost;
                    edgeCount++;
                }
                adj.get(u).set(v, parallelEdges);
            }
        }

        double avgMin = edgeCount > 0 ? totalMin / edgeCount : 180.0;
        double avgCost = edgeCount > 0 ? totalCost / edgeCount : 300.0;
        return new MultiModalGraph(nodes, adj, avgMin, avgCost);
    }

    private double computeFatigue(String mode, int transitMin, int accessMin, double distKm) {
        double hours = transitMin / 60.0;
        return switch (mode) {
            case "HSR" -> 1.0 + hours * 0.28 + accessMin * 0.008;
            case "FLIGHT" -> 1.35 + hours * 0.25 + accessMin * 0.015;
            case "TRAIN" -> 1.45 + hours * 0.22 + accessMin * 0.01;
            case "DRIVE" -> (hours > 5.0 ? 2.8 : 1.3) + hours * 0.45 + (distKm > 600 ? 1.5 : 0.0);
            default -> 1.6 + hours * 0.35 + accessMin * 0.01;
        };
    }

    private Coord resolveCoord(String cityName) {
        Optional<KbCityProfile> dbCity = cityMasterService.findByName(cityName);
        if (dbCity.isPresent() && dbCity.get().getLatitude() != null && dbCity.get().getLongitude() != null) {
            return new Coord(dbCity.get().getLatitude(), dbCity.get().getLongitude());
        }
        Optional<PlaceCandidate> mapPlace = mapGateway.findByNameOrCode(cityName);
        if (mapPlace.isPresent() && mapPlace.get().getLatitude() != 0.0) {
            return new Coord(mapPlace.get().getLatitude(), mapPlace.get().getLongitude());
        }
        return new Coord(34.3416, 108.9398);
    }

    private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
