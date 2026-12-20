package com.qinglv.trip.itinerary.convert;

import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.service.KnowledgeBaseService;
import com.qinglv.trip.itinerary.service.TripGuardService;
import com.qinglv.trip.itinerary.vo.CityGuideVO;
import com.qinglv.trip.itinerary.vo.DayPlanVO;
import com.qinglv.trip.itinerary.vo.HotelZoneVO;
import com.qinglv.trip.itinerary.vo.PlanItemVO;
import com.qinglv.trip.itinerary.vo.TripAlertVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class CityPlanConvert {

    private final JsonCodec jsonCodec;
    private final KnowledgeBaseService knowledgeBaseService;
    private final TripGuardService tripGuardService;

    public CityGuideVO toGuideVO(Long tripId, CityStop stop, List<DayPlan> days,
                                 Map<Long, List<PlanItem>> itemsByDay, List<HotelZone> zones) {
        Map<String, String> imageByTitle = new HashMap<>();
        Map<String, KbCityGuideEntry> kbByTitle = new HashMap<>();
        for (KbCityGuideEntry e : knowledgeBaseService.findEnabledByCity(stop.getCityCode(), stop.resolvedParentCity())) {
            if (e.getTitle() != null) {
                String key = e.getTitle().trim();
                kbByTitle.putIfAbsent(key, e);
                if (e.getImageUrl() != null && !e.getImageUrl().isBlank()) {
                    imageByTitle.putIfAbsent(key, e.getImageUrl().trim());
                }
            }
        }
        int totalDays = days.size();
        List<DayPlanVO> dayVOs = new ArrayList<>(totalDays);
        List<TripAlertVO> guideAlerts = new ArrayList<>();
        for (DayPlan d : days) {
            DayPlanVO dayVO = toDayVO(d, itemsByDay.getOrDefault(d.getId(), List.of()),
                    imageByTitle, kbByTitle, stop.getNodeKey(), stop.getDisplayName(), totalDays);
            dayVOs.add(dayVO);
            if (dayVO.getAlerts() != null) {
                guideAlerts.addAll(dayVO.getAlerts());
            }
        }
        List<HotelZoneVO> zoneVOs = zones.stream().map(this::toZoneVO).toList();
        CityGuideVO.StartPointVO startPointVO = null;
        String spName = stop.resolvedStartPointName();
        if (spName != null && !spName.isBlank()) {
            startPointVO = CityGuideVO.StartPointVO.builder()
                    .name(spName)
                    .latitude(stop.resolvedStartPointLat())
                    .longitude(stop.resolvedStartPointLng())
                    .build();
        }
        return CityGuideVO.builder()
                .tripId(String.valueOf(tripId))
                .nodeKey(stop.getNodeKey())
                .cityName(stop.getDisplayName())
                .province(stop.getProvince())
                .stayNights(stop.getStayNights() == null ? 1 : stop.getStayNights())
                .generated(!days.isEmpty())
                .startPoint(startPointVO)
                .alerts(guideAlerts)
                .days(dayVOs)
                .hotelZones(zoneVOs)
                .build();
    }

    public DayPlanVO toDayVO(DayPlan day, List<PlanItem> items) {
        return toDayVO(day, items, Map.of(), Map.of(), day.getNodeKey(), "", 1);
    }

    public DayPlanVO toDayVO(DayPlan day, List<PlanItem> items, Map<String, String> imageByTitle,
                             Map<String, KbCityGuideEntry> kbByTitle, String nodeKey, String cityName, int totalDays) {
        List<PlanItemVO> itemVOs = items.stream()
                .map(item -> toItemVO(item, imageByTitle, kbByTitle, day.getLocalDate()))
                .toList();
        List<TripAlertVO> dayAlerts = tripGuardService.evaluateDayAlerts(nodeKey, cityName, day, itemVOs, totalDays);
        return DayPlanVO.builder()
                .dayPlanId(String.valueOf(day.getId()))
                .dayIndex(day.getDayIndex())
                .localDate(day.getLocalDate() == null ? null : day.getLocalDate().toString())
                .summary(day.getSummary())
                .zoneTitle(day.getZoneTitle())
                .zoneSubtitle(day.getZoneSubtitle())
                .zoneCenterLat(day.getZoneCenterLat())
                .zoneCenterLng(day.getZoneCenterLng())
                .availableFrom(day.getAvailableFrom())
                .availableTo(day.getAvailableTo())
                .alerts(dayAlerts)
                .items(itemVOs)
                .build();
    }

    public PlanItemVO toItemVO(PlanItem item) {
        return toItemVO(item, Map.of(), Map.of(), null);
    }

    public PlanItemVO toItemVO(PlanItem item, Map<String, String> imageByTitle,
                               Map<String, KbCityGuideEntry> kbByTitle, LocalDate dayDate) {
        String key = item.getTitle() == null ? null : item.getTitle().trim();
        String imgUrl = key == null ? null : imageByTitle.get(key);
        KbCityGuideEntry kb = key == null ? null : kbByTitle.get(key);
        PlanItemVO.ItemConstraintVO constraint = tripGuardService.parseConstraint(item.getConstraintJson(), kb, dayDate);
        return PlanItemVO.builder()
                .itemId(String.valueOf(item.getId()))
                .itemKey(item.getItemKey())
                .seq(item.getSeq())
                .type(item.getType())
                .poiType(item.getPoiType())
                .title(item.getTitle())
                .placeRef(item.getPlaceRef())
                .startsAt(item.getStartsAt())
                .endsAt(item.getEndsAt())
                .durationMin(item.getDurationMin() == null ? 90 : item.getDurationMin())
                .ticketInfo(item.getTicketInfo())
                .openHoursStatus(item.getOpenHoursStatus())
                .notes(item.getNotes())
                .tags(parseTags(item.getTagsJson()))
                .latitude(item.getLatitude())
                .longitude(item.getLongitude())
                .locked(Boolean.TRUE.equals(item.getLocked()))
                .optionalItem(Boolean.TRUE.equals(item.getOptionalItem()))
                .roleTier(item.getRoleTier() != null && !item.getRoleTier().isBlank() ? item.getRoleTier() : "CORE")
                .sourceType(item.getSourceType() != null && !item.getSourceType().isBlank() ? item.getSourceType() : "SYSTEM")
                .constraints(constraint)
                .status(item.getStatus() != null && !item.getStatus().isBlank() ? item.getStatus() : "PENDING")
                .visitedAt(item.getVisitedAt() != null ? item.getVisitedAt().toString() : null)
                .visitSource(item.getVisitSource())
                .postponedToDay(item.getPostponedToDay())
                .imageUrl(imgUrl)
                .build();
    }

    private List<PlanItemVO.TagBadgeVO> parseTags(String tagsJson) {
        if (tagsJson == null || tagsJson.isBlank()) {
            return List.of();
        }
        try {
            return jsonCodec.fromJson(tagsJson, new TypeReference<>() {});
        } catch (Exception ignored) {
            return List.of();
        }
    }

    public HotelZoneVO toZoneVO(HotelZone zone) {
        return HotelZoneVO.builder()
                .zoneId(String.valueOf(zone.getId()))
                .zoneName(zone.getZoneName())
                .reason(zone.getReason())
                .priceRange(zone.getPriceRange())
                .transitConvenience(zone.getTransitConvenience())
                .recommended(Boolean.TRUE.equals(zone.getRecommended()))
                .build();
    }
}
