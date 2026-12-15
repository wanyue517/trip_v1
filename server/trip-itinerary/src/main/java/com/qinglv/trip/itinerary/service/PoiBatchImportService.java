package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.KbImportBatch;
import com.qinglv.trip.itinerary.domain.entity.KbImportBatchItem;
import com.qinglv.trip.itinerary.domain.entity.KbPoiTagRel;
import com.qinglv.trip.itinerary.dto.PoiImportRow;
import com.qinglv.trip.itinerary.mapper.KbCityGuideEntryMapper;
import com.qinglv.trip.itinerary.mapper.KbImportBatchItemMapper;
import com.qinglv.trip.itinerary.mapper.KbImportBatchMapper;
import com.qinglv.trip.itinerary.mapper.KbPoiTagRelMapper;
import com.qinglv.trip.itinerary.service.importer.ExcelXlsxPoiImportParser;
import com.qinglv.trip.itinerary.service.importer.PoiImportParser;
import com.qinglv.trip.itinerary.service.scoring.PoiType;
import com.qinglv.trip.itinerary.vo.PoiImportBatchVO;
import com.qinglv.trip.itinerary.vo.PoiImportPreviewVO;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbTagDict;
import com.qinglv.trip.planning.mapper.KbCityProfileMapper;
import com.qinglv.trip.planning.mapper.KbTagDictMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PoiBatchImportService {

    private final KbCityGuideEntryMapper guideMapper;
    private final KbPoiTagRelMapper poiTagRelMapper;
    private final KbTagDictMapper tagDictMapper;
    private final KbCityProfileMapper cityProfileMapper;
    private final KbImportBatchMapper batchMapper;
    private final KbImportBatchItemMapper batchItemMapper;
    private final ExcelXlsxPoiImportParser excelParser;
    private final JsonCodec jsonCodec;
    private final Map<String, PoiImportParser> parsersByFormat;

    public PoiBatchImportService(KbCityGuideEntryMapper guideMapper,
                                 KbPoiTagRelMapper poiTagRelMapper,
                                 KbTagDictMapper tagDictMapper,
                                 KbCityProfileMapper cityProfileMapper,
                                 KbImportBatchMapper batchMapper,
                                 KbImportBatchItemMapper batchItemMapper,
                                 ExcelXlsxPoiImportParser excelParser,
                                 JsonCodec jsonCodec,
                                 List<PoiImportParser> parsers) {
        this.guideMapper = guideMapper;
        this.poiTagRelMapper = poiTagRelMapper;
        this.tagDictMapper = tagDictMapper;
        this.cityProfileMapper = cityProfileMapper;
        this.batchMapper = batchMapper;
        this.batchItemMapper = batchItemMapper;
        this.excelParser = excelParser;
        this.jsonCodec = jsonCodec;
        this.parsersByFormat = parsers.stream()
                .collect(Collectors.toMap(p -> p.format().toUpperCase(Locale.ROOT), Function.identity()));
    }

    private record PoiSnapshot(KbCityGuideEntry entry, List<KbPoiTagRel> tags) {
    }

    public byte[] generateExcelTemplate() {
        return excelParser.generateTemplateXlsx();
    }

    public PoiImportPreviewVO preview(String format, String fileName, String mergeMode, byte[] bytes) {
        String fmt = normalizeFormat(format, fileName);
        String mode = normalizeMergeMode(mergeMode);
        List<PoiImportRow> rows = parseRows(fmt, bytes);

        LookupContext lookup = buildLookupContext();
        List<PoiImportPreviewVO.RowDiffVO> diffs = new ArrayList<>();
        int inserts = 0, updates = 0, skips = 0, conflicts = 0, failed = 0;

        for (PoiImportRow row : rows) {
            EvaluatedRow eval = evaluateRow(row, mode, lookup);
            diffs.add(eval.diff());
            switch (eval.diff().getAction()) {
                case "INSERT" -> inserts++;
                case "UPDATE" -> updates++;
                case "SKIP" -> skips++;
                case "CONFLICT_SUSPECT" -> conflicts++;
                default -> failed++;
            }
        }

        return PoiImportPreviewVO.builder()
                .format(fmt)
                .fileName(fileName != null ? fileName : "upload." + fmt.toLowerCase(Locale.ROOT))
                .mergeMode(mode)
                .totalRows(rows.size())
                .insertCount(inserts)
                .updateCount(updates)
                .skipCount(skips)
                .conflictCount(conflicts)
                .failedCount(failed)
                .rows(diffs)
                .build();
    }

    @Transactional
    public PoiImportBatchVO commit(Long operatorId, String format, String fileName, String mergeMode, byte[] bytes) {
        String fmt = normalizeFormat(format, fileName);
        String mode = normalizeMergeMode(mergeMode);
        List<PoiImportRow> rows = parseRows(fmt, bytes);

        LookupContext lookup = buildLookupContext();
        Instant now = Instant.now();
        KbImportBatch batch = new KbImportBatch();
        batch.setId(IdGenerator.nextId());
        batch.setBatchNo("IMP-" + DateTimeFormatter.ofPattern("yyyyMMddHHmmss").format(
                java.time.LocalDateTime.now()) + "-" + (batch.getId() % 1000));
        batch.setFormat(fmt);
        batch.setFileName(fileName != null ? fileName : "upload." + fmt.toLowerCase(Locale.ROOT));
        batch.setMergeMode(mode);
        batch.setOperatorId(operatorId != null ? operatorId : 0L);
        batch.setStatus("COMMITTED");
        batch.setTotalRows(rows.size());
        batch.setCreatedAt(now);

        int inserts = 0, updates = 0, skips = 0, failed = 0;
        List<KbImportBatchItem> batchItems = new ArrayList<>();

        for (PoiImportRow row : rows) {
            EvaluatedRow eval = evaluateRow(row, mode, lookup);
            String action = eval.diff().getAction();

            KbImportBatchItem item = new KbImportBatchItem();
            item.setId(IdGenerator.nextId());
            item.setBatchId(batch.getId());
            item.setRowIndex(row.getRowIndex());
            item.setCityName(row.getCityName());
            item.setPoiTitle(row.getTitle());

            if ("INSERT".equals(action)) {
                KbCityGuideEntry created = executeInsert(row, eval.city(), lookup, now);
                lookup.registerNew(created);
                item.setAction("INSERT");
                item.setPoiId(created.getId());
                item.setAfterSnapshotJson(jsonCodec.toJson(snapshotOf(created.getId())));
                item.setMessage("新增成功");
                inserts++;
            } else if ("UPDATE".equals(action)) {
                KbCityGuideEntry target = eval.matched();
                String beforeJson = jsonCodec.toJson(snapshotOf(target.getId()));
                executeUpdate(target, row, mode, eval.lockedFields(), lookup, now);
                item.setAction("UPDATE");
                item.setPoiId(target.getId());
                item.setBeforeSnapshotJson(beforeJson);
                item.setAfterSnapshotJson(jsonCodec.toJson(snapshotOf(target.getId())));
                item.setMessage(String.join("; ", eval.diff().getChanges()));
                updates++;
            } else if ("SKIP".equals(action) || "CONFLICT_SUSPECT".equals(action)) {
                item.setAction("SKIP");
                item.setPoiId(eval.matched() != null ? eval.matched().getId() : null);
                item.setMessage(eval.diff().getMessage());
                skips++;
            } else {
                item.setAction("FAILED");
                item.setMessage(eval.diff().getMessage());
                failed++;
            }
            batchItems.add(item);
        }

        batch.setInsertedCount(inserts);
        batch.setUpdatedCount(updates);
        batch.setSkippedCount(skips);
        batch.setFailedCount(failed);
        batchMapper.insert(batch);
        for (KbImportBatchItem bi : batchItems) {
            batchItemMapper.insert(bi);
        }
        return toBatchVO(batch);
    }

    public List<PoiImportBatchVO> listBatches() {
        return batchMapper.selectList(new LambdaQueryWrapper<KbImportBatch>()
                        .orderByDesc(KbImportBatch::getCreatedAt)
                        .last("LIMIT 30"))
                .stream().map(this::toBatchVO).toList();
    }

    @Transactional
    public PoiImportBatchVO rollbackBatch(Long batchId) {
        KbImportBatch batch = batchMapper.selectById(batchId);
        if (batch == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "导入批次不存在");
        }
        if ("ROLLED_BACK".equalsIgnoreCase(batch.getStatus())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该批次已回滚");
        }
        List<KbImportBatchItem> items = batchItemMapper.selectList(new LambdaQueryWrapper<KbImportBatchItem>()
                .eq(KbImportBatchItem::getBatchId, batchId)
                .orderByDesc(KbImportBatchItem::getRowIndex));

        for (KbImportBatchItem item : items) {
            if (item.getPoiId() == null) continue;
            if ("INSERT".equals(item.getAction())) {
                poiTagRelMapper.delete(new LambdaQueryWrapper<KbPoiTagRel>().eq(KbPoiTagRel::getPoiId, item.getPoiId()));
                guideMapper.deleteById(item.getPoiId());
            } else if ("UPDATE".equals(item.getAction()) && item.getBeforeSnapshotJson() != null) {
                try {
                    PoiSnapshot before = jsonCodec.fromJson(item.getBeforeSnapshotJson(), PoiSnapshot.class);
                    if (before != null && before.entry() != null) {
                        guideMapper.updateById(before.entry());
                        poiTagRelMapper.delete(new LambdaQueryWrapper<KbPoiTagRel>().eq(KbPoiTagRel::getPoiId, item.getPoiId()));
                        if (before.tags() != null) {
                            for (KbPoiTagRel rel : before.tags()) {
                                poiTagRelMapper.insert(rel);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
        batch.setStatus("ROLLED_BACK");
        batch.setRolledBackAt(Instant.now());
        batchMapper.updateById(batch);
        return toBatchVO(batch);
    }

    private KbCityGuideEntry executeInsert(PoiImportRow row, KbCityProfile city, LookupContext lookup, Instant now) {
        String poiType = PoiType.normalize(row.getPoiType(), null);
        KbCityGuideEntry entry = new KbCityGuideEntry();
        entry.setId(IdGenerator.nextId());
        entry.setCityId(city.getId());
        entry.setCityCode(city.getCityCode());
        entry.setCityName(city.getCityName());
        entry.setExternalId(row.getExternalId());
        entry.setPoiType(poiType);
        entry.setCategory("ANCHOR".equals(poiType) ? "HOTEL_ZONE" : ("FOOD_LANDMARK".equals(poiType) ? "FOOD" : "SPOT"));
        entry.setBestTimeSlot(row.getBestTimeSlot() != null ? row.getBestTimeSlot().trim().toUpperCase(Locale.ROOT) : "ANY");
        entry.setBaseScore(row.getBaseScore() != null ? row.getBaseScore() : BigDecimal.valueOf(60));
        entry.setTitle(row.getTitle().trim());
        entry.setSummary(row.getSummary());
        entry.setImageUrl(row.getImageUrl());
        entry.setTicketInfo(row.getTicketInfo());
        entry.setOpenHoursStatus(row.getOpenHoursStatus());
        entry.setDurationMin(row.getDurationMin() != null ? row.getDurationMin() : 120);
        entry.setLatitude(row.getLatitude() != null ? row.getLatitude() : city.getLatitude());
        entry.setLongitude(row.getLongitude() != null ? row.getLongitude() : city.getLongitude());
        if (row.getClosedRules() != null) {
            entry.setClosedRulesJson(jsonCodec.toJson(row.getClosedRules()));
        }
        entry.setRecommended(Boolean.TRUE.equals(row.getRecommended()));
        entry.setSortOrder(10);
        entry.setSource("IMPORT");
        entry.setEnabled(row.getEnabled() == null || row.getEnabled());
        entry.setCreatedAt(now);
        entry.setUpdatedAt(now);
        guideMapper.insert(entry);

        applyTagMerge(entry.getId(), row, "PATCH", lookup, now);
        return entry;
    }

    private void executeUpdate(KbCityGuideEntry target, PoiImportRow row, String mode,
                               Set<String> lockedFields, LookupContext lookup, Instant now) {
        if (row.getExternalId() != null && !lockedFields.contains("externalId")) target.setExternalId(row.getExternalId());
        if (row.getPoiType() != null && !lockedFields.contains("poiType")) {
            String normalized = PoiType.normalize(row.getPoiType(), target.getCategory());
            target.setPoiType(normalized);
            target.setCategory("ANCHOR".equals(normalized) ? "HOTEL_ZONE" : ("FOOD_LANDMARK".equals(normalized) ? "FOOD" : "SPOT"));
        }
        if (row.getBestTimeSlot() != null && !lockedFields.contains("bestTimeSlot")) {
            target.setBestTimeSlot(row.getBestTimeSlot().trim().toUpperCase(Locale.ROOT));
        }
        if (row.getBaseScore() != null && !lockedFields.contains("baseScore")) target.setBaseScore(row.getBaseScore());
        if (row.getSummary() != null && !lockedFields.contains("summary")) target.setSummary(row.getSummary());
        if (row.getImageUrl() != null && !lockedFields.contains("imageUrl")) target.setImageUrl(row.getImageUrl());
        if (row.getTicketInfo() != null && !lockedFields.contains("ticketInfo")) target.setTicketInfo(row.getTicketInfo());
        if (row.getOpenHoursStatus() != null && !lockedFields.contains("openHoursStatus")) target.setOpenHoursStatus(row.getOpenHoursStatus());
        if (row.getDurationMin() != null && !lockedFields.contains("durationMin")) target.setDurationMin(row.getDurationMin());
        if (row.getLatitude() != null && !lockedFields.contains("latitude")) target.setLatitude(row.getLatitude());
        if (row.getLongitude() != null && !lockedFields.contains("longitude")) target.setLongitude(row.getLongitude());
        if (row.getClosedRules() != null && !lockedFields.contains("closedRules")) {
            target.setClosedRulesJson(jsonCodec.toJson(row.getClosedRules()));
        }
        if (row.getRecommended() != null && !lockedFields.contains("recommended")) target.setRecommended(row.getRecommended());
        if (row.getEnabled() != null && !lockedFields.contains("enabled")) target.setEnabled(row.getEnabled());
        target.setUpdatedAt(now);
        guideMapper.updateById(target);

        applyTagMerge(target.getId(), row, mode, lookup, now);
    }

    private void applyTagMerge(Long poiId, PoiImportRow row, String mode, LookupContext lookup, Instant now) {
        List<KbPoiTagRel> existingRels = poiTagRelMapper.selectList(
                new LambdaQueryWrapper<KbPoiTagRel>().eq(KbPoiTagRel::getPoiId, poiId));
        Map<Long, KbPoiTagRel> existingByTagId = existingRels.stream()
                .collect(Collectors.toMap(KbPoiTagRel::getTagId, Function.identity(), (a, b) -> a));

        Set<Long> incomingTagIds = new HashSet<>();
        if (row.getAddTags() != null) {
            for (PoiImportRow.TagSpec spec : row.getAddTags()) {
                KbTagDict tag = lookup.resolveTag(spec.getCode());
                if (tag == null) continue;
                incomingTagIds.add(tag.getId());
                KbPoiTagRel cur = existingByTagId.get(tag.getId());
                if (cur != null) {
                    if (Boolean.TRUE.equals(cur.getLockedByAdmin())) {
                        continue; // Admin-locked tag is never overwritten by batch import
                    }
                    if (spec.getWeight() != null) cur.setBaseWeight(spec.getWeight());
                    if (spec.getValidFrom() != null) cur.setValidFrom(parseDate(spec.getValidFrom()));
                    if (spec.getValidUntil() != null) cur.setValidUntil(parseDate(spec.getValidUntil()));
                    if (spec.getNote() != null) cur.setNote(spec.getNote());
                    cur.setLastRefreshedAt(now); // Refreshes viral hype half-life decay clock!
                    cur.setUpdatedAt(now);
                    poiTagRelMapper.updateById(cur);
                } else {
                    KbPoiTagRel rel = new KbPoiTagRel();
                    rel.setId(IdGenerator.nextId());
                    rel.setPoiId(poiId);
                    rel.setTagId(tag.getId());
                    rel.setBaseWeight(spec.getWeight());
                    rel.setValidFrom(parseDate(spec.getValidFrom()));
                    rel.setValidUntil(parseDate(spec.getValidUntil()));
                    rel.setLastRefreshedAt(now);
                    rel.setSource("IMPORT");
                    rel.setLockedByAdmin(false);
                    rel.setNote(spec.getNote());
                    rel.setCreatedAt(now);
                    rel.setUpdatedAt(now);
                    poiTagRelMapper.insert(rel);
                }
            }
        }

        if (row.getRemoveTags() != null) {
            for (String code : row.getRemoveTags()) {
                KbTagDict tag = lookup.resolveTag(code);
                if (tag == null) continue;
                KbPoiTagRel cur = existingByTagId.get(tag.getId());
                if (cur != null && !Boolean.TRUE.equals(cur.getLockedByAdmin())) {
                    poiTagRelMapper.deleteById(cur.getId());
                }
            }
        }

        // SYNC mode: retire stale IMPORT-sourced tags not present in incoming snapshot, while keeping ADMIN-locked tags
        if ("SYNC".equals(mode) && row.getAddTags() != null) {
            for (KbPoiTagRel cur : existingRels) {
                if ("IMPORT".equalsIgnoreCase(cur.getSource())
                        && !Boolean.TRUE.equals(cur.getLockedByAdmin())
                        && !incomingTagIds.contains(cur.getTagId())) {
                    poiTagRelMapper.deleteById(cur.getId());
                }
            }
        }
    }

    private record EvaluatedRow(PoiImportPreviewVO.RowDiffVO diff, KbCityProfile city,
                                KbCityGuideEntry matched, Set<String> lockedFields) {
    }

    private EvaluatedRow evaluateRow(PoiImportRow row, String mode, LookupContext lookup) {
        if (row.getCityName() == null || row.getCityName().isBlank()) {
            return failed(row, "缺少城市名称");
        }
        if (row.getTitle() == null || row.getTitle().isBlank()) {
            return failed(row, "缺少景点名称");
        }
        KbCityProfile city = lookup.findCity(row.getCityName());
        if (city == null) {
            return failed(row, "城市主表(kb_city_profile)中未找到城市: " + row.getCityName());
        }

        // Check unknown tags (warn in message or fail)
        List<String> unknownTags = new ArrayList<>();
        if (row.getAddTags() != null) {
            for (PoiImportRow.TagSpec s : row.getAddTags()) {
                if (lookup.resolveTag(s.getCode()) == null) unknownTags.add(s.getCode());
            }
        }
        if (!unknownTags.isEmpty()) {
            return failed(row, "存在未注册的标签编码: " + String.join(", ", unknownTags));
        }

        // 3-Tier Deterministic Match: 1) externalId, 2) (cityId, normalizedTitle), 3) nearby suspect
        KbCityGuideEntry matched = null;
        if (row.getExternalId() != null && !row.getExternalId().isBlank()) {
            matched = lookup.byExternalId.get(row.getExternalId().trim());
        }
        if (matched == null) {
            matched = lookup.byCityAndTitle.get(city.getId() + "::" + normalizeTitle(row.getTitle()));
        }

        if (matched == null) {
            // Tier 3: nearby (<150m) suspect check
            KbCityGuideEntry nearby = lookup.findNearbySuspect(city.getId(), row.getTitle(), row.getLatitude(), row.getLongitude());
            if (nearby != null) {
                return new EvaluatedRow(PoiImportPreviewVO.RowDiffVO.builder()
                        .rowIndex(row.getRowIndex())
                        .action("CONFLICT_SUSPECT")
                        .matchedPoiId(String.valueOf(nearby.getId()))
                        .cityName(city.getCityName())
                        .title(row.getTitle())
                        .poiType(PoiType.normalize(row.getPoiType(), null))
                        .changes(List.of())
                        .lockedSkips(List.of())
                        .message("疑似与已有景点重复（距离<150m）: " + nearby.getTitle())
                        .build(), city, nearby, Set.of());
            }

            return new EvaluatedRow(PoiImportPreviewVO.RowDiffVO.builder()
                    .rowIndex(row.getRowIndex())
                    .action("INSERT")
                    .cityName(city.getCityName())
                    .title(row.getTitle())
                    .poiType(PoiType.normalize(row.getPoiType(), null))
                    .changes(List.of("新增景点及 " + (row.getAddTags() == null ? 0 : row.getAddTags().size()) + " 个标签"))
                    .lockedSkips(List.of())
                    .message("校验通过，将新增")
                    .build(), city, null, Set.of());
        }

        Set<String> lockedFields = parseLockedFields(matched.getLockedFieldsJson());
        List<String> changes = new ArrayList<>();
        List<String> lockedSkips = new ArrayList<>();

        checkDiff("poiType", matched.getPoiType(), row.getPoiType() != null ? PoiType.normalize(row.getPoiType(), matched.getCategory()) : null, lockedFields, changes, lockedSkips);
        checkDiff("bestTimeSlot", matched.getBestTimeSlot(), row.getBestTimeSlot(), lockedFields, changes, lockedSkips);
        checkDiff("ticketInfo", matched.getTicketInfo(), row.getTicketInfo(), lockedFields, changes, lockedSkips);
        checkDiff("openHoursStatus", matched.getOpenHoursStatus(), row.getOpenHoursStatus(), lockedFields, changes, lockedSkips);
        checkDiff("enabled", matched.getEnabled(), row.getEnabled(), lockedFields, changes, lockedSkips);
        if (row.getClosedRules() != null) {
            if (lockedFields.contains("closedRules")) lockedSkips.add("closedRules(管理员锁定)");
            else changes.add("更新周期闭馆规则");
        }
        if (row.getAddTags() != null && !row.getAddTags().isEmpty()) {
            changes.add("标签" + ("SYNC".equals(mode) ? "同步" : "增补") + ": "
                    + row.getAddTags().stream().map(PoiImportRow.TagSpec::getCode).collect(Collectors.joining(",")));
        }
        if (row.getRemoveTags() != null && !row.getRemoveTags().isEmpty()) {
            changes.add("移除标签: " + String.join(",", row.getRemoveTags()));
        }

        String action = changes.isEmpty() ? "SKIP" : "UPDATE";
        return new EvaluatedRow(PoiImportPreviewVO.RowDiffVO.builder()
                .rowIndex(row.getRowIndex())
                .action(action)
                .matchedPoiId(String.valueOf(matched.getId()))
                .cityName(city.getCityName())
                .title(matched.getTitle())
                .poiType(PoiType.normalize(row.getPoiType() != null ? row.getPoiType() : matched.getPoiType(), matched.getCategory()))
                .changes(changes)
                .lockedSkips(lockedSkips)
                .message(changes.isEmpty() ? "无字段或标签变化，跳过" : "将合并更新")
                .build(), city, matched, lockedFields);
    }

    private void checkDiff(String field, Object oldVal, Object newVal, Set<String> lockedFields,
                           List<String> changes, List<String> lockedSkips) {
        if (newVal == null || Objects.equals(String.valueOf(oldVal), String.valueOf(newVal))) {
            return;
        }
        if (lockedFields.contains(field)) {
            lockedSkips.add(field + "(管理员锁定)");
        } else {
            changes.add(field + ": " + oldVal + " -> " + newVal);
        }
    }

    private EvaluatedRow failed(PoiImportRow row, String msg) {
        return new EvaluatedRow(PoiImportPreviewVO.RowDiffVO.builder()
                .rowIndex(row.getRowIndex())
                .action("FAILED")
                .cityName(row.getCityName())
                .title(row.getTitle())
                .changes(List.of())
                .lockedSkips(List.of())
                .message(msg)
                .build(), null, null, Set.of());
    }

    private List<PoiImportRow> parseRows(String format, byte[] bytes) {
        PoiImportParser parser = parsersByFormat.get(format);
        if (parser == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的导入格式: " + format);
        }
        return parser.parse(bytes);
    }

    private String normalizeFormat(String format, String fileName) {
        if (format != null && !format.isBlank()) {
            String f = format.trim().toUpperCase(Locale.ROOT);
            if ("XLSX".equals(f)) return "EXCEL";
            return f;
        }
        if (fileName != null) {
            String lower = fileName.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".xlsx")) return "EXCEL";
            if (lower.endsWith(".csv")) return "CSV";
        }
        return "JSON";
    }

    private String normalizeMergeMode(String mergeMode) {
        return "SYNC".equalsIgnoreCase(mergeMode) ? "SYNC" : "PATCH";
    }

    private PoiSnapshot snapshotOf(Long poiId) {
        KbCityGuideEntry entry = guideMapper.selectById(poiId);
        List<KbPoiTagRel> tags = poiTagRelMapper.selectList(
                new LambdaQueryWrapper<KbPoiTagRel>().eq(KbPoiTagRel::getPoiId, poiId));
        return new PoiSnapshot(entry, tags);
    }

    private Set<String> parseLockedFields(String json) {
        if (json == null || json.isBlank()) return Set.of();
        try {
            List<String> list = jsonCodec.fromJson(json, new TypeReference<>() {});
            return new HashSet<>(list);
        } catch (Exception e) {
            return Set.of();
        }
    }

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try { return LocalDate.parse(raw.trim()); } catch (Exception e) { return null; }
    }

    private String normalizeTitle(String title) {
        if (title == null) return "";
        return title.replaceAll("[（(][^）)]*[）)]", "")
                .replaceAll("\\s+", "")
                .trim()
                .toLowerCase(Locale.ROOT);
    }

    private PoiImportBatchVO toBatchVO(KbImportBatch b) {
        return PoiImportBatchVO.builder()
                .id(String.valueOf(b.getId()))
                .batchNo(b.getBatchNo())
                .format(b.getFormat())
                .fileName(b.getFileName())
                .mergeMode(b.getMergeMode())
                .status(b.getStatus())
                .totalRows(b.getTotalRows() != null ? b.getTotalRows() : 0)
                .insertedCount(b.getInsertedCount() != null ? b.getInsertedCount() : 0)
                .updatedCount(b.getUpdatedCount() != null ? b.getUpdatedCount() : 0)
                .skippedCount(b.getSkippedCount() != null ? b.getSkippedCount() : 0)
                .failedCount(b.getFailedCount() != null ? b.getFailedCount() : 0)
                .createdAt(b.getCreatedAt() != null ? b.getCreatedAt().toString() : null)
                .rolledBackAt(b.getRolledBackAt() != null ? b.getRolledBackAt().toString() : null)
                .build();
    }

    private LookupContext buildLookupContext() {
        List<KbCityProfile> cities = cityProfileMapper.selectList(null);
        List<KbTagDict> tags = tagDictMapper.selectList(null);
        List<KbCityGuideEntry> pois = guideMapper.selectList(null);
        return new LookupContext(cities, tags, pois);
    }

    private class LookupContext {
        final Map<String, KbCityProfile> cityByName = new HashMap<>();
        final Map<String, KbTagDict> tagByCode = new HashMap<>();
        final Map<String, KbTagDict> tagByName = new HashMap<>();
        final Map<String, KbCityGuideEntry> byExternalId = new HashMap<>();
        final Map<String, KbCityGuideEntry> byCityAndTitle = new HashMap<>();
        final Map<Long, List<KbCityGuideEntry>> byCityId = new HashMap<>();

        LookupContext(List<KbCityProfile> cities, List<KbTagDict> tags, List<KbCityGuideEntry> pois) {
            for (KbCityProfile c : cities) {
                if (c.getCityName() != null) cityByName.put(c.getCityName().replace("市", "").trim(), c);
            }
            for (KbTagDict t : tags) {
                if (t.getTagCode() != null) tagByCode.put(t.getTagCode().trim().toUpperCase(Locale.ROOT), t);
                if (t.getTagName() != null) tagByName.put(t.getTagName().trim(), t);
            }
            for (KbCityGuideEntry p : pois) {
                registerNew(p);
            }
        }

        void registerNew(KbCityGuideEntry p) {
            if (p.getExternalId() != null && !p.getExternalId().isBlank()) {
                byExternalId.put(p.getExternalId().trim(), p);
            }
            if (p.getCityId() != null && p.getTitle() != null) {
                byCityAndTitle.put(p.getCityId() + "::" + normalizeTitle(p.getTitle()), p);
                byCityId.computeIfAbsent(p.getCityId(), k -> new ArrayList<>()).add(p);
            }
        }

        KbCityProfile findCity(String raw) {
            if (raw == null) return null;
            return cityByName.get(raw.replace("市", "").trim());
        }

        KbTagDict resolveTag(String codeOrName) {
            if (codeOrName == null || codeOrName.isBlank()) return null;
            KbTagDict byCode = tagByCode.get(codeOrName.trim().toUpperCase(Locale.ROOT));
            return byCode != null ? byCode : tagByName.get(codeOrName.trim());
        }

        KbCityGuideEntry findNearbySuspect(Long cityId, String title, Double lat, Double lng) {
            if (cityId == null || lat == null || lng == null) return null;
            String norm = normalizeTitle(title);
            for (KbCityGuideEntry p : byCityId.getOrDefault(cityId, List.of())) {
                if (p.getLatitude() == null || p.getLongitude() == null) continue;
                double meters = haversineMeters(lat, lng, p.getLatitude(), p.getLongitude());
                if (meters <= 150.0) {
                    String pNorm = normalizeTitle(p.getTitle());
                    if (pNorm.contains(norm) || norm.contains(pNorm)) {
                        return p;
                    }
                }
            }
            return null;
        }

        private double haversineMeters(double lat1, double lng1, double lat2, double lng2) {
            double r = 6371000.0;
            double dLat = Math.toRadians(lat2 - lat1);
            double dLng = Math.toRadians(lng2 - lng1);
            double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                    + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                    * Math.sin(dLng / 2) * Math.sin(dLng / 2);
            return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        }
    }
}
