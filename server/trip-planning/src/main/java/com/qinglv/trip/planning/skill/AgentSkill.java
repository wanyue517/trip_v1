package com.qinglv.trip.planning.skill;

import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.strategy.QueryDomain;
import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * Pluggable AI Agent Skill contract.
 * To add a new user intent/capability in the future, implement this interface as a Spring @Component —
 * zero edits to existing skill or router code required.
 */
public interface AgentSkill {

    String skillId();

    String displayName();

    String category();

    int defaultPriority();

    String routerDescription();

    SkillResult execute(SkillContext context);

    @Data
    @Builder
    class SkillContext {
        private Long ownerId;
        private Long conversationId;
        private Long intentSnapshotId;
        private int intentVersionNo;
        private String latestUserText;
        private String currentCity;
        private Map<String, Object> widgetResponse;
        private TravelIntent previousIntent;
        private TravelIntent mergedIntent;
        private List<String> recentHistory;
        private String detectedRegion;
        private QueryDomain queryDomain;
        private List<String> compareCandidates;
        private String conflictReason;
        private List<Map<String, String>> conflictAlternatives;
        private String activeRecommendRegion;
        private java.util.Set<String> seenComboSignatures;
        private boolean recommendRefinementRequested;
    }

    @Data
    @Builder
    class SkillResult {
        private List<AgentBlock> blocks;
        private String summaryText;
        private String activeJobId;
    }
}
