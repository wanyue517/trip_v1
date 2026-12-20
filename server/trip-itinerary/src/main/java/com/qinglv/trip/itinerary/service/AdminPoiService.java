package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.KbPoiTagRel;
import com.qinglv.trip.itinerary.dto.AdminPoiBatchTagRequest;
import com.qinglv.trip.itinerary.dto.AdminPoiUpsertRequest;
import com.qinglv.trip.itinerary.mapper.KbCityGuideEntryMapper;
import com.qinglv.trip.itinerary.mapper.KbPoiTagRelMapper;
import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import com.qinglv.trip.itinerary.service.scoring.PoiType;
import com.qinglv.trip.itinerary.vo.AdminPoiVO;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbTagDict;
import com.qinglv.trip.planning.mapper.KbCityProfileMapper;
import com.qinglv.trip.planning.mapper.KbTagDictMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminPoiService {

    private final KbCityGuideEntryMapper guideMapper;
    private final KbPoiTagRelMapper poiTagRelMapper;
    private final KbTagDictMapper tagDictMapper;
    private final KbCityProfileMapper cityProfileMapper;
    private final PoiContextScoringEngine scoringEngine;
    private final JsonCodec jsonCodec;

    public List<AdminPoiVO> listPois(Long cityId, String poiType, String tagCode, String polarity, Boolean enabled, String keyword) {
        LambdaQueryWrapper<KbCityGuideEntry> qw = new LambdaQueryWrapper<>();
        if (cityId != null) {
            qw.eq(KbCityGuideEntry::getCityId, cityId);
        }
        if (poiType != null && !poiType.isBlank()) {
            qw.eq(KbCityGuideEntry::getPoiType, poiType.trim().toUpperCase());
        }
        if (enabled != null) {
            qw.eq(KbCityGuideEntry::getEnabled, enabled);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            qw.and(w -> w.like(KbCityGuideEntry::getTitle, kw)
                    .or().like(KbCityGuideEntry::getCityName, kw)
                    .or().like(KbCityGuideEntry::getExternalId, kw));
        }
        qw.orderByDesc(KbCityGuideEntry::getUpdatedAt, KbCityGuideEntry::getId);
        List<KbCityGuideEntry> entries = guideMapper.selectList(qw);
        if (entries.isEmpty()) {
            return List.of();
        }

        PoiContextScoringEngine.TagSnapshot snapshot = scoringEngine.loadTagSnapshot(entries);
        List<AdminPoiVO> all = entries.stream().map(e -> toVO(e, snapshot)).toList();

        return all.stream().filter(vo -> {
            if (tagCode != null && !tagCode.isBlank()) {
                boolean hasTag = vo.getTags().stream().anyMatch(t -> t.getTagCode().equalsIgnoreCase(tagCode.trim()));
                if (!hasTag) return false;
            }
            if (polarity != null && !polarity.isBlank()) {
                boolean hasPol = vo.getTags().stream().anyMatch(t -> polarity.trim().equalsIgnoreCase(t.getPolarity()));
                if (!hasPol) return false;
            }
            return true;
        }).toList();
    }

    public AdminPoiVO getPoi(Long id) {
        KbCityGuideEntry entry = guideMapper.selectById(id);
        if (entry == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "景点不存在");
        }
        return toVO(entry, scoringEngine.loadTagSnapshot(List.of(entry)));
    }

    @Transactional
    public AdminPoiVO createPoi(AdminPoiUpsertRequest req) {
        KbCityProfile city = resolveCity(req.getCityId(), req.getCityName());
        if (req.getTitle() == null || req.getTitle().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "景点名称不能为空");
        }
        Instant now = Instant.now();
        KbCityGuideEntry entry = new KbCityGuideEntry();
        entry.setId(IdGenerator.nextId());
        entry.setCityId(city.getId());
        entry.setCityCode(city.getCityCode());
        entry.setCityName(city.getCityName());
        entry.setSource("ADMIN");
        entry.setCreatedAt(now);
        applyPoiFields(entry, req, now);
        guideMapper.insert(entry);

        if (req.getTags() != null) {
            replacePoiTags(entry.getId(), req.getTags(), "ADMIN");
        }
        return getPoi(entry.getId());
    }

    @Transactional
    public AdminPoiVO updatePoi(Long id, AdminPoiUpsertRequest req) {
        KbCityGuideEntry entry = guideMapper.selectById(id);
        if (entry == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "景点不存在");
        }
        if (req.getCityId() != null || (req.getCityName() != null && !req.getCityName().isBlank())) {
            KbCityProfile city = resolveCity(req.getCityId(), req.getCityName());
            entry.setCityId(city.getId());
            entry.setCityCode(city.getCityCode());
            entry.setCityName(city.getCityName());
        }
        applyPoiFields(entry, req, Instant.now());
        guideMapper.updateById(entry);

        if (req.getTags() != null) {
            replacePoiTags(entry.getId(), req.getTags(), "ADMIN");
        }
        return getPoi(entry.getId());
    }

    @Transactional
    public int batchUpdateTags(AdminPoiBatchTagRequest req) {
        if (req.getPoiIds() == null || req.getPoiIds().isEmpty()) {
            return 0;
        }
        Map<String, KbTagDict> dictByCode = tagDictMapper.selectList(null).stream()
                .collect(Collectors.toMap(t -> t.getTagCode().toUpperCase(), Function.identity(), (a, b) -> a));
        LocalDate validFrom = parseDate(req.getValidFrom());
        LocalDate validUntil = parseDate(req.getValidUntil());
        Instant now = Instant.now();

        int affected = 0;
        for (Long poiId : req.getPoiIds()) {
            KbCityGuideEntry poi = guideMapper.selectById(poiId);
            if (poi == null) continue;
            if (req.getEnabled() != null) {
                poi.setEnabled(req.getEnabled());
                poi.setUpdatedAt(now);
                guideMapper.updateById(poi);
            }
            if (req.getAddTagCodes() != null) {
                for (String code : req.getAddTagCodes()) {
                    KbTagDict tag = dictByCode.get(code.trim().toUpperCase());
                    if (tag == null) continue;
                    KbPoiTagRel existing = poiTagRelMapper.selectOne(new LambdaQueryWrapper<KbPoiTagRel>()
                            .eq(KbPoiTagRel::getPoiId, poiId)
                            .eq(KbPoiTagRel::getTagId, tag.getId()));
                    if (existing != null) {
                        existing.setValidFrom(validFrom != null ? validFrom : existing.getValidFrom());
                        existing.setValidUntil(validUntil != null ? validUntil : existing.getValidUntil());
                        existing.setLastRefreshedAt(now);
                        if (Boolean.TRUE.equals(req.getLockByAdmin())) {
                            existing.setLockedByAdmin(true);
                        }
                        if (req.getNote() != null) existing.setNote(req.getNote());
                        existing.setUpdatedAt(now);
                        poiTagRelMapper.updateById(existing);
                    } else {
                        KbPoiTagRel rel = new KbPoiTagRel();
                        rel.setId(IdGenerator.nextId());
                        rel.setPoiId(poiId);
                        rel.setTagId(tag.getId());
                        rel.setValidFrom(validFrom);
                        rel.setValidUntil(validUntil);
                        rel.setLastRefreshedAt(now);
                        rel.setSource("ADMIN");
                        rel.setLockedByAdmin(Boolean.TRUE.equals(req.getLockByAdmin()));
                        rel.setNote(req.getNote());
                        rel.setCreatedAt(now);
                        rel.setUpdatedAt(now);
                        poiTagRelMapper.insert(rel);
                    }
                }
            }
            if (req.getRemoveTagCodes() != null) {
                for (String code : req.getRemoveTagCodes()) {
                    KbTagDict tag = dictByCode.get(code.trim().toUpperCase());
                    if (tag == null) continue;
                    poiTagRelMapper.delete(new LambdaQueryWrapper<KbPoiTagRel>()
                            .eq(KbPoiTagRel::getPoiId, poiId)
                            .eq(KbPoiTagRel::getTagId, tag.getId()));
                }
            }
            affected++;
        }
        return affected;
    }

    @Transactional
    public AdminPoiVO setTrendTier(Long poiId, String trendTierRaw, Double heatIndex, String note) {
        KbCityGuideEntry poi = guideMapper.selectById(poiId);
        if (poi == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "景点不存在");
        }
        KbTagDict viralTag = tagDictMapper.selectOne(new LambdaQueryWrapper<KbTagDict>()
                .eq(KbTagDict::getTagCode, "VIRAL_CHECKIN")
                .last("LIMIT 1"));
        if (viralTag == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "未找到 VIRAL_CHECKIN 标签定义");
        }
        com.qinglv.trip.itinerary.service.scoring.TrendTier tier =
                com.qinglv.trip.itinerary.service.scoring.TrendTier.parse(trendTierRaw);
        if (tier == com.qinglv.trip.itinerary.service.scoring.TrendTier.NORMAL
                || (tier == null && (heatIndex == null || heatIndex <= 0))) {
            poiTagRelMapper.delete(new LambdaQueryWrapper<KbPoiTagRel>()
                    .eq(KbPoiTagRel::getPoiId, poiId)
                    .eq(KbPoiTagRel::getTagId, viralTag.getId()));
            return getPoi(poiId);
        }

        BigDecimal weight = tier != null
                ? tier.weightDecimal()
                : com.qinglv.trip.itinerary.service.scoring.TrendTier.weightFromHeatIndex(heatIndex);
        Instant now = Instant.now();
        KbPoiTagRel existing = poiTagRelMapper.selectOne(new LambdaQueryWrapper<KbPoiTagRel>()
                .eq(KbPoiTagRel::getPoiId, poiId)
                .eq(KbPoiTagRel::getTagId, viralTag.getId()));
        if (existing != null) {
            existing.setBaseWeight(weight);
            existing.setLastRefreshedAt(now);
            if (note != null) existing.setNote(note.trim());
            existing.setSource("ADMIN");
            existing.setUpdatedAt(now);
            poiTagRelMapper.updateById(existing);
        } else {
            KbPoiTagRel rel = new KbPoiTagRel();
            rel.setId(IdGenerator.nextId());
            rel.setPoiId(poiId);
            rel.setTagId(viralTag.getId());
            rel.setBaseWeight(weight);
            rel.setLastRefreshedAt(now);
            rel.setSource("ADMIN");
            rel.setLockedByAdmin(false);
            rel.setNote(note != null ? note.trim() : null);
            rel.setCreatedAt(now);
            rel.setUpdatedAt(now);
            poiTagRelMapper.insert(rel);
        }
        return getPoi(poiId);
    }

    @Transactional
    public void deletePoi(Long id) {
        poiTagRelMapper.delete(new LambdaQueryWrapper<KbPoiTagRel>().eq(KbPoiTagRel::getPoiId, id));
        guideMapper.deleteById(id);
    }

    private void replacePoiTags(Long poiId, List<AdminPoiUpsertRequest.PoiTagBinding> bindings, String source) {
        poiTagRelMapper.delete(new LambdaQueryWrapper<KbPoiTagRel>().eq(KbPoiTagRel::getPoiId, poiId));
        if (bindings.isEmpty()) return;

        Map<String, KbTagDict> dictByCode = tagDictMapper.selectList(null).stream()
                .collect(Collectors.toMap(t -> t.getTagCode().toUpperCase(), Function.identity(), (a, b) -> a));
        Map<Long, KbTagDict> dictById = dictByCode.values().stream()
                .collect(Collectors.toMap(KbTagDict::getId, Function.identity(), (a, b) -> a));

        Instant now = Instant.now();
        Set<Long> seen = new java.util.HashSet<>();
        for (AdminPoiUpsertRequest.PoiTagBinding b : bindings) {
            KbTagDict tag = b.getTagId() != null ? dictById.get(b.getTagId())
                    : (b.getTagCode() != null ? dictByCode.get(b.getTagCode().trim().toUpperCase()) : null);
            if (tag == null || !seen.add(tag.getId())) continue;

            KbPoiTagRel rel = new KbPoiTagRel();
            rel.setId(IdGenerator.nextId());
            rel.setPoiId(poiId);
            rel.setTagId(tag.getId());
            rel.setBaseWeight(b.getBaseWeight());
            rel.setValidFrom(parseDate(b.getValidFrom()));
            rel.setValidUntil(parseDate(b.getValidUntil()));
            rel.setLastRefreshedAt(now);
            rel.setSource(source);
            rel.setLockedByAdmin(Boolean.TRUE.equals(b.getLockedByAdmin()));
            rel.setNote(b.getNote());
            rel.setCreatedAt(now);
            rel.setUpdatedAt(now);
            poiTagRelMapper.insert(rel);
        }
    }

    private void applyPoiFields(KbCityGuideEntry entry, AdminPoiUpsertRequest req, Instant now) {
        String normalizedType = PoiType.normalize(req.getPoiType(), entry.getCategory());
        entry.setPoiType(normalizedType);
        entry.setCategory("ANCHOR".equals(normalizedType) ? "HOTEL_ZONE"
                : ("FOOD_LANDMARK".equals(normalizedType) ? "FOOD" : "SPOT"));
        if (req.getTitle() != null && !req.getTitle().isBlank()) entry.setTitle(req.getTitle().trim());
        entry.setExternalId(req.getExternalId() != null && !req.getExternalId().isBlank() ? req.getExternalId().trim() : null);
        entry.setBestTimeSlot(req.getBestTimeSlot() != null && !req.getBestTimeSlot().isBlank()
                ? req.getBestTimeSlot().trim().toUpperCase() : "ANY");
        entry.setBaseScore(req.getBaseScore() != null ? req.getBaseScore() : BigDecimal.valueOf(60));
        entry.setSummary(req.getSummary());
        entry.setImageUrl(req.getImageUrl());
        entry.setPriceRange(req.getPriceRange());
        entry.setTransitConvenience(req.getTransitConvenience());
        entry.setTicketInfo(req.getTicketInfo());
        entry.setOpenHoursStatus(req.getOpenHoursStatus());
        entry.setDurationMin(req.getDurationMin() != null ? req.getDurationMin() : 120);
        entry.setLatitude(req.getLatitude());
        entry.setLongitude(req.getLongitude());
        entry.setClosedRulesJson(req.getClosedRules() != null ? jsonCodec.toJson(req.getClosedRules()) : null);
        if (req.getLockedFields() != null) {
            entry.setLockedFieldsJson(!req.getLockedFields().isEmpty() ? jsonCodec.toJson(req.getLockedFields()) : null);
        } else {
            // Auto-lock semantic fields edited manually by admin so AI enrichment never overwrites human-verified data
            java.util.Set<String> mergedLocks = new java.util.LinkedHashSet<>();
            if (entry.getLockedFieldsJson() != null && !entry.getLockedFieldsJson().isBlank()) {
                try {
                    mergedLocks.addAll(jsonCodec.fromJson(entry.getLockedFieldsJson(), new TypeReference<List<String>>() {}));
                } catch (Exception ignored) {}
            }
            if (req.getDurationMin() != null) mergedLocks.add("durationMin");
            if (req.getBestTimeSlot() != null && !req.getBestTimeSlot().isBlank()) mergedLocks.add("bestTimeSlot");
            if (req.getSummary() != null && !req.getSummary().isBlank()) mergedLocks.add("summary");
            if (!mergedLocks.isEmpty()) {
                entry.setLockedFieldsJson(jsonCodec.toJson(new ArrayList<>(mergedLocks)));
            }
        }
        entry.setRecommended(Boolean.TRUE.equals(req.getRecommended()));
        entry.setSortOrder(req.getSortOrder() != null ? req.getSortOrder() : 10);
        entry.setEnabled(req.getEnabled() == null || req.getEnabled());
        entry.setUpdatedAt(now);
    }

    private KbCityProfile resolveCity(Long cityId, String cityName) {
        if (cityId != null) {
            KbCityProfile c = cityProfileMapper.selectById(cityId);
            if (c != null) return c;
        }
        if (cityName != null && !cityName.isBlank()) {
            String clean = cityName.trim().replace("市", "");
            KbCityProfile c = cityProfileMapper.selectOne(new LambdaQueryWrapper<KbCityProfile>()
                    .eq(KbCityProfile::getCityName, clean)
                    .last("LIMIT 1"));
            if (c != null) return c;
        }
        throw new BizException(ErrorCode.BAD_REQUEST, "未找到对应的城市主数据，请先在城市中心维护");
    }

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private AdminPoiVO toVO(KbCityGuideEntry e, PoiContextScoringEngine.TagSnapshot snapshot) {
        PoiContextScoringEngine.ClosedRule closed = null;
        if (e.getClosedRulesJson() != null && !e.getClosedRulesJson().isBlank()) {
            try { closed = jsonCodec.fromJson(e.getClosedRulesJson(), PoiContextScoringEngine.ClosedRule.class); } catch (Exception ignored) {}
        }
        List<String> lockedFields = List.of();
        if (e.getLockedFieldsJson() != null && !e.getLockedFieldsJson().isBlank()) {
            try { lockedFields = jsonCodec.fromJson(e.getLockedFieldsJson(), new TypeReference<>() {}); } catch (Exception ignored) {}
        }

        List<AdminPoiVO.PoiTagRelVO> tagVOs = new ArrayList<>();
        for (KbPoiTagRel rel : snapshot.relsByPoiId().getOrDefault(e.getId(), List.of())) {
            KbTagDict tag = snapshot.dictById().get(rel.getTagId());
            if (tag == null) continue;
            double rawWeight = rel.getBaseWeight() != null
                    ? rel.getBaseWeight().doubleValue()
                    : (tag.getDefaultScoreDelta() != null ? tag.getDefaultScoreDelta().doubleValue() : 0.0);
            double effective = scoringEngine.applyHalfLifeDecay(rawWeight, tag.getDecayHalfLifeDays(), rel.getLastRefreshedAt());
            tagVOs.add(AdminPoiVO.PoiTagRelVO.builder()
                    .tagId(String.valueOf(tag.getId()))
                    .tagCode(tag.getTagCode())
                    .tagName(tag.getTagName())
                    .polarity(tag.getPolarity() != null ? tag.getPolarity() : "POSITIVE")
                    .badgeColor(tag.getBadgeColor() != null ? tag.getBadgeColor() : "emerald")
                    .baseWeight(rel.getBaseWeight())
                    .effectiveWeight(BigDecimal.valueOf(effective))
                    .validFrom(rel.getValidFrom() != null ? rel.getValidFrom().toString() : null)
                    .validUntil(rel.getValidUntil() != null ? rel.getValidUntil().toString() : null)
                    .lastRefreshedAt(rel.getLastRefreshedAt() != null ? rel.getLastRefreshedAt().toString() : null)
                    .source(rel.getSource())
                    .lockedByAdmin(Boolean.TRUE.equals(rel.getLockedByAdmin()))
                    .note(rel.getNote())
                    .build());
        }

        double viralEffective = tagVOs.stream()
                .filter(t -> "VIRAL_CHECKIN".equalsIgnoreCase(t.getTagCode()))
                .mapToDouble(t -> t.getEffectiveWeight() != null ? t.getEffectiveWeight().doubleValue() : 0.0)
                .max()
                .orElse(0.0);

        return AdminPoiVO.builder()
                .id(String.valueOf(e.getId()))
                .cityId(e.getCityId() != null ? String.valueOf(e.getCityId()) : null)
                .cityCode(e.getCityCode())
                .cityName(e.getCityName())
                .externalId(e.getExternalId())
                .category(e.getCategory())
                .poiType(PoiType.normalize(e.getPoiType(), e.getCategory()))
                .bestTimeSlot(e.getBestTimeSlot() != null ? e.getBestTimeSlot() : "ANY")
                .baseScore(e.getBaseScore() != null ? e.getBaseScore() : BigDecimal.valueOf(60))
                .title(e.getTitle())
                .summary(e.getSummary())
                .imageUrl(e.getImageUrl())
                .priceRange(e.getPriceRange())
                .transitConvenience(e.getTransitConvenience())
                .ticketInfo(e.getTicketInfo())
                .openHoursStatus(e.getOpenHoursStatus())
                .durationMin(e.getDurationMin())
                .latitude(e.getLatitude())
                .longitude(e.getLongitude())
                .closedRules(closed)
                .lockedFields(lockedFields)
                .recommended(Boolean.TRUE.equals(e.getRecommended()))
                .sortOrder(e.getSortOrder())
                .source(e.getSource())
                .enabled(Boolean.TRUE.equals(e.getEnabled()))
                .scenicLevel(e.getScenicLevel())
                .altitudeM(e.getAltitudeM())
                .address(e.getAddress())
                .contactPhone(e.getContactPhone())
                .ticketPriceMin(e.getTicketPriceMin())
                .ticketPriceMax(e.getTicketPriceMax())
                .freePolicy(e.getFreePolicy())
                .openTimeRange(e.getOpenTimeRange())
                .lastEntryTime(e.getLastEntryTime())
                .amapPoiId(e.getAmapPoiId())
                .externalRating(e.getExternalRating())
                .lastVerifiedAt(e.getLastVerifiedAt() != null ? e.getLastVerifiedAt().toString() : null)
                .trendTier(com.qinglv.trip.itinerary.service.scoring.TrendTier.inferTierFromWeight(viralEffective))
                .effectiveViralScore(BigDecimal.valueOf(viralEffective))
                .updatedAt(e.getUpdatedAt() != null ? e.getUpdatedAt().toString() : null)
                .tags(tagVOs)
                .build();
    }
}
