package com.qinglv.trip.bootstrap.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.infrastructure.gateway.impl.RoutingMapGateway;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/system")
@RequiredArgsConstructor
public class SystemCapabilitiesController {

    private final ModelGateway modelGateway;
    private final RoutingMapGateway routingMapGateway;

    @GetMapping("/capabilities")
    public R<Map<String, Object>> capabilities() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("service", "qinglv-trip-server");
        data.put("aiProvider", modelGateway.providerName());
        data.put("aiModel", modelGateway.modelName());
        data.put("aiLive", modelGateway.isLiveConfigured());
        data.put("mapProvider", routingMapGateway.isAmapLive() ? "amap-web-api" : "local-catalog");
        data.put("mapLive", routingMapGateway.isAmapLive());
        return R.ok(data);
    }
}
