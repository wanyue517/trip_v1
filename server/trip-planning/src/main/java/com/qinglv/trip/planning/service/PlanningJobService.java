package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.infrastructure.sse.SseEventBroker;
import com.qinglv.trip.planning.convert.PlanningConvert;
import com.qinglv.trip.planning.domain.entity.IntentSnapshot;
import com.qinglv.trip.planning.domain.entity.PlanCandidate;
import com.qinglv.trip.planning.domain.entity.PlanningEvent;
import com.qinglv.trip.planning.domain.entity.PlanningJob;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.mapper.IntentSnapshotMapper;
import com.qinglv.trip.planning.mapper.PlanCandidateMapper;
import com.qinglv.trip.planning.mapper.PlanningEventMapper;
import com.qinglv.trip.planning.mapper.PlanningJobMapper;
import com.qinglv.trip.planning.vo.PlanCandidateVO;
import com.qinglv.trip.planning.vo.PlanningJobVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PlanningJobService {

    private final PlanningJobMapper jobMapper;
    private final PlanningEventMapper eventMapper;
    private final PlanCandidateMapper candidateMapper;
    private final IntentSnapshotMapper intentMapper;
    private final PlanningWorkerService workerService;
    private final RouteOptimizerService optimizerService;
    private final PlanningConvert planningConvert;
    private final SseEventBroker sseEventBroker;
    private final JsonCodec jsonCodec;

    @Transactional
    public PlanningJobVO createJob(Long ownerId, Long conversationId, Long intentId, String idempotencyKey) {
        String key = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : "job_" + UUID.randomUUID();

        PlanningJob existing = jobMapper.selectOne(new LambdaQueryWrapper<PlanningJob>()
                .eq(PlanningJob::getOwnerId, ownerId)
                .eq(PlanningJob::getIdempotencyKey, key));
        if (existing != null) {
            return getJob(ownerId, existing.getId());
        }

        Instant now = Instant.now();
        PlanningJob job = new PlanningJob();
        job.setId(IdGenerator.nextId());
        job.setOwnerId(ownerId);
        job.setConversationId(conversationId);
        job.setKind("ROUTE_PLAN");
        job.setIntentId(intentId);
        job.setState("QUEUED");
        job.setStage("QUEUED");
        job.setLastSeq(0);
        job.setCancelRequested(false);
        job.setIdempotencyKey(key);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        jobMapper.insert(job);

        Long jobId = job.getId();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    workerService.executeJobAsync(jobId);
                }
            });
        } else {
            workerService.executeJobAsync(jobId);
        }

        return planningConvert.toJobVO(job, List.of());
    }

    public PlanningJobVO getJob(Long ownerId, Long jobId) {
        PlanningJob job = requireOwnedJob(ownerId, jobId);
        List<String> candidateIds = candidateMapper.selectList(new LambdaQueryWrapper<PlanCandidate>()
                        .eq(PlanCandidate::getJobId, jobId)
                        .orderByAsc(PlanCandidate::getCreatedAt))
                .stream()
                .map(c -> String.valueOf(c.getId()))
                .toList();
        return planningConvert.toJobVO(job, candidateIds);
    }

    public List<PlanCandidateVO> listPlansByJob(Long ownerId, Long jobId) {
        requireOwnedJob(ownerId, jobId);
        return candidateMapper.selectList(new LambdaQueryWrapper<PlanCandidate>()
                        .eq(PlanCandidate::getJobId, jobId)
                        .orderByAsc(PlanCandidate::getCreatedAt))
                .stream()
                .map(planningConvert::toPlanVO)
                .toList();
    }

    public PlanCandidateVO getPlan(Long ownerId, Long planId) {
        PlanCandidate candidate = requireOwnedPlan(ownerId, planId);
        return planningConvert.toPlanVO(candidate);
    }

    @Transactional
    public PlanCandidateVO removeRecommendedNode(Long ownerId, Long planId, String nodeKey) {
        PlanCandidate candidate = requireOwnedPlan(ownerId, planId);
        PlanPayload payload = jsonCodec.fromJson(candidate.getPayloadJson(), PlanPayload.class);
        PlanningJob job = jobMapper.selectById(candidate.getJobId());
        TravelIntent intent = null;
        if (job != null && job.getIntentId() != null) {
            IntentSnapshot snap = intentMapper.selectById(job.getIntentId());
            if (snap != null) {
                intent = jsonCodec.fromJson(snap.getPayloadJson(), TravelIntent.class);
            }
        }
        PlanPayload recalculated = optimizerService.recalculateWithoutNode(payload, nodeKey, intent);
        candidate.setPayloadJson(jsonCodec.toJson(recalculated));
        candidateMapper.updateById(candidate);
        return planningConvert.toPlanVO(candidate);
    }

    @Transactional
    public void markPlanSelected(Long ownerId, Long planId) {
        PlanCandidate candidate = requireOwnedPlan(ownerId, planId);
        candidate.setState("SELECTED");
        candidateMapper.updateById(candidate);
    }

    @Transactional
    public PlanningJobVO cancelJob(Long ownerId, Long jobId) {
        PlanningJob job = requireOwnedJob(ownerId, jobId);
        if ("QUEUED".equals(job.getState()) || "RUNNING".equals(job.getState())) {
            job.setCancelRequested(true);
            job.setState("CANCELED");
            job.setUpdatedAt(Instant.now());
            jobMapper.updateById(job);
        }
        return getJob(ownerId, jobId);
    }

    public SseEmitter streamEvents(Long ownerId, Long jobId, int afterSeq) {
        PlanningJob job = requireOwnedJob(ownerId, jobId);
        SseEmitter emitter = sseEventBroker.register(jobId);

        List<PlanningEvent> history = eventMapper.selectList(new LambdaQueryWrapper<PlanningEvent>()
                .eq(PlanningEvent::getJobId, jobId)
                .gt(PlanningEvent::getSeq, afterSeq)
                .orderByAsc(PlanningEvent::getSeq));
        try {
            for (PlanningEvent ev : history) {
                emitter.send(SseEmitter.event()
                        .id(String.valueOf(ev.getSeq()))
                        .name(ev.getEventType())
                        .data(ev.getPayloadJson()));
            }
            if (isTerminal(job.getState())) {
                emitter.complete();
            }
        } catch (IOException ex) {
            emitter.completeWithError(ex);
        }
        return emitter;
    }

    private PlanningJob requireOwnedJob(Long ownerId, Long jobId) {
        PlanningJob job = jobMapper.selectById(jobId);
        if (job == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "规划任务不存在");
        }
        if (!job.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return job;
    }

    private PlanCandidate requireOwnedPlan(Long ownerId, Long planId) {
        PlanCandidate candidate = candidateMapper.selectById(planId);
        if (candidate == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "候选方案不存在");
        }
        if (!candidate.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return candidate;
    }

    private boolean isTerminal(String state) {
        return "SUCCEEDED".equals(state) || "PARTIAL".equals(state)
                || "FAILED".equals(state) || "CANCELED".equals(state);
    }
}
