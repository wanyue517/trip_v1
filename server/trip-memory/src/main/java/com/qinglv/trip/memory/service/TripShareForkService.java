package com.qinglv.trip.memory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.HashUtil;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.domain.entity.TripVersion;
import com.qinglv.trip.itinerary.mapper.CityStopMapper;
import com.qinglv.trip.itinerary.mapper.DayPlanMapper;
import com.qinglv.trip.itinerary.mapper.PlanItemMapper;
import com.qinglv.trip.itinerary.mapper.TransportLegMapper;
import com.qinglv.trip.itinerary.mapper.TripMapper;
import com.qinglv.trip.itinerary.mapper.TripVersionMapper;
import com.qinglv.trip.itinerary.service.CityPlanService;
import com.qinglv.trip.itinerary.service.TripService;
import com.qinglv.trip.itinerary.vo.CityGuideVO;
import com.qinglv.trip.itinerary.vo.DayPlanVO;
import com.qinglv.trip.itinerary.vo.PlanItemVO;
import com.qinglv.trip.itinerary.vo.TripDetailVO;
import com.qinglv.trip.planning.domain.model.PlanLeg;
import com.qinglv.trip.planning.domain.model.PlanNode;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.service.RouteOptimizerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Unified Trip / Route / City-Guide Sharing & Forking Service:
 * - Auto-detects TRIP_FULL (all playable stops have day plans) vs TRIP_PLAN when sharing a trip.
 * - Produces sanitized read-only snapshots (never exposing personal ticket/hotel bookings).
 * - Supports DIRECT fork (same origin or user opts to keep original) and ADAPT_ORIGIN fork
 *   (re-routes intercity transport from user's origin via RouteOptimizerService, preserves
 *   curated POIs as seeds, and re-aligns arrival/departure hubs & time windows via CityPlanService).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TripShareForkService {

    private static final Set<String> VALID_VISIBILITIES = Set.of("PUBLIC", "TRIP_MEMBERS", "PRIVATE");

    private final JdbcTemplate jdbcTemplate;
    private final JsonCodec jsonCodec;
    private final SocialMomentService socialMomentService;
    private final TripService tripService;
    private final CityPlanService cityPlanService;
    private final RouteOptimizerService routeOptimizerService;
    private final TripMapper tripMapper;
    private final TripVersionMapper versionMapper;
    private final CityStopMapper cityStopMapper;
    private final TransportLegMapper transportLegMapper;
    private final DayPlanMapper dayPlanMapper;
    private final PlanItemMapper planItemMapper;

    @Transactional
    public Map<String, Object> shareTrip(Long userId, String authorName, Long tripId, Map<String, Object> body) {
        TripDetailVO detail = tripService.getTripDetail(userId, tripId);
        TripVersion version = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                .eq(TripVersion::getTripId, tripId)
                .orderByDesc(TripVersion::getVersionNo)
                .last("LIMIT 1"));
        if (version == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程版本不存在");
        }

        List<CityStop> stops = cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, version.getId())
                .orderByAsc(CityStop::getSeq));
        List<TransportLeg> legs = transportLegMapper.selectList(new LambdaQueryWrapper<TransportLeg>()
                .eq(TransportLeg::getTripVersionId, version.getId())
                .orderByAsc(TransportLeg::getId));

        String originCity = stops.stream()
                .filter(s -> "ORIGIN".equalsIgnoreCase(s.getRole()))
                .map(CityStop::getDisplayName)
                .findFirst().orElse(null);

        List<CityStop> playableStops = stops.stream()
                .filter(s -> !"ORIGIN".equalsIgnoreCase(s.getRole()) && !"RETURN".equalsIgnoreCase(s.getRole()))
                .toList();

        int stopsWithGuide = 0;
        List<Map<String, Object>> snapStops = new ArrayList<>();
        for (CityStop s : stops) {
            Map<String, Object> sm = new LinkedHashMap<>();
            sm.put("nodeKey", s.getNodeKey());
            sm.put("seq", s.getSeq());
            sm.put("cityCode", s.getCityCode());
            sm.put("displayName", s.getDisplayName());
            sm.put("nodeType", s.getNodeType());
            sm.put("parentCityName", s.getParentCityName());
            sm.put("province", s.getProvince());
            sm.put("role", s.getRole());
            sm.put("stayNights", s.getStayNights());
            sm.put("latitude", s.getLatitude());
            sm.put("longitude", s.getLongitude());
            sm.put("highlights", parseStringList(s.getHighlightsJson()));

            boolean isPlayable = !"ORIGIN".equalsIgnoreCase(s.getRole()) && !"RETURN".equalsIgnoreCase(s.getRole());
            List<Map<String, Object>> dayPlanMaps = new ArrayList<>();
            if (isPlayable) {
                List<DayPlan> dps = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                        .eq(DayPlan::getTripVersionId, version.getId())
                        .eq(DayPlan::getNodeKey, s.getNodeKey())
                        .orderByAsc(DayPlan::getDayIndex));
                if (!dps.isEmpty()) {
                    stopsWithGuide++;
                    for (DayPlan dp : dps) {
                        List<PlanItem> items = planItemMapper.selectList(new LambdaQueryWrapper<PlanItem>()
                                .eq(PlanItem::getDayPlanId, dp.getId())
                                .orderByAsc(PlanItem::getSeq));
                        dayPlanMaps.add(toSanitizedDayPlanMap(dp, items));
                    }
                }
            }
            sm.put("dayPlans", dayPlanMaps);
            snapStops.add(sm);
        }

        List<Map<String, Object>> snapLegs = new ArrayList<>();
        for (TransportLeg l : legs) {
            Map<String, Object> lm = new LinkedHashMap<>();
            lm.put("legKey", l.getLegKey());
            lm.put("fromNodeKey", l.getFromNodeKey());
            lm.put("toNodeKey", l.getToNodeKey());
            lm.put("fromName", l.getFromName());
            lm.put("toName", l.getToName());
            lm.put("mode", l.getMode());
            lm.put("fromStation", l.getFromStation());
            lm.put("toStation", l.getToStation());
            lm.put("fromHubLat", l.getFromHubLat());
            lm.put("fromHubLng", l.getFromHubLng());
            lm.put("toHubLat", l.getToHubLat());
            lm.put("toHubLng", l.getToHubLng());
            lm.put("durationMin", l.getDurationMin());
            lm.put("priceMin", l.getPriceMin());
            lm.put("priceMax", l.getPriceMax());
            snapLegs.add(lm);
        }

        boolean isFull = !playableStops.isEmpty() && stopsWithGuide >= playableStops.size();
        String postType = isFull ? "TRIP_FULL" : "TRIP_PLAN";
        String firstCity = !playableStops.isEmpty() ? playableStops.get(0).getDisplayName() : originCity;
        int totalDays = detail.getTotalDays() > 0 ? detail.getTotalDays() : Math.max(1, playableStops.size() * 2);
        String displayTripName = (detail.getThemeName() != null && !detail.getThemeName().isBlank())
                ? detail.getThemeName() : detail.getTitle();
        String summaryTag = isFull ? displayTripName : (displayTripName + " · 路线规划");

        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("postType", postType);
        snapshot.put("title", detail.getTitle());
        snapshot.put("originCity", originCity);
        snapshot.put("totalDays", totalDays);
        snapshot.put("routeTopology", detail.getRouteTopology());
        snapshot.put("themeName", detail.getThemeName());
        snapshot.put("themeColorHex", detail.getThemeColorHex());
        snapshot.put("stops", snapStops);
        snapshot.put("legs", snapLegs);

        String userNote = str(body != null ? body.get("content") : null);
        if (userNote.isBlank()) {
            String cityChain = playableStops.stream().map(CityStop::getDisplayName).reduce((a, b) -> a + " → " + b).orElse(detail.getTitle());
            userNote = detail.getTitle() + " · " + cityChain;
        }
        String visibility = normalizeVisibility(body != null ? body.get("visibility") : null);
        String coverUrl = resolveCoverUrl(str(body != null ? body.get("coverUrl") : null),
                detail.getThemeIllustrationUrl(), firstCity);

        Long postId = insertSharePost(userId, authorName, postType, tripId, null,
                firstCity, originCity, detail.getTitle(), userNote, coverUrl, summaryTag, visibility, snapshot);
        return socialMomentService.getPostDetail(userId, postId);
    }

    @Transactional
    public Map<String, Object> shareCityGuide(Long userId, String authorName, Map<String, Object> body) {
        Long tripId = toLong(body.get("tripId"));
        String nodeKey = str(body.get("nodeKey"));
        if (tripId == null || nodeKey.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "缺少行程或城市节点参数");
        }

        TripDetailVO detail = tripService.getTripDetail(userId, tripId);
        CityGuideVO guide = cityPlanService.getCityGuide(userId, tripId, nodeKey);
        if (guide.getDays() == null || guide.getDays().isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先生成该城市的每日攻略后再分享");
        }

        String originCity = detail.getStops() == null ? null : detail.getStops().stream()
                .filter(s -> "ORIGIN".equalsIgnoreCase(s.getRole()))
                .map(s -> s.getDisplayName())
                .findFirst().orElse(null);

        String arrivalHub = detail.getLegs() == null ? null : detail.getLegs().stream()
                .filter(l -> nodeKey.equals(l.getToNodeKey()))
                .map(l -> l.getToStation())
                .findFirst().orElse(null);
        String departureHub = detail.getLegs() == null ? null : detail.getLegs().stream()
                .filter(l -> nodeKey.equals(l.getFromNodeKey()))
                .map(l -> l.getFromStation())
                .findFirst().orElse(null);

        List<Map<String, Object>> dayPlanMaps = new ArrayList<>();
        List<String> poiSeeds = new ArrayList<>();
        for (DayPlanVO dp : guide.getDays()) {
            Map<String, Object> dm = new LinkedHashMap<>();
            dm.put("dayIndex", dp.getDayIndex());
            dm.put("summary", dp.getSummary());
            List<Map<String, Object>> itemMaps = new ArrayList<>();
            if (dp.getItems() != null) {
                for (PlanItemVO it : dp.getItems()) {
                    if ("HOTEL".equalsIgnoreCase(it.getType())) continue; // strip personal hotel
                    Map<String, Object> im = new LinkedHashMap<>();
                    im.put("type", it.getType());
                    im.put("poiType", it.getPoiType());
                    im.put("title", it.getTitle());
                    im.put("startsAt", it.getStartsAt());
                    im.put("endsAt", it.getEndsAt());
                    im.put("durationMin", it.getDurationMin());
                    im.put("latitude", it.getLatitude());
                    im.put("longitude", it.getLongitude());
                    im.put("locked", it.isLocked());
                    itemMaps.add(im);
                    if (!"ARRIVAL".equalsIgnoreCase(it.getType()) && !"DEPARTURE".equalsIgnoreCase(it.getType())
                            && !"TRANSIT".equalsIgnoreCase(it.getType()) && it.getTitle() != null && !it.getTitle().isBlank()) {
                        poiSeeds.add(it.getTitle());
                    }
                }
            }
            dm.put("items", itemMaps);
            dayPlanMaps.add(dm);
        }

        int daysCount = guide.getDays().size();
        String cityName = guide.getCityName();
        String summaryTag = cityName;

        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("postType", "CITY_GUIDE");
        snapshot.put("title", cityName + " " + daysCount + "日深度攻略");
        snapshot.put("cityName", cityName);
        snapshot.put("nodeKey", nodeKey);
        snapshot.put("originCity", originCity);
        snapshot.put("totalDays", daysCount);
        snapshot.put("arrivalHub", arrivalHub);
        snapshot.put("departureHub", departureHub);
        snapshot.put("poiSeeds", new ArrayList<>(new LinkedHashSet<>(poiSeeds)));
        snapshot.put("dayPlans", dayPlanMaps);

        String userNote = str(body.get("content"));
        if (userNote.isBlank()) {
            String topPois = poiSeeds.stream().distinct().limit(4).reduce((a, b) -> a + " · " + b).orElse(cityName);
            userNote = cityName + daysCount + "日攻略：" + topPois;
        }
        String visibility = normalizeVisibility(body.get("visibility"));
        String coverUrl = resolveCoverUrl(str(body.get("coverUrl")), detail.getThemeIllustrationUrl(), cityName);

        Long postId = insertSharePost(userId, authorName, "CITY_GUIDE", tripId, nodeKey,
                cityName, originCity, cityName + daysCount + "日攻略", userNote, coverUrl, summaryTag, visibility, snapshot);
        return socialMomentService.getPostDetail(userId, postId);
    }

    public Map<String, Object> previewForkOptions(Long userId, Long postId, Map<String, Object> body) {
        Map<String, Object> postRow = requireSharePost(postId);
        Map<String, Object> snapshot = parseSnapshot(postRow);
        String postType = String.valueOf(postRow.get("post_type"));
        String originCity = str(body.get("originCity")).replace("市", "").trim();
        if (originCity.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请指定当前出发城市");
        }

        List<String> targetCities = extractPlayableCities(postType, snapshot);
        if (targetCities.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该分享快照缺少有效目的地城市");
        }

        Integer customDays = toInt(body.get("customDays"));
        boolean extendDay = Boolean.TRUE.equals(body.get("extendDayOnLateArrival"));
        int baseDays = customDays != null && customDays > 0
                ? customDays
                : toIntOrDefault(snapshot.get("totalDays"), Math.max(2, targetCities.size() * 2));
        int effectiveDays = extendDay ? baseDays + 1 : baseDays;

        TravelIntent intent = buildForkIntent(originCity, targetCities, effectiveDays);
        List<PlanPayload> candidates = routeOptimizerService.generateCandidates(intent, 1);

        String origFirstHub = extractOriginalFirstArrivalHub(postType, snapshot);
        List<Map<String, Object>> optionViews = new ArrayList<>();
        for (int i = 0; i < Math.min(3, candidates.size()); i++) {
            PlanPayload cand = candidates.get(i);
            PlanLeg firstLeg = (cand.getLegs() != null && !cand.getLegs().isEmpty()) ? cand.getLegs().get(0) : null;
            String newHub = firstLeg != null ? firstLeg.getToStation() : null;
            int firstDurMin = firstLeg != null && firstLeg.getDurationMinutes() != null ? firstLeg.getDurationMinutes() : 120;
            boolean hubChanged = origFirstHub != null && !origFirstHub.isBlank()
                    && newHub != null && !newHub.isBlank() && !origFirstHub.equals(newHub);
            boolean lateArrivalRisk = firstDurMin >= 300; // >= 5h intercity travel often shifts Day 1 window

            Map<String, Object> opt = new LinkedHashMap<>();
            opt.put("optionIndex", i);
            opt.put("strategyLabel", cand.getStrategyLabel() != null ? cand.getStrategyLabel() : ("方案 " + (i + 1)));
            opt.put("title", cand.getTitle());
            opt.put("totalDays", cand.getTotalDays());
            opt.put("budgetMin", cand.getBudget() != null ? cand.getBudget().getTotalMin() : null);
            opt.put("budgetMax", cand.getBudget() != null ? cand.getBudget().getTotalMax() : null);
            opt.put("firstArrivalHub", newHub);
            opt.put("firstArrivalMode", firstLeg != null ? firstLeg.getMode() : null);
            opt.put("firstLegDurationMin", firstDurMin);
            opt.put("origFirstHub", origFirstHub);
            opt.put("hubChanged", hubChanged);
            opt.put("lateArrivalRisk", lateArrivalRisk);
            opt.put("nodes", cand.getNodes());
            opt.put("legs", cand.getLegs());
            optionViews.add(opt);
        }

        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("postId", String.valueOf(postId));
        resp.put("postType", postType);
        resp.put("originCity", originCity);
        resp.put("originalOriginCity", snapshot.get("originCity"));
        resp.put("baseDays", baseDays);
        resp.put("effectiveDays", effectiveDays);
        resp.put("options", optionViews);
        return resp;
    }

    @Transactional
    public TripDetailVO forkShareToMyTrip(Long userId, Long postId, Map<String, Object> body) {
        Map<String, Object> postRow = requireSharePost(postId);
        Map<String, Object> snapshot = parseSnapshot(postRow);
        String postType = String.valueOf(postRow.get("post_type"));
        String mode = str(body != null ? body.get("mode") : null).toUpperCase();
        if (mode.isBlank()) {
            mode = "CITY_GUIDE".equals(postType) ? "ADAPT_ORIGIN" : "DIRECT";
        }

        jdbcTemplate.update("UPDATE social_post SET fork_count = fork_count + 1 WHERE id = ?", postId);

        if ("DIRECT".equals(mode) && !"CITY_GUIDE".equals(postType)) {
            return createTripDirectlyFromSnapshot(userId, postType, snapshot);
        }

        // ADAPT_ORIGIN: re-route from user's origin city & re-align city guides to new arrival/departure hubs
        String originCity = str(body != null ? body.get("originCity") : null).replace("市", "").trim();
        if (originCity.isBlank()) {
            originCity = str(snapshot.get("originCity"));
        }
        if (originCity.isBlank()) originCity = "西安";

        List<String> targetCities = extractPlayableCities(postType, snapshot);
        Integer customDays = toInt(body != null ? body.get("customDays") : null);
        boolean extendDay = body != null && Boolean.TRUE.equals(body.get("extendDayOnLateArrival"));
        int baseDays = customDays != null && customDays > 0
                ? customDays
                : toIntOrDefault(snapshot.get("totalDays"), Math.max(2, targetCities.size() * 2));
        int effectiveDays = extendDay ? baseDays + 1 : baseDays;
        int optionIndex = toIntOrDefault(body != null ? body.get("optionIndex") : null, 0);

        TravelIntent intent = buildForkIntent(originCity, targetCities, effectiveDays);
        List<PlanPayload> candidates = routeOptimizerService.generateCandidates(intent, 1);
        if (candidates.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "暂未找到从" + originCity + "出发的合适城际衔接方案");
        }
        PlanPayload chosen = candidates.get(Math.max(0, Math.min(optionIndex, candidates.size() - 1)));

        // Collect curated POI seeds per city from snapshot (or user's edited customPois for CITY_GUIDE)
        Map<String, List<String>> poiSeedsByCity = collectCuratedPoiSeeds(postType, snapshot, body);

        TripDetailVO created = materializeTripFromPayload(userId, chosen,
                "套用分享：" + str(snapshot.get("title")), poiSeedsByCity);

        // For TRIP_FULL or CITY_GUIDE, re-align each playable city's day plan against the new arrival/departure hubs & time windows
        if ("TRIP_FULL".equals(postType) || "CITY_GUIDE".equals(postType)) {
            Long newTripId = Long.parseLong(created.getTripId());
            if (created.getStops() != null) {
                for (var stop : created.getStops()) {
                    if ("ORIGIN".equalsIgnoreCase(stop.getRole()) || "RETURN".equalsIgnoreCase(stop.getRole())) continue;
                    try {
                        cityPlanService.generateCityGuide(userId, newTripId, stop.getNodeKey(), "MODERATE");
                    } catch (Exception ex) {
                        log.warn("Auto re-align city guide skipped for stop {}: {}", stop.getDisplayName(), ex.getMessage());
                    }
                }
            }
            return tripService.getTripDetail(userId, newTripId);
        }
        return created;
    }

    // ==================== Internal Helpers ====================

    private TripDetailVO createTripDirectlyFromSnapshot(Long userId, String postType, Map<String, Object> snapshot) {
        Instant now = Instant.now();
        Trip trip = new Trip();
        trip.setId(IdGenerator.nextId());
        trip.setOwnerId(userId);
        String title = str(snapshot.get("title"));
        trip.setTitle(title.isBlank() ? "我的旅行计划" : title);
        trip.setState("READY");
        trip.setActivePhase("NOT_STARTED");
        trip.setTimezone("Asia/Shanghai");
        trip.setCurrentVersion(1);
        trip.setTotalDays(toIntOrDefault(snapshot.get("totalDays"), 3));
        trip.setThemeName(emptyToNull(str(snapshot.get("themeName"))));
        trip.setThemeColorHex(emptyToNull(str(snapshot.get("themeColorHex"))));
        String topology = str(snapshot.get("routeTopology"));
        trip.setRouteTopology(topology.isBlank() ? "OUT_AND_BACK" : topology);
        trip.setIdempotencyKey("fork_" + UUID.randomUUID());
        trip.setCreatedAt(now);
        trip.setUpdatedAt(now);
        tripMapper.insert(trip);

        TripVersion version = new TripVersion();
        version.setId(IdGenerator.nextId());
        version.setTripId(trip.getId());
        version.setVersionNo(1);
        version.setBaseVersionNo(0);
        version.setActorId(userId);
        version.setReason("直接保存分享行程");
        version.setSnapshotHash(HashUtil.sha256Hex(jsonCodec.toJson(snapshot)));
        version.setCreatedAt(now);
        versionMapper.insert(version);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> stops = snapshot.get("stops") instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
        int seq = 1;
        for (Map<String, Object> sm : stops) {
            CityStop stop = new CityStop();
            stop.setId(IdGenerator.nextId());
            stop.setTripVersionId(version.getId());
            stop.setNodeKey(str(sm.get("nodeKey")));
            stop.setSeq(toIntOrDefault(sm.get("seq"), seq++));
            stop.setCityCode(emptyToNull(str(sm.get("cityCode"))));
            stop.setDisplayName(str(sm.get("displayName")));
            String nt = str(sm.get("nodeType"));
            stop.setNodeType(nt.isBlank() ? "CITY" : nt);
            String pc = str(sm.get("parentCityName"));
            stop.setParentCityName(pc.isBlank() ? stop.getDisplayName() : pc);
            stop.setProvince(emptyToNull(str(sm.get("province"))));
            stop.setRole(str(sm.get("role")));
            stop.setSource("FORK");
            stop.setRequired(true);
            stop.setStayNights(toIntOrDefault(sm.get("stayNights"), 1));
            stop.setLatitude(toDouble(sm.get("latitude")));
            stop.setLongitude(toDouble(sm.get("longitude")));
            stop.setCrs("GCJ02");
            stop.setHighlightsJson(jsonCodec.toJson(sm.get("highlights") instanceof List<?> hl ? hl : List.of()));
            cityStopMapper.insert(stop);

            // Clone sanitized DayPlans + PlanItems when TRIP_FULL
            if ("TRIP_FULL".equals(postType) && sm.get("dayPlans") instanceof List<?> dpList && !dpList.isEmpty()) {
                for (Object dpObj : dpList) {
                    if (!(dpObj instanceof Map<?, ?> dpMap)) continue;
                    DayPlan dp = new DayPlan();
                    dp.setId(IdGenerator.nextId());
                    dp.setTripVersionId(version.getId());
                    dp.setNodeKey(stop.getNodeKey());
                    dp.setDayIndex(toIntOrDefault(dpMap.get("dayIndex"), 1));
                    dp.setSummary(str(dpMap.get("summary")));
                    dp.setAvailableFrom(emptyToNull(str(dpMap.get("availableFrom"))));
                    dp.setAvailableTo(emptyToNull(str(dpMap.get("availableTo"))));
                    dayPlanMapper.insert(dp);

                    if (dpMap.get("items") instanceof List<?> items) {
                        int itemSeq = 1;
                        for (Object iObj : items) {
                            if (!(iObj instanceof Map<?, ?> im)) continue;
                            PlanItem pi = new PlanItem();
                            pi.setId(IdGenerator.nextId());
                            pi.setDayPlanId(dp.getId());
                            pi.setItemKey("item_" + itemSeq + "_" + (pi.getId() % 10000));
                            pi.setSeq(itemSeq++);
                            pi.setType(str(im.get("type")).isBlank() ? "SPOT" : str(im.get("type")));
                            pi.setPoiType(emptyToNull(str(im.get("poiType"))));
                            pi.setTitle(str(im.get("title")));
                            pi.setStartsAt(emptyToNull(str(im.get("startsAt"))));
                            pi.setEndsAt(emptyToNull(str(im.get("endsAt"))));
                            pi.setDurationMin(toInt(im.get("durationMin")));
                            pi.setLatitude(toDouble(im.get("latitude")));
                            pi.setLongitude(toDouble(im.get("longitude")));
                            pi.setLocked(Boolean.TRUE.equals(im.get("locked")));
                            pi.setOptionalItem(false);
                            planItemMapper.insert(pi);
                        }
                    }
                }
            }
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> legs = snapshot.get("legs") instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
        for (Map<String, Object> lm : legs) {
            TransportLeg leg = new TransportLeg();
            leg.setId(IdGenerator.nextId());
            leg.setTripVersionId(version.getId());
            leg.setLegKey(str(lm.get("legKey")));
            leg.setFromNodeKey(str(lm.get("fromNodeKey")));
            leg.setToNodeKey(str(lm.get("toNodeKey")));
            leg.setFromName(str(lm.get("fromName")));
            leg.setToName(str(lm.get("toName")));
            leg.setMode(str(lm.get("mode")));
            leg.setFromStation(emptyToNull(str(lm.get("fromStation"))));
            leg.setToStation(emptyToNull(str(lm.get("toStation"))));
            leg.setFromHubLat(toDouble(lm.get("fromHubLat")));
            leg.setFromHubLng(toDouble(lm.get("fromHubLng")));
            leg.setToHubLat(toDouble(lm.get("toHubLat")));
            leg.setToHubLng(toDouble(lm.get("toHubLng")));
            leg.setDurationMin(toInt(lm.get("durationMin")));
            leg.setPriceMin(toBigDecimal(lm.get("priceMin")));
            leg.setPriceMax(toBigDecimal(lm.get("priceMax")));
            transportLegMapper.insert(leg);
        }

        return tripService.getTripDetail(userId, trip.getId());
    }

    private TripDetailVO materializeTripFromPayload(Long userId, PlanPayload payload, String reason,
                                                    Map<String, List<String>> poiSeedsByCity) {
        Instant now = Instant.now();
        Trip trip = new Trip();
        trip.setId(IdGenerator.nextId());
        trip.setOwnerId(userId);
        trip.setTitle(payload.getTitle() != null && !payload.getTitle().isBlank() ? payload.getTitle() : "我的定制行程");
        trip.setState("READY");
        trip.setActivePhase("NOT_STARTED");
        trip.setTimezone("Asia/Shanghai");
        trip.setCurrentVersion(1);
        trip.setStartDate(payload.getStartDate() != null ? LocalDate.parse(payload.getStartDate()) : null);
        trip.setEndDate(payload.getEndDate() != null ? LocalDate.parse(payload.getEndDate()) : null);
        trip.setTotalDays(payload.getTotalDays());
        if (payload.getBudget() != null) {
            trip.setBudgetMin(payload.getBudget().getTotalMin());
            trip.setBudgetMax(payload.getBudget().getTotalMax());
        }
        trip.setThemeName(payload.getThemeName());
        trip.setThemeIllustrationUrl(payload.getThemeIllustrationUrl());
        trip.setThemeColorHex(payload.getThemeColorHex());
        trip.setRouteTopology(payload.getRouteTopology() != null ? payload.getRouteTopology() : "OUT_AND_BACK");
        trip.setIdempotencyKey("fork_adapt_" + UUID.randomUUID());
        trip.setCreatedAt(now);
        trip.setUpdatedAt(now);
        tripMapper.insert(trip);

        TripVersion version = new TripVersion();
        version.setId(IdGenerator.nextId());
        version.setTripId(trip.getId());
        version.setVersionNo(1);
        version.setBaseVersionNo(0);
        version.setActorId(userId);
        version.setReason(reason);
        version.setSnapshotHash(HashUtil.sha256Hex(jsonCodec.toJson(payload)));
        version.setCreatedAt(now);
        versionMapper.insert(version);

        int seq = 1;
        for (PlanNode node : payload.getNodes()) {
            CityStop stop = new CityStop();
            stop.setId(IdGenerator.nextId());
            stop.setTripVersionId(version.getId());
            stop.setNodeKey(node.getKey());
            stop.setSeq(seq++);
            stop.setCityCode(node.getCityCode());
            stop.setDisplayName(node.getName());
            stop.setNodeType(node.getNodeType() != null && !node.getNodeType().isBlank() ? node.getNodeType() : "CITY");
            stop.setParentCityName(node.getParentCityName() != null && !node.getParentCityName().isBlank()
                    ? node.getParentCityName() : node.getName());
            stop.setProvince(node.getProvince());
            stop.setRole(node.getRole());
            stop.setSource("FORK_ADAPT");
            stop.setRequired(true);
            stop.setStayNights(node.getStayNights());
            stop.setLatitude(node.getLatitude());
            stop.setLongitude(node.getLongitude());
            stop.setCrs(node.getCrs());

            List<String> seeds = poiSeedsByCity.get(normalizeCity(node.getName()));
            if (seeds == null) seeds = poiSeedsByCity.get(normalizeCity(node.getParentCityName()));
            List<String> mergedHighlights = (seeds != null && !seeds.isEmpty())
                    ? seeds
                    : (node.getHighlights() == null ? List.of() : node.getHighlights());
            stop.setHighlightsJson(jsonCodec.toJson(mergedHighlights));
            cityStopMapper.insert(stop);
        }

        for (PlanLeg leg : payload.getLegs()) {
            TransportLeg entity = new TransportLeg();
            entity.setId(IdGenerator.nextId());
            entity.setTripVersionId(version.getId());
            entity.setLegKey(leg.getKey());
            entity.setFromNodeKey(leg.getFromKey());
            entity.setToNodeKey(leg.getToKey());
            entity.setFromName(leg.getFromName());
            entity.setToName(leg.getToName());
            entity.setMode(leg.getMode());
            entity.setFromStation(leg.getFromStation());
            entity.setToStation(leg.getToStation());
            entity.setFromHubLat(leg.getFromHubLat());
            entity.setFromHubLng(leg.getFromHubLng());
            entity.setToHubLat(leg.getToHubLat());
            entity.setToHubLng(leg.getToHubLng());
            entity.setFromAccessMin(leg.getFromAccessMin());
            entity.setFromAccessCost(leg.getFromAccessCost());
            entity.setToAccessMin(leg.getToAccessMin());
            entity.setToAccessCost(leg.getToAccessCost());
            entity.setHubNote(leg.getHubNote());
            entity.setDurationMin(leg.getDurationMinutes());
            entity.setPriceMin(leg.getPriceMin());
            entity.setPriceMax(leg.getPriceMax());
            entity.setVerification(leg.getVerification());
            entity.setGeometryType(leg.getGeometryType());
            transportLegMapper.insert(entity);
        }

        return tripService.getTripDetail(userId, trip.getId());
    }

    private TravelIntent buildForkIntent(String originCity, List<String> targetCities, int totalDays) {
        TravelIntent intent = new TravelIntent();
        intent.setOrigin(originCity);
        intent.setMustVisit(targetCities);
        intent.setDays(Math.max(2, Math.min(totalDays, 15)));
        intent.setTravelers(1);
        intent.setReturnMode("ROUND_TRIP");
        intent.setPace("MODERATE");
        return intent;
    }

    private Long insertSharePost(Long authorId, String authorName, String postType,
                                 Long tripId, String refStopNodeKey,
                                 String cityName, String originCity,
                                 String title, String content, String coverUrl,
                                 String summaryTag, String visibility, Map<String, Object> snapshot) {
        Long postId = IdGenerator.nextId();
        String displayAuthor = (authorName != null && !authorName.isBlank()) ? authorName : ("旅友" + (authorId % 10000));
        String normCity = cityName != null ? cityName.replace("市", "").trim() : null;
        Long cityId = null;
        if (normCity != null && !normCity.isBlank()) {
            List<Map<String, Object>> cities = jdbcTemplate.queryForList(
                    "SELECT id FROM kb_city_profile WHERE city_name = ? LIMIT 1", normCity);
            if (!cities.isEmpty()) {
                cityId = ((Number) cities.get(0).get("id")).longValue();
            }
        }
        String snapshotJson = jsonCodec.toJson(snapshot);

        jdbcTemplate.update("""
                INSERT INTO social_post
                  (id, post_type, author_id, author_name, trip_id, ref_stop_node_key,
                   city_id, city_name, origin_city_name, title, content, media_type,
                   cover_url, summary_tag, snapshot_json, visibility, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PUBLISHED', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """,
                postId, postType, authorId, displayAuthor, tripId, emptyToNull(refStopNodeKey),
                cityId, emptyToNull(normCity), emptyToNull(originCity != null ? originCity.replace("市", "").trim() : null),
                emptyToNull(title), content, coverUrl != null ? "IMAGE" : "TEXT",
                emptyToNull(coverUrl), emptyToNull(summaryTag), snapshotJson, visibility);
        return postId;
    }

    private Map<String, Object> toSanitizedDayPlanMap(DayPlan dp, List<PlanItem> items) {
        Map<String, Object> dm = new LinkedHashMap<>();
        dm.put("dayIndex", dp.getDayIndex());
        dm.put("summary", dp.getSummary());
        dm.put("availableFrom", dp.getAvailableFrom());
        dm.put("availableTo", dp.getAvailableTo());
        List<Map<String, Object>> list = new ArrayList<>();
        for (PlanItem it : items) {
            if ("HOTEL".equalsIgnoreCase(it.getType())) continue; // strip private hotel bookings
            Map<String, Object> im = new LinkedHashMap<>();
            im.put("type", it.getType());
            im.put("poiType", it.getPoiType());
            im.put("title", it.getTitle());
            im.put("startsAt", it.getStartsAt());
            im.put("endsAt", it.getEndsAt());
            im.put("durationMin", it.getDurationMin());
            im.put("latitude", it.getLatitude());
            im.put("longitude", it.getLongitude());
            im.put("locked", Boolean.TRUE.equals(it.getLocked()));
            list.add(im);
        }
        dm.put("items", list);
        return dm;
    }

    private Map<String, Object> requireSharePost(Long postId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT * FROM social_post WHERE id = ? AND status = 'PUBLISHED' LIMIT 1", postId);
        if (rows.isEmpty()) throw new BizException(ErrorCode.NOT_FOUND, "该分享内容不存在或已下架");
        return rows.get(0);
    }

    private Map<String, Object> parseSnapshot(Map<String, Object> postRow) {
        String raw = postRow.get("snapshot_json") != null ? String.valueOf(postRow.get("snapshot_json")) : "";
        if (raw.isBlank()) throw new BizException(ErrorCode.BAD_REQUEST, "该动态不包含可套用的行程快照");
        return jsonCodec.fromJson(raw, new TypeReference<>() {});
    }

    private List<String> extractPlayableCities(String postType, Map<String, Object> snapshot) {
        List<String> out = new ArrayList<>();
        if ("CITY_GUIDE".equals(postType)) {
            String cn = str(snapshot.get("cityName"));
            if (!cn.isBlank()) out.add(cn);
            return out;
        }
        if (snapshot.get("stops") instanceof List<?> stops) {
            for (Object obj : stops) {
                if (!(obj instanceof Map<?, ?> m)) continue;
                String role = str(m.get("role"));
                if ("ORIGIN".equalsIgnoreCase(role) || "RETURN".equalsIgnoreCase(role)) continue;
                String name = str(m.get("displayName"));
                if (!name.isBlank()) out.add(name);
            }
        }
        return out;
    }

    private String extractOriginalFirstArrivalHub(String postType, Map<String, Object> snapshot) {
        if ("CITY_GUIDE".equals(postType)) {
            return emptyToNull(str(snapshot.get("arrivalHub")));
        }
        if (snapshot.get("legs") instanceof List<?> legs && !legs.isEmpty() && legs.get(0) instanceof Map<?, ?> first) {
            return emptyToNull(str(first.get("toStation")));
        }
        return null;
    }

    private Map<String, List<String>> collectCuratedPoiSeeds(String postType, Map<String, Object> snapshot, Map<String, Object> body) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if ("CITY_GUIDE".equals(postType)) {
            String cn = normalizeCity(str(snapshot.get("cityName")));
            List<String> custom = body != null && body.get("customPois") instanceof List<?> l
                    ? l.stream().map(this::str).filter(s -> !s.isBlank()).toList()
                    : List.of();
            if (!custom.isEmpty()) {
                out.put(cn, custom);
            } else if (snapshot.get("poiSeeds") instanceof List<?> seeds) {
                out.put(cn, seeds.stream().map(this::str).filter(s -> !s.isBlank()).toList());
            }
            return out;
        }
        if (snapshot.get("stops") instanceof List<?> stops) {
            for (Object obj : stops) {
                if (!(obj instanceof Map<?, ?> sm)) continue;
                String role = str(sm.get("role"));
                if ("ORIGIN".equalsIgnoreCase(role) || "RETURN".equalsIgnoreCase(role)) continue;
                String cn = normalizeCity(str(sm.get("displayName")));
                List<String> pois = new ArrayList<>();
                if (sm.get("dayPlans") instanceof List<?> dps) {
                    for (Object dpObj : dps) {
                        if (!(dpObj instanceof Map<?, ?> dm)) continue;
                        if (dm.get("items") instanceof List<?> items) {
                            for (Object iObj : items) {
                                if (!(iObj instanceof Map<?, ?> im)) continue;
                                String t = str(im.get("type"));
                                if ("ARRIVAL".equalsIgnoreCase(t) || "DEPARTURE".equalsIgnoreCase(t)
                                        || "TRANSIT".equalsIgnoreCase(t) || "HOTEL".equalsIgnoreCase(t)) continue;
                                String title = str(im.get("title"));
                                if (!title.isBlank()) pois.add(title);
                            }
                        }
                    }
                }
                if (!pois.isEmpty()) {
                    out.put(cn, new ArrayList<>(new LinkedHashSet<>(pois)));
                }
            }
        }
        return out;
    }

    private String resolveCoverUrl(String explicit, String fallback, String cityName) {
        if (explicit != null && !explicit.isBlank()) return explicit;
        if (fallback != null && !fallback.isBlank()) return fallback;
        if (cityName != null && !cityName.isBlank()) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT m.media_url FROM social_post p
                    INNER JOIN social_post_media m ON m.post_id = p.id
                    WHERE p.city_name = ? AND p.visibility = 'PUBLIC' AND p.status = 'PUBLISHED' AND m.media_type = 'IMAGE'
                    ORDER BY p.like_count DESC LIMIT 1
                    """, cityName.replace("市", "").trim());
            if (!rows.isEmpty() && rows.get(0).get("media_url") != null) {
                return String.valueOf(rows.get(0).get("media_url"));
            }
        }
        return null;
    }

    private List<String> parseStringList(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            return jsonCodec.fromJson(json, new TypeReference<>() {});
        } catch (Exception e) {
            return List.of();
        }
    }

    private String normalizeVisibility(Object o) {
        String v = str(o).toUpperCase();
        return VALID_VISIBILITIES.contains(v) ? v : "PUBLIC";
    }

    private String normalizeCity(String s) { return s == null ? "" : s.replace("市", "").trim(); }
    private String str(Object o) { return o == null ? "" : String.valueOf(o).trim(); }
    private String emptyToNull(String s) { return (s == null || s.isBlank()) ? null : s; }
    private Long toLong(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.longValue();
        try { return Long.parseLong(String.valueOf(o).trim()); } catch (Exception e) { return null; }
    }
    private Integer toInt(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.intValue();
        try { return Integer.parseInt(String.valueOf(o).trim()); } catch (Exception e) { return null; }
    }
    private int toIntOrDefault(Object o, int def) {
        Integer v = toInt(o);
        return v != null ? v : def;
    }
    private Double toDouble(Object o) {
        if (o == null) return null;
        if (o instanceof Number n) return n.doubleValue();
        try { return Double.parseDouble(String.valueOf(o).trim()); } catch (Exception e) { return null; }
    }
    private BigDecimal toBigDecimal(Object o) {
        if (o == null) return null;
        if (o instanceof BigDecimal bd) return bd;
        if (o instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        try { return new BigDecimal(String.valueOf(o).trim()); } catch (Exception e) { return null; }
    }
}
