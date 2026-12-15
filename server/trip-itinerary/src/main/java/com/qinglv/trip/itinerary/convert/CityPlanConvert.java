package com.qinglv.trip.itinerary.convert;

import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.vo.CityGuideVO;
import com.qinglv.trip.itinerary.vo.DayPlanVO;
import com.qinglv.trip.itinerary.vo.HotelZoneVO;
import com.qinglv.trip.itinerary.vo.PlanItemVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class CityPlanConvert {

    private final JsonCodec jsonCodec;

    public CityGuideVO toGuideVO(Long tripId, CityStop stop, List<DayPlan> days,
                                 Map<Long, List<PlanItem>> itemsByDay, List<HotelZone> zones) {
        List<DayPlanVO> dayVOs = days.stream()
                .map(d -> toDayVO(d, itemsByDay.getOrDefault(d.getId(), List.of())))
                .toList();
        List<HotelZoneVO> zoneVOs = zones.stream().map(this::toZoneVO).toList();
        return CityGuideVO.builder()
                .tripId(String.valueOf(tripId))
                .nodeKey(stop.getNodeKey())
                .cityName(stop.getDisplayName())
                .province(stop.getProvince())
                .stayNights(stop.getStayNights() == null ? 1 : stop.getStayNights())
                .generated(!days.isEmpty())
                .days(dayVOs)
                .hotelZones(zoneVOs)
                .build();
    }

    public DayPlanVO toDayVO(DayPlan day, List<PlanItem> items) {
        return DayPlanVO.builder()
                .dayPlanId(String.valueOf(day.getId()))
                .dayIndex(day.getDayIndex())
                .localDate(day.getLocalDate() == null ? null : day.getLocalDate().toString())
                .summary(day.getSummary())
                .availableFrom(day.getAvailableFrom())
                .availableTo(day.getAvailableTo())
                .items(items.stream().map(this::toItemVO).toList())
                .build();
    }

    public PlanItemVO toItemVO(PlanItem item) {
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
