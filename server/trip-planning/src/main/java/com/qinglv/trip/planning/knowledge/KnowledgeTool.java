package com.qinglv.trip.planning.knowledge;

import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.strategy.QueryDomain;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pluggable Read-Only Knowledge Tool abstraction for Grounded Travel Q&A.
 * Every @Component implementing this interface is automatically discovered by {@link KnowledgeToolRegistry}
 * and bound to one or more {@link QueryDomain}s for deterministic, low-noise domain dispatch.
 */
public interface KnowledgeTool {

    record ToolResult(
            String toolName,
            String groundedFacts,
            String directFallbackAnswer,
            List<Map<String, String>> followupSuggestions
    ) {
        public boolean hasFacts() {
            return groundedFacts != null && !groundedFacts.isBlank();
        }
    }

    String toolName();

    String description();

    int priority();

    /**
     * Domains directly served by this tool. Used by {@link KnowledgeToolRegistry} for domain-first routing.
     */
    default Set<QueryDomain> supportedDomains() {
        return Set.of();
    }

    boolean supports(AgentSkill.SkillContext ctx, String query);

    ToolResult execute(AgentSkill.SkillContext ctx, String query);
}
