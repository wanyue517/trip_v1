package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbCityTagRel;
import com.qinglv.trip.planning.domain.entity.KbCityWeatherDaily;
import com.qinglv.trip.planning.domain.entity.KbDynamicAdvisory;
import com.qinglv.trip.planning.domain.entity.KbTagDict;
import com.qinglv.trip.planning.mapper.KbCityProfileMapper;
import com.qinglv.trip.planning.mapper.KbCityTagRelMapper;
import com.qinglv.trip.planning.mapper.KbCityWeatherDailyMapper;
import com.qinglv.trip.planning.mapper.KbDynamicAdvisoryMapper;
import com.qinglv.trip.planning.mapper.KbTagDictMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Rate-limit-safe City Weather System:
 * - Batch 7-day forecast sync via Open-Meteo (50 cities per single HTTP call -> 3-4 calls cover the entire DB).
 * - Scheduled nightly refresh at 03:00 Asia/Shanghai + manual admin trigger.
 * - Automatic meteorological tag & advisory derivation (RECENT_SNOW, WARM_ESCAPE, heavy rain/snow avoidance).
 * - Cache-Aside real-time weather lookup (45-min TTL) with DB fallback so user lookups never fail.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CityWeatherService {

    private static final int BATCH_SIZE = 50;
    private static final long REALTIME_CACHE_TTL_MS = 45 * 60 * 1000L;

    private final KbCityProfileMapper cityProfileMapper;
    private final KbCityWeatherDailyMapper weatherDailyMapper;
    private final KbTagDictMapper tagDictMapper;
    private final KbCityTagRelMapper cityTagRelMapper;
    private final KbDynamicAdvisoryMapper advisoryMapper;
    private final ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(12))
            .build();

    private record CachedWeather(Map<String, Object> payload, long expiresAtMs) {
    }

    private final ConcurrentHashMap<String, CachedWeather> realtimeCache = new ConcurrentHashMap<>();

    /**
     * Async non-blocking weather warm-up on server startup if today's forecast table is empty.
     */
    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void warmUpWeatherOnStartup() {
        try {
            long todayCount = weatherDailyMapper.selectCount(new LambdaQueryWrapper<KbCityWeatherDaily>()
                    .ge(KbCityWeatherDaily::getForecastDate, LocalDate.now()));
            if (todayCount == 0) {
                int updated = refreshAllCitiesBatch();
                log.info("Startup async weather warm-up finished: {} cities synced", updated);
            }
        } catch (Exception ex) {
            log.debug("Startup weather warm-up skipped: {}", ex.getMessage());
        }
    }

    @Scheduled(cron = "0 0 3 * * ?", zone = "Asia/Shanghai")
    public void scheduledNightlyRefresh() {
        try {
            int updated = refreshAllCitiesBatch();
            log.info("Nightly batch weather sync completed: {} city forecasts updated", updated);
        } catch (Exception ex) {
            log.warn("Nightly batch weather sync failed: {}", ex.getMessage());
        }
    }

    /**
     * Fetches 7-day forecasts in chunks of 50 cities via Open-Meteo batch API,
     * persists them to kb_city_weather_daily, and derives dynamic weather tags & advisories.
     */
    public int refreshAllCitiesBatch() {
        List<KbCityProfile> cities = cityProfileMapper.selectList(new LambdaQueryWrapper<KbCityProfile>()
                .eq(KbCityProfile::getEnabled, true)
                .isNotNull(KbCityProfile::getLatitude)
                .isNotNull(KbCityProfile::getLongitude)
                .orderByDesc(KbCityProfile::getPopularScore));
        if (cities.isEmpty()) {
            return 0;
        }

        int updatedCities = 0;
        for (int start = 0; start < cities.size(); start += BATCH_SIZE) {
            List<KbCityProfile> batch = cities.subList(start, Math.min(start + BATCH_SIZE, cities.size()));
            updatedCities += fetchAndSaveBatch(batch);
        }
        deriveWeatherTagsAndAdvisories();
        realtimeCache.clear();
        return updatedCities;
    }

    private int fetchAndSaveBatch(List<KbCityProfile> batch) {
        try {
            String lats = batch.stream().map(c -> String.valueOf(c.getLatitude())).collect(Collectors.joining(","));
            String lngs = batch.stream().map(c -> String.valueOf(c.getLongitude())).collect(Collectors.joining(","));
            String url = "https://api.open-meteo.com/v1/forecast"
                    + "?latitude=" + lats
                    + "&longitude=" + lngs
                    + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,snowfall_sum,wind_speed_10m_max"
                    + "&timezone=Asia%2FShanghai&forecast_days=7";

            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(20))
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                log.warn("Open-Meteo batch returned HTTP {}", resp.statusCode());
                return 0;
            }

            JsonNode root = objectMapper.readTree(resp.body());
            int count = 0;
            if (root.isArray()) {
                for (int i = 0; i < Math.min(batch.size(), root.size()); i++) {
                    saveDailyNode(batch.get(i), root.get(i).path("daily"));
                    count++;
                }
            } else if (batch.size() == 1) {
                saveDailyNode(batch.get(0), root.path("daily"));
                count = 1;
            }
            return count;
        } catch (Exception ex) {
            log.warn("Open-Meteo batch fetch failed: {}", ex.getMessage());
            return 0;
        }
    }

    private void saveDailyNode(KbCityProfile city, JsonNode daily) {
        JsonNode dates = daily.path("time");
        if (!dates.isArray()) return;
        Instant now = Instant.now();
        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = LocalDate.parse(dates.get(i).asText());
            int code = daily.path("weather_code").path(i).asInt(0);
            double tMax = daily.path("temperature_2m_max").path(i).asDouble(0.0);
            double tMin = daily.path("temperature_2m_min").path(i).asDouble(0.0);
            double precip = daily.path("precipitation_sum").path(i).asDouble(0.0);
            double snow = daily.path("snowfall_sum").path(i).asDouble(0.0);
            double wind = daily.path("wind_speed_10m_max").path(i).asDouble(0.0);

            KbCityWeatherDaily existing = weatherDailyMapper.selectOne(new LambdaQueryWrapper<KbCityWeatherDaily>()
                    .eq(KbCityWeatherDaily::getCityId, city.getId())
                    .eq(KbCityWeatherDaily::getForecastDate, date));
            KbCityWeatherDaily row = existing != null ? existing : new KbCityWeatherDaily();
            if (existing == null) {
                row.setId(IdGenerator.nextId());
                row.setCityId(city.getId());
                row.setForecastDate(date);
            }
            row.setWeatherCode(code);
            row.setWeatherText(mapWmoWeatherText(code));
            row.setTempMin(BigDecimal.valueOf(tMin));
            row.setTempMax(BigDecimal.valueOf(tMax));
            row.setPrecipMm(BigDecimal.valueOf(precip));
            row.setSnowfallCm(BigDecimal.valueOf(snow));
            row.setWindKph(BigDecimal.valueOf(wind));
            row.setSource("OPEN_METEO");
            row.setUpdatedAt(now);

            if (existing == null) {
                weatherDailyMapper.insert(row);
            } else {
                weatherDailyMapper.updateById(row);
            }
        }
    }

    /**
     * Derives dynamic tags (RECENT_SNOW, WARM_ESCAPE) and severe weather advisories from the next 7 days of forecasts.
     */
    public void deriveWeatherTagsAndAdvisories() {
        LocalDate today = LocalDate.now();
        LocalDate end = today.plusDays(6);
        List<KbCityWeatherDaily> rows = weatherDailyMapper.selectList(new LambdaQueryWrapper<KbCityWeatherDaily>()
                .ge(KbCityWeatherDaily::getForecastDate, today)
                .le(KbCityWeatherDaily::getForecastDate, end));
        if (rows.isEmpty()) return;

        Map<Long, List<KbCityWeatherDaily>> byCity = rows.stream()
                .collect(Collectors.groupingBy(KbCityWeatherDaily::getCityId));

        KbTagDict snowTag = findTag("RECENT_SNOW");
        KbTagDict warmTag = findTag("WARM_ESCAPE");
        Instant now = Instant.now();

        for (Map.Entry<Long, List<KbCityWeatherDaily>> entry : byCity.entrySet()) {
            Long cityId = entry.getKey();
            List<KbCityWeatherDaily> days = entry.getValue();

            boolean hasSnow = days.stream().anyMatch(d -> d.getSnowfallCm() != null && d.getSnowfallCm().doubleValue() >= 0.2);
            double avgMax = days.stream().filter(d -> d.getTempMax() != null)
                    .mapToDouble(d -> d.getTempMax().doubleValue()).average().orElse(10.0);
            boolean hasHeavyRain = days.stream().anyMatch(d -> d.getPrecipMm() != null && d.getPrecipMm().doubleValue() >= 30.0);

            if (snowTag != null) {
                syncDynamicTag(cityId, snowTag.getId(), hasSnow, 2.20, now);
            }
            if (warmTag != null) {
                syncDynamicTag(cityId, warmTag.getId(), avgMax >= 20.0 && !hasHeavyRain, 1.90, now);
            }

            if (hasHeavyRain) {
                KbCityProfile city = cityProfileMapper.selectById(cityId);
                if (city != null) {
                    upsertWeatherAdvisory(city, today, end, "未来7天有强降雨预警，建议优先安排室内展馆并备好雨具", 18, now);
                }
            }
        }
    }

    /**
     * Cache-Aside real-time + 7-day weather lookup for a single city (45-min TTL, DB fallback).
     */
    public Map<String, Object> getCityWeather(String cityName) {
        String norm = cityName == null ? "" : cityName.trim().replace("市", "");
        CachedWeather cached = realtimeCache.get(norm);
        long nowMs = System.currentTimeMillis();
        if (cached != null && cached.expiresAtMs() > nowMs) {
            return cached.payload();
        }

        Optional<KbCityProfile> cityOpt = Optional.ofNullable(cityProfileMapper.selectOne(
                new LambdaQueryWrapper<KbCityProfile>().eq(KbCityProfile::getCityName, norm).last("LIMIT 1")));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("cityName", norm);

        if (cityOpt.isEmpty()) {
            result.put("forecasts", List.of());
            return result;
        }
        KbCityProfile city = cityOpt.get();
        LocalDate today = LocalDate.now();
        List<KbCityWeatherDaily> forecasts = weatherDailyMapper.selectList(new LambdaQueryWrapper<KbCityWeatherDaily>()
                .eq(KbCityWeatherDaily::getCityId, city.getId())
                .ge(KbCityWeatherDaily::getForecastDate, today)
                .orderByAsc(KbCityWeatherDaily::getForecastDate));

        // Lazy-load single city if DB has no fresh forecast yet
        if (forecasts.isEmpty() && city.getLatitude() != null && city.getLongitude() != null) {
            fetchAndSaveBatch(List.of(city));
            forecasts = weatherDailyMapper.selectList(new LambdaQueryWrapper<KbCityWeatherDaily>()
                    .eq(KbCityWeatherDaily::getCityId, city.getId())
                    .ge(KbCityWeatherDaily::getForecastDate, today)
                    .orderByAsc(KbCityWeatherDaily::getForecastDate));
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (KbCityWeatherDaily d : forecasts) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", d.getForecastDate().toString());
            item.put("weatherText", d.getWeatherText());
            item.put("tempMin", d.getTempMin());
            item.put("tempMax", d.getTempMax());
            item.put("precipMm", d.getPrecipMm());
            item.put("snowfallCm", d.getSnowfallCm());
            list.add(item);
        }
        result.put("today", list.isEmpty() ? null : list.get(0));
        result.put("forecasts", list);
        realtimeCache.put(norm, new CachedWeather(result, nowMs + REALTIME_CACHE_TTL_MS));
        return result;
    }

    private KbTagDict findTag(String code) {
        return tagDictMapper.selectOne(new LambdaQueryWrapper<KbTagDict>().eq(KbTagDict::getTagCode, code).last("LIMIT 1"));
    }

    private void syncDynamicTag(Long cityId, Long tagId, boolean active, double weight, Instant now) {
        KbCityTagRel existing = cityTagRelMapper.selectOne(new LambdaQueryWrapper<KbCityTagRel>()
                .eq(KbCityTagRel::getCityId, cityId)
                .eq(KbCityTagRel::getTagId, tagId));
        if (active) {
            if (existing == null) {
                KbCityTagRel rel = new KbCityTagRel();
                rel.setId(IdGenerator.nextId());
                rel.setCityId(cityId);
                rel.setTagId(tagId);
                rel.setBaseWeight(BigDecimal.valueOf(weight));
                rel.setDynamicScore(BigDecimal.ZERO);
                rel.setAcceptCount(0);
                rel.setSkipCount(0);
                rel.setSource("WEATHER");
                rel.setUpdatedAt(now);
                cityTagRelMapper.insert(rel);
            } else {
                existing.setBaseWeight(BigDecimal.valueOf(weight));
                existing.setUpdatedAt(now);
                cityTagRelMapper.updateById(existing);
            }
        } else if (existing != null && "WEATHER".equalsIgnoreCase(existing.getSource())) {
            cityTagRelMapper.deleteById(existing.getId());
        }
    }

    private void upsertWeatherAdvisory(KbCityProfile city, LocalDate from, LocalDate until, String summary, int penalty, Instant now) {
        KbDynamicAdvisory existing = advisoryMapper.selectOne(new LambdaQueryWrapper<KbDynamicAdvisory>()
                .eq(KbDynamicAdvisory::getCityName, city.getCityName())
                .eq(KbDynamicAdvisory::getAdvisoryType, "WEATHER_ALERT")
                .ge(KbDynamicAdvisory::getValidUntil, from)
                .last("LIMIT 1"));
        if (existing != null) {
            existing.setSummary(summary);
            existing.setValidFrom(from);
            existing.setValidUntil(until);
            advisoryMapper.updateById(existing);
            return;
        }
        KbDynamicAdvisory adv = new KbDynamicAdvisory();
        adv.setId(IdGenerator.nextId());
        adv.setCityId(city.getId());
        adv.setTargetType("CITY");
        adv.setCityName(city.getCityName());
        adv.setTargetName(city.getCityName());
        adv.setAdvisoryType("WEATHER_ALERT");
        adv.setSeverity("MEDIUM");
        adv.setSummary(summary);
        adv.setScorePenalty(penalty);
        adv.setValidFrom(from);
        adv.setValidUntil(until);
        adv.setEnabled(true);
        adv.setSource("OPEN_METEO");
        adv.setCreatedAt(now);
        advisoryMapper.insert(adv);
    }

    /**
     * Admin API: returns current/today weather overview for all enabled cities.
     */
    public List<Map<String, Object>> listAllCitiesRealtime(String keyword, String province) {
        LambdaQueryWrapper<KbCityProfile> cityQw = new LambdaQueryWrapper<KbCityProfile>()
                .eq(KbCityProfile::getEnabled, true)
                .orderByDesc(KbCityProfile::getPopularScore);
        if (province != null && !province.isBlank()) {
            cityQw.like(KbCityProfile::getProvince, province.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            cityQw.and(w -> w.like(KbCityProfile::getCityName, kw).or().like(KbCityProfile::getProvince, kw));
        }
        List<KbCityProfile> cities = cityProfileMapper.selectList(cityQw);
        if (cities.isEmpty()) {
            return List.of();
        }

        LocalDate today = LocalDate.now();
        List<KbCityWeatherDaily> allRows = weatherDailyMapper.selectList(
                new LambdaQueryWrapper<KbCityWeatherDaily>()
                        .ge(KbCityWeatherDaily::getForecastDate, today.minusDays(1))
                        .le(KbCityWeatherDaily::getForecastDate, today.plusDays(6))
                        .orderByAsc(KbCityWeatherDaily::getForecastDate)
        );
        Map<Long, KbCityWeatherDaily> bestByCityId = new LinkedHashMap<>();
        for (KbCityWeatherDaily row : allRows) {
            if (row.getCityId() == null) continue;
            KbCityWeatherDaily cur = bestByCityId.get(row.getCityId());
            if (cur == null || today.equals(row.getForecastDate())) {
                bestByCityId.put(row.getCityId(), row);
            }
        }

        List<Map<String, Object>> result = new ArrayList<>();
        for (KbCityProfile city : cities) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("cityId", String.valueOf(city.getId()));
            item.put("cityName", city.getCityName());
            item.put("province", city.getProvince());
            item.put("region", city.getRegion());

            CachedWeather cached = realtimeCache.get(city.getCityName());
            KbCityWeatherDaily daily = bestByCityId.get(city.getId());

            if (cached != null && cached.expiresAtMs() > System.currentTimeMillis() && cached.payload() != null) {
                item.put("weatherText", cached.payload().getOrDefault("weatherText", daily != null ? daily.getWeatherText() : "暂无"));
                item.put("currentTemp", cached.payload().get("currentTemp"));
                item.put("source", "LIVE_CACHE");
            } else if (daily != null) {
                item.put("weatherText", daily.getWeatherText() != null ? daily.getWeatherText() : "暂无");
                if (daily.getTempMin() != null && daily.getTempMax() != null) {
                    BigDecimal mid = daily.getTempMin().add(daily.getTempMax()).divide(BigDecimal.valueOf(2), 1, java.math.RoundingMode.HALF_UP);
                    item.put("currentTemp", mid);
                }
                item.put("source", daily.getSource() != null ? daily.getSource() : "DB");
            } else {
                item.put("weatherText", "暂无数据");
                item.put("currentTemp", null);
                item.put("source", "NONE");
            }

            if (daily != null) {
                item.put("dailyId", String.valueOf(daily.getId()));
                item.put("forecastDate", daily.getForecastDate() != null ? daily.getForecastDate().toString() : null);
                item.put("weatherCode", daily.getWeatherCode());
                item.put("tempMin", daily.getTempMin());
                item.put("tempMax", daily.getTempMax());
                item.put("precipitationMm", daily.getPrecipMm());
                item.put("snowfallCm", daily.getSnowfallCm());
                boolean snow = (daily.getSnowfallCm() != null && daily.getSnowfallCm().doubleValue() > 0)
                        || (daily.getWeatherText() != null && daily.getWeatherText().contains("雪"));
                boolean rain = (daily.getPrecipMm() != null && daily.getPrecipMm().doubleValue() >= 2.0)
                        || (daily.getWeatherText() != null && daily.getWeatherText().contains("雨"));
                boolean warm = daily.getTempMax() != null && daily.getTempMax().doubleValue() >= 20.0;
                item.put("isSnowing", snow);
                item.put("isRainy", rain);
                item.put("isWarm", warm);
                item.put("updatedAt", daily.getUpdatedAt() != null ? daily.getUpdatedAt().toString() : null);
            } else {
                item.put("isSnowing", false);
                item.put("isRainy", false);
                item.put("isWarm", false);
            }
            result.add(item);
        }
        return result;
    }

    /**
     * Admin API: returns stored 7-day forecast & historical weather records from kb_city_weather_daily.
     * scope = ALL | FORECAST | HISTORY
     */
    public List<Map<String, Object>> listWeatherHistory(String cityName, String scope, int limit) {
        int safeLimit = Math.max(10, Math.min(limit, 500));
        LocalDate today = LocalDate.now();
        List<KbCityProfile> allCities = cityProfileMapper.selectList(null);
        Map<Long, KbCityProfile> cityById = allCities.stream()
                .collect(Collectors.toMap(KbCityProfile::getId, c -> c, (a, b) -> a));

        LambdaQueryWrapper<KbCityWeatherDaily> qw = new LambdaQueryWrapper<>();
        if (cityName != null && !cityName.isBlank()) {
            String kw = cityName.trim();
            List<Long> matchedIds = allCities.stream()
                    .filter(c -> (c.getCityName() != null && c.getCityName().contains(kw))
                            || (c.getProvince() != null && c.getProvince().contains(kw)))
                    .map(KbCityProfile::getId)
                    .toList();
            if (matchedIds.isEmpty()) {
                return List.of();
            }
            qw.in(KbCityWeatherDaily::getCityId, matchedIds);
        }
        if ("HISTORY".equalsIgnoreCase(scope)) {
            qw.lt(KbCityWeatherDaily::getForecastDate, today)
                    .orderByDesc(KbCityWeatherDaily::getForecastDate)
                    .orderByAsc(KbCityWeatherDaily::getCityId);
        } else if ("FORECAST".equalsIgnoreCase(scope)) {
            qw.ge(KbCityWeatherDaily::getForecastDate, today)
                    .orderByAsc(KbCityWeatherDaily::getForecastDate)
                    .orderByAsc(KbCityWeatherDaily::getCityId);
        } else {
            qw.orderByDesc(KbCityWeatherDaily::getForecastDate)
                    .orderByAsc(KbCityWeatherDaily::getCityId);
        }
        qw.last("LIMIT " + safeLimit);
        List<KbCityWeatherDaily> rows = weatherDailyMapper.selectList(qw);

        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        for (KbCityWeatherDaily r : rows) {
            KbCityProfile city = r.getCityId() != null ? cityById.get(r.getCityId()) : null;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", String.valueOf(r.getId()));
            m.put("cityId", r.getCityId() != null ? String.valueOf(r.getCityId()) : null);
            m.put("cityName", city != null ? city.getCityName() : ("城市#" + r.getCityId()));
            m.put("province", city != null && city.getProvince() != null ? city.getProvince() : "");
            m.put("forecastDate", r.getForecastDate() != null ? r.getForecastDate().toString() : null);
            m.put("isHistory", r.getForecastDate() != null && r.getForecastDate().isBefore(today));
            m.put("weatherCode", r.getWeatherCode());
            m.put("weatherText", r.getWeatherText());
            m.put("tempMin", r.getTempMin());
            m.put("tempMax", r.getTempMax());
            m.put("precipitationMm", r.getPrecipMm());
            m.put("snowfallCm", r.getSnowfallCm());
            m.put("source", r.getSource());
            m.put("updatedAt", r.getUpdatedAt() != null ? r.getUpdatedAt().toString() : null);
            out.add(m);
        }
        return out;
    }

    /**
     * Admin API: manually override/correct a daily weather record and re-derive weather tags.
     */
    public Map<String, Object> updateDailyWeather(Long id, Map<String, Object> payload) {
        KbCityWeatherDaily row = weatherDailyMapper.selectById(id);
        if (row == null) {
            throw new IllegalArgumentException("天气记录不存在: " + id);
        }
        if (payload.containsKey("weatherText") && payload.get("weatherText") != null) {
            row.setWeatherText(String.valueOf(payload.get("weatherText")).trim());
        }
        if (payload.containsKey("tempMin") && payload.get("tempMin") != null) {
            row.setTempMin(new BigDecimal(String.valueOf(payload.get("tempMin"))));
        }
        if (payload.containsKey("tempMax") && payload.get("tempMax") != null) {
            row.setTempMax(new BigDecimal(String.valueOf(payload.get("tempMax"))));
        }
        if (payload.containsKey("precipitationMm") && payload.get("precipitationMm") != null) {
            row.setPrecipMm(new BigDecimal(String.valueOf(payload.get("precipitationMm"))));
        }
        if (payload.containsKey("snowfallCm") && payload.get("snowfallCm") != null) {
            row.setSnowfallCm(new BigDecimal(String.valueOf(payload.get("snowfallCm"))));
        }
        row.setSource("ADMIN_MANUAL");
        row.setUpdatedAt(Instant.now());
        weatherDailyMapper.updateById(row);
        KbCityProfile city = row.getCityId() != null ? cityProfileMapper.selectById(row.getCityId()) : null;
        if (city != null && city.getCityName() != null) {
            realtimeCache.remove(city.getCityName());
        }
        deriveWeatherTagsAndAdvisories();

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("id", String.valueOf(row.getId()));
        res.put("cityName", city != null ? city.getCityName() : "");
        res.put("forecastDate", row.getForecastDate() != null ? row.getForecastDate().toString() : null);
        res.put("weatherText", row.getWeatherText());
        res.put("tempMin", row.getTempMin());
        res.put("tempMax", row.getTempMax());
        res.put("precipitationMm", row.getPrecipMm());
        res.put("snowfallCm", row.getSnowfallCm());
        res.put("source", row.getSource());
        return res;
    }

    private String mapWmoWeatherText(int code) {
        if (code == 0) return "晴";
        if (code <= 3) return "多云";
        if (code == 45 || code == 48) return "雾";
        if (code >= 51 && code <= 67) return "降雨";
        if (code >= 71 && code <= 77) return "降雪";
        if (code >= 80 && code <= 82) return "阵雨";
        if (code >= 85 && code <= 86) return "阵雪";
        if (code >= 95) return "雷暴";
        return "阴";
    }
}
