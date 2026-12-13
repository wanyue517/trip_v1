package com.qinglv.trip.infrastructure.gateway.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.config.InfrastructureProperties;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.TransportGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.infrastructure.model.TransportOption;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Primary TransportGateway routing between Amap Direction v5 (transit/integrated & driving)
 * and SmartMockTransportGateway fallback.
 */
@Slf4j
@Primary
@Component
@RequiredArgsConstructor
public class RoutingTransportGateway implements TransportGateway {

    private final InfrastructureProperties props;
    private final MapGateway mapGateway;
    private final SmartMockTransportGateway mockTransportGateway;
    private final ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    public boolean isAmapLive() {
        return "amap".equalsIgnoreCase(props.getMapProvider())
                && props.getAmapWebKey() != null
                && !props.getAmapWebKey().isBlank();
    }

    @Override
    public List<TransportOption> queryOptions(String fromCity, String toCity, List<String> forbiddenModes) {
        if (!isAmapLive()) {
            return mockTransportGateway.queryOptions(fromCity, toCity, forbiddenModes);
        }
        Optional<PlaceCandidate> from = mapGateway.findByNameOrCode(fromCity);
        Optional<PlaceCandidate> to = mapGateway.findByNameOrCode(toCity);
        if (from.isEmpty() || to.isEmpty()) {
            return mockTransportGateway.queryOptions(fromCity, toCity, forbiddenModes);
        }

        Set<String> forbidden = forbiddenModes == null ? Set.of() : Set.copyOf(forbiddenModes);
        List<TransportOption> liveOptions = new ArrayList<>();

        if (!forbidden.contains("RAIL")) {
            queryAmapTransit(from.get(), to.get()).ifPresent(liveOptions::add);
        }
        if (!forbidden.contains("DRIVE")) {
            queryAmapDriving(from.get(), to.get()).ifPresent(liveOptions::add);
        }

        if (liveOptions.isEmpty()) {
            return mockTransportGateway.queryOptions(fromCity, toCity, forbiddenModes);
        }
        return liveOptions;
    }

    private Optional<TransportOption> queryAmapTransit(PlaceCandidate from, PlaceCandidate to) {
        try {
            String origin = String.format("%.6f,%.6f", from.getLongitude(), from.getLatitude());
            String dest = String.format("%.6f,%.6f", to.getLongitude(), to.getLatitude());
            String url = "https://restapi.amap.com/v5/direction/transit/integrated?key=" + props.getAmapWebKey().trim()
                    + "&origin=" + origin + "&destination=" + dest
                    + "&city1=" + from.getCityCode() + "&city2=" + to.getCityCode()
                    + "&show_fields=cost";
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8)).GET().build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                return parseAmapTransitResponse(resp.body(), from.getName(), to.getName());
            }
        } catch (Exception ex) {
            log.warn("Amap transit direction failed ({})", ex.getMessage());
        }
        return Optional.empty();
    }

    private Optional<TransportOption> queryAmapDriving(PlaceCandidate from, PlaceCandidate to) {
        try {
            String origin = String.format("%.6f,%.6f", from.getLongitude(), from.getLatitude());
            String dest = String.format("%.6f,%.6f", to.getLongitude(), to.getLatitude());
            String url = "https://restapi.amap.com/v5/direction/driving?key=" + props.getAmapWebKey().trim()
                    + "&origin=" + origin + "&destination=" + dest + "&show_fields=cost";
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8)).GET().build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                return parseAmapDrivingResponse(resp.body(), from.getName(), to.getName());
            }
        } catch (Exception ex) {
            log.warn("Amap driving direction failed ({})", ex.getMessage());
        }
        return Optional.empty();
    }

    public Optional<TransportOption> parseAmapTransitResponse(String body, String fromName, String toName) {
        try {
            JsonNode root = objectMapper.readTree(body);
            if (!"1".equals(root.path("status").asText())) return Optional.empty();
            JsonNode transit = root.path("route").path("transits").path(0);
            if (transit.isMissingNode()) return Optional.empty();

            int durationSec = transit.path("cost").path("duration").asInt(0);
            if (durationSec <= 0) return Optional.empty();
            int minutes = Math.max(30, durationSec / 60);

            String feeStr = transit.path("cost").path("transit_fee").asText("");
            BigDecimal fee = null;
            if (!feeStr.isBlank()) {
                fee = new BigDecimal(feeStr);
            }

            return Optional.of(TransportOption.builder()
                    .fromCity(fromName)
                    .toCity(toName)
                    .mode("RAIL")
                    .fromStation(fromName + "站")
                    .toStation(toName + "站")
                    .durationMinutes(minutes)
                    .transferBufferMinutes(35)
                    .priceMin(fee != null ? fee : BigDecimal.valueOf(120))
                    .priceMax(fee != null ? fee.multiply(BigDecimal.valueOf(1.2)).setScale(0, java.math.RoundingMode.HALF_UP) : BigDecimal.valueOf(220))
                    .verification("VERIFIED_REFERENCE")
                    .geometryType("SCHEMATIC")
                    .provider("AMAP_DIRECTION_V5")
                    .build());
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public Optional<TransportOption> parseAmapDrivingResponse(String body, String fromName, String toName) {
        try {
            JsonNode root = objectMapper.readTree(body);
            if (!"1".equals(root.path("status").asText())) return Optional.empty();
            JsonNode path = root.path("route").path("paths").path(0);
            if (path.isMissingNode()) return Optional.empty();

            int durationSec = path.path("cost").path("duration").asInt(0);
            int distanceMeters = path.path("distance").asInt(0);
            if (durationSec <= 0 || distanceMeters > 600_000) return Optional.empty();
            int minutes = Math.max(30, durationSec / 60);
            BigDecimal estCost = BigDecimal.valueOf(Math.max(60, Math.round(distanceMeters / 1000.0 * 0.85)));

            return Optional.of(TransportOption.builder()
                    .fromCity(fromName)
                    .toCity(toName)
                    .mode("DRIVE")
                    .fromStation(fromName + "市区")
                    .toStation(toName + "市区")
                    .durationMinutes(minutes)
                    .transferBufferMinutes(15)
                    .priceMin(estCost)
                    .priceMax(estCost.add(BigDecimal.valueOf(80)))
                    .verification("VERIFIED_REFERENCE")
                    .geometryType("POLYLINE")
                    .provider("AMAP_DIRECTION_V5")
                    .build());
        } catch (Exception ex) {
            return Optional.empty();
        }
    }
}
