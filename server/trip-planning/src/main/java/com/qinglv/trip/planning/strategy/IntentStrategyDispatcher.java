package com.qinglv.trip.planning.strategy;

import com.qinglv.trip.common.trace.AiTraceContext;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure Strategy Pattern dispatcher (zero if-else chains).
 * Automatically collects all @Component IntentModeStrategy beans into an O(1) EnumMap,
 * propagates Stage x Domain classification into SkillContext, and enforces Post-Guard invariants.
 */
@Slf4j
@Component
public class IntentStrategyDispatcher {

    private static final Set<String> FORBIDDEN_QA_BLOCKS = Set.of("REGION_RECOMMEND_LIST", "PLAN_CARDS", "PLAN_CANDIDATE_LIST");
    private static final Pattern INTERNAL_SCORE_LEAK = Pattern.compile(
            "(?:[（(][^）)]*(?:动态综合分|爆火拉动|综合分|系统权重|base_weight|dynamic_score|viral_score)[^）)]*[）)])"
                    + "|(?:[｜|]\\s*(?:动态综合分|爆火拉动|综合分|系统权重|base_weight|dynamic_score)[^\\n。；;]*)"
    );

    private final AiIntentClassifier classifier;
    private final Map<IntentMode, IntentModeStrategy> strategyMap = new EnumMap<>(IntentMode.class);

    public IntentStrategyDispatcher(AiIntentClassifier classifier, List<IntentModeStrategy> strategies) {
        this.classifier = classifier;
        for (IntentModeStrategy strategy : strategies) {
            strategyMap.put(strategy.mode(), strategy);
        }
        log.info("Registered {} intent mode strategies: {}", strategyMap.size(), strategyMap.keySet());
    }

    public AgentSkill.SkillResult dispatch(AgentSkill.SkillContext ctx) {
        long t0 = System.nanoTime();
        IntentClassification classification = classifier.classify(ctx);
        long classifyMs = (System.nanoTime() - t0) / 1_000_000L;

        ctx.setQueryDomain(classification.domain());

        IntentModeStrategy strategy = strategyMap.getOrDefault(
                classification.mode(),
                strategyMap.get(IntentMode.CASUAL_CHAT)
        );
        String strategyName = strategy.getClass().getSimpleName();
        AiTraceContext.setIntentDecision(classification.mode().name(), strategyName);
        AiTraceContext.recordSpan(
                "INTENT_CLASSIFY",
                "AiIntentClassifier",
                ctx.getLatestUserText(),
                "mode=" + classification.mode()
                        + ", domain=" + classification.domain()
                        + ", commitment=" + classification.hasPlanningCommitment()
                        + ", resetDest=" + classification.resetPreviousDestinations()
                        + ", regionOrTheme=" + classification.regionOrTheme(),
                "OK",
                classifyMs
        );

        long t1 = System.nanoTime();
        AgentSkill.SkillResult result = enforcePostGuard(classification, strategy.handle(ctx, classification));
        long handleMs = (System.nanoTime() - t1) / 1_000_000L;
        AiTraceContext.recordSpan(
                "TOOL_CALL",
                strategyName,
                "mode=" + classification.mode() + ", domain=" + classification.domain()
                        + ", mustVisit=" + (ctx.getMergedIntent() != null ? ctx.getMergedIntent().getMustVisit() : null),
                "blocks=" + (result.getBlocks() != null ? result.getBlocks().size() : 0)
                        + ", activeJobId=" + result.getActiveJobId(),
                "OK",
                handleMs
        );
        return result;
    }

    /**
     * Unified Post-Guard:
     * 1) For TRAVEL_QA, guarantees activeJobId is null and no route-combo/plan-card blocks leak through.
     * 2) Sanitizes all TEXT blocks and summaryText so internal scoring/weight fields can never leak to users.
     */
    private AgentSkill.SkillResult enforcePostGuard(IntentClassification classification, AgentSkill.SkillResult raw) {
        if (raw == null) {
            return null;
        }
        boolean isQa = classification.mode() == IntentMode.TRAVEL_QA;
        if (isQa && raw.getActiveJobId() != null) {
            log.warn("Post-Guard cleared unexpected activeJobId={} on TRAVEL_QA", raw.getActiveJobId());
            raw.setActiveJobId(null);
        }
        if (raw.getBlocks() != null) {
            List<AgentBlock> cleaned = raw.getBlocks().stream()
                    .filter(b -> !isQa || !FORBIDDEN_QA_BLOCKS.contains(b.getBlockType()))
                    .map(this::sanitizeBlock)
                    .toList();
            raw.setBlocks(cleaned);
        }
        if (raw.getSummaryText() != null) {
            raw.setSummaryText(sanitizeText(raw.getSummaryText()));
        }
        return raw;
    }

    private AgentBlock sanitizeBlock(AgentBlock block) {
        if (block == null || !"TEXT".equals(block.getBlockType()) || block.getPayload() == null) {
            return block;
        }
        Object rawText = block.getPayload().get("text");
        if (!(rawText instanceof String text)) {
            return block;
        }
        String sanitized = sanitizeText(text);
        if (sanitized.equals(text)) {
            return block;
        }
        Map<String, Object> copy = new LinkedHashMap<>(block.getPayload());
        copy.put("text", sanitized);
        return AgentBlock.builder()
                .blockId(block.getBlockId())
                .blockType(block.getBlockType())
                .payload(copy)
                .build();
    }

    public static String sanitizeText(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        return INTERNAL_SCORE_LEAK.matcher(text).replaceAll("").trim();
    }
}
