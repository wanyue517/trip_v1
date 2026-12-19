package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.planning.dto.CreatePlanningJobRequest;
import com.qinglv.trip.planning.dto.ManualPlanGenerateRequest;
import com.qinglv.trip.planning.dto.RemoveNodeRequest;
import com.qinglv.trip.planning.service.PlanningJobService;
import com.qinglv.trip.planning.vo.PlanCandidateVO;
import com.qinglv.trip.planning.vo.PlanningJobVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PlanningJobController {

    private final PlanningJobService planningJobService;

    @PostMapping("/planning/manual-generate")
    public R<List<PlanCandidateVO>> generateManualPlans(@Valid @RequestBody ManualPlanGenerateRequest request) {
        return R.ok(planningJobService.generateManualPlans(
                SecurityContextHelper.requireCurrentUserId(),
                request));
    }

    @PostMapping("/planning/jobs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public R<PlanningJobVO> createJob(
            @Valid @RequestBody CreatePlanningJobRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        Long convId = request.getConversationId() == null ? null : Long.parseLong(request.getConversationId());
        return R.ok(planningJobService.createJob(
                SecurityContextHelper.requireCurrentUserId(),
                convId,
                Long.parseLong(request.getIntentId()),
                idempotencyKey));
    }

    @GetMapping("/planning/jobs/{id}")
    public R<PlanningJobVO> getJob(@PathVariable("id") Long jobId) {
        return R.ok(planningJobService.getJob(SecurityContextHelper.requireCurrentUserId(), jobId));
    }

    @GetMapping(value = "/planning/jobs/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamEvents(
            @PathVariable("id") Long jobId,
            @RequestHeader(value = "Last-Event-ID", required = false) String lastEventId,
            @RequestParam(value = "afterSeq", defaultValue = "0") int afterSeq) {
        int cursor = afterSeq;
        if (lastEventId != null && !lastEventId.isBlank()) {
            try {
                cursor = Math.max(cursor, Integer.parseInt(lastEventId.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return planningJobService.streamEvents(SecurityContextHelper.requireCurrentUserId(), jobId, cursor);
    }

    @PostMapping("/planning/jobs/{id}/cancel")
    public R<PlanningJobVO> cancelJob(@PathVariable("id") Long jobId) {
        return R.ok(planningJobService.cancelJob(SecurityContextHelper.requireCurrentUserId(), jobId));
    }

    @GetMapping("/planning/jobs/{id}/plans")
    public R<List<PlanCandidateVO>> listJobPlans(@PathVariable("id") Long jobId) {
        return R.ok(planningJobService.listPlansByJob(SecurityContextHelper.requireCurrentUserId(), jobId));
    }

    @GetMapping("/plans/{id}")
    public R<PlanCandidateVO> getPlan(@PathVariable("id") Long planId) {
        return R.ok(planningJobService.getPlan(SecurityContextHelper.requireCurrentUserId(), planId));
    }

    @PostMapping("/plans/{id}/remove-node")
    public R<PlanCandidateVO> removeNode(@PathVariable("id") Long planId,
                                         @Valid @RequestBody RemoveNodeRequest request) {
        return R.ok(planningJobService.removeRecommendedNode(
                SecurityContextHelper.requireCurrentUserId(), planId, request.getNodeKey()));
    }
}
