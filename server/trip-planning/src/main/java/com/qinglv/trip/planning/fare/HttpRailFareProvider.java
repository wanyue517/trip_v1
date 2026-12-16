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
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Aliyun Market 12306 Rail Schedule & Published-Fare Adapter (GET /fapigw/train/query).
 * - Uses APPCODE authentication (no AppKey/AppSecret signing required).
 * - Deduplicates HSR & TRAIN queries for the same (from, to, date) via a 10-minute in-memory raw response cache
 *   so 1 API call serves both HSR and TRAIN modes.
 * - Applies BufferedScheduleSelector (low-price cluster + fastest time-tolerance window).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HttpRailFareProvider implements FareProvider {

    private record CachedRawResponse(JsonNode resultArray, Instant expiresAt) {
    }

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private final Map<String, CachedRawResponse> rawCache = new ConcurrentHashMap<>();

    @Value("${trip.fare.rail-api-url:}")
    private String apiUrl;

    @Value("${trip.fare.rail-api-key:}")
    private String apiKey;

    @Override
    public String providerName() {
        return "ALIYUN_12306_LIVE";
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
        String effectiveDate = (travelDate != null && !travelDate.isBlank())
                ? travelDate.trim()
                : LocalDate.now().plusDays(2).toString();
        try {
            JsonNode list = fetchResultArray(fromCity, toCity, effectiveDate);
            if (list == null || !list.isArray() || list.isEmpty()) {
                return Optional.empty();
            }

            List<BufferedScheduleSelector.ScheduleOption> options = new ArrayList<>();
            for (JsonNode item : list) {
                String trainNo = textOf(item, "train_no", "trainNo", "code");
                if (trainNo == null || trainNo.isBlank()) continue;
                boolean isFast = trainNo.startsWith("G") || trainNo.startsWith("D") || trainNo.startsWith("C");
                if ((mode == TransportMode.HSR || mode == TransportMode.INTERCITY) && !isFast) continue;
                if (mode == TransportMode.TRAIN && isFast) continue;

                int durationMin = parseDurationMinutes(textOf(item, "duration", "run_time", null));
                if (durationMin <= 0) {
                    durationMin = item.path("durationMinutes").asInt(0);
                }
                int depHour = parseDepartureHour(textOf(item, "departure_time", "departureTime", null));
                String fromStation = Optional.ofNullable(textOf(item, "departure_station", "fromStation", null))
                        .filter(s -> !s.isBlank()).orElse(fromCity + "站");
                String toStation = Optional.ofNullable(textOf(item, "arrival_station", "toStation", null))
                        .filter(s -> !s.isBlank()).orElse(toCity + "站");
                boolean trainBookable = !"N".equalsIgnoreCase(textOf(item, "enable_booking", "enableBooking", "Y"));

                JsonNode prices = item.path("prices");
                if (prices.isArray() && !prices.isEmpty()) {
                    BigDecimal bestSeatPrice = null;
                    boolean anySeatAvailable = false;
                    for (JsonNode p : prices) {
                        String seatName = p.path("seat_name").asText("");
                        if (seatName.contains("商务") || seatName.contains("特等") || seatName.contains("优选一等")) {
                            continue;
                        }
                        BigDecimal priceVal = parseBigDecimal(p.path("price").asText(""));
                        if (priceVal == null || priceVal.compareTo(BigDecimal.ZERO) <= 0) continue;
                        String num = p.path("num").asText("");
                        boolean seatAvail = trainBookable && !num.isBlank() && !"无".equals(num) && !"0".equals(num) && !"--".equals(num);
                        if (seatAvail) {
                            anySeatAvailable = true;
                            if (bestSeatPrice == null || priceVal.compareTo(bestSeatPrice) < 0) {
                                bestSeatPrice = priceVal;
                            }
                        } else if (!anySeatAvailable && (bestSeatPrice == null || priceVal.compareTo(bestSeatPrice) < 0)) {
                            bestSeatPrice = priceVal;
                        }
                    }
                    if (bestSeatPrice != null && durationMin > 0) {
                        options.add(new BufferedScheduleSelector.ScheduleOption(
                                trainNo, fromStation, toStation, durationMin, bestSeatPrice, depHour, anySeatAvailable));
                    }
                }
            }

            return BufferedScheduleSelector.select(options, providerName());
        } catch (Exception ex) {
            log.warn("Live 12306 rail fare query failed for {}->{} ({}): {}", fromCity, toCity, mode.code(), ex.getMessage());
            return Optional.empty();
        }
    }

    private JsonNode fetchResultArray(String fromCity, String toCity, String date) throws Exception {
        String key = fromCity + "|" + toCity + "|" + date;
        CachedRawResponse cached = rawCache.get(key);
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.resultArray();
        }

        String url = apiUrl + (apiUrl.contains("?") ? "&" : "?")
                + "search_type=1"
                + "&departure_station=" + URLEncoder.encode(fromCity, StandardCharsets.UTF_8)
                + "&arrival_station=" + URLEncoder.encode(toCity, StandardCharsets.UTF_8)
                + "&date=" + URLEncoder.encode(date, StandardCharsets.UTF_8)
                + "&enable_booking=1";

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(8))
                .header("Authorization", "APPCODE " + apiKey)
                .header("Accept", "application/json")
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.warn("Aliyun 12306 API HTTP {} for {}->{}", response.statusCode(), fromCity, toCity);
            return null;
        }
        JsonNode root = objectMapper.readTree(response.body());
        if (root.has("error_code") && root.path("error_code").asInt(-1) != 0) {
            log.warn("Aliyun 12306 API error_code={} reason={}", root.path("error_code").asInt(), root.path("reason").asText());
            return null;
        }
        JsonNode result = root.has("result") ? root.get("result") : root.path("data");
        if (result != null && result.isObject() && result.has("list")) {
            result = result.get("list");
        }
        if (result != null && result.isArray()) {
            rawCache.put(key, new CachedRawResponse(result, Instant.now().plus(Duration.ofMinutes(10))));
            return result;
        }
        return null;
    }

    private int parseDurationMinutes(String hhmm) {
        if (hhmm == null || !hhmm.contains(":")) return 0;
        try {
            String[] parts = hhmm.trim().split(":");
            return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]);
        } catch (Exception ex) {
            return 0;
        }
    }

    private int parseDepartureHour(String hhmm) {
        if (hhmm == null || !hhmm.contains(":")) return 10;
        try {
            return Integer.parseInt(hhmm.trim().split(":")[0]);
        } catch (Exception ex) {
            return 10;
        }
    }

    private BigDecimal parseBigDecimal(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String textOf(JsonNode node, String k1, String k2, String fallback) {
        if (k1 != null && node.hasNonNull(k1)) return node.get(k1).asText();
        if (k2 != null && node.hasNonNull(k2)) return node.get(k2).asText();
        return fallback;
    }
}
