package com.qinglv.trip.memory.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.util.JsonCodec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DB-First Home Discovery & Destination Aggregation Service:
 * - WEEKEND: nearby high-score cities (60-450km) from user's origin city.
 * - DRIVE: nearby scenic self-driving loops/corridors (120-680km) from user's origin city.
 * - FOOD: nationwide iconic food landmarks & culinary cities from kb_city_guide_entry.
 * - NATURE: nationwide 5A & top natural scenic landmarks from kb_city_guide_entry.
 * - DESTINATION: dedicated city detail page (profile + cost + top POIs + related social/trip waterfall).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HomeDiscoveryService {

    private final JdbcTemplate jdbcTemplate;
    private final SocialMomentService socialMomentService;
    private final JsonCodec jsonCodec;

    public Map<String, Object> getChannelDiscovery(Long viewerId, String type, String originCity) {
        String channel = type == null ? "WEEKEND" : type.trim().toUpperCase();
        String normOrigin = normalizeCity(originCity);
        if (normOrigin.isBlank()) normOrigin = "西安";

        Map<String, Object> originRow = findCityProfile(normOrigin);
        double oLat = originRow != null && originRow.get("latitude") != null ? ((Number) originRow.get("latitude")).doubleValue() : 34.3416;
        double oLng = originRow != null && originRow.get("longitude") != null ? ((Number) originRow.get("longitude")).doubleValue() : 108.9398;

        List<Map<String, Object>> items;
        String title;
        String subtitle;

        switch (channel) {
            case "DRIVE" -> {
                title = "周边自驾";
                subtitle = "从" + normOrigin + "出发的热门自驾路线";
                items = buildDriveItems(normOrigin, oLat, oLng);
            }
            case "FOOD" -> {
                title = "寻味中国";
                subtitle = "高口碑地道美食城市与风味地标";
                items = buildFoodItems(normOrigin);
            }
            case "NATURE" -> {
                title = "自然风光";
                subtitle = "全国 5A 级与高分自然山河景区";
                items = buildNatureItems(normOrigin);
            }
            default -> {
                channel = "WEEKEND";
                title = "周末游";
                subtitle = normOrigin + "周边 1–3 小时高铁圈精选";
                items = buildWeekendItems(normOrigin, oLat, oLng);
            }
        }

        Set<String> targetCities = new LinkedHashSet<>();
        for (Map<String, Object> it : items) {
            String cn = str(it.get("cityName"));
            if (!cn.isBlank()) targetCities.add(cn);
        }
        List<Map<String, Object>> relatedPosts = fetchRelatedPostsForCities(viewerId, targetCities, 16);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("channelType", channel);
        resp.put("title", title);
        resp.put("subtitle", subtitle);
        resp.put("originCity", normOrigin);
        resp.put("items", items);
        resp.put("relatedPosts", relatedPosts);
        return resp;
    }

    public Map<String, Object> getDestinationDetail(Long viewerId, String cityName, String originCity, String comboTitle) {
        String normCity = normalizeCity(cityName);
        String normOrigin = normalizeCity(originCity);
        if (normOrigin.isBlank()) normOrigin = "西安";

        // If a combo title like "成都 · 重庆" is passed, extract the primary city
        String primaryCity = normCity;
        if (primaryCity.contains("·")) primaryCity = primaryCity.split("·")[0].trim();
        if (primaryCity.contains("、")) primaryCity = primaryCity.split("、")[0].trim();
        if (primaryCity.contains("-")) primaryCity = primaryCity.split("-")[0].trim();

        Map<String, Object> cityRow = findCityProfile(primaryCity);
        Map<String, Object> originRow = findCityProfile(normOrigin);

        Integer distanceKm = null;
        String railHint = null;
        if (cityRow != null && originRow != null
                && cityRow.get("latitude") != null && originRow.get("latitude") != null
                && !primaryCity.equals(normOrigin)) {
            double km = haversineKm(
                    ((Number) originRow.get("latitude")).doubleValue(),
                    ((Number) originRow.get("longitude")).doubleValue(),
                    ((Number) cityRow.get("latitude")).doubleValue(),
                    ((Number) cityRow.get("longitude")).doubleValue());
            distanceKm = (int) Math.round(km);
            double hrs = Math.max(0.5, km / 210.0);
            railHint = km > 1100 ? String.format("飞行约 %.1fh", Math.max(1.5, km / 750.0))
                    : String.format("高铁约 %.1fh", hrs);
        }

        List<Map<String, Object>> topPois = new ArrayList<>();
        if (cityRow != null) {
            Long cid = ((Number) cityRow.get("id")).longValue();
            List<Map<String, Object>> poiRows = jdbcTemplate.queryForList("""
                    SELECT id, title, category, poi_type, scenic_level, summary, image_url,
                           ticket_info, open_time_range, external_rating
                    FROM kb_city_guide_entry
                    WHERE enabled = 1 AND (city_id = ? OR city_name = ?)
                    ORDER BY CASE WHEN scenic_level = '5A' THEN 0 ELSE 1 END,
                             COALESCE(base_score, 0) DESC, sort_order ASC
                    LIMIT 10
                    """, cid, primaryCity);
            for (Map<String, Object> p : poiRows) {
                Map<String, Object> pm = new LinkedHashMap<>();
                pm.put("id", String.valueOf(p.get("id")));
                pm.put("title", p.get("title"));
                pm.put("category", p.get("category"));
                pm.put("poiType", p.get("poi_type"));
                pm.put("scenicLevel", p.get("scenic_level"));
                pm.put("summary", p.get("summary"));
                pm.put("imageUrl", p.get("image_url"));
                pm.put("ticketInfo", p.get("ticket_info"));
                pm.put("openTimeRange", p.get("open_time_range"));
                pm.put("rating", p.get("external_rating"));
                topPois.add(pm);
            }
        }

        Map<String, Object> costProfile = null;
        if (cityRow != null) {
            Long cid = ((Number) cityRow.get("id")).longValue();
            List<Map<String, Object>> costs = jdbcTemplate.queryForList(
                    "SELECT hotel_min, hotel_max, food_daily_min, food_daily_max FROM kb_city_cost_profile WHERE city_id = ? LIMIT 1",
                    cid);
            if (!costs.isEmpty()) {
                Map<String, Object> c = costs.get(0);
                costProfile = new LinkedHashMap<>();
                costProfile.put("hotelMin", c.get("hotel_min") != null ? ((Number) c.get("hotel_min")).intValue() : null);
                costProfile.put("hotelMax", c.get("hotel_max") != null ? ((Number) c.get("hotel_max")).intValue() : null);
                costProfile.put("diningMin", c.get("food_daily_min") != null ? ((Number) c.get("food_daily_min")).intValue() : null);
                costProfile.put("diningMax", c.get("food_daily_max") != null ? ((Number) c.get("food_daily_max")).intValue() : null);
            }
        }

        List<Map<String, Object>> relatedPosts = fetchRelatedPostsForCities(viewerId, Set.of(primaryCity), 20);

        String displayTitle = (comboTitle != null && !comboTitle.isBlank()) ? comboTitle.trim() : primaryCity;
        int minDays = cityRow != null && cityRow.get("recommended_days_min") != null ? ((Number) cityRow.get("recommended_days_min")).intValue() : 2;
        int maxDays = cityRow != null && cityRow.get("recommended_days_max") != null ? ((Number) cityRow.get("recommended_days_max")).intValue() : 3;

        List<String> galleryImages = resolveDestinationGallery(cityRow, primaryCity, comboTitle);
        String resolvedCover = !galleryImages.isEmpty() ? galleryImages.get(0) : (cityRow != null ? str(cityRow.get("cover_image_url")) : null);

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("cityName", primaryCity);
        resp.put("displayTitle", displayTitle);
        resp.put("province", cityRow != null ? cityRow.get("province") : null);
        resp.put("intro", cityRow != null ? cityRow.get("intro") : null);
        resp.put("coverUrl", (resolvedCover != null && !resolvedCover.isBlank()) ? resolvedCover : null);
        resp.put("galleryImages", galleryImages);
        resp.put("distanceKm", distanceKm);
        resp.put("railTimeHint", railHint);
        resp.put("recommendedDays", minDays == maxDays ? (minDays + "天") : (minDays + "-" + maxDays + "天"));
        resp.put("costProfile", costProfile);
        resp.put("topPois", topPois);
        resp.put("relatedPosts", relatedPosts);
        resp.put("actionPrompt", "从" + normOrigin + "出发去" + displayTitle + "玩" + Math.max(2, minDays) + "天，帮我规划一条顺路行程");
        return resp;
    }

    // ==================== Channel Builders ====================

    private List<Map<String, Object>> buildWeekendItems(String originCity, double oLat, double oLng) {
        List<Map<String, Object>> allCities = jdbcTemplate.queryForList("""
                SELECT id, city_name, province, latitude, longitude, popular_score,
                       recommended_days_min, recommended_days_max, intro, cover_image_url, gallery_images_json
                FROM kb_city_profile
                WHERE enabled = 1 AND latitude IS NOT NULL AND longitude IS NOT NULL
                """);

        record ScoredCity(Map<String, Object> row, int km, double rankScore) {}
        List<ScoredCity> candidates = new ArrayList<>();
        for (Map<String, Object> c : allCities) {
            String cn = str(c.get("city_name"));
            if (cn.isBlank() || cn.equals(originCity)) continue;
            double km = haversineKm(oLat, oLng, ((Number) c.get("latitude")).doubleValue(), ((Number) c.get("longitude")).doubleValue());
            if (km < 55 || km > 520) continue;
            int pop = c.get("popular_score") != null ? ((Number) c.get("popular_score")).intValue() : 50;
            double score = pop * 1.4 - km * 0.08;
            candidates.add(new ScoredCity(c, (int) Math.round(km), score));
        }
        candidates.sort(Comparator.comparingDouble(ScoredCity::rankScore).reversed());

        List<Map<String, Object>> out = new ArrayList<>();
        for (ScoredCity sc : candidates.stream().limit(10).toList()) {
            Map<String, Object> c = sc.row();
            String cn = str(c.get("city_name"));
            Long cid = ((Number) c.get("id")).longValue();
            List<String> topTags = queryTopPoiTitles(cid, cn, 3);
            double hrs = Math.max(0.5, sc.km() / 210.0);

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", "wk_" + cid);
            item.put("itemType", "CITY");
            item.put("cityName", cn);
            item.put("province", c.get("province"));
            item.put("title", cn);
            item.put("subtitle", String.format("距%s %dkm · 高铁约 %.1fh", originCity, sc.km(), hrs));
            item.put("badge", "周末2日");
            item.put("distanceKm", sc.km());
            List<String> cGal = resolveSingleCityGallery(cid, cn, str(c.get("cover_image_url")), str(c.get("gallery_images_json")), 1);
            item.put("coverUrl", !cGal.isEmpty() ? cGal.get(0) : null);
            item.put("tags", topTags);
            item.put("actionPrompt", "周末从" + originCity + "出发去" + cn + "玩2天");
            out.add(item);
        }
        return out;
    }

    private List<Map<String, Object>> buildDriveItems(String originCity, double oLat, double oLng) {
        List<Map<String, Object>> allCities = jdbcTemplate.queryForList("""
                SELECT id, city_name, province, latitude, longitude, popular_score,
                       recommended_days_min, recommended_days_max, intro, cover_image_url, gallery_images_json
                FROM kb_city_profile
                WHERE enabled = 1 AND latitude IS NOT NULL AND longitude IS NOT NULL
                """);

        record DriveCand(Map<String, Object> row, int km, double rankScore) {}
        List<DriveCand> candidates = new ArrayList<>();
        for (Map<String, Object> c : allCities) {
            String cn = str(c.get("city_name"));
            if (cn.isBlank() || cn.equals(originCity)) continue;
            double km = haversineKm(oLat, oLng, ((Number) c.get("latitude")).doubleValue(), ((Number) c.get("longitude")).doubleValue());
            if (km < 110 || km > 700) continue;
            int pop = c.get("popular_score") != null ? ((Number) c.get("popular_score")).intValue() : 50;
            candidates.add(new DriveCand(c, (int) Math.round(km), pop * 1.2 - Math.abs(km - 320) * 0.06));
        }
        candidates.sort(Comparator.comparingDouble(DriveCand::rankScore).reversed());

        List<Map<String, Object>> out = new ArrayList<>();
        List<DriveCand> top = candidates.stream().limit(8).toList();
        for (int i = 0; i < top.size(); i++) {
            DriveCand cur = top.get(i);
            String cn = str(cur.row().get("city_name"));
            Long cid = ((Number) cur.row().get("id")).longValue();
            int driveKm = (int) Math.round(cur.km() * 1.22); // road factor
            int days = driveKm > 450 ? 4 : (driveKm > 260 ? 3 : 2);
            List<String> topTags = queryTopPoiTitles(cid, cn, 3);

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", "drv_" + cid);
            item.put("itemType", "DRIVE_LOOP");
            item.put("cityName", cn);
            item.put("province", cur.row().get("province"));
            item.put("title", originCity + " → " + cn + " 自驾线");
            item.put("subtitle", String.format("单程约 %dkm · 推荐 %d天自驾", driveKm, days));
            item.put("badge", days + "天自驾");
            item.put("distanceKm", driveKm);
            List<String> dGal = resolveSingleCityGallery(cid, cn, str(cur.row().get("cover_image_url")), str(cur.row().get("gallery_images_json")), 1);
            item.put("coverUrl", !dGal.isEmpty() ? dGal.get(0) : null);
            item.put("tags", topTags);
            item.put("actionPrompt", "从" + originCity + "出发自驾去" + cn + "玩" + days + "天，帮我规划自驾环线");
            out.add(item);
        }
        return out;
    }

    private List<Map<String, Object>> buildFoodItems(String originCity) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT g.id, g.city_id, g.city_name, g.title, g.summary, g.image_url, g.base_score,
                       c.province, c.popular_score, c.cover_image_url
                FROM kb_city_guide_entry g
                LEFT JOIN kb_city_profile c ON c.id = g.city_id
                WHERE g.enabled = 1
                  AND (g.category = 'FOOD' OR g.poi_type = 'FOOD_LANDMARK'
                       OR g.title LIKE '%美食%' OR g.title LIKE '%夜市%' OR g.title LIKE '%小吃%' OR g.title LIKE '%老街%')
                ORDER BY COALESCE(g.base_score, 0) DESC, COALESCE(c.popular_score, 0) DESC
                LIMIT 40
                """);

        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> seenCities = new LinkedHashSet<>();
        for (Map<String, Object> r : rows) {
            String cn = str(r.get("city_name"));
            if (cn.isBlank() || seenCities.contains(cn)) continue;
            seenCities.add(cn);
            String poiTitle = str(r.get("title"));
            String prov = str(r.get("province"));

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", "food_" + r.get("id"));
            item.put("itemType", "FOOD_SPOT");
            item.put("cityName", cn);
            item.put("province", prov);
            item.put("poiTitle", poiTitle);
            item.put("title", poiTitle);
            item.put("subtitle", (prov.isBlank() ? cn : prov + " · " + cn));
            item.put("badge", "地道寻味");
            item.put("coverUrl", r.get("image_url") != null ? r.get("image_url") : r.get("cover_image_url"));
            item.put("tags", List.of(cn, "美食地标"));
            item.put("actionPrompt", "从" + originCity + "出发去" + cn + "寻味美食，必去" + poiTitle + "，帮我规划3天美食行程");
            out.add(item);
            if (out.size() >= 12) break;
        }
        return out;
    }

    private List<Map<String, Object>> buildNatureItems(String originCity) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT g.id, g.city_id, g.city_name, g.title, g.summary, g.image_url,
                       g.scenic_level, g.ticket_info, g.base_score,
                       c.province, c.popular_score, c.cover_image_url
                FROM kb_city_guide_entry g
                LEFT JOIN kb_city_profile c ON c.id = g.city_id
                WHERE g.enabled = 1
                  AND (g.scenic_level = '5A' OR g.poi_type IN ('SCENIC', 'PARK'))
                ORDER BY CASE WHEN g.scenic_level = '5A' THEN 0 ELSE 1 END,
                         COALESCE(g.base_score, 0) DESC, COALESCE(c.popular_score, 0) DESC
                LIMIT 48
                """);

        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> seenCities = new LinkedHashSet<>();
        for (Map<String, Object> r : rows) {
            String cn = str(r.get("city_name"));
            if (cn.isBlank() || seenCities.contains(cn)) continue;
            seenCities.add(cn);
            String poiTitle = str(r.get("title"));
            String prov = str(r.get("province"));
            String level = str(r.get("scenic_level"));

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", "nat_" + r.get("id"));
            item.put("itemType", "SCENIC_5A");
            item.put("cityName", cn);
            item.put("province", prov);
            item.put("poiTitle", poiTitle);
            item.put("title", poiTitle);
            item.put("subtitle", (prov.isBlank() ? cn : prov + " · " + cn));
            item.put("badge", "5A".equals(level) ? "5A景区" : "自然风光");
            item.put("coverUrl", r.get("image_url") != null ? r.get("image_url") : r.get("cover_image_url"));
            List<String> tags = new ArrayList<>();
            tags.add(cn);
            if (r.get("ticket_info") != null && !str(r.get("ticket_info")).isBlank()) {
                tags.add(str(r.get("ticket_info")));
            }
            item.put("tags", tags);
            item.put("actionPrompt", "从" + originCity + "出发去" + cn + "游览" + poiTitle + "，帮我规划自然风光行程");
            out.add(item);
            if (out.size() >= 12) break;
        }
        return out;
    }

    // ==================== Shared Helpers ====================

    private List<Map<String, Object>> fetchRelatedPostsForCities(Long viewerId, Set<String> cities, int limit) {
        if (cities == null || cities.isEmpty()) {
            return socialMomentService.listDiscoverFeed(viewerId, "ALL", null, limit);
        }
        List<Map<String, Object>> matched = new ArrayList<>();
        Set<String> seenIds = new LinkedHashSet<>();
        for (String city : cities) {
            List<Map<String, Object>> cityPosts = socialMomentService.listPublicFeed(viewerId, city, null, null, null, 6);
            for (Map<String, Object> p : cityPosts) {
                String pid = str(p.get("id"));
                if (seenIds.add(pid)) matched.add(p);
                if (matched.size() >= limit) return matched;
            }
        }
        // If related posts for specific cities are sparse, supplement with general discovery posts
        if (matched.isEmpty()) {
            return socialMomentService.listDiscoverFeed(viewerId, "ALL", null, Math.min(limit, 8));
        }
        return matched;
    }

    private Map<String, Object> findCityProfile(String cityName) {
        if (cityName == null || cityName.isBlank()) return null;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT * FROM kb_city_profile WHERE city_name = ? LIMIT 1", cityName);
        if (!rows.isEmpty()) return rows.get(0);
        rows = jdbcTemplate.queryForList(
                "SELECT * FROM kb_city_profile WHERE city_name LIKE ? ORDER BY popular_score DESC LIMIT 1",
                cityName + "%");
        return rows.isEmpty() ? null : rows.get(0);
    }

    private List<String> queryTopPoiTitles(Long cityId, String cityName, int limit) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT title FROM kb_city_guide_entry
                WHERE enabled = 1 AND (city_id = ? OR city_name = ?)
                ORDER BY CASE WHEN scenic_level = '5A' THEN 0 ELSE 1 END, COALESCE(base_score, 0) DESC
                LIMIT ?
                """, cityId, cityName, limit);
        List<String> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String t = str(r.get("title"));
            if (!t.isBlank()) out.add(t);
        }
        return out;
    }

    private List<String> resolveDestinationGallery(Map<String, Object> primaryCityRow, String primaryCity, String comboTitle) {
        LinkedHashSet<String> urls = new LinkedHashSet<>();

        // Case A: Theme / Multi-city Combo (e.g. "巴蜀烟火行" or "平遥 · 洛阳")
        if (comboTitle != null && !comboTitle.isBlank()) {
            String trimmedCombo = comboTitle.trim();
            List<Map<String, Object>> themes = jdbcTemplate.queryForList(
                    "SELECT id, cover_image_url, gallery_images_json FROM kb_trip_theme WHERE enabled = 1 AND theme_name = ? LIMIT 1",
                    trimmedCombo);
            if (!themes.isEmpty()) {
                appendGalleryFromJson(urls, str(themes.get(0).get("gallery_images_json")));
                addIfValidUrl(urls, str(themes.get(0).get("cover_image_url")));
                if (!urls.isEmpty()) return urls.stream().limit(9).toList();

                // Theme has no own gallery -> pick from its member cities ordered by popularity DESC
                Long themeId = ((Number) themes.get(0).get("id")).longValue();
                List<Map<String, Object>> themeCities = jdbcTemplate.queryForList("""
                        SELECT c.id, c.city_name, c.cover_image_url, c.gallery_images_json
                        FROM kb_trip_theme_city tc
                        INNER JOIN kb_city_profile c ON c.id = tc.city_id
                        WHERE tc.theme_id = ? AND c.enabled = 1
                        ORDER BY COALESCE(c.popular_score, 0) DESC
                        """, themeId);
                for (Map<String, Object> cRow : themeCities) {
                    urls.addAll(resolveSingleCityGallery(
                            ((Number) cRow.get("id")).longValue(),
                            str(cRow.get("city_name")),
                            str(cRow.get("cover_image_url")),
                            str(cRow.get("gallery_images_json")),
                            3));
                    if (urls.size() >= 9) break;
                }
                return urls.stream().limit(9).toList();
            }

            // Explicit multi-city combo title (e.g. "平遥 · 洛阳") -> order member cities by popular_score DESC
            String[] parts = trimmedCombo.split("[·、\\-/]");
            if (parts.length >= 2) {
                List<Map<String, Object>> memberRows = new ArrayList<>();
                for (String p : parts) {
                    String cn = normalizeCity(p);
                    if (cn.isBlank()) continue;
                    Map<String, Object> cRow = findCityProfile(cn);
                    if (cRow != null) memberRows.add(cRow);
                }
                memberRows.sort((a, b) -> Integer.compare(
                        b.get("popular_score") instanceof Number n ? n.intValue() : 0,
                        a.get("popular_score") instanceof Number n ? n.intValue() : 0));
                for (Map<String, Object> cRow : memberRows) {
                    urls.addAll(resolveSingleCityGallery(
                            ((Number) cRow.get("id")).longValue(),
                            str(cRow.get("city_name")),
                            str(cRow.get("cover_image_url")),
                            str(cRow.get("gallery_images_json")),
                            3));
                    if (urls.size() >= 9) break;
                }
                return urls.stream().limit(9).toList();
            }
        }

        // Case B: Province query (no single city matched -> check if primaryCity is a province name)
        if (primaryCityRow == null && primaryCity != null && !primaryCity.isBlank()) {
            String prov = primaryCity.replace("省", "").replace("自治区", "").trim();
            List<Map<String, Object>> provCities = jdbcTemplate.queryForList("""
                    SELECT id, city_name, cover_image_url, gallery_images_json
                    FROM kb_city_profile
                    WHERE enabled = 1 AND (province = ? OR province LIKE ?)
                    ORDER BY COALESCE(popular_score, 0) DESC
                    LIMIT 6
                    """, prov, prov + "%");
            for (Map<String, Object> pc : provCities) {
                urls.addAll(resolveSingleCityGallery(
                        ((Number) pc.get("id")).longValue(),
                        str(pc.get("city_name")),
                        str(pc.get("cover_image_url")),
                        str(pc.get("gallery_images_json")),
                        3));
                if (urls.size() >= 9) break;
            }
            return urls.stream().limit(9).toList();
        }

        // Case C: Single city -> strictly own city gallery -> own city top POIs -> empty (placeholder on client)
        if (primaryCityRow != null) {
            Long cid = ((Number) primaryCityRow.get("id")).longValue();
            return resolveSingleCityGallery(cid, primaryCity,
                    str(primaryCityRow.get("cover_image_url")),
                    str(primaryCityRow.get("gallery_images_json")), 9);
        }
        return List.of();
    }

    /**
     * Strict single-city visual priority:
     * 1. City's own curated gallery/cover (if present, return ONLY city's own photos).
     * 2. Else city's own top scenic POIs that have real images (5A first, then base_score DESC).
     * 3. Else empty list (client renders clean "暂无图片" placeholder; never borrow another city's photo).
     */
    private List<String> resolveSingleCityGallery(Long cityId, String cityName,
                                                  String coverUrl, String galleryJson, int maxCount) {
        LinkedHashSet<String> ownUrls = new LinkedHashSet<>();
        appendGalleryFromJson(ownUrls, galleryJson);
        addIfValidUrl(ownUrls, coverUrl);
        if (!ownUrls.isEmpty()) {
            return ownUrls.stream().limit(maxCount).toList();
        }

        LinkedHashSet<String> poiUrls = new LinkedHashSet<>();
        if (cityId != null) {
            List<Map<String, Object>> poiImgs = jdbcTemplate.queryForList("""
                    SELECT image_url FROM kb_city_guide_entry
                    WHERE enabled = 1 AND (city_id = ? OR city_name = ?)
                      AND image_url IS NOT NULL AND image_url <> ''
                    ORDER BY CASE WHEN scenic_level = '5A' THEN 0 ELSE 1 END, COALESCE(base_score, 0) DESC
                    LIMIT ?
                    """, cityId, cityName, Math.max(1, maxCount));
            for (Map<String, Object> r : poiImgs) {
                addIfValidUrl(poiUrls, str(r.get("image_url")));
                if (poiUrls.size() >= maxCount) break;
            }
        }
        return poiUrls.stream().limit(maxCount).toList();
    }

    private void appendGalleryFromJson(LinkedHashSet<String> target, String json) {
        if (json == null || json.isBlank()) return;
        try {
            List<String> list = jsonCodec.fromJson(json, new TypeReference<>() {});
            if (list != null) {
                for (String u : list) addIfValidUrl(target, u);
            }
        } catch (Exception ignored) {
        }
    }

    private void addIfValidUrl(LinkedHashSet<String> target, String u) {
        if (u != null && !u.isBlank()) target.add(u.trim());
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

    private String normalizeCity(String s) {
        return s == null ? "" : s.replace("市", "").trim();
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
