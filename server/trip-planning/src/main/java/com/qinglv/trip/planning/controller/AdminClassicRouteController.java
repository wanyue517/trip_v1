package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.planning.domain.entity.KbClassicRoute;
import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.mapper.KbClassicRouteMapper;
import com.qinglv.trip.planning.service.ClassicRouteService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Admin endpoints for managing DB-backed Classic Routes (kb_classic_route)
 * and inspecting Scenic Anchors (kb_city_guide_entry.is_route_anchor = 1).
 */
@RestController
@RequestMapping("/api/v1/admin/classic-routes")
@RequiredArgsConstructor
public class AdminClassicRouteController {

    private final KbClassicRouteMapper classicRouteMapper;
    private final ClassicRouteService classicRouteService;
    private final CityPoiHeatMapper cityPoiHeatMapper;

    @GetMapping
    public R<List<KbClassicRoute>> listAll() {
        return R.ok(classicRouteService.listAllEnabled());
    }

    @GetMapping("/anchors")
    public R<List<CityPoiHeatMapper.ScenicAnchorRow>> listAnchors() {
        return R.ok(cityPoiHeatMapper.findAllRouteAnchors());
    }

    @PostMapping
    public R<KbClassicRoute> upsert(@RequestBody KbClassicRoute req) {
        Instant now = Instant.now();
        if (req.getId() == null) {
            req.setId(IdGenerator.nextId());
            req.setCreatedAt(now);
            req.setUpdatedAt(now);
            if (req.getEnabled() == null) req.setEnabled(true);
            if (req.getRoundTrip() == null) req.setRoundTrip(true);
            if (req.getPopularity() == null) req.setPopularity(85);
            classicRouteMapper.insert(req);
        } else {
            req.setUpdatedAt(now);
            classicRouteMapper.updateById(req);
        }
        return R.ok(req);
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        classicRouteMapper.deleteById(id);
        return R.ok(null);
    }
}
