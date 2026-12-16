package com.qinglv.trip.planning.knowledge;

import com.qinglv.trip.planning.skill.AgentSkill;

import java.util.List;
import java.util.Map;

/**
 * Pluggable Read-Only Knowledge Tool abstraction for Grounded Travel Q&A.
 * Every @Component implementing this interface is automatically discovered by {@link KnowledgeToolRegistry}.
 * Future unstructured vector-RAG search (e.g. ArticleVectorSearchTool) plugs in as a single @Component with zero refactor.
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

    boolean supports(AgentSkill.SkillContext ctx, String query);

    ToolResult execute(AgentSkill.SkillContext ctx, String query);
}
