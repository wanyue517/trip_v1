package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbCityTagRel;
import com.qinglv.trip.planning.domain.entity.KbTagDict;
import com.qinglv.trip.planning.mapper.KbCityProfileMapper;
import com.qinglv.trip.planning.mapper.KbCityTagRelMapper;
import com.qinglv.trip.planning.mapper.KbTagDictMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Hybrid Semantic + Dynamic Tag-Graph City Discovery Engine (V2.5):
 * 1) Maps arbitrary user expressions ("最近下雪", "有大熊猫", "暖和海边", "文化底蕴深") to standard tag_codes
 *    using both fast synonym matching and live LLM semantic classification.
 * 2) Recalls real grounded cities from kb_city_profile + kb_city_tag_rel ranked by base_weight + dynamic_score.
 * 3) Self-evolves tag weights via recordCityAccepted() whenever users adopt recommended cities.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CityTagDiscoveryService {

    private final KbTagDictMapper tagDictMapper;
    private final KbCityTagRelMapper cityTagRelMapper;
    private final KbCityProfileMapper cityProfileMapper;
    private final ModelGateway modelGateway;
    private final ObjectMapper objectMapper;

    public record TagDiscoveryResult(
            List<String> matchedTagNames,
            List<KbCityProfile> rankedCities
    ) {
        public boolean hasMatches() {
            return !matchedTagNames.isEmpty() && !rankedCities.isEmpty();
        }
    }

    public List<KbTagDict> listEnabledTags() {
        return tagDictMapper.selectList(new LambdaQueryWrapper<KbTagDict>()
                .eq(KbTagDict::getEnabled, true)
                .orderByAsc(KbTagDict::getId));
    }

    /**
     * Checks whether free-form text matches any known tag synonym directly (zero-latency fast check).
     */
    public List<KbTagDict> matchTagsBySynonyms(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<KbTagDict> all = listEnabledTags();
        List<KbTagDict> matched = new ArrayList<>();
        for (KbTagDict tag : all) {
            if (text.contains(tag.getTagName())) {
                matched.add(tag);
                continue;
            }
            if (tag.getSynonymsJson() != null && !tag.getSynonymsJson().isBlank()) {
                try {
                    List<String> syns = objectMapper.readValue(tag.getSynonymsJson(), new TypeReference<>() {});
                    if (syns.stream().anyMatch(text::contains)) {
                        matched.add(tag);
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return matched;
    }

    /**
     * Full hybrid discovery: synonym match + LLM semantic tag extraction -> DB weighted city recall.
     */
    public TagDiscoveryResult discoverCities(String userText, int limit) {
        List<KbTagDict> allTags = listEnabledTags();
        if (allTags.isEmpty() || userText == null || userText.isBlank()) {
            return new TagDiscoveryResult(List.of(), List.of());
        }

        Map<String, KbTagDict> byCode = allTags.stream()
                .collect(Collectors.toMap(KbTagDict::getTagCode, t -> t, (a, b) -> a));

        Set<String> matchedCodes = new LinkedHashSet<>();
        for (KbTagDict t : matchTagsBySynonyms(userText)) {
            matchedCodes.add(t.getTagCode());
        }

        // If user asked for snow ("下雪/冰雪") and dynamic RECENT_SNOW has no live data yet, also include WINTER_SNOW_LANDMARK
        if (matchedCodes.contains("RECENT_SNOW")) {
            matchedCodes.add("WINTER_SNOW_LANDMARK");
        }

        // If fast synonym match found nothing and LLM is live, let AI map free-form semantics to tag_codes
        if (matchedCodes.isEmpty() && modelGateway.isLiveConfigured()) {
            matchedCodes.addAll(classifyTagsWithLlm(userText, allTags));
        }

        if (matchedCodes.isEmpty()) {
            return new TagDiscoveryResult(List.of(), List.of());
        }

        List<KbTagDict> resolvedTags = matchedCodes.stream()
                .map(byCode::get)
                .filter(t -> t != null)
                .toList();
        List<Long> tagIds = resolvedTags.stream().map(KbTagDict::getId).toList();
        List<KbCityTagRel> rels = cityTagRelMapper.selectList(new LambdaQueryWrapper<KbCityTagRel>()
                .in(KbCityTagRel::getTagId, tagIds));
        if (rels.isEmpty()) {
            return new TagDiscoveryResult(resolvedTags.stream().map(KbTagDict::getTagName).toList(), List.of());
        }

        Map<Long, Double> cityScores = new HashMap<>();
        for (KbCityTagRel rel : rels) {
            double base = rel.getBaseWeight() == null ? 1.0 : rel.getBaseWeight().doubleValue();
            double dyn = rel.getDynamicScore() == null ? 0.0 : rel.getDynamicScore().doubleValue();
            cityScores.merge(rel.getCityId(), base + dyn, Double::sum);
        }

        List<KbCityProfile> candidates = cityProfileMapper.selectBatchIds(cityScores.keySet()).stream()
                .filter(c -> Boolean.TRUE.equals(c.getEnabled()))
                .sorted(Comparator.comparingDouble((KbCityProfile c) -> {
                    double tagScore = cityScores.getOrDefault(c.getId(), 0.0);
                    double pop = c.getPopularScore() == null ? 50.0 : c.getPopularScore();
                    return -(tagScore * 10.0 + pop * 0.05);
                }))
                .limit(Math.max(1, limit))
                .toList();

        return new TagDiscoveryResult(
                resolvedTags.stream().map(KbTagDict::getTagName).toList(),
                candidates
        );
    }

    /**
     * Self-evolving feedback: nudges dynamic_score upward when a user selects a city.
     */
    public void recordCityAdopted(Long cityId) {
        if (cityId == null) return;
        List<KbCityTagRel> rels = cityTagRelMapper.selectList(new LambdaQueryWrapper<KbCityTagRel>()
                .eq(KbCityTagRel::getCityId, cityId));
        Instant now = Instant.now();
        for (KbCityTagRel rel : rels) {
            int nextAccept = (rel.getAcceptCount() == null ? 0 : rel.getAcceptCount()) + 1;
            double nextDyn = Math.min(2.0, (rel.getDynamicScore() == null ? 0.0 : rel.getDynamicScore().doubleValue()) + 0.05);
            rel.setAcceptCount(nextAccept);
            rel.setDynamicScore(BigDecimal.valueOf(nextDyn));
            rel.setUpdatedAt(now);
            cityTagRelMapper.updateById(rel);
        }
    }

    private List<String> classifyTagsWithLlm(String userText, List<KbTagDict> allTags) {
        try {
            String tagCatalog = allTags.stream()
                    .map(t -> t.getTagCode() + ":" + t.getTagName())
                    .collect(Collectors.joining(", "));
            String sys = "你是旅行标签语义路由器。根据用户输入，从给定标签字典中选出最相关的 1~3 个 tag_code，严格返回 JSON：{\"tags\":[\"CODE1\"]}。若与旅行目的地推荐无关返回 {\"tags\":[]}。";
            String usr = "可用标签字典：" + tagCatalog + "\n用户输入：" + userText;
            var jsonOpt = modelGateway.generateJson(sys, usr);
            if (jsonOpt.isEmpty()) return List.of();
            JsonNode root = objectMapper.readTree(jsonOpt.get());
            List<String> out = new ArrayList<>();
            if (root.path("tags").isArray()) {
                for (JsonNode n : root.path("tags")) {
                    String code = n.asText("").trim().toUpperCase();
                    if (!code.isEmpty()) out.add(code);
                }
            }
            return out;
        } catch (Exception ex) {
            log.debug("LLM tag classification skipped: {}", ex.getMessage());
            return List.of();
        }
    }
}
