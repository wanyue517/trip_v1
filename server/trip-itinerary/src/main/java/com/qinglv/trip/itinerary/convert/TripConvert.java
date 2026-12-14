package com.qinglv.trip.itinerary.convert;

import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.vo.CityStopVO;
import com.qinglv.trip.itinerary.vo.TransportLegVO;
import com.qinglv.trip.itinerary.vo.TripDetailVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class TripConvert {

    private final JsonCodec jsonCodec;

    public TripDetailVO toDetailVO(Trip trip, List<CityStop> stops, List<TransportLeg> legs) {
        List<CityStopVO> stopVOs = stops.stream().map(this::toStopVO).toList();
        List<TransportLegVO> legVOs = legs.stream().map(this::toLegVO).toList();
        String routeSummary = stopVOs.stream().map(CityStopVO::getDisplayName).collect(Collectors.joining(" → "));

        return TripDetailVO.builder()
                .tripId(String.valueOf(trip.getId()))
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
                .stops(stopVOs)
                .legs(legVOs)
                .updatedAt(trip.getUpdatedAt())
                .build();
    }

    private CityStopVO toStopVO(CityStop s) {
        List<String> highlights = s.getHighlightsJson() == null || s.getHighlightsJson().isBlank()
                ? Collections.emptyList()
                : jsonCodec.fromJson(s.getHighlightsJson(), new TypeReference<>() {});
        return CityStopVO.builder()
                .nodeKey(s.getNodeKey())
                .seq(s.getSeq())
                .cityCode(s.getCityCode())
                .displayName(s.getDisplayName())
                .province(s.getProvince())
                .role(s.getRole())
                .source(s.getSource())
                .required(Boolean.TRUE.equals(s.getRequired()))
                .stayNights(s.getStayNights() == null ? 0 : s.getStayNights())
                .latitude(s.getLatitude() == null ? 0.0 : s.getLatitude())
                .longitude(s.getLongitude() == null ? 0.0 : s.getLongitude())
                .crs(s.getCrs())
                .highlights(highlights)
                .customHotelName(s.getCustomHotelName())
                .customHotelLat(s.getCustomHotelLat())
                .customHotelLng(s.getCustomHotelLng())
                .build();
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
                .durationMin(l.getDurationMin())
                .priceMin(l.getPriceMin())
                .priceMax(l.getPriceMax())
                .verification(l.getVerification())
                .geometryType(l.getGeometryType())
                .build();
    }
}
