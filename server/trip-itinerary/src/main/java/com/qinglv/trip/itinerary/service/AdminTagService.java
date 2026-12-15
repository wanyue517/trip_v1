package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.dto.AdminTagRequest;
import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import com.qinglv.trip.itinerary.vo.AdminTagVO;
import com.qinglv.trip.planning.domain.entity.KbTagDict;
import com.qinglv.trip.planning.mapper.KbTagDictMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminTagService {

    private final KbTagDictMapper tagDictMapper;
    private final JsonCodec jsonCodec;

    public List<AdminTagVO> listTags(String scope, String polarity, String keyword) {
        LambdaQueryWrapper<KbTagDict> qw = new LambdaQueryWrapper<>();
        if (scope != null && !scope.isBlank()) {
            String normalized = scope.trim().toUpperCase();
            if ("POI".equals(normalized)) {
                qw.in(KbTagDict::getScope, List.of("POI", "BOTH"));
            } else if ("CITY".equals(normalized)) {
                qw.in(KbTagDict::getScope, List.of("CITY", "BOTH"));
            } else {
                qw.eq(KbTagDict::getScope, normalized);
            }
        }
        if (polarity != null && !polarity.isBlank()) {
            qw.eq(KbTagDict::getPolarity, polarity.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            qw.and(w -> w.like(KbTagDict::getTagName, kw).or().like(KbTagDict::getTagCode, kw));
        }
        qw.orderByAsc(KbTagDict::getPolarity, KbTagDict::getCategory, KbTagDict::getId);
        return tagDictMapper.selectList(qw).stream().map(this::toVO).toList();
    }

    @Transactional
    public AdminTagVO createTag(AdminTagRequest req) {
        if (req.getTagCode() == null || req.getTagCode().isBlank() || req.getTagName() == null || req.getTagName().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "标签编码与名称不能为空");
        }
        String code = req.getTagCode().trim().toUpperCase();
        Long exists = tagDictMapper.selectCount(new LambdaQueryWrapper<KbTagDict>().eq(KbTagDict::getTagCode, code));
        if (exists != null && exists > 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "标签编码已存在: " + code);
        }
        KbTagDict entity = new KbTagDict();
        entity.setId(IdGenerator.nextId());
        entity.setTagCode(code);
        applyFields(entity, req);
        entity.setCreatedAt(Instant.now());
        tagDictMapper.insert(entity);
        return toVO(entity);
    }

    @Transactional
    public AdminTagVO updateTag(Long id, AdminTagRequest req) {
        KbTagDict entity = tagDictMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "标签不存在");
        }
        if (req.getTagCode() != null && !req.getTagCode().isBlank()) {
            entity.setTagCode(req.getTagCode().trim().toUpperCase());
        }
        applyFields(entity, req);
        tagDictMapper.updateById(entity);
        return toVO(entity);
    }

    @Transactional
    public void deleteTag(Long id) {
        tagDictMapper.deleteById(id);
    }

    private void applyFields(KbTagDict entity, AdminTagRequest req) {
        if (req.getTagName() != null && !req.getTagName().isBlank()) {
            entity.setTagName(req.getTagName().trim());
        }
        entity.setCategory(req.getCategory() != null && !req.getCategory().isBlank() ? req.getCategory().trim().toUpperCase() : "GENERAL");
        entity.setScope(req.getScope() != null && !req.getScope().isBlank() ? req.getScope().trim().toUpperCase() : "POI");
        entity.setPolarity(req.getPolarity() != null && !req.getPolarity().isBlank() ? req.getPolarity().trim().toUpperCase() : "POSITIVE");
        entity.setDefaultScoreDelta(req.getDefaultScoreDelta() != null ? req.getDefaultScoreDelta() : BigDecimal.valueOf(10));
        entity.setDecayHalfLifeDays(req.getDecayHalfLifeDays());
        entity.setBadgeColor(req.getBadgeColor() != null && !req.getBadgeColor().isBlank() ? req.getBadgeColor().trim().toLowerCase() : "emerald");
        entity.setIsDynamic(Boolean.TRUE.equals(req.getIsDynamic()) || req.getDecayHalfLifeDays() != null);
        entity.setSynonymsJson(req.getSynonyms() != null && !req.getSynonyms().isEmpty() ? jsonCodec.toJson(req.getSynonyms()) : null);
        entity.setContextRulesJson(req.getContextRules() != null && !req.getContextRules().isEmpty() ? jsonCodec.toJson(req.getContextRules()) : null);
        entity.setEnabled(req.getEnabled() == null || req.getEnabled());
    }

    public AdminTagVO toVO(KbTagDict d) {
        List<String> synonyms = List.of();
        if (d.getSynonymsJson() != null && !d.getSynonymsJson().isBlank()) {
            try {
                synonyms = jsonCodec.fromJson(d.getSynonymsJson(), new TypeReference<>() {});
            } catch (Exception ignored) {
            }
        }
        List<PoiContextScoringEngine.ContextRule> rules = List.of();
        if (d.getContextRulesJson() != null && !d.getContextRulesJson().isBlank()) {
            try {
                rules = jsonCodec.fromJson(d.getContextRulesJson(), new TypeReference<>() {});
            } catch (Exception ignored) {
            }
        }
        return AdminTagVO.builder()
                .id(String.valueOf(d.getId()))
                .tagCode(d.getTagCode())
                .tagName(d.getTagName())
                .category(d.getCategory())
                .scope(d.getScope() != null ? d.getScope() : "CITY")
                .polarity(d.getPolarity() != null ? d.getPolarity() : "POSITIVE")
                .defaultScoreDelta(d.getDefaultScoreDelta() != null ? d.getDefaultScoreDelta() : BigDecimal.ZERO)
                .decayHalfLifeDays(d.getDecayHalfLifeDays())
                .badgeColor(d.getBadgeColor() != null ? d.getBadgeColor() : "emerald")
                .isDynamic(Boolean.TRUE.equals(d.getIsDynamic()))
                .synonyms(synonyms)
                .contextRules(rules)
                .enabled(Boolean.TRUE.equals(d.getEnabled()))
                .build();
    }
}
