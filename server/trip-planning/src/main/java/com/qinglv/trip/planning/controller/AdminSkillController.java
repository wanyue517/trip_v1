package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.planning.skill.AgentSkillRegistry;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/skills")
@RequiredArgsConstructor
public class AdminSkillController {

    private final AgentSkillRegistry registry;

    @GetMapping
    public R<List<AgentSkillRegistry.SkillDescriptor>> listSkills() {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(registry.listAllDescriptors());
    }

    @PatchMapping("/{skillId}")
    public R<AgentSkillRegistry.SkillDescriptor> updateSkill(
            @PathVariable("skillId") String skillId,
            @RequestBody UpdateSkillRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(registry.updateConfig(skillId, request.getEnabled(), request.getPriority()));
    }

    @Data
    public static class UpdateSkillRequest {
        private Boolean enabled;
        private Integer priority;
    }
}
