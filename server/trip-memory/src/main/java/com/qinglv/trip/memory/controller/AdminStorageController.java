package com.qinglv.trip.memory.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.memory.service.StorageGatewayService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/storage")
@RequiredArgsConstructor
public class AdminStorageController {

    private final StorageGatewayService storageGatewayService;

    @GetMapping("/configs")
    public R<List<Map<String, Object>>> listConfigs() {
        return R.ok(storageGatewayService.listConfigsMasked());
    }

    @PostMapping("/configs")
    public R<Map<String, Object>> createConfig(@RequestBody Map<String, Object> body) {
        return R.ok(storageGatewayService.saveConfig(null, body));
    }

    @PutMapping("/configs/{id}")
    public R<Map<String, Object>> updateConfig(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return R.ok(storageGatewayService.saveConfig(id, body));
    }

    @PostMapping("/configs/{id}/activate")
    public R<Map<String, Object>> activateConfig(@PathVariable Long id) {
        return R.ok(storageGatewayService.activateConfig(id));
    }

    @PostMapping("/configs/{id}/test")
    public R<Map<String, Object>> testConfig(@PathVariable Long id) {
        return R.ok(storageGatewayService.testConnectivity(id));
    }

    @DeleteMapping("/configs/{id}")
    public R<Void> deleteConfig(@PathVariable Long id) {
        storageGatewayService.deleteConfig(id);
        return R.ok();
    }
}
