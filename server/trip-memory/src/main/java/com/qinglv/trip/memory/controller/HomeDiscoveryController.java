package com.qinglv.trip.memory.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.memory.service.HomeDiscoveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/discover")
@RequiredArgsConstructor
public class HomeDiscoveryController {

    private final HomeDiscoveryService homeDiscoveryService;

    @GetMapping("/channel")
    public R<Map<String, Object>> channel(@RequestParam(defaultValue = "WEEKEND") String type,
                                          @RequestParam(required = false) String originCity) {
        Long viewerId = SecurityContextHelper.currentUserIdOrNull();
        return R.ok(homeDiscoveryService.getChannelDiscovery(viewerId, type, originCity));
    }

    @GetMapping("/destination")
    public R<Map<String, Object>> destination(@RequestParam String cityName,
                                              @RequestParam(required = false) String originCity,
                                              @RequestParam(required = false) String comboTitle) {
        Long viewerId = SecurityContextHelper.currentUserIdOrNull();
        return R.ok(homeDiscoveryService.getDestinationDetail(viewerId, cityName, originCity, comboTitle));
    }
}
