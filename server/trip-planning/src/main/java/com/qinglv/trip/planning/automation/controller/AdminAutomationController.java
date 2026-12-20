package com.qinglv.trip.planning.automation.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.planning.automation.entity.KbChangeProposal;
import com.qinglv.trip.planning.automation.entity.KbEntityChangeLog;
import com.qinglv.trip.planning.automation.entity.SysJobExecutionLog;
import com.qinglv.trip.planning.automation.entity.SysScheduledJob;
import com.qinglv.trip.planning.automation.service.AmapPoiAuditService;
import com.qinglv.trip.planning.automation.service.ChangeProposalReviewService;
import com.qinglv.trip.planning.automation.service.DynamicJobSchedulerService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/automation")
@RequiredArgsConstructor
public class AdminAutomationController {

    private final DynamicJobSchedulerService schedulerService;
    private final ChangeProposalReviewService reviewService;
    private final AmapPoiAuditService amapPoiAuditService;

    // --- 1. Dynamic Scheduled Job Control Center ---

    @GetMapping("/jobs")
    public R<List<SysScheduledJob>> listJobs() {
        return R.ok(schedulerService.listJobs());
    }

    @PutMapping("/jobs/{id}")
    public R<SysScheduledJob> updateJob(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Boolean enabled = body.get("enabled") instanceof Boolean b ? b : null;
        String cronExpr = body.get("cronExpr") != null ? String.valueOf(body.get("cronExpr")) : null;
        String intervalLabel = body.get("intervalLabel") != null ? String.valueOf(body.get("intervalLabel")) : null;
        Boolean notifyEmailEnabled = body.get("notifyEmailEnabled") instanceof Boolean b ? b : null;
        String notifyEmailTo = body.get("notifyEmailTo") != null ? String.valueOf(body.get("notifyEmailTo")) : null;
        return R.ok(schedulerService.updateJobConfig(id, enabled, cronExpr, intervalLabel, notifyEmailEnabled, notifyEmailTo));
    }

    @PostMapping("/jobs/{id}/run")
    public R<SysJobExecutionLog> runJobNow(@PathVariable Long id) {
        return R.ok(schedulerService.triggerNow(id));
    }

    @GetMapping("/jobs/logs")
    public R<List<SysJobExecutionLog>> listJobLogs(@RequestParam(required = false) String jobCode,
                                                   @RequestParam(defaultValue = "40") int limit) {
        return R.ok(schedulerService.listExecutionLogs(jobCode, limit));
    }

    // --- 2. Incremental Diff Review Workbench ---

    @GetMapping("/proposals")
    public R<Map<String, Object>> listProposals(@RequestParam(defaultValue = "PENDING") String status,
                                                @RequestParam(defaultValue = "ALL") String priority,
                                                @RequestParam(defaultValue = "ALL") String batchScope,
                                                @RequestParam(defaultValue = "ALL") String moduleType) {
        return R.ok(reviewService.listProposalsWithStats(status, priority, batchScope, moduleType));
    }

    @PostMapping("/proposals/{id}/approve")
    public R<KbChangeProposal> approveProposal(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        String operator = body != null && body.get("operator") != null ? String.valueOf(body.get("operator")) : "ADMIN";
        String afterJson = body != null && body.get("afterJson") != null ? String.valueOf(body.get("afterJson")) : null;
        String note = body != null && body.get("reviewNote") != null ? String.valueOf(body.get("reviewNote")) : null;
        return R.ok(reviewService.approve(id, operator, afterJson, note));
    }

    @PostMapping("/proposals/{id}/reject")
    public R<KbChangeProposal> rejectProposal(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        String operator = body != null && body.get("operator") != null ? String.valueOf(body.get("operator")) : "ADMIN";
        String note = body != null && body.get("reviewNote") != null ? String.valueOf(body.get("reviewNote")) : null;
        return R.ok(reviewService.reject(id, operator, note));
    }

    @PostMapping("/proposals/batch-approve")
    public R<Map<String, Object>> batchApproveProposals(@RequestBody Map<String, Object> body) {
        List<Long> ids = parseLongIds(body.get("ids"));
        String operator = body.get("operator") != null ? String.valueOf(body.get("operator")) : "ADMIN";
        String note = body.get("reviewNote") != null ? String.valueOf(body.get("reviewNote")) : null;
        return R.ok(reviewService.batchApprove(ids, operator, note));
    }

    @PostMapping("/proposals/batch-reject")
    public R<Map<String, Object>> batchRejectProposals(@RequestBody Map<String, Object> body) {
        List<Long> ids = parseLongIds(body.get("ids"));
        String operator = body.get("operator") != null ? String.valueOf(body.get("operator")) : "ADMIN";
        String note = body.get("reviewNote") != null ? String.valueOf(body.get("reviewNote")) : null;
        return R.ok(reviewService.batchReject(ids, operator, note));
    }

    private List<Long> parseLongIds(Object raw) {
        if (!(raw instanceof List<?> list)) return List.of();
        return list.stream()
                .filter(java.util.Objects::nonNull)
                .map(o -> Long.parseLong(String.valueOf(o).trim()))
                .toList();
    }

    // --- 3. Entity Lifecycle Change History & Rollback ---

    @GetMapping("/change-logs")
    public R<List<KbEntityChangeLog>> listChangeLogs(@RequestParam(required = false) String entityType,
                                                     @RequestParam(required = false) Long entityId,
                                                     @RequestParam(required = false) String cityName,
                                                     @RequestParam(defaultValue = "60") int limit) {
        return R.ok(reviewService.listChangeLogs(entityType, entityId, cityName, limit));
    }

    @PostMapping("/discover-city-highlights")
    public R<AmapPoiAuditService.AuditSummary> discoverCityHighlights(@RequestParam("cityName") String cityName) {
        return R.ok(amapPoiAuditService.discoverCityMultiCategoryHighlights(cityName));
    }

    @PostMapping("/enrich-top-cities")
    public R<AmapPoiAuditService.AuditSummary> enrichTopCities(
            @RequestParam(defaultValue = "50") int topCityLimit,
            @RequestParam(defaultValue = "3") int cityBatchSize,
            @RequestParam(defaultValue = "10") int existingEnrichLimit) {
        return R.ok(amapPoiAuditService.runTopCitiesAmapAndSemanticPipeline(topCityLimit, cityBatchSize, existingEnrichLimit));
    }

    @PostMapping("/sync-wishlist-popularity")
    public R<AmapPoiAuditService.AuditSummary> syncWishlistPopularity() {
        return R.ok(amapPoiAuditService.syncWishlistPopularityAndProposals());
    }

    @PostMapping("/change-logs/{id}/rollback")
    public R<KbEntityChangeLog> rollback(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        String operator = body != null && body.get("operator") != null ? String.valueOf(body.get("operator")) : "ADMIN";
        return R.ok(reviewService.rollback(id, operator));
    }
}
