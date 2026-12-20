package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.domain.entity.TripVersion;
import com.qinglv.trip.itinerary.dto.AddTripStopRequest;
import com.qinglv.trip.itinerary.dto.ReorderStopsRequest;
import com.qinglv.trip.itinerary.dto.UpdateExecutionRequest;
import com.qinglv.trip.itinerary.mapper.CityStopMapper;
import com.qinglv.trip.itinerary.mapper.DayPlanMapper;
import com.qinglv.trip.itinerary.mapper.HotelZoneMapper;
import com.qinglv.trip.itinerary.mapper.PlanItemMapper;
import com.qinglv.trip.itinerary.mapper.TransportLegMapper;
import com.qinglv.trip.itinerary.mapper.TripMapper;
import com.qinglv.trip.itinerary.mapper.TripVersionMapper;
import com.qinglv.trip.itinerary.vo.TripConflictVO;
import com.qinglv.trip.itinerary.vo.TripDetailVO;
import com.qinglv.trip.planning.domain.entity.KbCityHub;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.service.CityHubService;
import com.qinglv.trip.planning.service.CityMasterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Dedicated lifecycle & execution state machine for Trips:
 * - Conflict detection (active trip or overlapping date range)
 * - Persistent start / pause / finish / phase progression
 * - Free user itinerary customization (reorder stops, add/remove city stops)
 */
@Service
@RequiredArgsConstructor
public class TripExecutionService {

    private final TripMapper tripMapper;
    private final TripVersionMapper versionMapper;
    private final CityStopMapper cityStopMapper;
    private final DayPlanMapper dayPlanMapper;
    private final PlanItemMapper planItemMapper;
    private final HotelZoneMapper hotelZoneMapper;
    private final TransportLegMapper transportLegMapper;
    private final CityMasterService cityMasterService;
    private final CityHubService cityHubService;
    private final TripService tripService;

    public TripConflictVO checkConflict(Long ownerId, String startDateRaw, String endDateRaw, Long excludeTripId) {
        List<Trip> existing = tripMapper.selectList(new LambdaQueryWrapper<Trip>()
                .eq(Trip::getOwnerId, ownerId)
                .in(Trip::getState, List.of("ACTIVE", "IN_PROGRESS", "READY"))
                .orderByDesc(Trip::getUpdatedAt));

        // Priority 1: Any currently ACTIVE / IN_PROGRESS trip
        for (Trip t : existing) {
            if (excludeTripId != null && excludeTripId.equals(t.getId())) continue;
            if ("ACTIVE".equalsIgnoreCase(t.getState()) || "IN_PROGRESS".equalsIgnoreCase(t.getState())) {
                return TripConflictVO.builder()
                        .hasConflict(true)
                        .conflictType("ACTIVE_TRIP")
                        .conflictTripId(String.valueOf(t.getId()))
                        .conflictTripTitle(t.getTitle())
                        .conflictTripState(t.getState())
                        .conflictStartDate(t.getStartDate() == null ? null : t.getStartDate().toString())
                        .conflictEndDate(t.getEndDate() == null ? null : t.getEndDate().toString())
                        .message("当前有正在进行的行程「" + t.getTitle() + "」，是否切换为新行程？（原行程将暂停保留）")
                        .build();
            }
        }

        // Priority 2: Date-range overlap with a READY trip
        LocalDate reqStart = parseDate(startDateRaw);
        LocalDate reqEnd = parseDate(endDateRaw);
        if (reqStart != null && reqEnd != null) {
            for (Trip t : existing) {
                if (excludeTripId != null && excludeTripId.equals(t.getId())) continue;
                if (t.getStartDate() != null && t.getEndDate() != null) {
                    boolean overlaps = !reqStart.isAfter(t.getEndDate()) && !reqEnd.isBefore(t.getStartDate());
                    if (overlaps) {
                        return TripConflictVO.builder()
                                .hasConflict(true)
                                .conflictType("DATE_OVERLAP")
                                .conflictTripId(String.valueOf(t.getId()))
                                .conflictTripTitle(t.getTitle())
                                .conflictTripState(t.getState())
                                .conflictStartDate(t.getStartDate().toString())
                                .conflictEndDate(t.getEndDate().toString())
                                .message("所选日期与已有行程「" + t.getTitle() + "」重叠，是否替换为主行程？")
                                .build();
                    }
                }
            }
        }

        return TripConflictVO.builder()
                .hasConflict(false)
                .conflictType("NONE")
                .build();
    }

