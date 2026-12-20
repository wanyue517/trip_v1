package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.domain.entity.TripVersion;
import com.qinglv.trip.itinerary.domain.entity.UserWishlistItem;
import com.qinglv.trip.itinerary.mapper.CityStopMapper;
import com.qinglv.trip.itinerary.mapper.DayPlanMapper;
import com.qinglv.trip.itinerary.mapper.PlanItemMapper;
import com.qinglv.trip.itinerary.mapper.TripMapper;
import com.qinglv.trip.itinerary.mapper.TripVersionMapper;
import com.qinglv.trip.itinerary.mapper.UserWishlistItemMapper;
import com.qinglv.trip.itinerary.service.scoring.PoiRoleClassifier;
import com.qinglv.trip.itinerary.vo.CityGuideVO;
import com.qinglv.trip.itinerary.vo.NearbyRescueSpotVO;
import com.qinglv.trip.itinerary.vo.WishlistItemVO;
import com.qinglv.trip.itinerary.vo.WishlistParseResultVO;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.service.CityMasterService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * V3.0 Wishlist Inbox & Text-to-Map Grounded Extraction Service + 3-Second Nearby Rescue.
 * Strictly DB-First: LLM only extracts entity names & categories; all coordinates come from
 * kb_city_guide_entry or live MapGateway POI geocoding.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WishlistService {

    private final UserWishlistItemMapper wishlistMapper;
    private final CityMasterService cityMasterService;
    private final KnowledgeBaseService knowledgeBaseService;
    private final ModelGateway modelGateway;
    private final MapGateway mapGateway;
    private final TripMapper tripMapper;
    private final TripVersionMapper versionMapper;
    private final CityStopMapper cityStopMapper;
    private final DayPlanMapper dayPlanMapper;
    private final PlanItemMapper planItemMapper;
    private final TripGuardService tripGuardService;
    private final CityPlanService cityPlanService;
    private final ObjectMapper objectMapper;
    private final org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    public WishlistParseResultVO parseText(Long ownerId, String rawText, String hintCity, Long activeTripId) {
        if (rawText == null || rawText.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请粘贴攻略或地点文字");
        }
        String text = rawText.trim();
        if (text.length() > 3000) {
            text = text.substring(0, 3000);
        }

        // Step 1: Detect city from hintCity or known city master table
        String detectedCity = normalizeCityName(hintCity);
        if (detectedCity == null) {
            detectedCity = detectCityFromText(text);
        }

        // Step 2: Extract raw entity mentions via LLM (NER only, no coordinates!) + deterministic fallback
        List<RawMention> mentions = extractMentionsViaLlm(text, detectedCity);
        if (mentions.isEmpty()) {
            mentions = extractMentionsFallback(text, detectedCity);
        }
        if (detectedCity == null) {
            for (RawMention m : mentions) {
                if (m.city() != null && !m.city().isBlank()) {
                    detectedCity = normalizeCityName(m.city());
                    break;
                }
            }
        }

        // Step 3: Load DB KB entries for detected city & find matching active/pending trip zones
        Optional<KbCityProfile> cityProfile = detectedCity != null ? cityMasterService.findByName(detectedCity) : Optional.empty();
        List<KbCityGuideEntry> cityKb = detectedCity != null
                ? knowledgeBaseService.findEnabledByCity(cityProfile.map(KbCityProfile::getCityCode).orElse(null), detectedCity)
                : List.of();

        // Also scan text directly against cityKb titles in case LLM missed an exact DB landmark
        if (!cityKb.isEmpty() && mentions.size() < 8) {
            Set<String> existingNorm = new LinkedHashSet<>();
            for (RawMention m : mentions) existingNorm.add(norm(m.title()));
            for (KbCityGuideEntry kb : cityKb) {
                if (kb.getTitle() == null || kb.getTitle().length() < 2) continue;
                String shortKey = shortMatchKey(kb.getTitle());
                if (shortKey.length() >= 2 && text.contains(shortKey) && !existingNorm.contains(norm(kb.getTitle()))) {
                    mentions.add(new RawMention(kb.getTitle(), detectedCity, inferCategory(kb.getPoiType(), kb.getTitle()), null));
                    existingNorm.add(norm(kb.getTitle()));
                    if (mentions.size() >= 12) break;
                }
            }
        }

        // Resolve matching trip & day zones for corridor proximity hints
        MatchedTripContext tripCtx = resolveMatchingTripContext(ownerId, detectedCity, activeTripId);

        // Step 4: Ground every mention via DB KB -> MapGateway
        List<WishlistParseResultVO.ParsedSpotVO> groundedSpots = new ArrayList<>();
        Set<String> dedupTitles = new LinkedHashSet<>();
        for (RawMention m : mentions) {
            if (m.title() == null || m.title().isBlank()) continue;
            String spotCity = normalizeCityName(m.city() != null && !m.city().isBlank() ? m.city() : detectedCity);
            if (spotCity == null) continue;

            KbCityGuideEntry kbMatch = findBestKbMatch(m.title(), cityKb);
            Double lat = null;
            Double lng = null;
            String address = null;
            String finalTitle = m.title().trim();
            Long kbId = null;

            if (kbMatch != null && kbMatch.getLatitude() != null && kbMatch.getLongitude() != null) {
                lat = kbMatch.getLatitude();
                lng = kbMatch.getLongitude();
                address = kbMatch.getAddress();
                finalTitle = kbMatch.getTitle();
                kbId = kbMatch.getId();
            } else {
                // Ground via MapGateway (Amap live POI search)
                try {
                    List<PlaceCandidate> hits = mapGateway.searchPlaces(spotCity + " " + m.title().trim());
                    if (hits != null && !hits.isEmpty()) {
                        PlaceCandidate best = hits.get(0);
                        if (best.getLatitude() != 0.0 && best.getLongitude() != 0.0) {
                            lat = best.getLatitude();
                            lng = best.getLongitude();
                            if (best.getName() != null && !best.getName().isBlank()) {
                                finalTitle = best.getName();
                            }
                            address = best.getProvince();
                        }
                    }
                } catch (Exception ex) {
                    log.debug("MapGateway ground failed for {}: {}", m.title(), ex.getMessage());
                }
            }

            if (lat == null || lng == null) {
                continue; // Strictly DB-First / Grounded: skip unresolvable hallucinations
            }
            if (!dedupTitles.add(norm(finalTitle))) {
                continue;
            }

            String nearestZone = null;
            Integer nearestDay = null;
            Double distKm = null;
            if (tripCtx != null && !tripCtx.days().isEmpty()) {
                double bestDist = Double.MAX_VALUE;
                for (DayPlan d : tripCtx.days()) {
                    if (d.getZoneCenterLat() == null || d.getZoneCenterLng() == null) continue;
                    double km = PoiRoleClassifier.haversineKm(lat, lng, d.getZoneCenterLat(), d.getZoneCenterLng());
                    if (km < bestDist) {
                        bestDist = km;
                        nearestDay = d.getDayIndex();
                        nearestZone = (d.getZoneTitle() != null && !d.getZoneTitle().isBlank())
                                ? d.getZoneTitle() : ("第" + d.getDayIndex() + "天");
                    }
                }
                if (bestDist < Double.MAX_VALUE) {
                    distKm = Math.round(bestDist * 10.0) / 10.0;
                }
            }

            groundedSpots.add(WishlistParseResultVO.ParsedSpotVO.builder()
                    .title(finalTitle)
                    .cityName(spotCity)
                    .category(normalizeCategory(m.category(), finalTitle))
                    .address(address)
                    .latitude(lat)
                    .longitude(lng)
                    .note(m.note())
                    .matchedKbPoiId(kbId)
                    .nearestZoneTitle(nearestZone)
                    .nearestDayIndex(nearestDay)
                    .distanceKm(distKm)
                    .grounded(true)
                    .build());
            if (groundedSpots.size() >= 12) break;
        }

        return WishlistParseResultVO.builder()
                .detectedCity(detectedCity)
                .matchedTripId(tripCtx != null ? String.valueOf(tripCtx.tripId()) : null)
                .matchedNodeKey(tripCtx != null ? tripCtx.nodeKey() : null)
                .spots(groundedSpots)
                .build();
    }

    @Transactional
    public List<WishlistItemVO> batchSave(Long ownerId, List<SaveSpotInput> spots, String sourcePlatform,
                                          Long importTripId, String importNodeKey) {
        if (spots == null || spots.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now();
        List<UserWishlistItem> saved = new ArrayList<>();
        List<Long> savedIds = new ArrayList<>();

        for (SaveSpotInput in : spots) {
            if (in.title() == null || in.title().isBlank() || in.latitude() == null || in.longitude() == null) {
                continue;
            }
            String city = normalizeCityName(in.cityName());
            if (city == null) continue;

            UserWishlistItem existing = wishlistMapper.selectOne(new LambdaQueryWrapper<UserWishlistItem>()
                    .eq(UserWishlistItem::getOwnerId, ownerId)
                    .eq(UserWishlistItem::getCityName, city)
                    .eq(UserWishlistItem::getTitle, in.title().trim())
                    .last("LIMIT 1"));
            if (existing != null) {
                saved.add(existing);
                savedIds.add(existing.getId());
                continue;
            }

            Long cityId = cityMasterService.findByName(city).map(KbCityProfile::getId).orElse(null);
            UserWishlistItem row = new UserWishlistItem();
            row.setId(IdGenerator.nextId());
            row.setOwnerId(ownerId);
            row.setCityId(cityId);
            row.setCityName(city);
            row.setTitle(in.title().trim());
            row.setCategory(normalizeCategory(in.category(), in.title()));
            row.setAddress(in.address());
            row.setLatitude(in.latitude());
            row.setLongitude(in.longitude());
            row.setSourcePlatform(sourcePlatform != null && !sourcePlatform.isBlank() ? sourcePlatform.trim().toUpperCase() : "TEXT");
            row.setSourceExcerpt(in.note());
            row.setMatchedKbPoiId(in.matchedKbPoiId());
            row.setStatus("SAVED");
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            wishlistMapper.insert(row);
            if (in.matchedKbPoiId() != null) {
                jdbcTemplate.update(
                        "UPDATE kb_city_guide_entry SET wishlist_hit_count = COALESCE(wishlist_hit_count, 0) + 1 WHERE id = ?",
                        in.matchedKbPoiId());
            }
            saved.add(row);
            savedIds.add(row.getId());
        }

        if (importTripId != null && importNodeKey != null && !importNodeKey.isBlank() && !savedIds.isEmpty()) {
            importWishlistToCity(ownerId, importTripId, importNodeKey, savedIds);
        }

        return saved.stream().map(this::toVO).toList();
    }

    public List<WishlistItemVO> listMine(Long ownerId, String cityName) {
        LambdaQueryWrapper<UserWishlistItem> q = new LambdaQueryWrapper<UserWishlistItem>()
                .eq(UserWishlistItem::getOwnerId, ownerId)
                .orderByDesc(UserWishlistItem::getCreatedAt);
        String city = normalizeCityName(cityName);
        if (city != null) {
            q.eq(UserWishlistItem::getCityName, city);
        }
        return wishlistMapper.selectList(q).stream().map(this::toVO).toList();
    }

    @Transactional
    public void deleteItem(Long ownerId, Long id) {
        UserWishlistItem row = wishlistMapper.selectById(id);
        if (row == null) return;
        if (!ownerId.equals(row.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        wishlistMapper.deleteById(id);
    }

    @Transactional
    public CityGuideVO importWishlistToCity(Long ownerId, Long tripId, String nodeKey, List<Long> wishlistIds) {
        Trip trip = tripMapper.selectById(tripId);
        if (trip == null || !ownerId.equals(trip.getOwnerId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程不存在");
        }
        TripVersion ver = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                .eq(TripVersion::getTripId, tripId)
                .eq(TripVersion::getVersionNo, trip.getCurrentVersion()));
        if (ver == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程版本不存在");
        }
        List<DayPlan> days = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                .eq(DayPlan::getTripVersionId, ver.getId())
                .eq(DayPlan::getNodeKey, nodeKey)
                .orderByAsc(DayPlan::getDayIndex));
        if (days.isEmpty()) {
            cityPlanService.generateCityGuide(ownerId, tripId, nodeKey, "MODERATE");
            days = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                    .eq(DayPlan::getTripVersionId, ver.getId())
                    .eq(DayPlan::getNodeKey, nodeKey)
                    .orderByAsc(DayPlan::getDayIndex));
        }
        if (days.isEmpty()) {
            return cityPlanService.getCityGuide(ownerId, tripId, nodeKey);
        }

        List<UserWishlistItem> items = wishlistMapper.selectList(new LambdaQueryWrapper<UserWishlistItem>()
                .eq(UserWishlistItem::getOwnerId, ownerId)
                .in(UserWishlistItem::getId, wishlistIds));

        for (UserWishlistItem wi : items) {
            // Find nearest zone day
            DayPlan targetDay = days.get(0);
            double bestDist = Double.MAX_VALUE;
            for (DayPlan d : days) {
                if (d.getZoneCenterLat() != null && d.getZoneCenterLng() != null) {
                    double km = PoiRoleClassifier.haversineKm(wi.getLatitude(), wi.getLongitude(),
                            d.getZoneCenterLat(), d.getZoneCenterLng());
                    if (km < bestDist) {
                        bestDist = km;
                        targetDay = d;
                    }
                }
            }
            List<PlanItem> existing = planItemMapper.selectList(new LambdaQueryWrapper<PlanItem>()
                    .eq(PlanItem::getDayPlanId, targetDay.getId())
                    .orderByAsc(PlanItem::getSeq));
            boolean dup = existing.stream().anyMatch(e -> norm(e.getTitle()).equals(norm(wi.getTitle())));
            if (!dup) {
                PlanItem pi = new PlanItem();
                pi.setId(IdGenerator.nextId());
                pi.setDayPlanId(targetDay.getId());
                pi.setItemKey("wl_" + pi.getId());
                pi.setSeq(existing.size() + 1);
                pi.setType("FOOD".equalsIgnoreCase(wi.getCategory()) || "CAFE".equalsIgnoreCase(wi.getCategory()) ? "FOOD" : "SPOT");
                pi.setPoiType("FOOD".equalsIgnoreCase(wi.getCategory()) || "CAFE".equalsIgnoreCase(wi.getCategory()) ? "FOOD_LANDMARK" : "SCENIC");
                pi.setTitle(wi.getTitle());
                pi.setPlaceRef(wi.getCityName());
                pi.setDurationMin("FOOD".equalsIgnoreCase(wi.getCategory()) || "CAFE".equalsIgnoreCase(wi.getCategory()) ? 75 : 90);
                pi.setNotes(wi.getSourceExcerpt() != null ? wi.getSourceExcerpt() : "来自心愿池");
                pi.setLatitude(wi.getLatitude());
                pi.setLongitude(wi.getLongitude());
                pi.setLocked(false);
                boolean isFood = "FOOD".equalsIgnoreCase(wi.getCategory()) || "CAFE".equalsIgnoreCase(wi.getCategory());
                pi.setRoleTier(isFood ? "NEARBY_ALT" : "CORE");
                pi.setOptionalItem(isFood);
                pi.setSourceType("WISHLIST");
                pi.setStatus("PENDING");
                planItemMapper.insert(pi);
            }
            wi.setStatus("PLANNED");
            wi.setUpdatedAt(Instant.now());
            wishlistMapper.updateById(wi);
        }
        return cityPlanService.getCityGuide(ownerId, tripId, nodeKey);
    }

    /**
     * 3-Second Nearby Rescue (FOOD / INDOOR / NEXT) for in-trip contextual decisions.
     */
    public List<NearbyRescueSpotVO> findNearbyRescue(Long ownerId, Long tripId, String nodeKey,
                                                     Double lat, Double lng, String mode) {
        Trip trip = tripMapper.selectById(tripId);
        if (trip == null || !ownerId.equals(trip.getOwnerId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程不存在");
        }
        TripVersion ver = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                .eq(TripVersion::getTripId, tripId)
                .eq(TripVersion::getVersionNo, trip.getCurrentVersion()));
        if (ver == null) return List.of();
        CityStop stop = cityStopMapper.selectOne(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, ver.getId())
                .eq(CityStop::getNodeKey, nodeKey));
        if (stop == null) return List.of();

        double refLat = lat != null ? lat : (stop.getLatitude() != null ? stop.getLatitude() : 30.0);
        double refLng = lng != null ? lng : (stop.getLongitude() != null ? stop.getLongitude() : 106.0);
        String cityName = stop.resolvedParentCity();
        String normMode = mode == null ? "FOOD" : mode.trim().toUpperCase(Locale.ROOT);

        List<NearbyRescueSpotVO> results = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();

        if ("NEXT".equals(normMode)) {
            List<DayPlan> days = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                    .eq(DayPlan::getTripVersionId, ver.getId())
                    .eq(DayPlan::getNodeKey, nodeKey));
            for (DayPlan d : days) {
                for (PlanItem pi : planItemMapper.selectList(new LambdaQueryWrapper<PlanItem>()
                        .eq(PlanItem::getDayPlanId, d.getId()))) {
                    if ("VISITED".equalsIgnoreCase(pi.getStatus()) || "SKIPPED".equalsIgnoreCase(pi.getStatus())) continue;
                    if (pi.getLatitude() == null || pi.getLongitude() == null) continue;
                    if (!seen.add(norm(pi.getTitle()))) continue;
                    double km = Math.round(PoiRoleClassifier.haversineKm(refLat, refLng, pi.getLatitude(), pi.getLongitude()) * 10.0) / 10.0;
                    results.add(NearbyRescueSpotVO.builder()
                            .id(String.valueOf(pi.getId()))
                            .title(pi.getTitle())
                            .category("SPOT")
                            .summary(pi.getNotes())
                            .openHoursStatus(pi.getOpenHoursStatus())
                            .ticketInfo(pi.getTicketInfo())
                            .latitude(pi.getLatitude())
                            .longitude(pi.getLongitude())
                            .distanceKm(km)
                            .source("DAY_PLAN")
                            .existingItemId(String.valueOf(pi.getId()))
                            .build());
                }
            }
            results.sort(Comparator.comparingDouble(r -> r.getDistanceKm() != null ? r.getDistanceKm() : 999.0));
            return results.size() > 5 ? results.subList(0, 5) : results;
        }

        // 1. Prioritize user's own wishlist in this city
        List<UserWishlistItem> wishItems = wishlistMapper.selectList(new LambdaQueryWrapper<UserWishlistItem>()
                .eq(UserWishlistItem::getOwnerId, ownerId)
                .eq(UserWishlistItem::getCityName, cityName));
        for (UserWishlistItem wi : wishItems) {
            boolean match = "FOOD".equals(normMode)
                    ? ("FOOD".equalsIgnoreCase(wi.getCategory()) || "CAFE".equalsIgnoreCase(wi.getCategory()))
                    : true;
            if (!match || wi.getLatitude() == null || wi.getLongitude() == null) continue;
            if (!seen.add(norm(wi.getTitle()))) continue;
            double km = Math.round(PoiRoleClassifier.haversineKm(refLat, refLng, wi.getLatitude(), wi.getLongitude()) * 10.0) / 10.0;
            if (km > 8.0) continue;
            results.add(NearbyRescueSpotVO.builder()
                    .id("wl_" + wi.getId())
                    .title(wi.getTitle())
                    .category(wi.getCategory())
                    .summary(wi.getSourceExcerpt() != null ? wi.getSourceExcerpt() : "我的心愿收藏")
                    .latitude(wi.getLatitude())
                    .longitude(wi.getLongitude())
                    .distanceKm(km)
                    .source("WISHLIST")
                    .build());
        }

        // 2. Real-time Amap Around-Me Search for fresh long-tail dining & indoor venues (short-term cached only)
        String amapTypes = "FOOD".equals(normMode) ? "050000" : "140100|140200|060101";
        int amapRadius = "FOOD".equals(normMode) ? 2000 : 4000;
        List<PlaceCandidate> liveAround = mapGateway.searchAround(refLat, refLng, amapTypes, null, amapRadius);
        for (PlaceCandidate cand : liveAround) {
            if (cand.getName() == null || cand.getName().isBlank()) continue;
            if (cand.getLatitude() == 0.0 && cand.getLongitude() == 0.0) continue;
            if (!seen.add(norm(cand.getName()))) continue;
            double km = Math.round(PoiRoleClassifier.haversineKm(refLat, refLng, cand.getLatitude(), cand.getLongitude()) * 10.0) / 10.0;
            results.add(NearbyRescueSpotVO.builder()
                    .id("amap_" + Math.abs(cand.getName().hashCode()))
                    .title(cand.getName())
                    .category(normMode)
                    .summary("FOOD".equals(normMode) ? "高德实时高人气餐饮" : "高德实时附近室内场馆")
                    .latitude(cand.getLatitude())
                    .longitude(cand.getLongitude())
                    .distanceKm(km)
                    .source("AMAP_LIVE")
                    .build());
        }

        // 3. Grounded KB POIs in this city (thin curated skeleton fallback)
        List<KbCityGuideEntry> kbList = knowledgeBaseService.findEnabledByCity(stop.getCityCode(), cityName);
        for (KbCityGuideEntry e : kbList) {
            if (e.getLatitude() == null || e.getLongitude() == null || e.getTitle() == null) continue;
            String pt = e.getPoiType() != null ? e.getPoiType().toUpperCase(Locale.ROOT) : "";
            String t = e.getTitle();
            boolean match;
            if ("FOOD".equals(normMode)) {
                match = "FOOD_LANDMARK".equals(pt) || "FOOD".equalsIgnoreCase(e.getCategory())
                        || t.contains("好吃街") || t.contains("夜市") || t.contains("美食") || t.contains("火锅") || t.contains("老街");
            } else {
                // INDOOR
                match = "CULTURE".equals(pt) || t.contains("博物馆") || t.contains("博物院") || t.contains("美术馆")
                        || t.contains("展览") || t.contains("纪念馆") || t.contains("科技馆") || t.contains("来福士") || t.contains("书店");
            }
            if (!match || !seen.add(norm(t))) continue;
            double km = Math.round(PoiRoleClassifier.haversineKm(refLat, refLng, e.getLatitude(), e.getLongitude()) * 10.0) / 10.0;
            if (km > 12.0) continue;
            results.add(NearbyRescueSpotVO.builder()
                    .id("kb_" + e.getId())
                    .title(t)
                    .category(normMode)
                    .summary(e.getSummary())
                    .openHoursStatus(e.getOpenHoursStatus())
                    .ticketInfo(e.getTicketInfo())
                    .latitude(e.getLatitude())
                    .longitude(e.getLongitude())
                    .distanceKm(km)
                    .source("KB_POI")
                    .build());
        }

        results.sort(Comparator.comparingDouble(r -> r.getDistanceKm() != null ? r.getDistanceKm() : 999.0));
        return results.size() > 6 ? results.subList(0, 6) : results;
    }

    // MARK: - Helpers

    private List<RawMention> extractMentionsViaLlm(String text, String hintCity) {
        if (!modelGateway.isLiveConfigured()) {
            return List.of();
        }
        String systemPrompt = """
                你是旅行地点抽取助手。请从用户粘贴的攻略、小红书笔记或聊天记录中提取明确提到的具体景点、餐厅、咖啡馆、街区或打卡点。
                严格要求：
                1. 只输出合法 JSON，格式：{"city":"城市名(若能判断)","spots":[{"title":"准确地点名","category":"SPOT|FOOD|CAFE|PHOTO|SHOP","note":"最多15字特色摘要"}]}
                2. 严禁输出经纬度，严禁编造原文未提到的地点，最多提取 10 个核心地点。
                """;
        String userPrompt = (hintCity != null ? ("参考城市：" + hintCity + "\n") : "") + "原文：\n" + text;
        try {
            Optional<String> raw = modelGateway.generateJson(systemPrompt, userPrompt);
            if (raw.isEmpty()) return List.of();
            String cleaned = raw.get().trim();
            int start = cleaned.indexOf('{');
            int end = cleaned.lastIndexOf('}');
            if (start < 0 || end <= start) return List.of();
            JsonNode root = objectMapper.readTree(cleaned.substring(start, end + 1));
            String llmCity = root.path("city").asText(null);
            List<RawMention> out = new ArrayList<>();
            JsonNode arr = root.path("spots");
            if (arr.isArray()) {
                for (JsonNode n : arr) {
                    String title = n.path("title").asText("").trim();
                    if (title.length() < 2) continue;
                    out.add(new RawMention(
                            title,
                            llmCity != null && !llmCity.isBlank() ? llmCity : hintCity,
                            n.path("category").asText("SPOT"),
                            n.path("note").asText(null)
                    ));
                }
            }
            return out;
        } catch (Exception ex) {
            log.warn("LLM wishlist extraction fallback triggered: {}", ex.getMessage());
            return List.of();
        }
    }

    private List<RawMention> extractMentionsFallback(String text, String city) {
        List<RawMention> out = new ArrayList<>();
        String[] parts = text.split("[，,。、；;\\n→\\->|/]+");
        for (String p : parts) {
            String t = p.trim().replaceAll("^[0-9]+[.、)）\\s]+", "")
                    .replaceAll("^(去|逛|吃|喝|打卡|推荐|必去|还有|然后去|再去|顺路去)", "").trim();
            if (t.length() >= 2 && t.length() <= 18) {
                out.add(new RawMention(t, city, inferCategory(null, t), null));
            }
            if (out.size() >= 10) break;
        }
        return out;
    }

    private String detectCityFromText(String text) {
        for (KbCityProfile c : cityMasterService.listAllEnabled()) {
            if (c.getCityName() != null && c.getCityName().length() >= 2 && text.contains(c.getCityName())) {
                return c.getCityName();
            }
        }
        return null;
    }

    private KbCityGuideEntry findBestKbMatch(String mentionTitle, List<KbCityGuideEntry> cityKb) {
        String n = norm(mentionTitle);
        if (n.isEmpty() || cityKb.isEmpty()) return null;
        for (KbCityGuideEntry e : cityKb) {
            if (e.getTitle() == null) continue;
            String en = norm(e.getTitle());
            if (en.equals(n) || en.contains(n) || (en.length() >= 3 && n.contains(en))) {
                return e;
            }
        }
        return null;
    }

    private MatchedTripContext resolveMatchingTripContext(Long ownerId, String cityName, Long activeTripId) {
        if (ownerId == null || cityName == null) return null;
        List<Trip> candidateTrips = new ArrayList<>();
        if (activeTripId != null) {
            Trip t = tripMapper.selectById(activeTripId);
            if (t != null && ownerId.equals(t.getOwnerId())) candidateTrips.add(t);
        }
        if (candidateTrips.isEmpty()) {
            candidateTrips.addAll(tripMapper.selectList(new LambdaQueryWrapper<Trip>()
                    .eq(Trip::getOwnerId, ownerId)
                    .in(Trip::getState, List.of("ACTIVE", "IN_PROGRESS", "READY"))
                    .orderByDesc(Trip::getUpdatedAt)));
        }
        for (Trip t : candidateTrips) {
            TripVersion ver = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                    .eq(TripVersion::getTripId, t.getId())
                    .eq(TripVersion::getVersionNo, t.getCurrentVersion()));
            if (ver == null) continue;
            List<CityStop> stops = cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                    .eq(CityStop::getTripVersionId, ver.getId()));
            for (CityStop s : stops) {
                if ("ORIGIN".equalsIgnoreCase(s.getRole()) || "RETURN".equalsIgnoreCase(s.getRole())) continue;
                if (cityName.equals(normalizeCityName(s.resolvedParentCity())) || cityName.equals(normalizeCityName(s.getDisplayName()))) {
                    List<DayPlan> days = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                            .eq(DayPlan::getTripVersionId, ver.getId())
                            .eq(DayPlan::getNodeKey, s.getNodeKey())
                            .orderByAsc(DayPlan::getDayIndex));
                    return new MatchedTripContext(t.getId(), s.getNodeKey(), days);
                }
            }
        }
        return null;
    }

    private WishlistItemVO toVO(UserWishlistItem row) {
        return WishlistItemVO.builder()
                .id(String.valueOf(row.getId()))
                .cityName(row.getCityName())
                .title(row.getTitle())
                .category(row.getCategory())
                .address(row.getAddress())
                .latitude(row.getLatitude())
                .longitude(row.getLongitude())
                .sourcePlatform(row.getSourcePlatform())
                .sourceExcerpt(row.getSourceExcerpt())
                .status(row.getStatus())
                .createdAt(row.getCreatedAt() != null ? row.getCreatedAt().toString() : null)
                .build();
    }

    private String normalizeCityName(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String clean = raw.trim().replace("市", "");
        return clean.isBlank() ? null : clean;
    }

    private String inferCategory(String poiType, String title) {
        String t = title == null ? "" : title;
        if ("FOOD_LANDMARK".equalsIgnoreCase(poiType) || t.contains("火锅") || t.contains("小吃")
                || t.contains("美食") || t.contains("餐厅") || t.contains("面馆") || t.contains("夜市")) {
            return "FOOD";
        }
        if (t.contains("咖啡") || t.contains("茶馆") || t.contains("甜品") || t.contains("酒吧")) {
            return "CAFE";
        }
        return "SPOT";
    }

    private String normalizeCategory(String cat, String title) {
        if (cat != null) {
            String u = cat.trim().toUpperCase(Locale.ROOT);
            if (Set.of("SPOT", "FOOD", "CAFE", "PHOTO", "SHOP").contains(u)) return u;
        }
        return inferCategory(null, title);
    }

    private String shortMatchKey(String title) {
        String s = title.replaceAll("[（(].*?[)）]", "").trim();
        if (s.contains("与")) s = s.substring(0, s.indexOf("与")).trim();
        if (s.contains("/")) s = s.substring(0, s.indexOf("/")).trim();
        return s.replace("民俗风貌区", "").replace("传统风貌区", "").replace("旅游区", "").trim();
    }

    private String norm(String raw) {
        if (raw == null) return "";
        return raw.trim().replaceAll("[\\s·\\-/()（）]", "").toLowerCase(Locale.ROOT);
    }

    private record RawMention(String title, String city, String category, String note) {}
    private record MatchedTripContext(Long tripId, String nodeKey, List<DayPlan> days) {}
    public record SaveSpotInput(String title, String cityName, String category, String address,
                                Double latitude, Double longitude, String note, Long matchedKbPoiId) {}
}
