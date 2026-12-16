package com.qinglv.trip.planning.knowledge;

import com.qinglv.trip.common.trace.AiTraceContext;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.strategy.QueryDomain;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Auto-discovers all @Component KnowledgeTool beans and dispatches them via Domain-First routing:
 * 1) If SkillContext carries a concrete QueryDomain, invokes ONLY tools bound to that domain first (zero cross-domain noise).
 * 2) If domain-bound tools return empty facts or domain is GENERAL/null, falls back to predicate-based supports(ctx, query).
 * Records every tool invocation into AiTraceContext for full Admin observability.
 */
@Slf4j
@Component
public class KnowledgeToolRegistry {

    private final List<KnowledgeTool> tools;

    public KnowledgeToolRegistry(List<KnowledgeTool> tools) {
        this.tools = tools.stream()
                .sorted(Comparator.comparingInt(KnowledgeTool::priority))
                .toList();
        log.info("Registered {} pluggable KnowledgeTools: {}",
                this.tools.size(), this.tools.stream().map(KnowledgeTool::toolName).toList());
    }

    public record AggregatedKnowledge(
            String combinedFacts,
            String fallbackAnswer,
            List<Map<String, String>> suggestions,
            List<String> invokedTools
    ) {
        public boolean hasGroundedFacts() {
            return combinedFacts != null && !combinedFacts.isBlank();
        }
    }

    public AggregatedKnowledge gather(AgentSkill.SkillContext ctx, String query) {
        String cleanQuery = query == null ? "" : query.trim();
        QueryDomain domain = ctx != null ? ctx.getQueryDomain() : null;

        // Pass 1: Domain-First precise dispatch (eliminates cross-domain noise)
        if (domain != null && domain != QueryDomain.GENERAL) {
            List<KnowledgeTool> domainTools = tools.stream()
                    .filter(t -> t.supportedDomains().contains(domain))
                    .toList();
            if (!domainTools.isEmpty()) {
                AggregatedKnowledge domainRes = executeTools(domainTools, ctx, cleanQuery, false);
                if (domainRes.hasGroundedFacts()) {
                    return domainRes;
                }
            }
        }

        // Pass 2: Fallback to supports(ctx, query) across all tools
        return executeTools(tools, ctx, cleanQuery, true);
    }

    private AggregatedKnowledge executeTools(List<KnowledgeTool> candidates,
                                             AgentSkill.SkillContext ctx,
                                             String cleanQuery,
                                             boolean checkSupports) {
        StringBuilder factsBuilder = new StringBuilder();
        StringBuilder fallbackBuilder = new StringBuilder();
        Map<String, Map<String, String>> dedupedSuggestions = new LinkedHashMap<>();
        List<String> invoked = new ArrayList<>();

        for (KnowledgeTool tool : candidates) {
            if (checkSupports && !tool.supports(ctx, cleanQuery)) {
                continue;
            }
            long t0 = System.nanoTime();
            try {
                KnowledgeTool.ToolResult res = tool.execute(ctx, cleanQuery);
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                if (res != null && res.hasFacts()) {
                    invoked.add(tool.toolName());
                    factsBuilder.append("【").append(tool.toolName()).append("】\n")
                            .append(res.groundedFacts().trim()).append("\n\n");
                    if (res.directFallbackAnswer() != null && !res.directFallbackAnswer().isBlank()) {
                        if (!fallbackBuilder.isEmpty()) fallbackBuilder.append("\n\n");
                        fallbackBuilder.append(res.directFallbackAnswer().trim());
                    }
                    if (res.followupSuggestions() != null) {
                        for (Map<String, String> sug : res.followupSuggestions()) {
                            String label = sug.get("label");
                            if (label != null && dedupedSuggestions.size() < 4) {
                                dedupedSuggestions.putIfAbsent(label, sug);
                            }
                        }
                    }
                    AiTraceContext.recordSpan("KNOWLEDGE_TOOL", tool.toolName(), cleanQuery,
                            res.groundedFacts().length() > 600
                                    ? res.groundedFacts().substring(0, 600) + "..."
                                    : res.groundedFacts(),
                            "OK", ms);
                }
            } catch (Exception ex) {
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                log.warn("KnowledgeTool {} failed: {}", tool.toolName(), ex.getMessage());
                AiTraceContext.recordSpan("KNOWLEDGE_TOOL", tool.toolName(), cleanQuery,
                        ex.getMessage(), "ERROR", ms);
            }
        }

        return new AggregatedKnowledge(
                factsBuilder.toString().trim(),
                fallbackBuilder.toString().trim(),
                new ArrayList<>(dedupedSuggestions.values()),
                invoked
        );
    }
}
