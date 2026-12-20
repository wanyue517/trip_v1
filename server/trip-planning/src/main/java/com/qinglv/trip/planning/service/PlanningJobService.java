package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.infrastructure.sse.SseEventBroker;
import com.qinglv.trip.planning.convert.PlanningConvert;
import com.qinglv.trip.planning.dto.ManualPlanGenerateRequest;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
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
    private final PlaceConsolidationService placeConsolidationService;
    private final PlanningConvert planningConvert;
    private final SseEventBroker sseEventBroker;
    private final JsonCodec jsonCodec;
    private final JdbcTemplate jdbcTemplate;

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

    /**
     * Direct deterministic route planning for the "手动新建" (Manual Trip Creation) flow.
     * Bypasses LLM chat completely, consolidates DB-grounded stops via PlaceConsolidationService,
     * invokes RouteOptimizerService, persists PlanningJob + PlanCandidates, and returns verified candidates.
     */
    @Transactional
    public List<PlanCandidateVO> generateManualPlans(Long ownerId, ManualPlanGenerateRequest request) {
        String origin = request.getOrigin().trim();
        List<String> rawDestinations = request.getDestinations().stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        if (rawDestinations.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请至少选择一个目的地");
        }

        Integer resolvedDays = request.getDays();
        String startDate = (request.getStartDate() != null && !request.getStartDate().isBlank())
                ? request.getStartDate().trim() : null;
        String endDate = (request.getEndDate() != null && !request.getEndDate().isBlank())
                ? request.getEndDate().trim() : null;
        if (startDate != null && endDate != null) {
            try {
                LocalDate s = LocalDate.parse(startDate);
                LocalDate e = LocalDate.parse(endDate);
                if (!e.isBefore(s)) {
                    resolvedDays = (int) ChronoUnit.DAYS.between(s, e) + 1;
                }
            } catch (Exception ignored) {
            }
        }
        if (resolvedDays == null || resolvedDays < 1) {
            resolvedDays = Math.max(2, rawDestinations.size() * 2);
        }
        resolvedDays = Math.min(21, resolvedDays);

        String prefPace = null;
        String prefTransport = null;
        String prefInterestsJson = null;
        if (ownerId != null) {
            try {
                List<String[]> prefRows = jdbcTemplate.query(
                        "SELECT pace_pref, transport_pref, interests_json FROM user_preference WHERE user_id = ?",
                        (rs, rowNum) -> new String[]{rs.getString(1), rs.getString(2), rs.getString(3)},
                        ownerId);
                if (!prefRows.isEmpty()) {
                    prefPace = prefRows.get(0)[0];
                    prefTransport = prefRows.get(0)[1];
                    prefInterestsJson = prefRows.get(0)[2];
                }
            } catch (Exception ignored) {
            }
        }
        String returnMode = "OPEN_JAW".equalsIgnoreCase(request.getReturnMode()) ? "OPEN_JAW" : "ROUND_TRIP";
        String pace = (request.getPace() != null && !request.getPace().isBlank())
                ? request.getPace().trim().toUpperCase()
                : (prefPace != null && !prefPace.isBlank() ? prefPace.trim().toUpperCase() : "MODERATE");
        int travelers = (request.getTravelers() != null && request.getTravelers() > 0)
                ? Math.min(20, request.getTravelers()) : 1;

        List<String> preferredModes = request.getPreferredModes() == null
                ? new ArrayList<>()
                : new ArrayList<>(request.getPreferredModes().stream()
                .filter(m -> m != null && !m.isBlank())
                .map(m -> m.trim().toUpperCase())
                .distinct()
                .toList());
        if (preferredModes.isEmpty() && prefTransport != null && !prefTransport.isBlank()) {
            String prefMode = prefTransport.trim().toUpperCase();
            if (!"ANY".equals(prefMode) && !"BALANCED".equals(prefMode)) {
                preferredModes.add(prefMode);
            }
        }

        List<String> interests = new ArrayList<>();
        if (prefInterestsJson != null && !prefInterestsJson.isBlank()) {
            try {
                List<String> parsed = jsonCodec.fromJson(prefInterestsJson,
                        new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
                if (parsed != null) {
                    interests.addAll(parsed);
                }
            } catch (Exception ignored) {
            }
        }

        TravelIntent intent = TravelIntent.builder()
                .origin(origin)
                .rawPlaces(new ArrayList<>(rawDestinations))
                .mustVisit(new ArrayList<>(rawDestinations))
                .startDate(startDate)
                .endDate(endDate)
                .days(resolvedDays)
                .returnMode(returnMode)
                .travelers(travelers)
                .travelersAssumed(false)
                .budgetMax(request.getBudgetMax())
                .budgetScope("PER_PERSON")
                .pace(pace)
                .preferredModes(preferredModes)
                .interests(interests)
                .build();

        placeConsolidationService.consolidate(intent);
        if (intent.getMustVisit() == null || intent.getMustVisit().isEmpty()) {
            intent.setMustVisit(new ArrayList<>(rawDestinations));
        }

        List<PlanPayload> payloads = optimizerService.generateCandidates(intent, 1, null);
        if (payloads == null || payloads.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "当前条件下暂无可用路线方案，请调整天数、预算或交通偏好后重试");
        }

        Instant now = Instant.now();
        IntentSnapshot intentSnap = new IntentSnapshot();
        intentSnap.setId(IdGenerator.nextId());
        intentSnap.setConversationId(null);
        intentSnap.setVersionNo(1);
        intentSnap.setPayloadJson(jsonCodec.toJson(intent));
        intentSnap.setSchemaVersion(1);
        intentSnap.setCreatedAt(now);
        intentMapper.insert(intentSnap);

        PlanningJob job = new PlanningJob();
        job.setId(IdGenerator.nextId());
        job.setOwnerId(ownerId);
        job.setConversationId(null);
        job.setKind("MANUAL_PLAN");
        job.setIntentId(intentSnap.getId());
        job.setState("SUCCEEDED");
        job.setStage("DONE");
        job.setLastSeq(1);
        job.setCancelRequested(false);
        job.setIdempotencyKey("manual_" + UUID.randomUUID());
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        jobMapper.insert(job);

        List<PlanCandidateVO> results = new ArrayList<>();
        for (PlanPayload payload : payloads) {
            PlanCandidate candidate = new PlanCandidate();
            candidate.setId(IdGenerator.nextId());
            candidate.setJobId(job.getId());
            candidate.setOwnerId(ownerId);
            candidate.setStrategy(payload.getStrategy());
            candidate.setValidationState("VERIFIED");
            candidate.setState("CANDIDATE");
            candidate.setPayloadJson(jsonCodec.toJson(payload));
            candidate.setScoreJson("{\"score\":" + payload.getScore() + "}");
            candidate.setCreatedAt(now);
            candidateMapper.insert(candidate);
            results.add(planningConvert.toPlanVO(candidate));
        }
        return results;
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
        return "SUCCEEDED".equals(state) || "DONE".equals(state) || "PARTIAL".equals(state)
                || "FAILED".equals(state) || "CANCELED".equals(state);
    }
}
