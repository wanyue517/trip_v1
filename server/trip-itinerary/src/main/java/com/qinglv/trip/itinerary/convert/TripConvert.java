package com.qinglv.trip.itinerary.convert;

import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.domain.entity.TripCityHotel;
import com.qinglv.trip.itinerary.service.KnowledgeBaseService;
import com.qinglv.trip.itinerary.vo.CityStopVO;
import com.qinglv.trip.itinerary.vo.TransportLegVO;
import com.qinglv.trip.itinerary.vo.TripCityHotelVO;
import com.qinglv.trip.itinerary.vo.TripDetailVO;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.service.CityMasterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class TripConvert {

    private final JsonCodec jsonCodec;
    private final CityMasterService cityMasterService;
    private final KnowledgeBaseService knowledgeBaseService;

    public TripDetailVO toDetailVO(Trip trip, List<CityStop> stops, List<TransportLeg> legs) {
        return toDetailVO(trip, stops, legs, Collections.emptyList());
    }

    public TripDetailVO toDetailVO(Trip trip, List<CityStop> stops, List<TransportLeg> legs, List<TripCityHotel> hotels) {
        List<CityStopVO> stopVOs = stops.stream().map(this::toStopVO).toList();
        List<TransportLegVO> legVOs = legs.stream().map(this::toLegVO).toList();
        List<TripCityHotelVO> hotelVOs = hotels == null
                ? Collections.emptyList()
                : hotels.stream().map(this::toHotelVO).toList();
        String routeSummary = stopVOs.stream().map(CityStopVO::getDisplayName).collect(Collectors.joining(" → "));

        return TripDetailVO.builder()
                .tripId(String.valueOf(trip.getId()))
                .sourcePlanId(trip.getSourcePlanId() == null ? null : String.valueOf(trip.getSourcePlanId()))
                .title(trip.getTitle())
                .state(trip.getState())
                .currentVersion(trip.getCurrentVersion())
                .startDate(trip.getStartDate() == null ? null : trip.getStartDate().toString())
                .endDate(trip.getEndDate() == null ? null : trip.getEndDate().toString())
                .totalDays(trip.getTotalDays() == null ? 1 : trip.getTotalDays())
                .budgetMin(trip.getBudgetMin())
                .budgetMax(trip.getBudgetMax())
                .routeSummary(routeSummary)
                .themeName(trip.getThemeName())
                .themeIllustrationUrl(trip.getThemeIllustrationUrl())
                .themeColorHex(trip.getThemeColorHex())
                .routeTopology(trip.getRouteTopology())
                .startedAt(trip.getStartedAt())
                .endedAt(trip.getEndedAt())
                .activeStopId(trip.getActiveStopId() == null ? null : String.valueOf(trip.getActiveStopId()))
                .activePhase(trip.getActivePhase() == null ? "NOT_STARTED" : trip.getActivePhase())
                .stops(stopVOs)
                .legs(legVOs)
                .hotels(hotelVOs)
                .updatedAt(trip.getUpdatedAt())
                .build();
    }

    public TripCityHotelVO toHotelVO(TripCityHotel h) {
        return TripCityHotelVO.builder()
                .hotelId(String.valueOf(h.getId()))
                .tripId(h.getTripId() == null ? null : String.valueOf(h.getTripId()))
                .cityStopId(h.getCityStopId() == null ? null : String.valueOf(h.getCityStopId()))
                .cityName(h.getCityName())
                .hotelName(h.getHotelName())
                .address(h.getAddress())
                .latitude(h.getLatitude() == null ? null : h.getLatitude().doubleValue())
                .longitude(h.getLongitude() == null ? null : h.getLongitude().doubleValue())
                .checkInDate(h.getCheckInDate() == null ? null : h.getCheckInDate().toString())
                .checkOutDate(h.getCheckOutDate() == null ? null : h.getCheckOutDate().toString())
                .isDefault(Boolean.TRUE.equals(h.getIsDefault()))
                .lastUsedAt(h.getLastUsedAt())
                .build();
    }

    private CityStopVO toStopVO(CityStop s) {
        List<String> highlights = s.getHighlightsJson() == null || s.getHighlightsJson().isBlank()
                ? Collections.emptyList()
                : jsonCodec.fromJson(s.getHighlightsJson(), new TypeReference<>() {});
        String coverUrl = resolveCityCoverFallback(s.resolvedParentCity(), s.getCityCode());
        return CityStopVO.builder()
                .nodeKey(s.getNodeKey())
                .seq(s.getSeq())
                .cityCode(s.getCityCode())
                .displayName(s.getDisplayName())
                .nodeType(s.getNodeType())
                .parentCityName(s.getParentCityName())
                .province(s.getProvince())
                .role(s.getRole())
                .source(s.getSource())
                .required(Boolean.TRUE.equals(s.getRequired()))
                .stayNights(s.getStayNights() == null ? 0 : s.getStayNights())
                .latitude(s.getLatitude() == null ? 0.0 : s.getLatitude())
                .longitude(s.getLongitude() == null ? 0.0 : s.getLongitude())
                .crs(s.getCrs())
                .highlights(highlights)
                .startPointName(s.resolvedStartPointName())
                .startPointLat(s.resolvedStartPointLat())
                .startPointLng(s.resolvedStartPointLng())
                .customHotelName(s.getCustomHotelName())
                .customHotelLat(s.getCustomHotelLat())
                .customHotelLng(s.getCustomHotelLng())
                .coverImageUrl(coverUrl)
                .build();
    }

    private String resolveCityCoverFallback(String cityName, String cityCode) {
        var profileOpt = cityMasterService.findByName(cityName);
        if (profileOpt.isPresent()) {
            KbCityProfile p = profileOpt.get();
            if (p.getCoverImageUrl() != null && !p.getCoverImageUrl().isBlank()) {
                return p.getCoverImageUrl().trim();
            }
            if (p.getGalleryImagesJson() != null && !p.getGalleryImagesJson().isBlank()) {
                try {
                    List<String> gallery = jsonCodec.fromJson(p.getGalleryImagesJson(), new TypeReference<>() {});
                    if (gallery != null) {
                        for (String img : gallery) {
                            if (img != null && !img.isBlank()) return img.trim();
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
        // Fallback to top-scored city POI image
        for (KbCityGuideEntry e : knowledgeBaseService.findEnabledByCity(cityCode, cityName)) {
            if (e.getImageUrl() != null && !e.getImageUrl().isBlank()) {
                return e.getImageUrl().trim();
            }
        }
        return null;
    }

    private TransportLegVO toLegVO(TransportLeg l) {
        return TransportLegVO.builder()
                .legKey(l.getLegKey())
                .fromNodeKey(l.getFromNodeKey())
                .toNodeKey(l.getToNodeKey())
                .fromName(l.getFromName())
                .toName(l.getToName())
                .mode(l.getMode())
                .fromStation(l.getFromStation())
                .toStation(l.getToStation())
                .fromHubLat(l.getFromHubLat())
                .fromHubLng(l.getFromHubLng())
                .toHubLat(l.getToHubLat())
                .toHubLng(l.getToHubLng())
                .fromAccessMin(l.getFromAccessMin())
                .fromAccessCost(l.getFromAccessCost())
                .toAccessMin(l.getToAccessMin())
                .toAccessCost(l.getToAccessCost())
                .hubNote(l.getHubNote())
                .actualCarrierNo(l.getActualCarrierNo())
                .actualPrice(l.getActualPrice())
                .departureTime(l.getDepartureTime())
                .arrivalTime(l.getArrivalTime())
                .durationMin(l.getDurationMin())
                .priceMin(l.getPriceMin())
                .priceMax(l.getPriceMax())
                .verification(l.getVerification())
                .geometryType(l.getGeometryType())
                .build();
    }
}
