package com.qinglv.trip.planning.automation.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.planning.automation.entity.KbChangeProposal;
import com.qinglv.trip.planning.automation.entity.KbEntityChangeLog;
import com.qinglv.trip.planning.automation.mapper.KbChangeProposalMapper;
import com.qinglv.trip.planning.automation.mapper.KbEntityChangeLogMapper;
import com.qinglv.trip.planning.domain.entity.KbDynamicAdvisory;
import com.qinglv.trip.planning.mapper.KbDynamicAdvisoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Incremental, Deduplicated Diff Proposal Queue & Entity Lifecycle Change History Service.
 * - Never overwrites unreviewed proposals from previous days (preserves batch_date vs last_seen_date).
 * - Merges repeated captures of the same PENDING event via dedup_key (increments hit_count & appends evidence).
 * - Writes an immutable lifecycle record to kb_entity_change_log on every approval/rollback.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChangeProposalReviewService {

    private final KbChangeProposalMapper proposalMapper;
    private final KbEntityChangeLogMapper changeLogMapper;
    private final KbDynamicAdvisoryMapper advisoryMapper;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public record SubmitOutcome(boolean createdNew, KbChangeProposal proposal) {
    }

    @Transactional
    public SubmitOutcome submitOrMergeProposal(String dedupKey,
                                               String priority,
                                               String moduleType,
                                               String actionType,
                                               Long targetEntityId,
                                               String cityName,
                                               String title,
                                               String diffSummary,
                                               Map<String, Object> beforeObj,
                                               Map<String, Object> afterObj,
                                               Map<String, Object> evidenceItem,
                                               int confidence) {
        LocalDate today = LocalDate.now();
        Instant now = Instant.now();

        KbChangeProposal existing = proposalMapper.selectOne(new LambdaQueryWrapper<KbChangeProposal>()
                .eq(KbChangeProposal::getDedupKey, dedupKey)
                .eq(KbChangeProposal::getStatus, "PENDING")
                .last("LIMIT 1"));

        if (existing != null) {
            existing.setLastSeenDate(today);
            existing.setHitCount((existing.getHitCount() != null ? existing.getHitCount() : 1) + 1);
            existing.setPriority(higherPriority(existing.getPriority(), priority));
            existing.setConfidence(Math.min(99, Math.max(existing.getConfidence() != null ? existing.getConfidence() : 75, confidence) + 3));
            if (diffSummary != null && !diffSummary.isBlank()) {
                existing.setDiffSummary(diffSummary);
            }
            if (evidenceItem != null && !evidenceItem.isEmpty()) {
                List<Map<String, Object>> evList = parseList(existing.getEvidenceJson());
                evList.add(evidenceItem);
                existing.setEvidenceJson(toJsonSafe(evList));
            }
            existing.setUpdatedAt(now);
            proposalMapper.updateById(existing);
            return new SubmitOutcome(false, existing);
        }

        List<Map<String, Object>> evidence = new ArrayList<>();
        if (evidenceItem != null && !evidenceItem.isEmpty()) {
            evidence.add(evidenceItem);
        }

        KbChangeProposal fresh = KbChangeProposal.builder()
                .id(IdGenerator.nextId())
                .dedupKey(dedupKey)
                .batchDate(today)
                .lastSeenDate(today)
                .hitCount(1)
                .priority(priority != null ? priority : "P2_NORMAL")
                .moduleType(moduleType)
                .actionType(actionType)
                .targetEntityId(targetEntityId)
                .cityName(cityName)
                .title(title)
                .diffSummary(diffSummary)
                .beforeJson(beforeObj != null ? toJsonSafe(beforeObj) : null)
                .afterJson(toJsonSafe(afterObj != null ? afterObj : Map.of()))
                .evidenceJson(toJsonSafe(evidence))
                .confidence(confidence)
                .status("PENDING")
                .createdAt(now)
                .updatedAt(now)
                .build();
        proposalMapper.insert(fresh);
        return new SubmitOutcome(true, fresh);
    }

    public Map<String, Object> listProposalsWithStats(String status, String priority, String batchScope, String moduleType) {
        LocalDate today = LocalDate.now();
        LambdaQueryWrapper<KbChangeProposal> q = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            q.eq(KbChangeProposal::getStatus, status.toUpperCase());
        }
        if (priority != null && !priority.isBlank() && !"ALL".equalsIgnoreCase(priority)) {
            q.eq(KbChangeProposal::getPriority, priority.toUpperCase());
        }
        if (moduleType != null && !moduleType.isBlank() && !"ALL".equalsIgnoreCase(moduleType)) {
            q.eq(KbChangeProposal::getModuleType, moduleType.toUpperCase());
        }
        if ("TODAY".equalsIgnoreCase(batchScope)) {
            q.eq(KbChangeProposal::getBatchDate, today);
        } else if ("CARRYOVER".equalsIgnoreCase(batchScope)) {
            q.lt(KbChangeProposal::getBatchDate, today);
        }

        List<KbChangeProposal> items = proposalMapper.selectList(q);
        items.sort(Comparator
                .comparingInt((KbChangeProposal p) -> priorityRank(p.getPriority()))
                .thenComparing(KbChangeProposal::getBatchDate, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(KbChangeProposal::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder())));

        List<KbChangeProposal> allPending = proposalMapper.selectList(new LambdaQueryWrapper<KbChangeProposal>()
                .eq(KbChangeProposal::getStatus, "PENDING"));
        long todayPending = allPending.stream().filter(p -> today.equals(p.getBatchDate())).count();
        long carryoverPending = allPending.stream().filter(p -> p.getBatchDate() != null && p.getBatchDate().isBefore(today)).count();
        long p0Pending = allPending.stream().filter(p -> "P0_URGENT".equals(p.getPriority())).count();
        long p1Pending = allPending.stream().filter(p -> "P1_HIGH".equals(p.getPriority())).count();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("todayDate", today.toString());
        result.put("stats", Map.of(
                "totalPending", allPending.size(),
                "todayPending", todayPending,
                "carryoverPending", carryoverPending,
                "p0Urgent", p0Pending,
                "p1High", p1Pending
        ));
        return result;
    }

    @Transactional
    public KbChangeProposal approve(Long proposalId, String operator, String overrideAfterJson, String reviewNote) {
        KbChangeProposal p = proposalMapper.selectById(proposalId);
        if (p == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "变更提案不存在");
        }
        if (!"PENDING".equals(p.getStatus())) {
            return p;
        }
        String effectiveAfter = (overrideAfterJson != null && !overrideAfterJson.isBlank())
                ? overrideAfterJson : p.getAfterJson();
        Map<String, Object> afterMap = parseMap(effectiveAfter);

        Long appliedEntityId = applyChangeToBusinessTable(p, afterMap);

        Instant now = Instant.now();
        p.setAfterJson(effectiveAfter);
        p.setTargetEntityId(appliedEntityId);
        p.setStatus("APPROVED");
        p.setReviewedBy(operator != null ? operator : "ADMIN");
        p.setReviewedAt(now);
        p.setReviewNote(reviewNote);
        p.setUpdatedAt(now);
        proposalMapper.updateById(p);

        String sourceUrl = extractFirstSourceUrl(p.getEvidenceJson());
        String changeType = resolveChangeType(p);
        changeLogMapper.insert(KbEntityChangeLog.builder()
                .id(IdGenerator.nextId())
                .entityType(p.getModuleType())
                .entityId(appliedEntityId != null ? appliedEntityId : p.getId())
                .cityName(p.getCityName())
                .entityTitle(p.getTitle())
                .changeType(changeType)
                .diffSummary(p.getDiffSummary())
                .beforeJson(p.getBeforeJson())
                .afterJson(effectiveAfter)
                .sourceUrl(sourceUrl)
                .proposalId(p.getId())
                .operator(operator != null ? operator : "ADMIN")
                .createdAt(now)
                .build());
        return p;
    }

    @Transactional
    public KbChangeProposal reject(Long proposalId, String operator, String reviewNote) {
        KbChangeProposal p = proposalMapper.selectById(proposalId);
        if (p == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "变更提案不存在");
        }
        p.setStatus("REJECTED");
        p.setReviewedBy(operator != null ? operator : "ADMIN");
        p.setReviewedAt(Instant.now());
        p.setReviewNote(reviewNote);
        p.setUpdatedAt(Instant.now());
        proposalMapper.updateById(p);
        return p;
    }

    @Transactional
    public Map<String, Object> batchApprove(List<Long> proposalIds, String operator, String reviewNote) {
        if (proposalIds == null || proposalIds.isEmpty()) {
            return Map.of("total", 0, "succeeded", 0, "failed", 0);
        }
        int succeeded = 0;
        int failed = 0;
        for (Long id : proposalIds) {
            try {
                KbChangeProposal res = approve(id, operator, null, reviewNote);
                if ("APPROVED".equals(res.getStatus())) succeeded++; else failed++;
            } catch (Exception ex) {
                log.warn("Batch approve skipped proposal {}: {}", id, ex.getMessage());
                failed++;
            }
        }
        return Map.of("total", proposalIds.size(), "succeeded", succeeded, "failed", failed);
    }

    @Transactional
    public Map<String, Object> batchReject(List<Long> proposalIds, String operator, String reviewNote) {
        if (proposalIds == null || proposalIds.isEmpty()) {
            return Map.of("total", 0, "succeeded", 0, "failed", 0);
        }
        int succeeded = 0;
        int failed = 0;
        for (Long id : proposalIds) {
            try {
                KbChangeProposal res = reject(id, operator, reviewNote);
                if ("REJECTED".equals(res.getStatus())) succeeded++; else failed++;
            } catch (Exception ex) {
                log.warn("Batch reject skipped proposal {}: {}", id, ex.getMessage());
                failed++;
            }
        }
        return Map.of("total", proposalIds.size(), "succeeded", succeeded, "failed", failed);
    }

    public List<KbEntityChangeLog> listChangeLogs(String entityType, Long entityId, String cityName, int limit) {
        LambdaQueryWrapper<KbEntityChangeLog> q = new LambdaQueryWrapper<>();
        if (entityType != null && !entityType.isBlank() && !"ALL".equalsIgnoreCase(entityType)) {
            q.eq(KbEntityChangeLog::getEntityType, entityType.toUpperCase());
        }
        if (entityId != null) {
            q.eq(KbEntityChangeLog::getEntityId, entityId);
        }
        if (cityName != null && !cityName.isBlank()) {
            q.like(KbEntityChangeLog::getCityName, cityName.trim());
        }
        q.orderByDesc(KbEntityChangeLog::getCreatedAt).last("LIMIT " + Math.max(1, Math.min(limit, 200)));
        return changeLogMapper.selectList(q);
    }

    @Transactional
    public KbEntityChangeLog rollback(Long logId, String operator) {
        KbEntityChangeLog origin = changeLogMapper.selectById(logId);
        if (origin == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "变更历史记录不存在");
        }
        if (origin.getBeforeJson() == null || origin.getBeforeJson().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该记录为首次新增，无前置快照可回滚");
        }
        Map<String, Object> beforeMap = parseMap(origin.getBeforeJson());
        if ("POI".equals(origin.getEntityType()) || "BOOKING_RULE".equals(origin.getEntityType())) {
            applyPoiFieldUpdate(origin.getEntityId(), beforeMap);
        }
        KbEntityChangeLog rb = KbEntityChangeLog.builder()
                .id(IdGenerator.nextId())
                .entityType(origin.getEntityType())
                .entityId(origin.getEntityId())
                .cityName(origin.getCityName())
                .entityTitle(origin.getEntityTitle())
                .changeType("ROLLBACK")
                .diffSummary("回滚历史变更 #" + origin.getId() + "：" + origin.getDiffSummary())
                .beforeJson(origin.getAfterJson())
                .afterJson(origin.getBeforeJson())
                .proposalId(origin.getProposalId())
                .operator(operator != null ? operator : "ADMIN")
                .createdAt(Instant.now())
                .build();
        changeLogMapper.insert(rb);
        return rb;
    }

    private Long applyChangeToBusinessTable(KbChangeProposal p, Map<String, Object> after) {
        try {
            if ("ADVISORY".equals(p.getModuleType())) {
                Long advId = IdGenerator.nextId();
                LocalDate today = LocalDate.now();
                KbDynamicAdvisory adv = new KbDynamicAdvisory();
                adv.setId(advId);
                adv.setTargetType("POI");
                adv.setCityName(p.getCityName() != null ? p.getCityName() : "全国");
                adv.setTargetName(String.valueOf(after.getOrDefault("targetName", p.getTitle())));
                adv.setAdvisoryType(String.valueOf(after.getOrDefault("advisoryType", "CLOSED_TEMP")));
                adv.setSeverity(String.valueOf(after.getOrDefault("severity", "HIGH")));
                adv.setScorePenalty(after.get("scorePenalty") instanceof Number n ? n.intValue() : 25);
                adv.setSummary(String.valueOf(after.getOrDefault("summary", p.getDiffSummary())));
                adv.setSource("AI_FRESHNESS");
                adv.setValidFrom(today);
                adv.setValidUntil(today.plusDays(30));
                adv.setEnabled(true);
                adv.setCreatedAt(Instant.now());
                advisoryMapper.insert(adv);
                return advId;
            }
            if ("POI".equals(p.getModuleType()) && "CREATE".equals(p.getActionType())) {
                return insertNewPoiFromProposal(p, after);
            }
            if (("POI".equals(p.getModuleType()) || "BOOKING_RULE".equals(p.getModuleType())) && p.getTargetEntityId() != null) {
                applyPoiFieldUpdate(p.getTargetEntityId(), after);
                return p.getTargetEntityId();
            }
        } catch (Exception ex) {
            log.warn("Failed to apply proposal {} to business table: {}", p.getId(), ex.getMessage());
        }
        return p.getTargetEntityId();
    }

    private void applyPoiFieldUpdate(Long poiId, Map<String, Object> fields) {
        if (poiId == null || fields == null || fields.isEmpty()) return;

        // Guardrail 3: Honor admin-locked fields (locked_fields_json) so AI/automation never overwrites verified edits
        java.util.Set<String> locked = loadLockedFields(poiId);

        if (fields.containsKey("bookingLeadDays") && !locked.contains("bookingLeadDays") && fields.get("bookingLeadDays") instanceof Number n) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET booking_lead_days = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    n.intValue(), poiId);
        }
        if (fields.containsKey("bookingDifficulty") && !locked.contains("bookingDifficulty")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET booking_difficulty = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("bookingDifficulty")), poiId);
        }
        if (fields.containsKey("bookingChannel") && !locked.contains("bookingChannel")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET booking_channel = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("bookingChannel")), poiId);
        }
        if (fields.containsKey("reservationRequired") && !locked.contains("reservationRequired") && fields.get("reservationRequired") instanceof Boolean b) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET reservation_required = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    b ? 1 : 0, poiId);
        }
        if (fields.containsKey("closedWeekdays") && !locked.contains("closedWeekdays")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET closed_weekdays = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("closedWeekdays")), poiId);
        }
        if (fields.containsKey("pitfallWarning") && !locked.contains("pitfallWarning")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET pitfall_warning = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("pitfallWarning")), poiId);
        }
        if (fields.containsKey("daytimeViability") && !locked.contains("daytimeViability")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET daytime_viability = ?, semantic_enriched_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("daytimeViability")), poiId);
        }
        if (fields.containsKey("bestTimeSlot") && !locked.contains("bestTimeSlot")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET best_time_slot = ?, semantic_enriched_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("bestTimeSlot")), poiId);
        }
        if (fields.containsKey("durationMin") && !locked.contains("durationMin") && fields.get("durationMin") instanceof Number n) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET duration_min = ?, semantic_enriched_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    n.intValue(), poiId);
        }
        if (fields.containsKey("poiType") && !locked.contains("poiType")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET poi_type = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("poiType")), poiId);
        }
        if (fields.containsKey("category") && !locked.contains("category")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET category = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("category")), poiId);
        }
        if (fields.containsKey("summary") && !locked.contains("summary")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET summary = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("summary")), poiId);
        }
        if (fields.containsKey("baseScore") && !locked.contains("baseScore") && fields.get("baseScore") instanceof Number n) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET base_score = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    n.doubleValue(), poiId);
        }
        if (fields.containsKey("recommendTier") && !locked.contains("recommendTier")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET recommend_tier = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("recommendTier")), poiId);
        }
        if (fields.containsKey("imageUrl") && !locked.contains("imageUrl")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET image_url = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("imageUrl")), poiId);
        }
        if (fields.containsKey("status") && !locked.contains("status")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET status = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("status")), poiId);
        }
        if (fields.containsKey("openHoursStatus") && !locked.contains("openHoursStatus")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET open_hours_status = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("openHoursStatus")), poiId);
        }
        if (fields.containsKey("ticketInfo") && !locked.contains("ticketInfo")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET ticket_info = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("ticketInfo")), poiId);
        }
        if (fields.containsKey("scenicLevel") && !locked.contains("scenicLevel")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET scenic_level = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("scenicLevel")), poiId);
        }
        if (fields.containsKey("altitudeM") && !locked.contains("altitudeM") && fields.get("altitudeM") instanceof Number n) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET altitude_m = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    n.intValue(), poiId);
        }
        if (fields.containsKey("address") && !locked.contains("address")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET address = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("address")), poiId);
        }
        if (fields.containsKey("contactPhone") && !locked.contains("contactPhone")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET contact_phone = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("contactPhone")), poiId);
        }
        if (fields.containsKey("ticketPriceMin") && !locked.contains("ticketPriceMin") && fields.get("ticketPriceMin") instanceof Number n) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET ticket_price_min = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    n.intValue(), poiId);
        }
        if (fields.containsKey("ticketPriceMax") && !locked.contains("ticketPriceMax") && fields.get("ticketPriceMax") instanceof Number n) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET ticket_price_max = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    n.intValue(), poiId);
        }
        if (fields.containsKey("freePolicy") && !locked.contains("freePolicy")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET free_policy = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("freePolicy")), poiId);
        }
        if (fields.containsKey("openTimeRange") && !locked.contains("openTimeRange")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET open_time_range = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("openTimeRange")), poiId);
        }
        if (fields.containsKey("lastEntryTime") && !locked.contains("lastEntryTime")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET last_entry_time = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("lastEntryTime")), poiId);
        }
        if (fields.containsKey("amapPoiId") && !locked.contains("amapPoiId")) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET amap_poi_id = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    String.valueOf(fields.get("amapPoiId")), poiId);
        }
        if (fields.containsKey("externalRating") && !locked.contains("externalRating") && fields.get("externalRating") instanceof Number n) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET external_rating = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    n.doubleValue(), poiId);
        }
        if (fields.containsKey("enabled") && !locked.contains("enabled") && fields.get("enabled") instanceof Boolean b) {
            jdbcTemplate.update("UPDATE kb_city_guide_entry SET enabled = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                    b ? 1 : 0, poiId);
        }
    }

    private java.util.Set<String> loadLockedFields(Long poiId) {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT locked_fields_json FROM kb_city_guide_entry WHERE id = ?", poiId);
            if (rows.isEmpty() || rows.get(0).get("locked_fields_json") == null) {
                return java.util.Set.of();
            }
            String json = String.valueOf(rows.get(0).get("locked_fields_json"));
            if (json.isBlank()) return java.util.Set.of();
            List<String> list = objectMapper.readValue(json, new TypeReference<>() {});
            return new java.util.LinkedHashSet<>(list);
        } catch (Exception ex) {
            return java.util.Set.of();
        }
    }

    private Long insertNewPoiFromProposal(KbChangeProposal p, Map<String, Object> after) {
        Long cityId = after.get("cityId") instanceof Number n ? n.longValue() : null;
        String cityCode = after.get("cityCode") != null ? String.valueOf(after.get("cityCode")) : null;
        String cityName = after.get("cityName") != null ? String.valueOf(after.get("cityName")) : p.getCityName();
        if (cityId == null && cityName != null && !cityName.isBlank()) {
            List<Map<String, Object>> cities = jdbcTemplate.queryForList(
                    "SELECT id, city_code, city_name FROM kb_city_profile WHERE city_name = ? LIMIT 1",
                    cityName.replace("市", "").trim());
            if (!cities.isEmpty()) {
                cityId = ((Number) cities.get(0).get("id")).longValue();
                cityCode = String.valueOf(cities.get(0).get("city_code"));
                cityName = String.valueOf(cities.get(0).get("city_name"));
            }
        }
        if (cityId == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "无法归属城市主数据，请先在城市中心维护：" + cityName);
        }
        Long newPoiId = IdGenerator.nextId();
        String title = after.get("title") != null ? String.valueOf(after.get("title")) : p.getTitle();
        String category = after.get("category") != null ? String.valueOf(after.get("category")) : "SPOT";
        String poiType = after.get("poiType") != null ? String.valueOf(after.get("poiType")) : "SCENIC";
        String bestTimeSlot = after.get("bestTimeSlot") != null ? String.valueOf(after.get("bestTimeSlot")) : "ANY";
        String daytimeViability = after.get("daytimeViability") != null ? String.valueOf(after.get("daytimeViability")) : "ALL_DAY";
        double baseScore = after.get("baseScore") instanceof Number n ? n.doubleValue() : 80.0;
        int durationMin = after.get("durationMin") instanceof Number n ? n.intValue() : 120;
        String recommendTier = after.get("recommendTier") != null ? String.valueOf(after.get("recommendTier")) : "AUTO_PLAN";
        String scenicLevel = after.get("scenicLevel") != null ? String.valueOf(after.get("scenicLevel")) : "NONE";
        String address = after.get("address") != null ? String.valueOf(after.get("address")) : null;
        String contactPhone = after.get("contactPhone") != null ? String.valueOf(after.get("contactPhone")) : null;
        Double lat = after.get("latitude") instanceof Number n ? n.doubleValue() : null;
        Double lng = after.get("longitude") instanceof Number n ? n.doubleValue() : null;
        String amapPoiId = after.get("amapPoiId") != null ? String.valueOf(after.get("amapPoiId")) : null;
        Double externalRating = after.get("externalRating") instanceof Number n ? n.doubleValue() : null;
        String imageUrl = after.get("imageUrl") != null ? String.valueOf(after.get("imageUrl")) : null;
        String openTimeRange = after.get("openTimeRange") != null ? String.valueOf(after.get("openTimeRange")) : null;
        String ticketInfo = after.get("ticketInfo") != null ? String.valueOf(after.get("ticketInfo")) : "以景区官方公告为准";
        String openHoursStatus = after.get("openHoursStatus") != null ? String.valueOf(after.get("openHoursStatus")) : "常规开放";
        String summary = after.get("summary") != null ? String.valueOf(after.get("summary")) : p.getDiffSummary();
        String closedWeekdays = after.get("closedWeekdays") != null ? String.valueOf(after.get("closedWeekdays")) : null;
        boolean reservationRequired = Boolean.TRUE.equals(after.get("reservationRequired"));
        Integer bookingLeadDays = after.get("bookingLeadDays") instanceof Number n ? n.intValue() : null;
        String pitfallWarning = after.get("pitfallWarning") != null ? String.valueOf(after.get("pitfallWarning")) : null;
        String source = after.get("source") != null ? String.valueOf(after.get("source")) : "AMAP_DISCOVERY";
        int wishlistHits = after.get("wishlistHitCount") instanceof Number n ? n.intValue() : 0;

        jdbcTemplate.update("""
                INSERT INTO kb_city_guide_entry
                  (id, city_id, city_code, city_name, category, poi_type, best_time_slot, daytime_viability,
                   base_score, recommend_tier, title, summary, image_url, ticket_info, open_hours_status, open_time_range,
                   duration_min, latitude, longitude, closed_weekdays, reservation_required, booking_lead_days, pitfall_warning,
                   scenic_level, address, contact_phone, amap_poi_id, external_rating, wishlist_hit_count,
                   last_verified_at, semantic_enriched_at, recommended, sort_order, source, status, enabled, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?,
                        ?, ?, ?, ?, ?, ?, ?, ?,
                        ?, ?, ?, ?, ?, ?, ?,
                        ?, ?, ?, ?, ?, ?,
                        CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 1, 20, ?, 'ACTIVE', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """,
                newPoiId, cityId, cityCode != null ? cityCode : String.valueOf(cityId), cityName,
                category, poiType, bestTimeSlot, daytimeViability,
                baseScore, recommendTier, title, summary, imageUrl, ticketInfo, openHoursStatus, openTimeRange,
                durationMin, lat, lng, closedWeekdays, reservationRequired ? 1 : 0, bookingLeadDays, pitfallWarning,
                scenicLevel, address, contactPhone, amapPoiId, externalRating, wishlistHits, source);
        return newPoiId;
    }

    private String resolveChangeType(KbChangeProposal p) {
        if ("CLOSE_ALERT".equals(p.getActionType())) return "CLOSED";
        if ("BOOKING_RULE".equals(p.getModuleType())) return "BOOKING_RULE";
        if ("CREATE".equals(p.getActionType())) return "VIRAL_SURGE";
        return "UPDATED";
    }

    private int priorityRank(String priority) {
        return switch (priority == null ? "" : priority) {
            case "P0_URGENT" -> 0;
            case "P1_HIGH" -> 1;
            default -> 2;
        };
    }

    private String higherPriority(String a, String b) {
        return priorityRank(a) <= priorityRank(b) ? a : b;
    }

    private String extractFirstSourceUrl(String evidenceJson) {
        List<Map<String, Object>> list = parseList(evidenceJson);
        for (Map<String, Object> item : list) {
            Object url = item.get("sourceUrl");
            if (url != null && !String.valueOf(url).isBlank()) {
                return String.valueOf(url);
            }
        }
        return null;
    }

    private List<Map<String, Object>> parseList(String json) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return new ArrayList<>();
        }
    }

    private Map<String, Object> parseMap(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private String toJsonSafe(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            return "{}";
        }
    }
}
