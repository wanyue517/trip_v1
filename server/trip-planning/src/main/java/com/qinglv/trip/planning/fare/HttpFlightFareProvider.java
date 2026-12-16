package com.qinglv.trip.planning.fare;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.planning.routing.TransportMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/**
 * Configurable commercial Flight fare-calendar REST API adapter
 * (supports Fliggy / Ctrip distribution / Aliyun Market JSON endpoints).
 * Skips cleanly when trip.fare.flight-api-url or trip.fare.flight-api-key is not configured.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HttpFlightFareProvider implements FareProvider {

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    @Value("${trip.fare.flight-api-url:}")
    private String apiUrl;

    @Value("${trip.fare.flight-api-key:}")
    private String apiKey;

    @Override
    public String providerName() {
        return "LIVE_FLIGHT_API";
    }

    @Override
    public boolean supports(TransportMode mode) {
        return mode == TransportMode.FLIGHT;
    }

    @Override
    public boolean isConfigured() {
        return apiUrl != null && !apiUrl.isBlank() && apiKey != null && !apiKey.isBlank();
    }

    @Override
    public Optional<FareQuote> queryLiveFare(String fromCity, String toCity, TransportMode mode, String travelDate) {
        if (!isConfigured()) {
            return Optional.empty();
        }
        try {
            String url = apiUrl + (apiUrl.contains("?") ? "&" : "?")
                    + "from=" + URLEncoder.encode(fromCity, StandardCharsets.UTF_8)
                    + "&to=" + URLEncoder.encode(toCity, StandardCharsets.UTF_8)
                    + (travelDate != null && !travelDate.isBlank() ? "&date=" + URLEncoder.encode(travelDate, StandardCharsets.UTF_8) : "");

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .header("Authorization", "APPCODE " + apiKey)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return Optional.empty();
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.has("data") ? root.get("data") : root;
            JsonNode item = data.isArray() && !data.isEmpty() ? data.get(0) : data;
            if (item == null || !item.isObject()) {
                return Optional.empty();
            }

            BigDecimal minPrice = decimalOf(item, "minPrice", "price", "lowestPrice");
            BigDecimal maxPrice = decimalOf(item, "maxPrice", "fullPrice");
            int dur = intOf(item, "durationMinutes", "flightMinutes");
            if (minPrice == null || minPrice.compareTo(BigDecimal.ZERO) <= 0) {
                return Optional.empty();
            }
            return Optional.of(new FareQuote(
                    textOf(item, "fromAirport", "depAirport", fromCity + "机场"),
                    textOf(item, "toAirport", "arrAirport", toCity + "机场"),
                    dur > 0 ? dur : 135,
                    minPrice,
                    maxPrice != null && maxPrice.compareTo(minPrice) >= 0 ? maxPrice : minPrice.add(BigDecimal.valueOf(300)),
                    textOf(item, "flightNo", "sampleFlightNo", null),
                    providerName(),
                    "LIVE_VERIFIED"
            ));
        } catch (Exception ex) {
            log.warn("Live flight fare query failed for {}->{}: {}", fromCity, toCity, ex.getMessage());
            return Optional.empty();
        }
    }

    private String textOf(JsonNode node, String k1, String k2, String fallback) {
        if (node.hasNonNull(k1)) return node.get(k1).asText();
        if (node.hasNonNull(k2)) return node.get(k2).asText();
        return fallback;
    }

    private BigDecimal decimalOf(JsonNode node, String... keys) {
        for (String k : keys) {
            if (node.hasNonNull(k)) {
                try {
                    return new BigDecimal(node.get(k).asText());
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return null;
    }

    private int intOf(JsonNode node, String... keys) {
        for (String k : keys) {
            if (node.hasNonNull(k)) return node.get(k).asInt(0);
        }
        return 0;
    }
}
