package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.HashUtil;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.convert.TripConvert;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.domain.entity.TripCityHotel;
import com.qinglv.trip.itinerary.domain.entity.TripVersion;
import com.qinglv.trip.itinerary.dto.CreateTripRequest;
import com.qinglv.trip.itinerary.dto.UpdateTripRequest;
import com.qinglv.trip.itinerary.mapper.CityStopMapper;
import com.qinglv.trip.itinerary.mapper.DayPlanMapper;
import com.qinglv.trip.itinerary.mapper.HotelZoneMapper;
import com.qinglv.trip.itinerary.mapper.PlanItemMapper;
import com.qinglv.trip.itinerary.mapper.TransportLegMapper;
import com.qinglv.trip.itinerary.mapper.TripCityHotelMapper;
import com.qinglv.trip.itinerary.mapper.TripMapper;
import com.qinglv.trip.itinerary.mapper.TripVersionMapper;
import com.qinglv.trip.itinerary.vo.TripDetailVO;
import com.qinglv.trip.planning.domain.model.PlanLeg;
import com.qinglv.trip.planning.domain.model.PlanNode;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.service.PlanningJobService;
import com.qinglv.trip.planning.vo.PlanCandidateVO;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TripService {

    private final TripMapper tripMapper;
    private final TripVersionMapper versionMapper;
    private final CityStopMapper cityStopMapper;
    private final TransportLegMapper transportLegMapper;
    private final DayPlanMapper dayPlanMapper;
    private final PlanItemMapper planItemMapper;
    private final HotelZoneMapper hotelZoneMapper;
    private final TripCityHotelMapper tripCityHotelMapper;
    private final PlanningJobService planningJobService;
    private final TripConvert tripConvert;
    private final TripGuardService tripGuardService;
    private final KnowledgeBaseService knowledgeBaseService;
    private final JdbcTemplate jdbcTemplate;
    private final JsonCodec jsonCodec;

    @Transactional
    public TripDetailVO createTripFromPlan(Long ownerId, CreateTripRequest request, String idempotencyKey) {
        String key = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : "trip_" + UUID.randomUUID();

        Trip existing = tripMapper.selectOne(new LambdaQueryWrapper<Trip>()
                .eq(Trip::getOwnerId, ownerId)
                .eq(Trip::getIdempotencyKey, key));
        if (existing != null) {
            return getTripDetail(ownerId, existing.getId());
        }

        Long planId = Long.parseLong(request.getPlanId());
        PlanCandidateVO plan = planningJobService.getPlan(ownerId, planId);
        PlanPayload payload = plan.getPayload();
        Instant now = Instant.now();

        // If user confirmed replacing active trip, pause any currently ACTIVE trip atomically
        if (Boolean.TRUE.equals(request.getReplaceActiveTrip())) {
            List<Trip> activeTrips = tripMapper.selectList(new LambdaQueryWrapper<Trip>()
                    .eq(Trip::getOwnerId, ownerId)
                    .in(Trip::getState, List.of("ACTIVE", "IN_PROGRESS")));
            for (Trip active : activeTrips) {
                active.setState("PAUSED");
                active.setUpdatedAt(now);
                tripMapper.updateById(active);
            }
        }

        Trip trip = new Trip();
        trip.setId(IdGenerator.nextId());
        trip.setOwnerId(ownerId);
        trip.setTitle(request.getTitle() != null && !request.getTitle().isBlank()
                ? request.getTitle().trim()
                : payload.getTitle());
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
        trip.setSourcePlanId(planId);
        trip.setThemeName(payload.getThemeName());
        trip.setThemeIllustrationUrl(payload.getThemeIllustrationUrl());
        trip.setThemeColorHex(payload.getThemeColorHex());
        trip.setRouteTopology(payload.getRouteTopology() != null ? payload.getRouteTopology() : "OUT_AND_BACK");
        if (payload.getTravelerTags() != null && !payload.getTravelerTags().isEmpty()) {
            trip.setTravelerTagsJson(jsonCodec.toJson(payload.getTravelerTags()));
        }
        trip.setIdempotencyKey(key);
        trip.setCreatedAt(now);
        trip.setUpdatedAt(now);
        tripMapper.insert(trip);

        TripVersion version = new TripVersion();
        version.setId(IdGenerator.nextId());
        version.setTripId(trip.getId());
        version.setVersionNo(1);
        version.setBaseVersionNo(0);
        version.setActorId(ownerId);
        version.setReason("选定 AI 推荐路线：" + payload.getStrategyLabel());
        version.setSnapshotHash(HashUtil.sha256Hex(jsonCodec.toJson(payload)));
        version.setCreatedAt(now);
        versionMapper.insert(version);

        List<CityStop> savedStops = new ArrayList<>();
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
            stop.setSource(node.getSource());
            stop.setRequired(node.isRequired());
            stop.setStayNights(node.getStayNights());
            stop.setLatitude(node.getLatitude());
            stop.setLongitude(node.getLongitude());
            stop.setCrs(node.getCrs());
            stop.setHighlightsJson(jsonCodec.toJson(node.getHighlights() == null ? List.of() : node.getHighlights()));
            cityStopMapper.insert(stop);
            savedStops.add(stop);
        }

        List<TransportLeg> savedLegs = new ArrayList<>();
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
            savedLegs.add(entity);
        }

        planningJobService.markPlanSelected(ownerId, planId);
        updatePerUserDriveAffinity(ownerId, savedLegs);
        return tripConvert.toDetailVO(trip, savedStops, savedLegs);
    }

    private void updatePerUserDriveAffinity(Long ownerId, List<TransportLeg> legs) {
        if (ownerId == null || legs == null || legs.isEmpty()) return;
        boolean usedDrive = legs.stream().anyMatch(l -> "DRIVE".equalsIgnoreCase(l.getMode()));
        double sample = usedDrive ? 1.0 : 0.0;
        try {
            Double cur = jdbcTemplate.query(
                    "SELECT drive_affinity FROM user_preference WHERE user_id = ?",
                    rs -> rs.next() ? rs.getDouble(1) : null, ownerId);
            if (cur != null) {
                double updated = Math.round((cur * 0.70 + sample * 0.30) * 1000.0) / 1000.0;
                jdbcTemplate.update("UPDATE user_preference SET drive_affinity = ?, updated_at = CURRENT_TIMESTAMP WHERE user_id = ?",
                        updated, ownerId);
            } else {
                double initial = Math.round((0.15 * 0.70 + sample * 0.30) * 1000.0) / 1000.0;
                jdbcTemplate.update("INSERT INTO user_preference (user_id, drive_affinity, updated_at) VALUES (?, ?, CURRENT_TIMESTAMP)",
                        ownerId, initial);
            }
        } catch (Exception ignored) {
        }
    }

    public List<TripDetailVO> listTrips(Long ownerId, String state) {
        LambdaQueryWrapper<Trip> wrapper = new LambdaQueryWrapper<Trip>()
                .eq(Trip::getOwnerId, ownerId)
                .orderByDesc(Trip::getUpdatedAt);
        if (state != null && !state.isBlank()) {
            wrapper.eq(Trip::getState, state.trim().toUpperCase());
        }
        return tripMapper.selectList(wrapper).stream()
                .map(t -> hydrateTrip(t))
                .toList();
    }

    public TripDetailVO getTripDetail(Long ownerId, Long tripId) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        return hydrateTrip(trip);
    }

    @Transactional
    public TripDetailVO updateTrip(Long ownerId, Long tripId, UpdateTripRequest request) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        if (request.getTitle() != null && !request.getTitle().isBlank()) {
            trip.setTitle(request.getTitle().trim());
        }
        if (request.getState() != null && !request.getState().isBlank()) {
            trip.setState(request.getState().trim().toUpperCase());
        }
        if (request.getStartDate() != null && !request.getStartDate().isBlank()) {
            trip.setStartDate(LocalDate.parse(request.getStartDate().trim()));
        }
        if (request.getEndDate() != null && !request.getEndDate().isBlank()) {
            trip.setEndDate(LocalDate.parse(request.getEndDate().trim()));
        }
        if (trip.getStartDate() != null && trip.getEndDate() != null && !trip.getEndDate().isBefore(trip.getStartDate())) {
            int days = (int) java.time.temporal.ChronoUnit.DAYS.between(trip.getStartDate(), trip.getEndDate()) + 1;
            trip.setTotalDays(Math.max(1, days));
        }
        trip.setUpdatedAt(Instant.now());
        tripMapper.updateById(trip);
        return hydrateTrip(trip);
    }

    @Transactional
    public void deleteTrip(Long ownerId, Long tripId) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        List<TripVersion> versions = versionMapper.selectList(
                new LambdaQueryWrapper<TripVersion>().eq(TripVersion::getTripId, trip.getId()));
        for (TripVersion ver : versions) {
            List<DayPlan> days = dayPlanMapper.selectList(
                    new LambdaQueryWrapper<DayPlan>().eq(DayPlan::getTripVersionId, ver.getId()));
            for (DayPlan d : days) {
                planItemMapper.delete(new LambdaQueryWrapper<PlanItem>().eq(PlanItem::getDayPlanId, d.getId()));
            }
            dayPlanMapper.delete(new LambdaQueryWrapper<DayPlan>().eq(DayPlan::getTripVersionId, ver.getId()));
            hotelZoneMapper.delete(new LambdaQueryWrapper<HotelZone>().eq(HotelZone::getTripVersionId, ver.getId()));
            cityStopMapper.delete(new LambdaQueryWrapper<CityStop>().eq(CityStop::getTripVersionId, ver.getId()));
            transportLegMapper.delete(new LambdaQueryWrapper<TransportLeg>().eq(TransportLeg::getTripVersionId, ver.getId()));
        }
        versionMapper.delete(new LambdaQueryWrapper<TripVersion>().eq(TripVersion::getTripId, trip.getId()));
        tripCityHotelMapper.delete(new LambdaQueryWrapper<TripCityHotel>().eq(TripCityHotel::getTripId, trip.getId()));
        try {
            jdbcTemplate.update("DELETE FROM trip_checklist_item WHERE trip_id = ?", trip.getId());
            jdbcTemplate.update("DELETE FROM trip_expense WHERE trip_id = ?", trip.getId());
            jdbcTemplate.update("DELETE FROM trip_share_member WHERE trip_id = ?", trip.getId());
            jdbcTemplate.update("DELETE FROM trip_share WHERE trip_id = ?", trip.getId());
        } catch (Exception ignored) {
        }
        tripMapper.deleteById(trip.getId());
    }

    private TripDetailVO hydrateTrip(Trip trip) {
        TripVersion ver = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                .eq(TripVersion::getTripId, trip.getId())
                .eq(TripVersion::getVersionNo, trip.getCurrentVersion()));
        if (ver == null) {
            return tripConvert.toDetailVO(trip, List.of(), List.of());
        }
        List<CityStop> stops = cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, ver.getId())
                .orderByAsc(CityStop::getSeq));
        List<TransportLeg> legs = transportLegMapper.selectList(new LambdaQueryWrapper<TransportLeg>()
                .eq(TransportLeg::getTripVersionId, ver.getId()));
        TripDetailVO vo = tripConvert.toDetailVO(trip, stops, legs);
        if ("ACTIVE".equalsIgnoreCase(trip.getState()) || "IN_PROGRESS".equalsIgnoreCase(trip.getState())
                || "READY".equalsIgnoreCase(trip.getState())) {
            List<DayPlan> allDays = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                    .eq(DayPlan::getTripVersionId, ver.getId())
                    .orderByAsc(DayPlan::getDayIndex));
            if (!allDays.isEmpty()) {
                List<Long> dayIds = allDays.stream().map(DayPlan::getId).toList();
                List<PlanItem> allItems = planItemMapper.selectList(new LambdaQueryWrapper<PlanItem>()
                        .in(PlanItem::getDayPlanId, dayIds)
                        .orderByAsc(PlanItem::getSeq));
                java.util.Map<Long, List<PlanItem>> byDay = new java.util.HashMap<>();
                for (PlanItem pi : allItems) {
                    byDay.computeIfAbsent(pi.getDayPlanId(), k -> new ArrayList<>()).add(pi);
                }
                java.util.Map<String, java.util.Map<String, com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry>> kbByCity = new java.util.HashMap<>();
                for (CityStop s : stops) {
                    if ("ORIGIN".equalsIgnoreCase(s.getRole()) || "RETURN".equalsIgnoreCase(s.getRole())) continue;
                    String cName = s.resolvedParentCity();
                    if (!kbByCity.containsKey(cName)) {
                        java.util.Map<String, com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry> map = new java.util.HashMap<>();
                        for (var e : knowledgeBaseService.findEnabledByCity(s.getCityCode(), cName)) {
                            if (e.getTitle() != null) map.putIfAbsent(e.getTitle().trim(), e);
                        }
                        kbByCity.put(cName, map);
                    }
                }
                vo.setAlerts(tripGuardService.evaluateTripAlerts(trip, stops, allDays, byDay, kbByCity));
            }
        }
        return vo;
    }

    private Trip requireOwnedTrip(Long ownerId, Long tripId) {
        Trip trip = tripMapper.selectById(tripId);
        if (trip == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程不存在");
        }
        if (!trip.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return trip;
    }
}
