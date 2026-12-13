package com.qinglv.trip.planning.skill;

import com.qinglv.trip.planning.domain.entity.AiSkillConfig;
import com.qinglv.trip.planning.mapper.AiSkillConfigMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Auto-discovers all AgentSkill Spring beans and overlays DB dynamic enable/priority config.
 */
@Component
@RequiredArgsConstructor
public class AgentSkillRegistry {

    private final List<AgentSkill> skills;
    private final AiSkillConfigMapper configMapper;

    public Optional<AgentSkill> findEnabledSkill(String skillId) {
        if (skillId == null || skillId.isBlank()) {
            return Optional.empty();
        }
        AiSkillConfig cfg = configMapper.selectById(skillId);
        if (cfg != null && Boolean.FALSE.equals(cfg.getEnabled())) {
            return Optional.empty();
        }
        return skills.stream().filter(s -> s.skillId().equalsIgnoreCase(skillId)).findFirst();
    }

    public List<SkillDescriptor> listAllDescriptors() {
        Map<String, AiSkillConfig> cfgMap = configMapper.selectList(null).stream()
                .collect(Collectors.toMap(AiSkillConfig::getSkillId, Function.identity()));
        return skills.stream()
                .map(s -> {
                    AiSkillConfig cfg = cfgMap.get(s.skillId());
                    boolean enabled = cfg == null || Boolean.TRUE.equals(cfg.getEnabled());
                    int priority = cfg != null && cfg.getPriority() != null ? cfg.getPriority() : s.defaultPriority();
                    return new SkillDescriptor(s.skillId(), s.displayName(), s.category(), enabled, priority, s.routerDescription());
                })
                .sorted(Comparator.comparingInt(SkillDescriptor::priority))
                .toList();
    }

    public SkillDescriptor updateConfig(String skillId, Boolean enabled, Integer priority) {
        AgentSkill skill = skills.stream()
                .filter(s -> s.skillId().equals(skillId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown skill: " + skillId));

        AiSkillConfig existing = configMapper.selectById(skillId);
        boolean nextEnabled = enabled != null ? enabled : (existing == null || Boolean.TRUE.equals(existing.getEnabled()));
        int nextPriority = priority != null ? priority : (existing != null && existing.getPriority() != null ? existing.getPriority() : skill.defaultPriority());

        if (existing == null) {
            AiSkillConfig created = new AiSkillConfig();
            created.setSkillId(skillId);
            created.setDisplayName(skill.displayName());
            created.setCategory(skill.category());
            created.setEnabled(nextEnabled);
            created.setPriority(nextPriority);
            created.setUpdatedAt(Instant.now());
            configMapper.insert(created);
        } else {
            existing.setEnabled(nextEnabled);
            existing.setPriority(nextPriority);
            existing.setUpdatedAt(Instant.now());
            configMapper.updateById(existing);
        }
        return new SkillDescriptor(skill.skillId(), skill.displayName(), skill.category(), nextEnabled, nextPriority, skill.routerDescription());
    }

    public String buildRouterCatalogPrompt() {
        return listAllDescriptors().stream()
                .filter(SkillDescriptor::enabled)
                .map(d -> "- " + d.skillId() + ": " + d.routerDescription())
                .collect(Collectors.joining("\n"));
    }

    public record SkillDescriptor(
            String skillId,
            String displayName,
            String category,
            boolean enabled,
            int priority,
            String routerDescription
    ) {
    }
}
