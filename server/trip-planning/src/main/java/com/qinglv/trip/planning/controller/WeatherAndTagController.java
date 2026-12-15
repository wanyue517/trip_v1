package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.planning.domain.entity.KbTagDict;
import com.qinglv.trip.planning.service.CityTagDiscoveryService;
import com.qinglv.trip.planning.service.CityWeatherService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class WeatherAndTagController {

    private final CityWeatherService cityWeatherService;
    private final CityTagDiscoveryService cityTagDiscoveryService;

    @GetMapping("/api/v1/places/weather")
    public R<Map<String, Object>> getCityWeather(@RequestParam("cityName") String cityName) {
        return R.ok(cityWeatherService.getCityWeather(cityName));
    }

    @PostMapping("/api/v1/admin/weather/refresh")
    public R<Map<String, Object>> triggerWeatherRefresh() {
        int count = cityWeatherService.refreshAllCitiesBatch();
        return R.ok(Map.of("updatedCities", count));
    }

    @GetMapping("/api/v1/admin/tags")
    public R<List<KbTagDict>> listTags() {
        return R.ok(cityTagDiscoveryService.listEnabledTags());
    }
}