    @Transactional
    public TripDetailVO startTrip(Long ownerId, Long tripId, boolean replaceActive) {
        Trip trip = requireOwnedTrip(ownerId, tripId);

        // Pause any other currently ACTIVE trip atomically
        List<Trip> activeOthers = tripMapper.selectList(new LambdaQueryWrapper<Trip>()
                .eq(Trip::getOwnerId, ownerId)
                .in(Trip::getState, List.of("ACTIVE", "IN_PROGRESS"))
                .ne(Trip::getId, tripId));
        if (!activeOthers.isEmpty()) {
            if (!replaceActive) {
                Trip other = activeOthers.get(0);
                throw new BizException(ErrorCode.VERSION_CONFLICT, "当前已有进行中的行程「" + other.getTitle() + "」，请确认切换");
            }
            Instant now = Instant.now();
            for (Trip other : activeOthers) {
                other.setState("PAUSED");
                other.setUpdatedAt(now);
                tripMapper.updateById(other);
            }
        }

        Instant now = Instant.now();
        trip.setState("ACTIVE");
        if (trip.getStartedAt() == null) {
            trip.setStartedAt(now);
        }
        if (trip.getActivePhase() == null || "NOT_STARTED".equals(trip.getActivePhase()) || "COMPLETED".equals(trip.getActivePhase())) {
            trip.setActivePhase("DEPARTING");
        }
        if (trip.getActiveStopId() == null) {
            TripVersion ver = requireCurrentVersion(trip);
            List<CityStop> stops = cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                    .eq(CityStop::getTripVersionId, ver.getId())
                    .orderByAsc(CityStop::getSeq));
            if (!stops.isEmpty()) {
                CityStop initialStop = stops.stream()
                        .filter(s -> !"ORIGIN".equalsIgnoreCase(s.getRole()))
                        .findFirst()
                        .orElse(stops.get(0));
                trip.setActiveStopId(initialStop.getId());
            }
        }
        trip.setUpdatedAt(now);
        tripMapper.updateById(trip);
        return tripService.getTripDetail(ownerId, tripId);
    }

    @Transactional
    public TripDetailVO pauseTrip(Long ownerId, Long tripId) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        trip.setState("PAUSED");
        trip.setUpdatedAt(Instant.now());
        tripMapper.updateById(trip);
        return tripService.getTripDetail(ownerId, tripId);
    }

    @Transactional
    public TripDetailVO finishTrip(Long ownerId, Long tripId) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        Instant now = Instant.now();
        trip.setState("COMPLETED");
        trip.setActivePhase("COMPLETED");
        trip.setEndedAt(now);
        trip.setUpdatedAt(now);
        tripMapper.updateById(trip);
        return tripService.getTripDetail(ownerId, tripId);
    }

    @Transactional
    public TripDetailVO updateExecution(Long ownerId, Long tripId, UpdateExecutionRequest request) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        if (request.getActivePhase() != null && !request.getActivePhase().isBlank()) {
            trip.setActivePhase(request.getActivePhase().trim().toUpperCase());
        }
        if (request.getActiveStopId() != null && !request.getActiveStopId().isBlank()) {
            try {
                trip.setActiveStopId(Long.parseLong(request.getActiveStopId().trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        trip.setUpdatedAt(Instant.now());
        tripMapper.updateById(trip);
        return tripService.getTripDetail(ownerId, tripId);
    }

    @Transactional
    public TripDetailVO reorderStops(Long ownerId, Long tripId, ReorderStopsRequest request) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        TripVersion ver = requireCurrentVersion(trip);
        List<CityStop> stops = cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, ver.getId())
                .orderByAsc(CityStop::getSeq));
        Map<String, CityStop> byKey = new HashMap<>();
        for (CityStop s : stops) {
            byKey.put(s.getNodeKey(), s);
        }

        List<CityStop> ordered = new ArrayList<>();
        for (String key : request.getNodeKeys()) {
            CityStop found = byKey.remove(key);
            if (found != null) {
                ordered.add(found);
            }
        }
        ordered.addAll(byKey.values().stream().sorted(Comparator.comparingInt(CityStop::getSeq)).toList());

        for (int i = 0; i < ordered.size(); i++) {
            CityStop stop = ordered.get(i);
            stop.setSeq(i + 1);
            cityStopMapper.updateById(stop);
        }
        rebuildIntercityLegs(ver.getId(), ordered);

        trip.setUpdatedAt(Instant.now());
        tripMapper.updateById(trip);
        return tripService.getTripDetail(ownerId, tripId);
    }

    @Transactional
    public TripDetailVO addStop(Long ownerId, Long tripId, AddTripStopRequest request) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        TripVersion ver = requireCurrentVersion(trip);
        List<CityStop> stops = new ArrayList<>(cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, ver.getId())
                .orderByAsc(CityStop::getSeq)));

        String cityName = request.getCityName().trim().replace("市", "");
        Optional<KbCityProfile> profile = cityMasterService.findByName(cityName);

        int insertIdx = stops.size();
        if (!stops.isEmpty() && "RETURN".equalsIgnoreCase(stops.get(stops.size() - 1).getRole())) {
            insertIdx = stops.size() - 1;
        }

        Double lat = request.getLatitude() != null ? request.getLatitude() : profile.map(KbCityProfile::getLatitude).orElse(null);
        Double lng = request.getLongitude() != null ? request.getLongitude() : profile.map(KbCityProfile::getLongitude).orElse(null);
        if (lat == null || lng == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "未找到该城市的地理坐标，请从城市列表中选择：" + cityName);
        }

        CityStop added = new CityStop();
        added.setId(IdGenerator.nextId());
        added.setTripVersionId(ver.getId());
        added.setNodeKey("custom_" + (stops.size() + 1));
        added.setSeq(insertIdx + 1);
        added.setCityCode(profile.map(KbCityProfile::getCityCode).orElse("CUSTOM"));
        added.setDisplayName(profile.map(KbCityProfile::getCityName).orElse(cityName));
        added.setProvince(request.getProvince() != null ? request.getProvince() : profile.map(KbCityProfile::getProvince).orElse(""));
        added.setRole("VISIT");
        added.setSource("USER_CUSTOM");
        added.setRequired(true);
        added.setStayNights(request.getStayNights() == null ? 2 : Math.max(1, request.getStayNights()));
        added.setLatitude(lat);
        added.setLongitude(lng);
        added.setCrs("GCJ02");
        added.setHighlightsJson("[]");
        cityStopMapper.insert(added);

        stops.add(insertIdx, added);
        for (int i = 0; i < stops.size(); i++) {
            stops.get(i).setSeq(i + 1);
            cityStopMapper.updateById(stops.get(i));
        }
        rebuildIntercityLegs(ver.getId(), stops);

        int totalNights = stops.stream().mapToInt(s -> s.getStayNights() == null ? 0 : s.getStayNights()).sum();
        trip.setTotalDays(Math.max(1, totalNights + 1));
        trip.setUpdatedAt(Instant.now());
        tripMapper.updateById(trip);
        return tripService.getTripDetail(ownerId, tripId);
    }

    @Transactional
    public TripDetailVO removeStop(Long ownerId, Long tripId, String nodeKey) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        TripVersion ver = requireCurrentVersion(trip);
        List<CityStop> stops = new ArrayList<>(cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, ver.getId())
                .orderByAsc(CityStop::getSeq)));
        CityStop target = stops.stream().filter(s -> nodeKey.equals(s.getNodeKey())).findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "城市节点不存在"));
        if ("ORIGIN".equalsIgnoreCase(target.getRole()) || "RETURN".equalsIgnoreCase(target.getRole())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "出发地与返程节点不可直接删除");
        }
        if (stops.size() <= 2) {
            throw new BizException(ErrorCode.BAD_REQUEST, "行程至少需保留出发地与一个目的地");
        }
        // Cascade-delete associated DayPlans, PlanItems, and legacy HotelZones
        List<DayPlan> cityDays = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                .eq(DayPlan::getTripVersionId, ver.getId())
                .eq(DayPlan::getNodeKey, target.getNodeKey()));
        for (DayPlan d : cityDays) {
            planItemMapper.delete(new LambdaQueryWrapper<PlanItem>().eq(PlanItem::getDayPlanId, d.getId()));
        }
        dayPlanMapper.delete(new LambdaQueryWrapper<DayPlan>()
                .eq(DayPlan::getTripVersionId, ver.getId())
                .eq(DayPlan::getNodeKey, target.getNodeKey()));
        hotelZoneMapper.delete(new LambdaQueryWrapper<HotelZone>()
                .eq(HotelZone::getTripVersionId, ver.getId())
                .eq(HotelZone::getNodeKey, target.getNodeKey()));

        cityStopMapper.deleteById(target.getId());
        stops.remove(target);
        for (int i = 0; i < stops.size(); i++) {
            stops.get(i).setSeq(i + 1);
            cityStopMapper.updateById(stops.get(i));
        }
        rebuildIntercityLegs(ver.getId(), stops);

        int totalNights = stops.stream().mapToInt(s -> s.getStayNights() == null ? 0 : s.getStayNights()).sum();
        trip.setTotalDays(Math.max(1, totalNights + 1));
        trip.setUpdatedAt(Instant.now());
        tripMapper.updateById(trip);
        return tripService.getTripDetail(ownerId, tripId);
    }

    private TripVersion requireCurrentVersion(Trip trip) {
        TripVersion ver = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                .eq(TripVersion::getTripId, trip.getId())
                .eq(TripVersion::getVersionNo, trip.getCurrentVersion()));
        if (ver == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程版本不存在");
        }
        return ver;
    }

    private void rebuildIntercityLegs(Long tripVersionId, List<CityStop> orderedStops) {
        List<TransportLeg> existingLegs = transportLegMapper.selectList(new LambdaQueryWrapper<TransportLeg>()
                .eq(TransportLeg::getTripVersionId, tripVersionId));
        Map<String, TransportLeg> byPair = new HashMap<>();
        for (TransportLeg leg : existingLegs) {
            byPair.put(leg.getFromName() + "->" + leg.getToName(), leg);
        }
        transportLegMapper.delete(new LambdaQueryWrapper<TransportLeg>().eq(TransportLeg::getTripVersionId, tripVersionId));

        for (int i = 0; i < orderedStops.size() - 1; i++) {
            CityStop from = orderedStops.get(i);
            CityStop to = orderedStops.get(i + 1);
            TransportLeg reused = byPair.get(from.getDisplayName() + "->" + to.getDisplayName());

            TransportLeg leg = new TransportLeg();
            leg.setId(IdGenerator.nextId());
            leg.setTripVersionId(tripVersionId);
            leg.setLegKey("leg_" + (i + 1));
            leg.setFromNodeKey(from.getNodeKey());
            leg.setToNodeKey(to.getNodeKey());
            leg.setFromName(from.getDisplayName());
            leg.setToName(to.getDisplayName());
            if (reused != null) {
                leg.setMode(reused.getMode());
                leg.setFromStation(reused.getFromStation());
                leg.setToStation(reused.getToStation());
                leg.setFromHubLat(reused.getFromHubLat());
                leg.setFromHubLng(reused.getFromHubLng());
                leg.setToHubLat(reused.getToHubLat());
                leg.setToHubLng(reused.getToHubLng());
                leg.setFromAccessMin(reused.getFromAccessMin());
                leg.setFromAccessCost(reused.getFromAccessCost());
                leg.setToAccessMin(reused.getToAccessMin());
                leg.setToAccessCost(reused.getToAccessCost());
                leg.setDurationMin(reused.getDurationMin());
                leg.setPriceMin(reused.getPriceMin());
                leg.setPriceMax(reused.getPriceMax());
                leg.setVerification(reused.getVerification());
                leg.setGeometryType(reused.getGeometryType());
                leg.setHubNote(reused.getHubNote());
                leg.setActualCarrierNo(reused.getActualCarrierNo());
                leg.setActualPrice(reused.getActualPrice());
                leg.setDepartureTime(reused.getDepartureTime());
                leg.setArrivalTime(reused.getArrivalTime());
            } else {
                double km = haversineKm(from.getLatitude(), from.getLongitude(), to.getLatitude(), to.getLongitude());
                boolean flight = km > 1100;
                String mode = flight ? "FLIGHT" : "HSR";
                leg.setMode(mode);
                List<KbCityHub> fromHubs = cityHubService.findEnabledHubs(from.getDisplayName(), mode);
                List<KbCityHub> toHubs = cityHubService.findEnabledHubs(to.getDisplayName(), mode);
                KbCityHub fromHub = fromHubs.isEmpty() ? null : fromHubs.get(0);
                KbCityHub toHub = toHubs.isEmpty() ? null : toHubs.get(0);
                leg.setFromStation(fromHub != null ? fromHub.getHubName() : from.getDisplayName());
                leg.setToStation(toHub != null ? toHub.getHubName() : to.getDisplayName());
                if (fromHub != null) {
                    leg.setFromHubLat(fromHub.getLatitude());
                    leg.setFromHubLng(fromHub.getLongitude());
                }
                if (toHub != null) {
                    leg.setToHubLat(toHub.getLatitude());
                    leg.setToHubLng(toHub.getLongitude());
                }
                leg.setDurationMin(flight ? Math.max(95, (int) (km / 11.5) + 45) : Math.max(45, (int) (km / 3.8)));
                leg.setPriceMin(BigDecimal.valueOf(flight ? Math.max(420, (int) (km * 0.55)) : Math.max(65, (int) (km * 0.42))));
                leg.setPriceMax(BigDecimal.valueOf(flight ? Math.max(780, (int) (km * 0.95)) : Math.max(110, (int) (km * 0.58))));
                leg.setVerification("ESTIMATED");
                leg.setGeometryType(flight ? "GREAT_CIRCLE" : "STRAIGHT");
            }
            transportLegMapper.insert(leg);
        }
    }

    private double haversineKm(Double lat1, Double lng1, Double lat2, Double lng2) {
        if (lat1 == null || lng1 == null || lat2 == null || lng2 == null) return 300.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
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

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception ex) {
            return null;
        }
    }
}
