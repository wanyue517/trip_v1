package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.planning.service.CityWeatherService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class WeatherAndTagController {

    private final CityWeatherService cityWeatherService;

    @GetMapping("/api/v1/places/weather")
    public R<Map<String, Object>> getCityWeather(@RequestParam("cityName") String cityName) {
        return R.ok(cityWeatherService.getCityWeather(cityName));
    }

    @GetMapping("/api/v1/admin/weather/realtime")
    public R<List<Map<String, Object>>> listAllCitiesRealtime(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "province", required = false) String province) {
        return R.ok(cityWeatherService.listAllCitiesRealtime(keyword, province));
    }

    @GetMapping("/api/v1/admin/weather/history")
    public R<List<Map<String, Object>>> listWeatherHistory(
            @RequestParam(value = "cityName", required = false) String cityName,
            @RequestParam(value = "scope", defaultValue = "ALL") String scope,
            @RequestParam(value = "limit", defaultValue = "200") int limit) {
        return R.ok(cityWeatherService.listWeatherHistory(cityName, scope, limit));
    }

    @PutMapping("/api/v1/admin/weather/daily/{id}")
    public R<Map<String, Object>> updateDailyWeather(
            @PathVariable("id") Long id,
            @RequestBody Map<String, Object> payload) {
        return R.ok(cityWeatherService.updateDailyWeather(id, payload));
    }

    @PostMapping("/api/v1/admin/weather/refresh")
    public R<Map<String, Object>> triggerWeatherRefresh() {
        int count = cityWeatherService.refreshAllCitiesBatch();
        return R.ok(Map.of("updatedCities", count));
    }
}
