package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.impl.RoutingMapGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.planning.service.UnifiedPlaceSearchService;
import com.qinglv.trip.planning.vo.UnifiedPlaceSearchVO;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/places")
@RequiredArgsConstructor
public class PlaceController {

    private final MapGateway mapGateway;
    private final RoutingMapGateway routingMapGateway;
    private final UnifiedPlaceSearchService unifiedPlaceSearchService;

    @GetMapping("/unified-search")
    public R<UnifiedPlaceSearchVO> unifiedSearch(
            @RequestParam(value = "q", required = false) String q,
            @RequestParam(value = "limit", required = false, defaultValue = "16") int limit) {
        return R.ok(unifiedPlaceSearchService.search(q, limit));
    }

    @GetMapping("/search")
    public R<List<PlaceCandidate>> searchPlaces(@RequestParam(value = "keyword", required = false) String keyword) {
        return R.ok(mapGateway.searchPlaces(keyword));
    }

    @GetMapping("/popular")
    public R<List<PlaceCandidate>> popularCities() {
        return R.ok(mapGateway.listPopularCities());
    }

    /**
     * Privacy-safe reverse geocoding via POST body (never puts coordinates in URL/access logs).
     */
    @PostMapping("/reverse")
    public R<PlaceCandidate> reverseGeocode(@RequestBody ReverseGeocodeRequest request) {
        if (request == null || request.getLatitude() == null || request.getLongitude() == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请提供经纬度坐标");
        }
        PlaceCandidate candidate = routingMapGateway
                .reverseGeocode(request.getLatitude(), request.getLongitude())
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "未能匹配到对应城市"));
        return R.ok(candidate);
    }

    @Data
    public static class ReverseGeocodeRequest {
        private Double latitude;
        private Double longitude;
        private String crs; // WGS84 or GCJ-02
    }
}
