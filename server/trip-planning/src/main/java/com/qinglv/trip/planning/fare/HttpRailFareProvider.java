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
 * Configurable commercial Rail/12306 schedule & published-fare REST API adapter
 * (supports Aliyun Market / Tencent Cloud / Juhe JSON endpoints).
 * Skips cleanly when trip.fare.rail-api-url or trip.fare.rail-api-key is not configured.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HttpRailFareProvider implements FareProvider {

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    @Value("${trip.fare.rail-api-url:}")
    private String apiUrl;

    @Value("${trip.fare.rail-api-key:}")
    private String apiKey;

    @Override
    public String providerName() {
        return "LIVE_RAIL_API";
    }

    @Override
    public boolean supports(TransportMode mode) {
        return mode == TransportMode.HSR || mode == TransportMode.TRAIN || mode == TransportMode.INTERCITY;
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
            JsonNode list = root.has("data") ? root.get("data") : (root.has("result") ? root.get("result") : root);
            if (!list.isArray() || list.isEmpty()) {
                return Optional.empty();
            }

            BigDecimal minPrice = null;
            BigDecimal maxPrice = null;
            int bestMinutes = Integer.MAX_VALUE;
            String fromStation = fromCity + "站";
            String toStation = toCity + "站";
            String sampleNo = null;

            for (JsonNode item : list) {
                String trainNo = textOf(item, "trainNo", "train_no", "code");
                boolean isFast = trainNo != null && (trainNo.startsWith("G") || trainNo.startsWith("D") || trainNo.startsWith("C"));
                if (mode == TransportMode.HSR && !isFast) continue;
                if (mode == TransportMode.TRAIN && isFast) continue;

                BigDecimal price = decimalOf(item, "price", "secondClassPrice", "hardSleeperPrice", "minPrice");
                int dur = intOf(item, "durationMinutes", "costMinutes", "runTimeMinutes");
                if (price != null && price.compareTo(BigDecimal.ZERO) > 0) {
                    if (minPrice == null || price.compareTo(minPrice) < 0) minPrice = price;
                    if (maxPrice == null || price.compareTo(maxPrice) > 0) maxPrice = price;
                }
                if (dur > 0 && dur < bestMinutes) {
                    bestMinutes = dur;
                    sampleNo = trainNo;
                    String fs = textOf(item, "fromStation", "startStation");
                    String ts = textOf(item, "toStation", "endStation");
                    if (fs != null && !fs.isBlank()) fromStation = fs;
                    if (ts != null && !ts.isBlank()) toStation = ts;
                }
            }

            if (minPrice == null || bestMinutes == Integer.MAX_VALUE) {
                return Optional.empty();
            }
            return Optional.of(new FareQuote(
                    fromStation, toStation, bestMinutes,
                    minPrice, maxPrice != null ? maxPrice : minPrice,
                    sampleNo, providerName(), "LIVE_VERIFIED"
            ));
        } catch (Exception ex) {
            log.warn("Live rail fare query failed for {}->{}: {}", fromCity, toCity, ex.getMessage());
            return Optional.empty();
        }
    }

    private String textOf(JsonNode node, String... keys) {
        for (String k : keys) {
            if (node.hasNonNull(k)) return node.get(k).asText();
        }
        return null;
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
            if (node.hasNonNull(k)) {
                return node.get(k).asInt(0);
            }
        }
        return 0;
    }
}
