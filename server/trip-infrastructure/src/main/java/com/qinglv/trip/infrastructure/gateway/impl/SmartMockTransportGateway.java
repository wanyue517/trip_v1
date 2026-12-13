package com.qinglv.trip.infrastructure.gateway.impl;

import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.TransportGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.infrastructure.model.TransportOption;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class SmartMockTransportGateway implements TransportGateway {

    private final MapGateway mapGateway;

    @Override
    public List<TransportOption> queryOptions(String fromCity, String toCity, List<String> forbiddenModes) {
        Set<String> forbidden = forbiddenModes == null ? Set.of() : Set.copyOf(forbiddenModes);
        double distanceKm = estimateDistanceKm(fromCity, toCity);
        List<TransportOption> options = new ArrayList<>();

        if (!forbidden.contains("RAIL")) {
            int railMinutes = Math.max(45, (int) Math.round(distanceKm / 210.0 * 60.0));
            BigDecimal railMin = BigDecimal.valueOf(Math.max(54, Math.round(distanceKm * 0.42)));
            BigDecimal railMax = railMin.add(BigDecimal.valueOf(Math.max(30, Math.round(distanceKm * 0.14))));
            options.add(TransportOption.builder()
                    .fromCity(fromCity)
                    .toCity(toCity)
                    .mode("RAIL")
                    .fromStation(fromCity + "站")
                    .toStation(toCity + "东站")
                    .durationMinutes(railMinutes)
                    .transferBufferMinutes(40)
                    .priceMin(railMin)
                    .priceMax(railMax)
                    .verification("VERIFIED_REFERENCE")
                    .geometryType("SCHEMATIC")
                    .provider("RAIL_REFERENCE_CATALOG")
                    .build());
        }

        if (!forbidden.contains("FLIGHT") && distanceKm >= 600) {
            int flightMinutes = Math.max(95, (int) Math.round(distanceKm / 720.0 * 60.0) + 45);
            BigDecimal flightMin = BigDecimal.valueOf(Math.max(420, Math.round(distanceKm * 0.55)));
            BigDecimal flightMax = flightMin.add(BigDecimal.valueOf(380));
            options.add(TransportOption.builder()
                    .fromCity(fromCity)
                    .toCity(toCity)
                    .mode("FLIGHT")
                    .fromStation(fromCity + "机场")
                    .toStation(toCity + "机场")
                    .durationMinutes(flightMinutes)
                    .transferBufferMinutes(110)
                    .priceMin(flightMin)
                    .priceMax(flightMax)
                    .verification("ESTIMATED")
                    .geometryType("SCHEMATIC")
                    .provider("AVIATION_ESTIMATOR")
                    .build());
        }

        if (!forbidden.contains("DRIVE") && distanceKm <= 450) {
            int driveMinutes = Math.max(60, (int) Math.round(distanceKm / 85.0 * 60.0));
            BigDecimal driveMin = BigDecimal.valueOf(Math.max(80, Math.round(distanceKm * 0.85)));
            BigDecimal driveMax = driveMin.add(BigDecimal.valueOf(80));
            options.add(TransportOption.builder()
                    .fromCity(fromCity)
                    .toCity(toCity)
                    .mode("DRIVE")
                    .fromStation(fromCity + "市区")
                    .toStation(toCity + "市区")
                    .durationMinutes(driveMinutes)
                    .transferBufferMinutes(15)
                    .priceMin(driveMin)
                    .priceMax(driveMax)
                    .verification("ESTIMATED")
                    .geometryType("POLYLINE")
                    .provider("ROAD_ESTIMATOR")
                    .build());
        }

        return options;
    }

    private double estimateDistanceKm(String fromCity, String toCity) {
        Optional<PlaceCandidate> from = mapGateway.findByNameOrCode(fromCity);
        Optional<PlaceCandidate> to = mapGateway.findByNameOrCode(toCity);
        if (from.isEmpty() || to.isEmpty()) {
            return 520.0;
        }
        double lat1 = Math.toRadians(from.get().getLatitude());
        double lat2 = Math.toRadians(to.get().getLatitude());
        double dLat = lat2 - lat1;
        double dLon = Math.toRadians(to.get().getLongitude() - from.get().getLongitude());
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return Math.max(110.0, 6371.0 * c * 1.18);
    }
}
