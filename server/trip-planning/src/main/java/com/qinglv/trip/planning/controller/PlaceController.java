package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/places")
@RequiredArgsConstructor
public class PlaceController {

    private final MapGateway mapGateway;

    @GetMapping("/search")
    public R<List<PlaceCandidate>> searchPlaces(@RequestParam(value = "keyword", required = false) String keyword) {
        return R.ok(mapGateway.searchPlaces(keyword));
    }

    @GetMapping("/popular")
    public R<List<PlaceCandidate>> popularCities() {
        return R.ok(mapGateway.listPopularCities());
    }
}
