package com.qinglv.trip.itinerary.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.service.KnowledgeBaseService;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * Returns city landmark POI details (cover image, ticket info, open hours, duration, coordinates)
 * from the database knowledge base (kb_city_guide_entry) with live MapGateway POI fallback.
 */
@RestController
@RequestMapping("/api/v1/places")
@RequiredArgsConstructor
public class PlaceLandmarkController {

    private final KnowledgeBaseService knowledgeBaseService;
    private final MapGateway mapGateway;

    @GetMapping("/landmarks")
    public R<List<CityLandmarkVO>> listCityLandmarks(@RequestParam("cityName") String cityName) {
        if (cityName == null || cityName.isBlank()) {
            return R.ok(List.of());
        }
        String cleanCity = cityName.trim();
        List<KbCityGuideEntry> kb = knowledgeBaseService.findEnabledByCity(null, cleanCity).stream()
                .filter(e -> "SPOT".equalsIgnoreCase(e.getCategory()) || "FOOD".equalsIgnoreCase(e.getCategory()))
                .limit(8)
                .toList();

        if (!kb.isEmpty()) {
            List<CityLandmarkVO> out = kb.stream().map(e -> CityLandmarkVO.builder()
                    .landmarkId(String.valueOf(e.getId()))
                    .cityName(e.getCityName())
                    .name(e.getTitle())
                    .category(e.getCategory())
                    .summary(e.getSummary() != null && !e.getSummary().isBlank() ? e.getSummary() : "城市精选地标")
                    .imageUrl(e.getImageUrl())
                    .ticketInfo(e.getTicketInfo() != null && !e.getTicketInfo().isBlank() ? e.getTicketInfo() : "票价以现场或官方小程序为准")
                    .openHours(e.getOpenHoursStatus() != null && !e.getOpenHoursStatus().isBlank() ? e.getOpenHoursStatus() : "建议出行前核实当日开放时间")
                    .durationMin(e.getDurationMin() != null ? e.getDurationMin() : 120)
                    .latitude(e.getLatitude())
                    .longitude(e.getLongitude())
                    .source("KNOWLEDGE_BASE")
                    .build()).toList();
            return R.ok(out);
        }

        // Live MapGateway POI fallback + write-through backfill (AMAP_AUTO) when DB has no entries for this city yet
        List<PlaceCandidate> live = mapGateway.searchPlaces(cleanCity + "景点");
        if (!live.isEmpty()) {
            knowledgeBaseService.backfillFromLivePois(null, cleanCity, null, null, live);
        }
        List<CityLandmarkVO> fallback = new ArrayList<>();
        int idx = 1;
        for (PlaceCandidate p : live.stream().limit(6).toList()) {
            fallback.add(CityLandmarkVO.builder()
                    .landmarkId("poi_" + idx++)
                    .cityName(cleanCity)
                    .name(p.getName())
                    .category("SPOT")
                    .summary(p.getHighlights() != null && !p.getHighlights().isEmpty()
                            ? String.join(" · ", p.getHighlights())
                            : cleanCity + "热门地标")
                    .imageUrl(null)
                    .ticketInfo("票价以官方实时为准")
                    .openHours("建议出行前查看开放时间")
                    .durationMin(120)
                    .latitude(p.getLatitude())
                    .longitude(p.getLongitude())
                    .source("LIVE_POI")
                    .build());
        }
        return R.ok(fallback);
    }

    @Data
    @Builder
    public static class CityLandmarkVO {
        private String landmarkId;
        private String cityName;
        private String name;
        private String category;
        private String summary;
        private String imageUrl;
        private String ticketInfo;
        private String openHours;
        private int durationMin;
        private Double latitude;
        private Double longitude;
        private String source;
    }
}
