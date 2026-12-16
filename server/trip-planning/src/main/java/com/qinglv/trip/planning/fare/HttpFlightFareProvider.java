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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Aliyun Market Real-Time Domestic Flight Fare Adapter (POST /flight/detail).
 * - Form body: depCode (IATA 3-letter), arrCode (IATA 3-letter), depDate (YYYY-MM-DD).
 * - Uses APPCODE authentication (no AppKey/AppSecret signing required).
 * - Applies BufferedScheduleSelector (low-price cluster + fastest time-tolerance window).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HttpFlightFareProvider implements FareProvider {

    private static final Pattern CN_DURATION = Pattern.compile("(?:(\\d+)\\s*小时)?\\s*(?:(\\d+)\\s*分)?");

    private static final Map<String, String> CITY_TO_IATA = Map.ofEntries(
            Map.entry("北京", "BJS"), Map.entry("上海", "SHA"), Map.entry("广州", "CAN"),
            Map.entry("深圳", "SZX"), Map.entry("成都", "CTU"), Map.entry("重庆", "CKG"),
            Map.entry("西安", "SIA"), Map.entry("杭州", "HGH"), Map.entry("武汉", "WUH"),
            Map.entry("南京", "NKG"), Map.entry("长沙", "CSX"), Map.entry("郑州", "CGO"),
            Map.entry("青岛", "TAO"), Map.entry("济南", "TNA"), Map.entry("烟台", "YNT"),
            Map.entry("威海", "WEH"), Map.entry("大连", "DLC"), Map.entry("沈阳", "SHE"),
            Map.entry("长春", "CGQ"), Map.entry("哈尔滨", "HRB"), Map.entry("厦门", "XMN"),
            Map.entry("福州", "FOC"), Map.entry("泉州", "JJN"), Map.entry("三亚", "SYX"),
            Map.entry("海口", "HAK"), Map.entry("昆明", "KMG"), Map.entry("丽江", "LJG"),
            Map.entry("大理", "DLU"), Map.entry("西双版纳", "JHG"), Map.entry("香格里拉", "DIG"),
            Map.entry("迪庆", "DIG"), Map.entry("贵阳", "KWE"), Map.entry("南宁", "NNG"),
            Map.entry("桂林", "KWL"), Map.entry("北海", "BHY"), Map.entry("乌鲁木齐", "URC"),
            Map.entry("阿勒泰", "AAT"), Map.entry("喀什", "KHG"), Map.entry("伊犁", "YIN"),
            Map.entry("伊宁", "YIN"), Map.entry("拉萨", "LXA"), Map.entry("林芝", "LZY"),
            Map.entry("西宁", "XNN"), Map.entry("兰州", "LHW"), Map.entry("酒泉", "DNH"),
            Map.entry("敦煌", "DNH"), Map.entry("张掖", "YZY"), Map.entry("银川", "INC"),
            Map.entry("太原", "TYN"), Map.entry("大同", "DAT"), Map.entry("呼和浩特", "HET"),
            Map.entry("呼伦贝尔", "HLD"), Map.entry("天津", "TSN"), Map.entry("石家庄", "SJW"),
            Map.entry("合肥", "HFE"), Map.entry("南昌", "KHN"), Map.entry("珠海", "ZUH"),
            Map.entry("宁波", "NGB"), Map.entry("温州", "WNZ"), Map.entry("无锡", "WUX"),
            Map.entry("张家界", "DYG"), Map.entry("黄山", "TXN"), Map.entry("恩施", "ENH")
    );

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @Value("${trip.fare.flight-api-url:}")
    private String apiUrl;

    @Value("${trip.fare.flight-api-key:}")
    private String apiKey;

    @Override
    public String providerName() {
        return "ALIYUN_FLIGHT_LIVE";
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
        String depCode = CITY_TO_IATA.get(fromCity.replace("市", "").trim());
        String arrCode = CITY_TO_IATA.get(toCity.replace("市", "").trim());
        if (depCode == null || arrCode == null) {
            return Optional.empty();
        }
        String effectiveDate = (travelDate != null && !travelDate.isBlank())
                ? travelDate.trim()
                : LocalDate.now().plusDays(2).toString();

        try {
            String formBody = "depCode=" + URLEncoder.encode(depCode, StandardCharsets.UTF_8)
                    + "&arrCode=" + URLEncoder.encode(arrCode, StandardCharsets.UTF_8)
                    + "&depDate=" + URLEncoder.encode(effectiveDate, StandardCharsets.UTF_8);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl))
                    .timeout(Duration.ofSeconds(8))
                    .header("Authorization", "APPCODE " + apiKey)
                    .header("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(formBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("Aliyun Flight API HTTP {} for {}->{}", response.statusCode(), depCode, arrCode);
                return Optional.empty();
            }
            JsonNode root = objectMapper.readTree(response.body());
            if (root.has("code") && root.path("code").asInt(0) != 200) {
                log.warn("Aliyun Flight API code={} msg={}", root.path("code").asInt(), root.path("msg").asText());
                return Optional.empty();
            }
            JsonNode list = root.path("data").path("list");
            if (!list.isArray() || list.isEmpty()) {
                return Optional.empty();
            }

            List<BufferedScheduleSelector.ScheduleOption> directOptions = new ArrayList<>();
            List<BufferedScheduleSelector.ScheduleOption> allOptions = new ArrayList<>();

            for (JsonNode item : list) {
                String flightNo = item.path("flightNo").asText("");
                String adultPriceStr = item.path("price").path("adultPrice").asText("");
                BigDecimal adultPrice = parseBigDecimal(adultPriceStr);
                if (adultPrice == null || adultPrice.compareTo(BigDecimal.ZERO) <= 0) continue;

                int durMin = parseCnDurationMinutes(item.path("duration").asText(""));
                if (durMin <= 0) durMin = 135;

                int depHour = parseDateTimeHour(item.path("departureDateTime").asText(""));
                String fromAirport = item.path("departureAirportName").asText(fromCity + "机场");
                String toAirport = item.path("arrivalAirportName").asText(toCity + "机场");

                BufferedScheduleSelector.ScheduleOption opt = new BufferedScheduleSelector.ScheduleOption(
                        flightNo, fromAirport, toAirport, durMin, adultPrice, depHour, true);
                allOptions.add(opt);
                if ("direct".equalsIgnoreCase(item.path("flightType").asText("direct"))) {
                    directOptions.add(opt);
                }
            }

            return BufferedScheduleSelector.select(directOptions.isEmpty() ? allOptions : directOptions, providerName());
        } catch (Exception ex) {
            log.warn("Live flight fare query failed for {}->{} ({}->{}): {}", fromCity, toCity, depCode, arrCode, ex.getMessage());
            return Optional.empty();
        }
    }

    private int parseCnDurationMinutes(String raw) {
        if (raw == null || raw.isBlank()) return 0;
        Matcher m = CN_DURATION.matcher(raw.trim());
        if (m.find()) {
            int h = m.group(1) != null ? Integer.parseInt(m.group(1)) : 0;
            int min = m.group(2) != null ? Integer.parseInt(m.group(2)) : 0;
            return h * 60 + min;
        }
        return 0;
    }

    private int parseDateTimeHour(String dt) {
        if (dt == null || dt.length() < 13) return 10;
        try {
            int sp = dt.indexOf(' ');
            if (sp > 0 && sp + 3 <= dt.length()) {
                return Integer.parseInt(dt.substring(sp + 1, sp + 3));
            }
        } catch (Exception ignored) {
        }
        return 10;
    }

    private BigDecimal parseBigDecimal(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return new BigDecimal(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
