package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.planning.dto.SaveAiModelConfigRequest;
import com.qinglv.trip.planning.service.AiModelConfigService;
import com.qinglv.trip.planning.vo.AiModelConfigVO;
import com.qinglv.trip.planning.vo.AiModelTestResultVO;
import jakarta.validation.Valid;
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

@RestController
@RequestMapping("/api/v1/admin/ai-models")
@RequiredArgsConstructor
public class AdminAiModelController {

    private final AiModelConfigService aiModelConfigService;

    @GetMapping
    public R<List<AiModelConfigVO>> list() {
        return R.ok(aiModelConfigService.listAll());
    }

    @PostMapping
    public R<AiModelConfigVO> create(@Valid @RequestBody SaveAiModelConfigRequest request) {
        return R.ok(aiModelConfigService.create(request));
    }

    @PutMapping("/{id}")
    public R<AiModelConfigVO> update(@PathVariable("id") Long id,
                                     @Valid @RequestBody SaveAiModelConfigRequest request) {
        return R.ok(aiModelConfigService.update(id, request));
    }

    @PostMapping("/{id}/activate")
    public R<AiModelConfigVO> activate(@PathVariable("id") Long id) {
        return R.ok(aiModelConfigService.activate(id));
    }

    @PostMapping("/{id}/test")
    public R<AiModelTestResultVO> test(@PathVariable("id") Long id) {
        return R.ok(aiModelConfigService.testConnectivity(id));
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable("id") Long id) {
        aiModelConfigService.delete(id);
        return R.ok(null);
    }
}
