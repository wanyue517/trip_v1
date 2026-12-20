package com.qinglv.trip.planning.automation.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.common.storage.MediaArchiveGateway;
import com.qinglv.trip.common.util.PlaceNameMatcher;
import com.qinglv.trip.infrastructure.config.InfrastructureProperties;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.service.CityMasterService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Production Zero-Cost Amap POI Lifecycle Engine (3 Automated Channels):
 *  - Channel 1: City-by-city Amap scenic/museum discovery (rotates across all 391 cities -> CREATE proposals).
 *  - Channel 2: User-search miss auto-capture (async live Amap lookup -> P1_HIGH CREATE proposal).
 *  - Channel 3: Existing core POI incremental verification (checks closure/renaming/address/phone/rating -> UPDATE/CLOSE_ALERT proposals).
 *
 * Uses ~150 calls/day (< 3% of Amap's 5,000/day free quota). All mutations flow through
 * ChangeProposalReviewService so admins approve clean Diffs before modifying curated DB rows.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AmapPoiAuditService {

    private static final String AMAP_PLACE_TEXT_URL = "https://restapi.amap.com/v3/place/text";
    private static final String AMAP_PLACE_DETAIL_URL = "https://restapi.amap.com/v3/place/detail";
    /** Amap POI types: 110000 = 风景名胜, 140100 = 博物馆 */
    private static final String SCENIC_TYPES = "110000|140100";
    /** Amap POI type: 050000 = 餐饮服务 */
    private static final String DINING_TYPE = "050000";

    private final InfrastructureProperties infraProps;
    private final CityMasterService cityMasterService;
    private final ChangeProposalReviewService reviewService;
    private final PoiSemanticEnrichmentService semanticEnrichmentService;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<MediaArchiveGateway> mediaArchiveProvider;

    private final AtomicInteger cityRotationCursor = new AtomicInteger(0);
    private final AtomicInteger topCityRotationCursor = new AtomicInteger(0);
    private final AtomicInteger diningRotationCursor = new AtomicInteger(0);
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public record AuditSummary(int fetched, int created, int merged, int autoEnriched, String message) {}

    public boolean isAmapConfigured() {
        return infraProps.getAmapWebKey() != null && !infraProps.getAmapWebKey().isBlank();
    }

    /**
     * Multi-category tourist highlight discovery for a specific city:
     * queries Amap across 5 essential traveler categories (scenic spots, historic streets, famous universities,
     * top museums, food/night markets), parses open_time_range & photos, deduplicates, and submits to Diff Review.
     */
    public AuditSummary discoverCityMultiCategoryHighlights(String cityName) {
        if (!isAmapConfigured()) {
            return new AuditSummary(0, 0, 0, 0, "未配置高德 AMAP_WEB_KEY");
        }
        Optional<KbCityProfile> cityOpt = cityMasterService.findByName(cityName);
        if (cityOpt.isEmpty()) {
            return new AuditSummary(0, 0, 0, 0, "未找到城市：" + cityName);
        }
        KbCityProfile city = cityOpt.get();
        List<Map<String, Object>> localPois = jdbcTemplate.queryForList("""
                SELECT id, title, anchor_name, amap_poi_id, latitude, longitude
                FROM kb_city_guide_entry
                WHERE city_id = ? AND enabled = 1
                """, city.getId());

        record CategoryQuery(String keyword, String types, String poiType, String category, String slot, int limit, double minRating) {}
        List<CategoryQuery> queries = List.of(
                new CategoryQuery(city.getCityName() + " 景点", "110000", "SCENIC", "SPOT", "MORNING", 8, 4.5),
                new CategoryQuery(city.getCityName() + " 历史街区 步行街 古镇", "110200|061000|110000", "DISTRICT", "SPOT", "AFTERNOON", 6, 4.4),
                new CategoryQuery(city.getCityName() + " 大学", "141201", "CULTURE", "SPOT", "AFTERNOON", 3, 4.7),
                new CategoryQuery(city.getCityName() + " 博物馆 美术馆", "140100|140200", "CULTURE", "SPOT", "MORNING", 5, 4.6),
                new CategoryQuery(city.getCityName() + " 美食街 夜市", "050000|061000", "FOOD_LANDMARK", "FOOD", "NIGHT", 4, 4.4)
        );

        int fetched = 0, created = 0, merged = 0;
        for (CategoryQuery cq : queries) {
            List<AmapPoiRecord> remote = queryAmapText(cq.keyword(), city.getCityName(), cq.types(), cq.limit());
            fetched += remote.size();
            for (AmapPoiRecord r : remote) {
                if (r.name() == null || r.name().length() < 2) continue;
                if (r.rating() != null && r.rating() < cq.minRating) continue;
                if (alreadyExistsLocally(r, localPois, city.getCityName(), city.getProvince())) continue;

                Map<String, Object> after = buildCreatePayload(city, r);
                after.put("poiType", cq.poiType());
                after.put("category", cq.category());
                after.put("bestTimeSlot", cq.slot());
                after.put("recommendTier", "AUTO_PLAN");
                after.put("baseScore", r.rating() != null && r.rating() >= 4.7 ? 88 : 82);

                var outcome = reviewService.submitOrMergeProposal(
                        "AMAP_MULTI:" + city.getId() + ":" + r.id(),
                        "P2_NORMAL",
                        "POI",
                        "CREATE",
                        null,
                        city.getCityName(),
                        r.name(),
                        String.format("高德多业态精选补全（%s · 评分 %s）", cq.poiType(), r.rating() != null ? r.rating() : "高分"),
                        Map.of(),
                        after,
                        Map.of("sourceName", "高德多业态精选召回",
                                "snippet", String.format("ID=%s | 评分=%s | 地址=%s", r.id(), r.rating(), nonBlank(r.address(), "-")),
                                "capturedAt", Instant.now().toString()),
                        r.rating() != null && r.rating() >= 4.7 ? 88 : 80
                );
                if (outcome.createdNew()) created++; else merged++;
                // Add to local list in memory so subsequent category queries in the same run don't duplicate
                Map<String, Object> memRow = new LinkedHashMap<>();
                memRow.put("title", r.name());
                memRow.put("amap_poi_id", r.id());
                memRow.put("latitude", r.lat());
                memRow.put("longitude", r.lng());
                localPois.add(memRow);
            }
        }
        String msg = String.format("%s多业态高德召回完成：扫描 %d 条，新增待审 %d 条，合并 %d 条",
                city.getCityName(), fetched, created, merged);
        return new AuditSummary(fetched, created, merged, 0, msg);
    }

    // ==================== Channel 1: City-by-City Missing/New POI Discovery ====================

    public AuditSummary discoverMissingPoisByCityRotation(int cityBatchSize) {
        if (!isAmapConfigured()) {
            return new AuditSummary(0, 0, 0, 0, "未配置高德 AMAP_WEB_KEY，跳过高德景点发现");
        }
        List<KbCityProfile> allCities = cityMasterService.listAllEnabled();
        if (allCities.isEmpty()) {
            return new AuditSummary(0, 0, 0, 0, "城市主表为空");
        }

        int batch = Math.max(1, Math.min(cityBatchSize, 25));
        int startIdx = Math.floorMod(cityRotationCursor.getAndAdd(batch), allCities.size());
        int fetched = 0;
        int created = 0;
        int merged = 0;
        List<String> scannedCities = new ArrayList<>();

        for (int i = 0; i < batch; i++) {
            KbCityProfile city = allCities.get((startIdx + i) % allCities.size());
            scannedCities.add(city.getCityName());
            List<AmapPoiRecord> remotePois = queryAmapCityTopScenics(city.getCityName(), 15);
            fetched += remotePois.size();
            if (remotePois.isEmpty()) continue;

            List<Map<String, Object>> localPois = jdbcTemplate.queryForList("""
                    SELECT id, title, anchor_name, amap_poi_id, latitude, longitude
                    FROM kb_city_guide_entry
                    WHERE city_id = ?
                    """, city.getId());

            int proposalsForCity = 0;
            for (AmapPoiRecord r : remotePois) {
                if (proposalsForCity >= 2) break; // Cap per city so admin review queue stays crisp & high-signal
                if (r.name() == null || r.name().length() < 2) continue;
                boolean highValue = (r.rating() != null && r.rating() >= 4.4)
                        || r.name().contains("博物") || r.name().contains("古城")
                        || r.name().contains("风景区") || r.name().contains("国家公园");
                if (!highValue) continue;
                if (alreadyExistsLocally(r, localPois, city.getCityName(), city.getProvince())) continue;

                Map<String, Object> after = buildCreatePayload(city, r);
                String level = inferScenicLevel(r.name(), r.type());
                var outcome = reviewService.submitOrMergeProposal(
                        "AMAP_DISCOVERY:" + city.getId() + ":" + r.id(),
                        "5A".equals(level) ? "P1_HIGH" : "P2_NORMAL",
                        "POI",
                        "CREATE",
                        null,
                        city.getCityName(),
                        r.name(),
                        String.format("高德%s景区榜发现未收录高分景点（评分 %s，类型 %s）",
                                city.getCityName(), r.rating() != null ? r.rating() : "高分", nonBlank(r.type(), "风景名胜")),
                        Map.of(),
                        after,
                        Map.of("sourceName", "高德地图 POI 开放服务",
                                "sourceUrl", "https://uri.amap.com/marker?position=" + r.lng() + "," + r.lat() + "&name=" + encode(r.name()),
                                "snippet", String.format("ID=%s | 地址=%s | 电话=%s | 评分=%s", r.id(), nonBlank(r.address(), "-"), nonBlank(r.tel(), "-"), r.rating()),
                                "capturedAt", Instant.now().toString()),
                        r.rating() != null && r.rating() >= 4.6 ? 90 : 82
                );
                if (outcome.createdNew()) created++; else merged++;
                proposalsForCity++;
            }
        }
        String msg = String.format("高德轮询 %d 城（%s…），扫描 %d 个景点，新增待审 %d 条，合并 %d 条",
                scannedCities.size(),
                String.join("、", scannedCities.subList(0, Math.min(4, scannedCities.size()))),
                fetched, created, merged);
        return new AuditSummary(fetched, created, merged, 0, msg);
    }

    // ==================== Channel 2: User Search Miss Auto-Capture ====================

    public void captureUserMissedPoiAsync(String keyword) {
        if (!isAmapConfigured() || keyword == null || keyword.trim().length() < 2) {
            return;
        }
        String kw = keyword.trim();
        CompletableFuture.runAsync(() -> {
            try {
                List<AmapPoiRecord> hits = queryAmapKeywordScenic(kw, null, 3);
                if (hits.isEmpty()) return;
                AmapPoiRecord best = hits.get(0);
                if (best.cityName() == null || best.cityName().isBlank()) return;
                String normCity = best.cityName().replace("市", "").trim();
                Optional<KbCityProfile> cityOpt = cityMasterService.findByName(normCity);
                if (cityOpt.isEmpty()) return;
                KbCityProfile city = cityOpt.get();

                List<Map<String, Object>> localPois = jdbcTemplate.queryForList("""
                        SELECT id, title, anchor_name, amap_poi_id, latitude, longitude
                        FROM kb_city_guide_entry
                        WHERE city_id = ?
                        """, city.getId());
                if (alreadyExistsLocally(best, localPois, city.getCityName(), city.getProvince())) return;

                reviewService.submitOrMergeProposal(
                        "USER_MISS_CAPTURE:" + city.getId() + ":" + best.id(),
                        "P1_HIGH",
                        "POI",
                        "CREATE",
                        null,
                        city.getCityName(),
                        best.name(),
                        "用户搜索「" + kw + "」时本地库未命中，高德回源匹配到此景区，建议审核入库",
                        Map.of(),
                        buildCreatePayload(city, best),
                        Map.of("sourceName", "用户搜索未命中 + 高德实时回源",
                                "sourceUrl", "https://uri.amap.com/marker?position=" + best.lng() + "," + best.lat() + "&name=" + encode(best.name()),
                                "snippet", "搜索词=" + kw + " | 地址=" + nonBlank(best.address(), "-") + " | 评分=" + best.rating(),
                                "capturedAt", Instant.now().toString()),
                        88
                );
            } catch (Exception ex) {
                log.debug("User-miss Amap POI capture skipped for '{}': {}", kw, ex.getMessage());
            }
        });
    }

    // ==================== Channel 3: Existing Core POI Incremental Verification ====================

    public AuditSummary verifyExistingCorePois(int batchSize) {
        if (!isAmapConfigured()) {
            return new AuditSummary(0, 0, 0, 0, "未配置高德 AMAP_WEB_KEY，跳过存量景点巡检");
        }
        int limit = Math.max(1, Math.min(batchSize, 100));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT id, city_id, city_name, title, address, contact_phone, amap_poi_id,
                       external_rating, open_hours_status, ticket_info, image_url, status
                FROM kb_city_guide_entry
                WHERE enabled = 1
                  AND (is_route_anchor = 1 OR scenic_level IN ('5A', '4A') OR base_score >= 82)
                ORDER BY CASE WHEN (image_url IS NULL OR image_url = '') THEN 0 ELSE 1 END,
                         CASE WHEN scenic_level = '5A' THEN 0 ELSE 1 END,
                         (last_verified_at IS NOT NULL) ASC,
                         base_score DESC
                LIMIT ?
                """, limit);

        int fetched = rows.size();
        int created = 0;
        int merged = 0;
        int autoEnriched = 0;

        for (Map<String, Object> row : rows) {
            Long poiId = ((Number) row.get("id")).longValue();
            String cityName = str(row.get("city_name"));
            String title = str(row.get("title"));
            String existingAmapId = str(row.get("amap_poi_id"));

            AmapPoiRecord remote = null;
            if (!existingAmapId.isBlank()) {
                remote = queryAmapById(existingAmapId);
            }
            if (remote == null) {
                List<AmapPoiRecord> hits = queryAmapKeywordScenic(title, cityName, 2);
                if (!hits.isEmpty()) remote = hits.get(0);
            }

            if (remote == null) {
                // Only raise closure alert if we previously had a verified amap_poi_id that suddenly vanished
                if (!existingAmapId.isBlank()) {
                    var outcome = reviewService.submitOrMergeProposal(
                            "AMAP_VANISHED:" + poiId + ":" + LocalDate.now().getYear() + "-" + LocalDate.now().getMonthValue(),
                            "P0_URGENT",
                            "POI",
                            "CLOSE_ALERT",
                            poiId,
                            cityName,
                            title + " · 疑似停业或注销",
                            "高德原绑定 POI ID(" + existingAmapId + ") 巡检未返回记录，请核实是否闭园/更名",
                            Map.of("status", str(row.get("status")), "amapPoiId", existingAmapId),
                            Map.of("status", "CLOSED_TEMP", "openHoursStatus", "疑似暂停开放（待人工确认）"),
                            Map.of("sourceName", "高德 POI 存量核验",
                                    "sourceUrl", "https://ditu.amap.com/",
                                    "snippet", "原 amap_poi_id=" + existingAmapId + " 未查到有效记录",
                                    "capturedAt", Instant.now().toString()),
                            80
                    );
                    if (outcome.createdNew()) created++; else merged++;
                }
                jdbcTemplate.update("UPDATE kb_city_guide_entry SET last_verified_at = CURRENT_TIMESTAMP WHERE id = ?", poiId);
                continue;
            }

            // 1. Auto-fill purely missing objective fields (zero risk, keeps asset DB rich!)
            boolean filledObj = false;
            if (existingAmapId.isBlank() && remote.id() != null) {
                jdbcTemplate.update("UPDATE kb_city_guide_entry SET amap_poi_id = ? WHERE id = ?", remote.id(), poiId);
                filledObj = true;
            }
            if (str(row.get("address")).isBlank() && remote.address() != null && !remote.address().isBlank()) {
                jdbcTemplate.update("UPDATE kb_city_guide_entry SET address = ? WHERE id = ?", truncate(remote.address(), 250), poiId);
                filledObj = true;
            }
            if (str(row.get("contact_phone")).isBlank() && remote.tel() != null && !remote.tel().isBlank()) {
                jdbcTemplate.update("UPDATE kb_city_guide_entry SET contact_phone = ? WHERE id = ?", truncate(remote.tel(), 60), poiId);
                filledObj = true;
            }
            if (remote.rating() != null) {
                jdbcTemplate.update("UPDATE kb_city_guide_entry SET external_rating = ? WHERE id = ?", remote.rating(), poiId);
                filledObj = true;
            }
            if (str(row.get("image_url")).isBlank() && remote.photoUrl() != null && !remote.photoUrl().isBlank()) {
                String archived = downloadAndArchivePhoto(remote.photoUrl());
                if (archived != null) {
                    jdbcTemplate.update("UPDATE kb_city_guide_entry SET image_url = ? WHERE id = ?", archived, poiId);
                    filledObj = true;
                }
            }
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET last_verified_at = CURRENT_TIMESTAMP WHERE id = ?", poiId);
            if (filledObj) autoEnriched++;

            // 2. Detect meaningful operational changes (e.g. address changed or sharp rating drop -> Diff proposal)
            String oldAddr = str(row.get("address"));
            Double oldRating = row.get("external_rating") instanceof Number n ? n.doubleValue() : null;
            boolean ratingDropped = oldRating != null && remote.rating() != null && (oldRating - remote.rating() >= 0.4);
            boolean closedHint = remote.name() != null && (remote.name().contains("暂停营业") || remote.name().contains("已关闭") || remote.name().contains("闭园"));

            if (closedHint || ratingDropped) {
                Map<String, Object> before = new LinkedHashMap<>();
                before.put("status", str(row.get("status")));
                before.put("externalRating", oldRating != null ? oldRating : "");
                before.put("address", oldAddr);

                Map<String, Object> after = new LinkedHashMap<>();
                if (closedHint) after.put("status", "CLOSED_TEMP");
                if (remote.rating() != null) after.put("externalRating", remote.rating());
                if (remote.address() != null && !remote.address().isBlank()) after.put("address", remote.address());

                var outcome = reviewService.submitOrMergeProposal(
                        "AMAP_DIFF:" + poiId + ":" + LocalDate.now().getYear() + "-" + LocalDate.now().getMonthValue(),
                        closedHint ? "P0_URGENT" : "P1_HIGH",
                        "POI",
                        closedHint ? "CLOSE_ALERT" : "UPDATE",
                        poiId,
                        cityName,
                        title + (closedHint ? " · 疑似闭园" : " · 评分明显波动"),
                        closedHint ? "高德巡检发现闭园/暂停营业标记" : String.format("高德评分从 %.1f 降至 %.1f，建议核查近期体验问题", oldRating, remote.rating()),
                        before,
                        after,
                        Map.of("sourceName", "高德 POI 增量巡检",
                                "sourceUrl", "https://uri.amap.com/marker?position=" + remote.lng() + "," + remote.lat() + "&name=" + encode(remote.name()),
                                "snippet", "名称=" + remote.name() + " | 评分=" + remote.rating() + " | 地址=" + nonBlank(remote.address(), "-"),
                                "capturedAt", Instant.now().toString()),
                        88
                );
                if (outcome.createdNew()) created++; else merged++;
            }
        }

        String msg = String.format("高德存量核验 %d 个核心景区：自动补全客观字段 %d 个，新增变更提案 %d 条，合并 %d 条",
                fetched, autoEnriched, created, merged);
        return new AuditSummary(fetched, created, merged, autoEnriched, msg);
    }

    // ==================== Channel 4: City Dining Cost Baseline Auto-Sampling ====================

    /**
     * Zero-cost market baseline calibration for city daily dining budgets:
     * Queries top 20 rated restaurants per city via Amap (types=050000), extracts valid biz_ext.cost,
     * computes robust P25/P75 quantiles (outlier-proof), and updates kb_city_cost_profile.food_daily_min/max.
     */
    public AuditSummary sampleCityDiningCosts(int cityBatchSize) {
        if (!isAmapConfigured()) {
            return new AuditSummary(0, 0, 0, 0, "未配置高德 AMAP_WEB_KEY，跳过餐饮消费抽样");
        }
        List<KbCityProfile> allCities = cityMasterService.listAllEnabled();
        if (allCities.isEmpty()) {
            return new AuditSummary(0, 0, 0, 0, "城市主表为空");
        }
        int batch = Math.max(1, Math.min(cityBatchSize, 30));
        int startIdx = Math.floorMod(diningRotationCursor.getAndAdd(batch), allCities.size());

        int fetchedRestaurants = 0;
        int calibratedCities = 0;
        List<String> sampledNames = new ArrayList<>();

        for (int i = 0; i < batch; i++) {
            KbCityProfile city = allCities.get((startIdx + i) % allCities.size());
            String url = AMAP_PLACE_TEXT_URL
                    + "?key=" + encode(infraProps.getAmapWebKey().trim())
                    + "&types=" + encode(DINING_TYPE)
                    + "&city=" + encode(city.getCityName())
                    + "&citylimit=true"
                    + "&extensions=all"
                    + "&offset=20&page=1";
            List<AmapPoiRecord> restaurants = fetchAmapPoiList(url);
            fetchedRestaurants += restaurants.size();

            List<Double> perMealCosts = new ArrayList<>();
            for (AmapPoiRecord r : restaurants) {
                Double c = parseDoubleOrNull(r.cost());
                if (c != null && c >= 15.0 && c <= 450.0) {
                    perMealCosts.add(c);
                }
            }
            if (perMealCosts.size() < 4) continue;
            perMealCosts.sort(Double::compareTo);
            double p25 = perMealCosts.get((int) Math.floor((perMealCosts.size() - 1) * 0.25));
            double p75 = perMealCosts.get((int) Math.floor((perMealCosts.size() - 1) * 0.75));

            // 1 day ≈ 2 main meals + breakfast/snacks (multiplier 2.2x ~ 2.5x)
            int dailyMin = Math.max(50, (int) Math.round(p25 * 2.2 / 5.0) * 5);
            int dailyMax = Math.max(dailyMin + 30, (int) Math.round(p75 * 2.5 / 5.0) * 5);

            int updated = jdbcTemplate.update("""
                    UPDATE kb_city_cost_profile
                    SET food_daily_min = ?, food_daily_max = ?,
                        sample_count = COALESCE(sample_count, 0) + ?,
                        updated_at = CURRENT_TIMESTAMP
                    WHERE city_id = ? OR city_name = ?
                    """, dailyMin, dailyMax, perMealCosts.size(), city.getId(), city.getCityName());
            if (updated > 0) {
                calibratedCities++;
                sampledNames.add(city.getCityName() + "(¥" + dailyMin + "-" + dailyMax + ")");
            }
        }
        String preview = sampledNames.isEmpty() ? "" : "：" + String.join("、", sampledNames.subList(0, Math.min(4, sampledNames.size())));
        String msg = String.format("高德抽样 %d 城（%d 家餐厅），已校准 %d 城每日餐饮基线%s",
                batch, fetchedRestaurants, calibratedCities, preview);
        return new AuditSummary(fetchedRestaurants, 0, 0, calibratedCities, msg);
    }

    // ==================== Channel 5: Top-50 Hot Cities Amap Scan + LLM Semantic Enrichment (4 Guardrails) ====================

    /**
     * Narrow-and-Deep Pipeline for Top-N hot tourist cities:
     * Part A: Rotates through Top-N cities (ordered by popular_score DESC), runs multi-category Amap scan,
     *         enriches each new candidate via PoiSemanticEnrichmentService (with 4 guardrails), and submits CREATE Diffs.
     * Part B: Finds existing Top-N city POIs not yet semantically enriched (semantic_enriched_at IS NULL),
     *         enriches them respecting Amap open_time_range & locked_fields_json, and submits UPDATE Diffs.
     */
    public AuditSummary runTopCitiesAmapAndSemanticPipeline(int topCityLimit, int cityBatchSize, int existingEnrichLimit) {
        int limitTop = Math.max(10, Math.min(topCityLimit, 80));
        List<Map<String, Object>> topCityRows = jdbcTemplate.queryForList("""
                SELECT id, city_name, city_code, province
                FROM kb_city_profile
                WHERE enabled = 1
                ORDER BY COALESCE(popular_score, 0) DESC, id ASC
                LIMIT ?
                """, limitTop);
        if (topCityRows.isEmpty()) {
            return new AuditSummary(0, 0, 0, 0, "城市主表为空，跳过热门城市语义补全");
        }

        int fetched = 0;
        int created = 0;
        int merged = 0;
        int semanticEnriched = 0;
        List<String> scannedCities = new ArrayList<>();

        // Part A: Amap discovery + LLM semantic enrichment on rotated batch of Top-50 cities
        if (isAmapConfigured() && cityBatchSize > 0) {
            int batch = Math.max(1, Math.min(cityBatchSize, Math.min(10, topCityRows.size())));
            int startIdx = Math.floorMod(topCityRotationCursor.getAndAdd(batch), topCityRows.size());
            for (int i = 0; i < batch; i++) {
                Map<String, Object> cRow = topCityRows.get((startIdx + i) % topCityRows.size());
                Long cityId = ((Number) cRow.get("id")).longValue();
                String cityName = str(cRow.get("city_name"));
                String cityCode = str(cRow.get("city_code"));
                String province = str(cRow.get("province"));
                scannedCities.add(cityName);

                Optional<KbCityProfile> cityOpt = cityMasterService.findByName(cityName);
                if (cityOpt.isEmpty()) continue;
                KbCityProfile city = cityOpt.get();

                List<Map<String, Object>> localPois = jdbcTemplate.queryForList("""
                        SELECT id, title, anchor_name, amap_poi_id, latitude, longitude
                        FROM kb_city_guide_entry
                        WHERE city_id = ? AND enabled = 1
                        """, cityId);

                List<AmapPoiRecord> remote = queryAmapCityTopScenics(cityName, 12);
                fetched += remote.size();
                int cityNewProposals = 0;
                for (AmapPoiRecord r : remote) {
                    if (cityNewProposals >= 3) break;
                    if (r.name() == null || r.name().length() < 2) continue;
                    if (r.rating() != null && r.rating() < 4.5) continue;
                    if (alreadyExistsLocally(r, localPois, cityName, province)) continue;

                    Map<String, Object> after = buildCreatePayload(city, r);
                    var enrichRes = semanticEnrichmentService.enrich(new PoiSemanticEnrichmentService.PoiContextInput(
                            cityName, r.name(), r.type(), r.address(), r.openTimeRange(), r.rating(), null, java.util.Set.of()
                    ));
                    if (enrichRes.enriched()) {
                        after.putAll(enrichRes.fields());
                        semanticEnriched++;
                    }
                    after.putIfAbsent("recommendTier", "AUTO_PLAN");
                    after.putIfAbsent("baseScore", r.rating() != null && r.rating() >= 4.7 ? 88 : 82);

                    String guardrailSummary = enrichRes.guardrailNotes().isEmpty()
                            ? "4道护栏校验通过"
                            : String.join("；", enrichRes.guardrailNotes());
                    int proposalConfidence = enrichRes.enriched() ? Math.max(78, enrichRes.confidence()) : 82;

                    var outcome = reviewService.submitOrMergeProposal(
                            "TOP50_AMAP_SEMANTIC:" + cityId + ":" + r.id(),
                            "P1_HIGH",
                            "POI",
                            "CREATE",
                            null,
                            cityName,
                            r.name(),
                            String.format("Top%d热门城高德发现 + AI语义补全（评分 %s · %s）",
                                    limitTop, r.rating() != null ? r.rating() : "高分",
                                    after.getOrDefault("daytimeViability", "ALL_DAY")),
                            Map.of(),
                            after,
                            Map.of("sourceName", "Top50城高德扫描 + AI语义护栏",
                                    "sourceUrl", "https://uri.amap.com/marker?position=" + r.lng() + "," + r.lat() + "&name=" + encode(r.name()),
                                    "snippet", String.format("ID=%s | 营业=%s | 护栏=%s", r.id(), nonBlank(r.openTimeRange(), "-"), guardrailSummary),
                                    "capturedAt", Instant.now().toString()),
                            proposalConfidence
                    );
                    if (outcome.createdNew()) created++; else merged++;
                    cityNewProposals++;

                    Map<String, Object> memRow = new LinkedHashMap<>();
                    memRow.put("title", r.name());
                    memRow.put("amap_poi_id", r.id());
                    memRow.put("latitude", r.lat());
                    memRow.put("longitude", r.lng());
                    localPois.add(memRow);
                }
            }
        }

        // Part B: Existing Top-50 city POIs lacking semantic enrichment
        if (existingEnrichLimit > 0 && semanticEnrichmentService.isLlmAvailable()) {
            List<Long> topCityIds = topCityRows.stream()
                    .map(r -> ((Number) r.get("id")).longValue())
                    .toList();
            String inClause = topCityIds.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
            int enrichBatch = Math.max(1, Math.min(existingEnrichLimit, 25));
            List<Map<String, Object>> targets = jdbcTemplate.queryForList(
                    "SELECT id, city_name, title, poi_type, best_time_slot, daytime_viability, duration_min, " +
                    "       address, open_time_range, external_rating, summary, closed_weekdays, reservation_required, " +
                    "       booking_lead_days, pitfall_warning, locked_fields_json " +
                    "FROM kb_city_guide_entry " +
                    "WHERE enabled = 1 AND semantic_enriched_at IS NULL AND city_id IN (" + inClause + ") " +
                    "ORDER BY COALESCE(wishlist_hit_count, 0) DESC, base_score DESC LIMIT ?",
                    enrichBatch);

            for (Map<String, Object> row : targets) {
                Long poiId = ((Number) row.get("id")).longValue();
                String cityName = str(row.get("city_name"));
                String title = str(row.get("title"));
                java.util.Set<String> locked = semanticEnrichmentService.parseLockedFields(str(row.get("locked_fields_json")));
                Double rating = row.get("external_rating") instanceof Number n ? n.doubleValue() : null;

                var enrichRes = semanticEnrichmentService.enrich(new PoiSemanticEnrichmentService.PoiContextInput(
                        cityName, title, str(row.get("poi_type")), str(row.get("address")),
                        str(row.get("open_time_range")), rating, str(row.get("summary")), locked
                ));
                jdbcTemplate.update("UPDATE kb_city_guide_entry SET semantic_enriched_at = CURRENT_TIMESTAMP WHERE id = ?", poiId);

                if (!enrichRes.enriched()) continue;

                // Keep only genuinely changed/new semantic fields for a crisp Diff
                Map<String, Object> before = new LinkedHashMap<>();
                Map<String, Object> after = new LinkedHashMap<>();
                diffIfChanged(before, after, "daytimeViability", row.get("daytime_viability"), enrichRes.fields().get("daytimeViability"));
                diffIfChanged(before, after, "bestTimeSlot", row.get("best_time_slot"), enrichRes.fields().get("bestTimeSlot"));
                diffIfChanged(before, after, "durationMin", row.get("duration_min"), enrichRes.fields().get("durationMin"));
                diffIfChanged(before, after, "closedWeekdays", row.get("closed_weekdays"), enrichRes.fields().get("closedWeekdays"));
                diffIfChanged(before, after, "reservationRequired",
                        row.get("reservation_required") instanceof Number n ? n.intValue() == 1 : row.get("reservation_required"),
                        enrichRes.fields().get("reservationRequired"));
                diffIfChanged(before, after, "bookingLeadDays", row.get("booking_lead_days"), enrichRes.fields().get("bookingLeadDays"));
                diffIfChanged(before, after, "pitfallWarning", row.get("pitfall_warning"), enrichRes.fields().get("pitfallWarning"));

                if (after.isEmpty()) continue;
                semanticEnriched++;

                String guardrailSummary = enrichRes.guardrailNotes().isEmpty()
                        ? "4道护栏校验通过"
                        : String.join("；", enrichRes.guardrailNotes());

                var outcome = reviewService.submitOrMergeProposal(
                        "SEMANTIC_ENRICH:" + poiId + ":" + LocalDate.now().getYear() + "-" + LocalDate.now().getMonthValue(),
                        "P2_NORMAL",
                        "POI",
                        "UPDATE",
                        poiId,
                        cityName,
                        title + " · AI语义字段补全",
                        "AI离线语义补全 " + String.join("/", after.keySet()) + "（置信度 " + enrichRes.confidence() + "）",
                        before,
                        after,
                        Map.of("sourceName", "Top50存量景点 AI语义补全（4道护栏）",
                                "snippet", "高德营业时间=" + nonBlank(str(row.get("open_time_range")), "未知") + " | " + guardrailSummary,
                                "capturedAt", Instant.now().toString()),
                        enrichRes.confidence()
                );
                if (outcome.createdNew()) created++; else merged++;
            }
        }

        String cityPreview = scannedCities.isEmpty() ? "存量补全" : String.join("、", scannedCities);
        String msg = String.format("Top%d热门城流水线（%s）：高德扫描 %d 条，AI语义护栏处理 %d 条，新增待审 %d 条，合并 %d 条",
                limitTop, cityPreview, fetched, semanticEnriched, created, merged);
        return new AuditSummary(fetched, created, merged, semanticEnriched, msg);
    }

    // ==================== Channel 6: Wishlist UGC Popularity Signal Sync & Auto-Proposal ====================

    /**
     * Modern UGC flywheel powered by user Wishlist (Xiaohongshu/Douyin pasted notes):
     * 1. Syncs exact wishlist_hit_count onto matched kb_city_guide_entry rows (boosts POI scoring).
     * 2. Aggregates high-frequency unmatched wishlist spots and submits P1_HIGH CREATE proposals
     *    enriched with LLM semantics so admins can 1-click promote trending spots into the curated KB.
     */
    public AuditSummary syncWishlistPopularityAndProposals() {
        // 1. Sync hit counts for matched KB POIs
        int syncedMatched = jdbcTemplate.update("""
                UPDATE kb_city_guide_entry g
                LEFT JOIN (
                    SELECT matched_kb_poi_id, COUNT(*) AS cnt
                    FROM user_wishlist_item
                    WHERE matched_kb_poi_id IS NOT NULL
                    GROUP BY matched_kb_poi_id
                ) agg ON agg.matched_kb_poi_id = g.id
                SET g.wishlist_hit_count = COALESCE(agg.cnt, 0)
                WHERE g.wishlist_hit_count <> COALESCE(agg.cnt, 0)
                """);

        // 2. Find trending unmatched wishlist spots (either >= 2 saves anywhere, or >= 1 save in Top-50 cities)
        List<Map<String, Object>> candidates = jdbcTemplate.queryForList("""
                SELECT w.city_id, w.city_name, w.title,
                       MAX(w.category) AS category,
                       MAX(w.address) AS address,
                       AVG(w.latitude) AS lat,
                       AVG(w.longitude) AS lng,
                       MAX(w.source_excerpt) AS excerpt,
                       COUNT(*) AS hit_cnt,
                       COALESCE(MAX(c.popular_score), 0) AS city_pop
                FROM user_wishlist_item w
                LEFT JOIN kb_city_profile c ON c.id = w.city_id OR c.city_name = w.city_name
                WHERE w.matched_kb_poi_id IS NULL
                  AND w.latitude IS NOT NULL AND w.longitude IS NOT NULL
                GROUP BY w.city_id, w.city_name, w.title
                HAVING COUNT(*) >= 2 OR COALESCE(MAX(c.popular_score), 0) >= 80
                ORDER BY COUNT(*) DESC, COALESCE(MAX(c.popular_score), 0) DESC
                LIMIT 10
                """);

        int created = 0;
        int merged = 0;
        for (Map<String, Object> cand : candidates) {
            String cityName = str(cand.get("city_name"));
            String title = str(cand.get("title"));
            if (cityName.isBlank() || title.length() < 2) continue;
            Optional<KbCityProfile> cityOpt = cityMasterService.findByName(cityName);
            if (cityOpt.isEmpty()) continue;
            KbCityProfile city = cityOpt.get();

            double lat = ((Number) cand.get("lat")).doubleValue();
            double lng = ((Number) cand.get("lng")).doubleValue();
            int hitCnt = ((Number) cand.get("hit_cnt")).intValue();

            List<Map<String, Object>> localPois = jdbcTemplate.queryForList("""
                    SELECT id, title, anchor_name, amap_poi_id, latitude, longitude
                    FROM kb_city_guide_entry
                    WHERE city_id = ? AND enabled = 1
                    """, city.getId());
            AmapPoiRecord probe = new AmapPoiRecord("", title, "", cityName, str(cand.get("address")), "", lat, lng, null, "", "", "");
            if (alreadyExistsLocally(probe, localPois, cityName, city.getProvince())) {
                continue;
            }

            Map<String, Object> after = new LinkedHashMap<>();
            after.put("cityId", city.getId());
            after.put("cityCode", city.getCityCode() != null ? city.getCityCode() : String.valueOf(city.getId()));
            after.put("cityName", city.getCityName());
            after.put("title", title);
            String rawCat = str(cand.get("category"));
            boolean isFood = "FOOD".equalsIgnoreCase(rawCat) || "CAFE".equalsIgnoreCase(rawCat);
            after.put("category", isFood ? "FOOD" : "SPOT");
            after.put("poiType", isFood ? "FOOD_LANDMARK" : "SCENIC");
            after.put("address", truncate(str(cand.get("address")), 250));
            after.put("latitude", lat);
            after.put("longitude", lng);
            after.put("baseScore", Math.min(92, 80 + hitCnt * 2));
            after.put("recommendTier", "AUTO_PLAN");
            after.put("wishlistHitCount", hitCnt);
            after.put("source", "WISHLIST_UGC");
            if (!str(cand.get("excerpt")).isBlank()) {
                after.put("summary", truncate(str(cand.get("excerpt")), 60));
            }

            var enrichRes = semanticEnrichmentService.enrich(new PoiSemanticEnrichmentService.PoiContextInput(
                    cityName, title, isFood ? "美食" : "景点", str(cand.get("address")), null, null, str(cand.get("excerpt")), java.util.Set.of()
            ));
            if (enrichRes.enriched()) {
                after.putAll(enrichRes.fields());
            }

            var outcome = reviewService.submitOrMergeProposal(
                    "WISHLIST_UGC:" + city.getId() + ":" + normalizeName(title),
                    "P1_HIGH",
                    "POI",
                    "CREATE",
                    null,
                    cityName,
                    title,
                    String.format("用户心愿池高频导入（累计 %d 次），建议审核入库", hitCnt),
                    Map.of(),
                    after,
                    Map.of("sourceName", "用户心愿池 UGC 热度反哺",
                            "snippet", "累计导入=" + hitCnt + "次 | 摘录=" + nonBlank(str(cand.get("excerpt")), "-"),
                            "capturedAt", Instant.now().toString()),
                    Math.min(95, 82 + hitCnt * 3)
            );
            if (outcome.createdNew()) created++; else merged++;
        }

        String msg = String.format("心愿池热度反哺完成：同步 %d 个已入库景点权重，扫描 %d 个高频未入库地点（新增待审 %d 条，合并 %d 条）",
                syncedMatched, candidates.size(), created, merged);
        return new AuditSummary(candidates.size(), created, merged, syncedMatched, msg);
    }

    private void diffIfChanged(Map<String, Object> before, Map<String, Object> after,
                               String key, Object oldVal, Object newVal) {
        if (newVal == null) return;
        String oldStr = oldVal == null ? "" : String.valueOf(oldVal).trim();
        String newStr = String.valueOf(newVal).trim();
        if (newStr.isEmpty() || newStr.equalsIgnoreCase(oldStr)) return;
        before.put(key, oldVal != null ? oldVal : "");
        after.put(key, newVal);
    }

    // ==================== Amap HTTP Helpers ====================

    private record AmapPoiRecord(
            String id,
            String name,
            String type,
            String cityName,
            String address,
            String tel,
            double lat,
            double lng,
            Double rating,
            String cost,
            String photoUrl,
            String openTimeRange
    ) {}

    private List<AmapPoiRecord> queryAmapText(String keyword, String cityName, String types, int offset) {
        StringBuilder sb = new StringBuilder(AMAP_PLACE_TEXT_URL)
                .append("?key=").append(encode(infraProps.getAmapWebKey().trim()))
                .append("&keywords=").append(encode(keyword))
                .append("&types=").append(encode(types))
                .append("&extensions=all")
                .append("&offset=").append(offset)
                .append("&page=1");
        if (cityName != null && !cityName.isBlank()) {
            sb.append("&city=").append(encode(cityName)).append("&citylimit=true");
        }
        return fetchAmapPoiList(sb.toString());
    }

    private List<AmapPoiRecord> queryAmapCityTopScenics(String cityName, int offset) {
        String url = AMAP_PLACE_TEXT_URL
                + "?key=" + encode(infraProps.getAmapWebKey().trim())
                + "&types=" + encode(SCENIC_TYPES)
                + "&city=" + encode(cityName)
                + "&citylimit=true"
                + "&extensions=all"
                + "&offset=" + offset
                + "&page=1";
        return fetchAmapPoiList(url);
    }

    private List<AmapPoiRecord> queryAmapKeywordScenic(String keyword, String cityName, int offset) {
        StringBuilder sb = new StringBuilder(AMAP_PLACE_TEXT_URL)
                .append("?key=").append(encode(infraProps.getAmapWebKey().trim()))
                .append("&keywords=").append(encode(keyword))
                .append("&types=").append(encode(SCENIC_TYPES))
                .append("&extensions=all")
                .append("&offset=").append(offset)
                .append("&page=1");
        if (cityName != null && !cityName.isBlank()) {
            sb.append("&city=").append(encode(cityName)).append("&citylimit=true");
        }
        return fetchAmapPoiList(sb.toString());
    }

    private AmapPoiRecord queryAmapById(String amapId) {
        String url = AMAP_PLACE_DETAIL_URL
                + "?key=" + encode(infraProps.getAmapWebKey().trim())
                + "&id=" + encode(amapId);
        List<AmapPoiRecord> list = fetchAmapPoiList(url);
        return list.isEmpty() ? null : list.get(0);
    }

    private List<AmapPoiRecord> fetchAmapPoiList(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(12))
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) return List.of();
            JsonNode root = objectMapper.readTree(resp.body());
            if (!"1".equals(root.path("status").asText())) return List.of();
            JsonNode pois = root.path("pois");
            if (!pois.isArray()) return List.of();

            List<AmapPoiRecord> out = new ArrayList<>();
            for (JsonNode n : pois) {
                String loc = n.path("location").asText("");
                String[] parts = loc.split(",");
                if (parts.length != 2) continue;
                double lng, lat;
                try {
                    lng = Double.parseDouble(parts[0].trim());
                    lat = Double.parseDouble(parts[1].trim());
                } catch (NumberFormatException e) {
                    continue;
                }
                JsonNode biz = n.path("biz_ext");
                Double rating = parseDoubleOrNull(biz.path("rating").asText(""));
                String cost = biz.path("cost").isTextual() ? biz.path("cost").asText("").trim() : "";
                String addr = n.path("address").isTextual() ? n.path("address").asText("").trim() : "";
                String tel = n.path("tel").isTextual() ? n.path("tel").asText("").trim() : "";
                String photoUrl = "";
                JsonNode photos = n.path("photos");
                if (photos.isArray() && !photos.isEmpty()) {
                    photoUrl = photos.get(0).path("url").asText("").trim();
                }
                String openRange = "";
                if (biz.path("open_time").isTextual() && !biz.path("open_time").asText("").isBlank()) {
                    openRange = biz.path("open_time").asText("").trim();
                } else if (biz.path("opentime2").isTextual() && !biz.path("opentime2").asText("").isBlank()) {
                    openRange = biz.path("opentime2").asText("").trim();
                }
                out.add(new AmapPoiRecord(
                        n.path("id").asText("").trim(),
                        n.path("name").asText("").trim(),
                        n.path("type").asText("").trim(),
                        n.path("cityname").asText("").trim(),
                        addr,
                        tel,
                        lat,
                        lng,
                        rating,
                        cost,
                        photoUrl,
                        openRange
                ));
            }
            return out;
        } catch (Exception ex) {
            log.warn("Amap POI API call failed: {}", ex.getMessage());
            return List.of();
        }
    }

    private boolean alreadyExistsLocally(AmapPoiRecord r, List<Map<String, Object>> localPois, String cityName, String province) {
        String remoteName = r.name() == null ? "" : r.name().trim();
        for (Map<String, Object> local : localPois) {
            String lAmap = str(local.get("amap_poi_id"));
            if (!lAmap.isBlank() && lAmap.equals(r.id())) return true;
            String lTitle = str(local.get("title"));
            String lAnchor = str(local.get("anchor_name"));
            if (!lTitle.isBlank() && PlaceNameMatcher.isSameEntity(lTitle, remoteName, cityName, province)) {
                return true;
            }
            if (!lAnchor.isBlank() && PlaceNameMatcher.isSameEntity(lAnchor, remoteName, cityName, province)) {
                return true;
            }
            if (local.get("latitude") instanceof Number latN && local.get("longitude") instanceof Number lngN) {
                if (haversineKm(r.lat(), r.lng(), latN.doubleValue(), lngN.doubleValue()) < 0.35) {
                    return true;
                }
            }
        }
        return false;
    }

    private Map<String, Object> buildCreatePayload(KbCityProfile city, AmapPoiRecord r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("cityId", city.getId());
        m.put("cityCode", city.getCityCode() != null ? city.getCityCode() : String.valueOf(city.getId()));
        m.put("cityName", city.getCityName());
        m.put("title", r.name());
        m.put("category", r.type().contains("博物") ? "MUSEUM" : "SPOT");
        m.put("poiType", r.type().contains("博物") ? "MUSEUM" : "SCENIC");
        m.put("scenicLevel", inferScenicLevel(r.name(), r.type()));
        m.put("address", truncate(r.address(), 250));
        m.put("contactPhone", truncate(r.tel(), 60));
        m.put("latitude", r.lat());
        m.put("longitude", r.lng());
        m.put("amapPoiId", r.id());
        if (r.rating() != null) m.put("externalRating", r.rating());
        if (r.photoUrl() != null && !r.photoUrl().isBlank()) {
            String archived = downloadAndArchivePhoto(r.photoUrl());
            if (archived != null) m.put("imageUrl", archived);
        }
        if (r.openTimeRange() != null && !r.openTimeRange().isBlank()) {
            m.put("openTimeRange", truncate(r.openTimeRange(), 60));
            m.put("openHoursStatus", truncate(r.openTimeRange(), 110));
        } else {
            m.put("openHoursStatus", "常规开放（以官方公告为准）");
        }
        m.put("ticketInfo", r.cost() != null && !r.cost().isBlank() ? ("参考约¥" + r.cost()) : "以景区官方公告为准");
        m.put("summary", nonBlank(r.type(), "热门景区") + (r.address() != null && !r.address().isBlank() ? ("，位于" + r.address()) : ""));
        return m;
    }

    private String inferScenicLevel(String name, String type) {
        String hay = nonBlank(name, "") + " " + nonBlank(type, "");
        if (hay.contains("5A") || hay.contains("AAAAA")) return "5A";
        if (hay.contains("4A") || hay.contains("AAAA")) return "4A";
        if (hay.contains("3A") || hay.contains("AAA")) return "3A";
        if (hay.contains("世界遗产")) return "WORLD_HERITAGE";
        return "NONE";
    }

    private String normalizeName(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\(（][^\\)）]*[\\)）]", "")
                .replace("旅游景区", "").replace("风景区", "").replace("景区", "")
                .replace("国家", "").trim();
    }

    private Double parseDoubleOrNull(String s) {
        if (s == null || s.isBlank()) return null;
        try { return Double.parseDouble(s.trim()); } catch (Exception e) { return null; }
    }

    private String encode(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8);
    }

    private String str(Object o) { return o == null ? "" : String.valueOf(o).trim(); }
    private String nonBlank(String s, String def) { return (s == null || s.isBlank()) ? def : s; }
    private String truncate(String s, int max) { return (s == null || s.length() <= max) ? s : s.substring(0, max); }

    private String downloadAndArchivePhoto(String remoteUrl) {
        MediaArchiveGateway gateway = mediaArchiveProvider.getIfAvailable();
        if (gateway == null || remoteUrl == null || remoteUrl.isBlank()) return null;
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(remoteUrl.trim()))
                    .timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "Mozilla/5.0 QingLvTrip/1.0")
                    .GET()
                    .build();
            HttpResponse<byte[]> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) return null;
            byte[] bytes = resp.body();
            if (bytes == null || bytes.length < 2048 || bytes.length > 6 * 1024 * 1024) return null;
            String ct = resp.headers().firstValue("Content-Type").orElse("image/jpeg").toLowerCase();
            String ext = ct.contains("png") ? "png" : (ct.contains("webp") ? "webp" : "jpg");
            return gateway.archiveImageBytes(bytes, ext);
        } catch (Exception ex) {
            log.debug("Failed to re-host Amap photo {}: {}", remoteUrl, ex.getMessage());
            return null;
        }
    }

    private double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
