package com.qinglv.trip.planning.strategy;

import com.qinglv.trip.planning.skill.AgentSkill;

/**
 * Strategy contract for handling a recognized user intent mode.
 * Each @Component implementation auto-registers into IntentStrategyDispatcher and exposes
 * its description dynamically to AiIntentClassifier (Open-Closed Principle).
 */
public interface IntentModeStrategy {

    IntentMode mode();

    /**
     * Human-readable description injected into the AI classifier prompt so newly added strategies
     * are automatically discoverable by the LLM without touching router code.
     */
    String classifierDescription();

    AgentSkill.SkillResult handle(AgentSkill.SkillContext ctx, IntentClassification classification);
}
