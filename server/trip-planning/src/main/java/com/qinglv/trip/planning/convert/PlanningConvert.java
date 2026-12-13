package com.qinglv.trip.planning.convert;

import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.planning.domain.entity.AiConversation;
import com.qinglv.trip.planning.domain.entity.AiMessage;
import com.qinglv.trip.planning.domain.entity.IntentSnapshot;
import com.qinglv.trip.planning.domain.entity.PlanCandidate;
import com.qinglv.trip.planning.domain.entity.PlanningJob;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.vo.AgentMessageVO;
import com.qinglv.trip.planning.vo.ConversationVO;
import com.qinglv.trip.planning.vo.IntentSnapshotVO;
import com.qinglv.trip.planning.vo.PlanCandidateVO;
import com.qinglv.trip.planning.vo.PlanningJobVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Component
@RequiredArgsConstructor
public class PlanningConvert {

    private final JsonCodec jsonCodec;

    public ConversationVO toConversationVO(AiConversation entity, String routePreview) {
        return ConversationVO.builder()
                .conversationId(String.valueOf(entity.getId()))
                .title(entity.getTitle())
                .routePreview(routePreview)
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    public AgentMessageVO toMessageVO(AiMessage entity) {
        List<AgentBlock> blocks = entity.getBlocksJson() == null || entity.getBlocksJson().isBlank()
                ? Collections.emptyList()
                : jsonCodec.fromJson(entity.getBlocksJson(), new TypeReference<>() {});
        return AgentMessageVO.builder()
                .messageId(String.valueOf(entity.getId()))
                .conversationId(String.valueOf(entity.getConversationId()))
                .role(entity.getRole())
                .content(entity.getContent())
                .blocks(blocks)
                .createdAt(entity.getCreatedAt())
                .build();
    }

    public IntentSnapshotVO toIntentVO(IntentSnapshot entity) {
        TravelIntent intent = jsonCodec.fromJson(entity.getPayloadJson(), TravelIntent.class);
        boolean ready = intent.getMissingFields() == null || intent.getMissingFields().isEmpty();
        return IntentSnapshotVO.builder()
                .intentId(String.valueOf(entity.getId()))
                .conversationId(String.valueOf(entity.getConversationId()))
                .versionNo(entity.getVersionNo())
                .intent(intent)
                .readyToPlan(ready)
                .createdAt(entity.getCreatedAt())
                .build();
    }

    public PlanCandidateVO toPlanVO(PlanCandidate entity) {
        PlanPayload payload = jsonCodec.fromJson(entity.getPayloadJson(), PlanPayload.class);
        return PlanCandidateVO.builder()
                .planId(String.valueOf(entity.getId()))
                .jobId(String.valueOf(entity.getJobId()))
                .strategy(entity.getStrategy())
                .validationState(entity.getValidationState())
                .state(entity.getState())
                .payload(payload)
                .createdAt(entity.getCreatedAt())
                .build();
    }

    public PlanningJobVO toJobVO(PlanningJob entity, List<String> candidateIds) {
        return PlanningJobVO.builder()
                .jobId(String.valueOf(entity.getId()))
                .conversationId(entity.getConversationId() == null ? null : String.valueOf(entity.getConversationId()))
                .intentId(String.valueOf(entity.getIntentId()))
                .state(entity.getState())
                .stage(entity.getStage())
                .lastSeq(entity.getLastSeq() == null ? 0 : entity.getLastSeq())
                .candidateIds(candidateIds)
                .errorMessage(entity.getErrorMessage())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}
