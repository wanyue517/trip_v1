package com.qinglv.trip.planning.service;

import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.infrastructure.config.InfrastructureProperties;
import com.qinglv.trip.infrastructure.sse.SseEventBroker;
import com.qinglv.trip.planning.convert.PlanningConvert;
import com.qinglv.trip.planning.domain.entity.AiMessage;
import com.qinglv.trip.planning.domain.entity.IntentSnapshot;
import com.qinglv.trip.planning.domain.entity.PlanCandidate;
import com.qinglv.trip.planning.domain.entity.PlanningEvent;
import com.qinglv.trip.planning.domain.entity.PlanningJob;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.mapper.AiMessageMapper;
import com.qinglv.trip.planning.mapper.IntentSnapshotMapper;
import com.qinglv.trip.planning.mapper.PlanCandidateMapper;
import com.qinglv.trip.planning.mapper.PlanningEventMapper;
import com.qinglv.trip.planning.mapper.PlanningJobMapper;
import com.qinglv.trip.planning.vo.PlanCandidateVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlanningWorkerService {

    private final PlanningJobMapper jobMapper;
    private final PlanningEventMapper eventMapper;
    private final PlanCandidateMapper candidateMapper;
    private final IntentSnapshotMapper intentMapper;
    private final AiMessageMapper messageMapper;
    private final RouteOptimizerService optimizerService;
    private final AgentMessageBuilder agentMessageBuilder;
    private final PlanningConvert planningConvert;
    private final SseEventBroker sseEventBroker;
    private final JsonCodec jsonCodec;
    private final InfrastructureProperties infraProperties;
    private final ErrorLogService errorLogService;

    @Async("planningExecutor")
    public void executeJobAsync(Long jobId) {
        try {
            runJob(jobId);
        } catch (Exception ex) {
            log.error("Planning job {} failed", jobId, ex);
            PlanningJob job = jobMapper.selectById(jobId);
            errorLogService.recordBackendError("ROUTE_PLAN", "PLANNING_JOB_FAILED",
                    ex.getMessage(), ex, "/planning/job/" + jobId,
                    job != null ? job.getConversationId() : null,
                    job != null ? job.getOwnerId() : null);
            if (job != null && !"CANCELED".equals(job.getState())) {
                job.setState("FAILED");
                job.setErrorMessage("规划任务执行异常，请重试");
                job.setUpdatedAt(Instant.now());
                jobMapper.updateById(job);
                emitEvent(job, "error", Map.of("jobId", String.valueOf(jobId), "message", job.getErrorMessage()));
                sseEventBroker.complete(jobId);
            }
        }
    }

    private void runJob(Long jobId) throws InterruptedException {
        PlanningJob job = jobMapper.selectById(jobId);
        if (job == null || Boolean.TRUE.equals(job.getCancelRequested())) {
            return;
        }

        job.setState("RUNNING");
        job.setStage("PARSE_INTENT");
        job.setUpdatedAt(Instant.now());
        jobMapper.updateById(job);

        IntentSnapshot snapshot = intentMapper.selectById(job.getIntentId());
        TravelIntent intent = jsonCodec.fromJson(snapshot.getPayloadJson(), TravelIntent.class);

        emitStage(job, "PARSE_INTENT", "正在解析旅行约束与偏好");
        if (isCanceled(jobId)) return;

        List<PlanPayload> payloads = optimizerService.generateCandidates(intent, snapshot.getVersionNo(), (stage, msg) -> {
            if (!isCanceled(jobId)) {
                try {
                    emitStage(job, stage, msg);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        if (isCanceled(jobId)) return;

        // Zero silent fallback: if no valid plan passes physical & quality gates, explicitly explain why
        if (payloads == null || payloads.isEmpty()) {
            String reason = "当前条件下暂时没有合适的路线方案，建议放宽交通方式限制、调整出行天数或减少必去站点后重试。";
            job.setState("FAILED");
            job.setStage("FAILED");
            job.setErrorMessage(reason);
            job.setUpdatedAt(Instant.now());
            jobMapper.updateById(job);
            emitEvent(job, "error", Map.of("jobId", String.valueOf(jobId), "message", reason));
            sseEventBroker.complete(jobId);
            return;
        }

        List<PlanCandidateVO> readyVOs = new ArrayList<>();
        for (PlanPayload payload : payloads) {
            PlanCandidate candidate = new PlanCandidate();
            candidate.setId(IdGenerator.nextId());
            candidate.setJobId(jobId);
            candidate.setOwnerId(job.getOwnerId());
            candidate.setStrategy(payload.getStrategy());
            candidate.setValidationState("VERIFIED");
            candidate.setState("CANDIDATE");
            candidate.setPayloadJson(jsonCodec.toJson(payload));
            candidate.setScoreJson(jsonCodec.toJson(Map.of("score", payload.getScore())));
            candidate.setCreatedAt(Instant.now());
            candidateMapper.insert(candidate);

            PlanCandidateVO vo = planningConvert.toPlanVO(candidate);
            readyVOs.add(vo);
            emitEvent(job, "candidate.ready", Map.of(
                    "jobId", String.valueOf(jobId),
                    "planId", vo.getPlanId(),
                    "strategy", vo.getStrategy(),
                    "title", payload.getTitle()
            ));
        }

        // Persist structured recommendation cards message into the conversation
        if (job.getConversationId() != null) {
            List<AgentBlock> resultBlocks = agentMessageBuilder.buildCandidateResultBlocks(
                    intent, String.valueOf(jobId), readyVOs);
            AiMessage assistantMsg = new AiMessage();
            assistantMsg.setId(IdGenerator.nextId());
            assistantMsg.setConversationId(job.getConversationId());
            assistantMsg.setRole("ASSISTANT");
            assistantMsg.setContent("已为你生成 " + readyVOs.size() + " 套旅行路线方案，点击卡片即可查看详情或直接选定。");
            assistantMsg.setBlocksJson(jsonCodec.toJson(resultBlocks));
            assistantMsg.setCreatedAt(Instant.now());
            messageMapper.insert(assistantMsg);
        }

        job.setState("SUCCEEDED");
        job.setStage("COMPLETED");
        job.setUpdatedAt(Instant.now());
        jobMapper.updateById(job);

        emitEvent(job, "completed", Map.of(
                "jobId", String.valueOf(jobId),
                "state", "SUCCEEDED",
                "candidateCount", readyVOs.size()
        ));
        sseEventBroker.complete(jobId);
    }

    private void emitStage(PlanningJob job, String stage, String message) throws InterruptedException {
        job.setStage(stage);
        job.setUpdatedAt(Instant.now());
        jobMapper.updateById(job);
        emitEvent(job, "progress", Map.of(
                "jobId", String.valueOf(job.getId()),
                "stage", stage,
                "message", message
        ));
        int delay = Math.max(0, infraProperties.getPlanningStepDelayMs());
        if (delay > 0) {
            Thread.sleep(delay);
        }
    }

    private boolean isCanceled(Long jobId) {
        PlanningJob latest = jobMapper.selectById(jobId);
        if (latest != null && Boolean.TRUE.equals(latest.getCancelRequested())) {
            latest.setState("CANCELED");
            latest.setUpdatedAt(Instant.now());
            jobMapper.updateById(latest);
            emitEvent(latest, "canceled", Map.of("jobId", String.valueOf(jobId)));
            sseEventBroker.complete(jobId);
            return true;
        }
        return false;
    }

    private void emitEvent(PlanningJob job, String eventType, Map<String, Object> payload) {
        int nextSeq = (job.getLastSeq() == null ? 0 : job.getLastSeq()) + 1;
        job.setLastSeq(nextSeq);
        jobMapper.updateById(job);

        PlanningEvent event = new PlanningEvent();
        event.setId(IdGenerator.nextId());
        event.setJobId(job.getId());
        event.setSeq(nextSeq);
        event.setEventType(eventType);
        String json = jsonCodec.toJson(payload);
        event.setPayloadJson(json);
        event.setCreatedAt(Instant.now());
        eventMapper.insert(event);

        sseEventBroker.publish(job.getId(), nextSeq, eventType, json);
    }
}
