package com.qinglv.trip.planning.strategy;

import com.qinglv.trip.common.trace.AiTraceContext;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Pure Strategy Pattern dispatcher (zero if-else chains).
 * Automatically collects all @Component IntentModeStrategy beans into an O(1) EnumMap.
 */
@Slf4j
@Component
public class IntentStrategyDispatcher {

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
                "mode=" + classification.mode() + ", resetDest=" + classification.resetPreviousDestinations()
                        + ", regionOrTheme=" + classification.regionOrTheme(),
                "OK",
                classifyMs
        );

        long t1 = System.nanoTime();
        AgentSkill.SkillResult result = strategy.handle(ctx, classification);
        long handleMs = (System.nanoTime() - t1) / 1_000_000L;
        AiTraceContext.recordSpan(
                "TOOL_CALL",
                strategyName,
                "mode=" + classification.mode() + ", mustVisit=" + (ctx.getMergedIntent() != null ? ctx.getMergedIntent().getMustVisit() : null),
                "blocks=" + (result.getBlocks() != null ? result.getBlocks().size() : 0)
                        + ", activeJobId=" + result.getActiveJobId(),
                "OK",
                handleMs
        );
        return result;
    }
}
