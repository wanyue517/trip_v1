package com.qinglv.trip.planning.strategy;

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
        IntentClassification classification = classifier.classify(ctx);
        IntentModeStrategy strategy = strategyMap.getOrDefault(
                classification.mode(),
                strategyMap.get(IntentMode.CASUAL_CHAT)
        );
        log.debug("Dispatched turn to mode={} (resetDest={}, regionOrTheme={})",
                classification.mode(), classification.resetPreviousDestinations(), classification.regionOrTheme());
        return strategy.handle(ctx, classification);
    }
}
