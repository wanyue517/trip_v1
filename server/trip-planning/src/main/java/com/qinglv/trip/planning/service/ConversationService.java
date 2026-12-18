package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.trace.AiTraceContext;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.planning.convert.PlanningConvert;
import com.qinglv.trip.planning.domain.entity.AiConversation;
import com.qinglv.trip.planning.domain.entity.AiMessage;
import com.qinglv.trip.planning.domain.entity.IntentSnapshot;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.dto.CreateConversationRequest;
import com.qinglv.trip.planning.dto.PatchIntentRequest;
import com.qinglv.trip.planning.dto.SendMessageRequest;
import com.qinglv.trip.planning.mapper.AiConversationMapper;
import com.qinglv.trip.planning.mapper.AiMessageMapper;
import com.qinglv.trip.planning.mapper.IntentSnapshotMapper;
import com.qinglv.trip.planning.quality.EntityGroundingService;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.strategy.AiIntentClassifier;
import com.qinglv.trip.planning.strategy.IntentClassification;
import com.qinglv.trip.planning.strategy.IntentMode;
import com.qinglv.trip.planning.strategy.IntentStrategyDispatcher;
import com.qinglv.trip.planning.vo.AgentMessageVO;
import com.qinglv.trip.planning.vo.ConversationVO;
import com.qinglv.trip.planning.vo.IntentSnapshotVO;
import com.qinglv.trip.planning.vo.PlanningJobVO;
import com.qinglv.trip.planning.vo.SendMessageResponseVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ConversationService {

    private final AiConversationMapper conversationMapper;
    private final AiMessageMapper messageMapper;
    private final IntentSnapshotMapper intentMapper;
    private final IntentParseService intentParseService;
    private final AgentMessageBuilder agentMessageBuilder;
    private final PlanningJobService planningJobService;
    private final PlanningConvert planningConvert;
    private final IntentStrategyDispatcher strategyDispatcher;
    private final AiIntentClassifier aiIntentClassifier;
    private final AiTraceService aiTraceService;
    private final EntityGroundingService entityGroundingService;
    private final ModelGateway modelGateway;
    private final JsonCodec jsonCodec;

    @Transactional
    public ConversationVO createConversation(Long ownerId, CreateConversationRequest request) {
        Instant now = Instant.now();
        AiConversation conv = new AiConversation();
        conv.setId(IdGenerator.nextId());
        conv.setOwnerId(ownerId);
        String title = request != null && request.getTitle() != null && !request.getTitle().isBlank()
                ? request.getTitle().trim()
                : "轻旅规划对话";
        conv.setTitle(title);
        conv.setCreatedAt(now);
        conv.setUpdatedAt(now);
        conversationMapper.insert(conv);
        return planningConvert.toConversationVO(conv, "");
    }

    public List<ConversationVO> listConversations(Long ownerId) {
        return conversationMapper.selectList(new LambdaQueryWrapper<AiConversation>()
                        .eq(AiConversation::getOwnerId, ownerId)
                        .isNull(AiConversation::getArchivedAt)
                        .orderByDesc(AiConversation::getUpdatedAt))
                .stream()
                .filter(c -> messageMapper.selectCount(new LambdaQueryWrapper<AiMessage>()
                        .eq(AiMessage::getConversationId, c.getId())) > 0)
                .map(c -> planningConvert.toConversationVO(c, buildRoutePreview(c.getId())))
                .toList();
    }

    public List<AgentMessageVO> listMessages(Long ownerId, Long conversationId) {
        requireOwnedConversation(ownerId, conversationId);
        return messageMapper.selectList(new LambdaQueryWrapper<AiMessage>()
                        .eq(AiMessage::getConversationId, conversationId)
                        .orderByAsc(AiMessage::getCreatedAt))
                .stream()
                .map(msg -> {
                    if ("USER".equalsIgnoreCase(msg.getRole()) && msg.getContent() != null) {
                        msg.setContent(sanitizeLegacyArrayText(msg.getContent()));
                    }
                    return planningConvert.toMessageVO(msg);
                })
                .toList();
    }

    public IntentSnapshotVO getLatestIntent(Long ownerId, Long conversationId) {
        requireOwnedConversation(ownerId, conversationId);
        IntentSnapshot latest = findLatestIntentEntity(conversationId);
        return latest == null ? null : planningConvert.toIntentVO(latest);
    }

    @Transactional
    public SendMessageResponseVO sendMessage(Long ownerId, Long conversationId, SendMessageRequest request) {
        AiConversation conv = requireOwnedConversation(ownerId, conversationId);
        Instant now = Instant.now();

        String displayContent = resolveUserDisplayContent(request);
        AiTraceContext.TurnDraft traceDraft = AiTraceContext.begin(conversationId, ownerId, displayContent, request.getCurrentCity());
        traceDraft.modelName = modelGateway.modelName();
        try {
            AiMessage userMsg = new AiMessage();
            userMsg.setId(IdGenerator.nextId());
            userMsg.setConversationId(conversationId);
            userMsg.setRole("USER");
            userMsg.setContent(displayContent);
            userMsg.setBlocksJson(jsonCodec.toJson(List.of(AgentBlock.builder()
                    .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                    .blockType("TEXT")
                    .payload(Map.of("text", displayContent))
                    .build())));
            userMsg.setClientMessageId(request.getClientMessageId());
            userMsg.setCreatedAt(now);
            messageMapper.insert(userMsg);
            traceDraft.userMessageId = userMsg.getId();

            List<String> recentHistory = loadRecentHistory(conversationId);

            // Merge with latest intent snapshot (with coreference resolution for "选第1个/第2个方向" + recent chat context)
            IntentSnapshot prevEntity = findLatestIntentEntity(conversationId);
            TravelIntent prevIntent = prevEntity == null ? null
                    : jsonCodec.fromJson(prevEntity.getPayloadJson(), TravelIntent.class);
            Map<String, Object> effectiveWidgetResp = resolveCoreferenceWidgetResponse(
                    conversationId, request.getContent(), request.getWidgetResponse());

            // Pre-classify BEFORE running expensive IntentParseService LLM extraction:
            // Pure QA / Casual / Unsupported turns skip IntentParseService completely (saves 1 full LLM call
            // and guarantees informational questions never pollute the user's trip mustVisit!)
            boolean skipIntentParsing = false;
            if ((effectiveWidgetResp == null || effectiveWidgetResp.isEmpty())
                    && request.getContent() != null && !request.getContent().isBlank()) {
                AgentSkill.SkillContext preCtx = AgentSkill.SkillContext.builder()
                        .ownerId(ownerId)
                        .conversationId(conversationId)
                        .latestUserText(request.getContent())
                        .currentCity(request.getCurrentCity())
                        .previousIntent(prevIntent)
                        .mergedIntent(prevIntent != null ? prevIntent : TravelIntent.builder().build())
                        .recentHistory(recentHistory)
                        .build();
                IntentClassification preClass = aiIntentClassifier.classify(preCtx);
                if (preClass.mode() == IntentMode.TRAVEL_QA
                        || preClass.mode() == IntentMode.CASUAL_CHAT
                        || preClass.mode() == IntentMode.UNSUPPORTED) {
                    skipIntentParsing = true;
                }
            }

            long parseT0 = System.nanoTime();
            if (!skipIntentParsing) {
                ChatStreamContext.emitStatus("正在理解需求…");
            }
            TravelIntent merged = skipIntentParsing
                    ? (prevIntent != null ? prevIntent : TravelIntent.builder().build())
                    : intentParseService.parseAndMerge(
                            prevIntent, request.getContent(), effectiveWidgetResp, recentHistory);
            long parseMs = (System.nanoTime() - parseT0) / 1_000_000L;
            AiTraceContext.recordSpan("TOOL_CALL",
                    skipIntentParsing ? "IntentParseService.skippedForQa" : "IntentParseService.parseAndMerge",
                    displayContent, jsonCodec.toJson(merged), "OK", parseMs);

            if (!isCasualGreeting(merged, request)
                    && merged.getMustVisit() != null && !merged.getMustVisit().isEmpty()
                    && (merged.getOrigin() == null || merged.getOrigin().isBlank())
                    && request.getCurrentCity() != null && !request.getCurrentCity().isBlank()) {
                intentParseService.applyDefaultOriginFromLocation(merged, request.getCurrentCity());
                AiTraceContext.recordSpan("TOOL_CALL", "ApplyGpsDefaultOrigin", request.getCurrentCity(),
                        "origin=" + merged.getOrigin(), "OK", 0);
            }

            IntentSnapshot newSnap = new IntentSnapshot();
            newSnap.setId(IdGenerator.nextId());
            newSnap.setConversationId(conversationId);
            newSnap.setVersionNo(prevEntity == null ? 1 : prevEntity.getVersionNo() + 1);
            newSnap.setPayloadJson(jsonCodec.toJson(merged));
            newSnap.setSchemaVersion(1);
            newSnap.setCreatedAt(Instant.now());
            intentMapper.insert(newSnap);
            traceDraft.parsedIntentJson = newSnap.getPayloadJson();

            // Update conversation title once we have destinations
            if (merged.getOrigin() != null && merged.getMustVisit() != null && !merged.getMustVisit().isEmpty()) {
                conv.setTitle(merged.getOrigin() + " → " + String.join(" · ", merged.getMustVisit()));
            }
            conv.setUpdatedAt(Instant.now());
            conversationMapper.updateById(conv);

            RecommendSessionState recState = loadRecommendSessionState(conversationId);
            boolean isRefinement = isRecommendRefinementUtterance(
                    request.getContent(), effectiveWidgetResp, recState.activeRegion());

            AgentSkill.SkillContext skillCtx = AgentSkill.SkillContext.builder()
                    .ownerId(ownerId)
                    .conversationId(conversationId)
                    .intentSnapshotId(newSnap.getId())
                    .intentVersionNo(newSnap.getVersionNo())
                    .latestUserText(request.getContent())
                    .currentCity(request.getCurrentCity())
                    .widgetResponse(effectiveWidgetResp)
                    .previousIntent(prevIntent)
                    .mergedIntent(merged)
                    .recentHistory(recentHistory)
                    .activeRecommendRegion(recState.activeRegion())
                    .seenComboSignatures(recState.seenSignatures())
                    .recommendRefinementRequested(isRefinement)
                    .build();

            AgentSkill.SkillResult skillResult = strategyDispatcher.dispatch(skillCtx);

            List<AgentBlock> assistantBlocks = skillResult.getBlocks();
            String assistantText = skillResult.getSummaryText();
            String activeJobId = skillResult.getActiveJobId();

            AiMessage assistantMsg = new AiMessage();
            assistantMsg.setId(IdGenerator.nextId());
            assistantMsg.setConversationId(conversationId);
            assistantMsg.setRole("ASSISTANT");
            assistantMsg.setContent(assistantText);
            assistantMsg.setBlocksJson(jsonCodec.toJson(assistantBlocks));
            assistantMsg.setCreatedAt(Instant.now());
            messageMapper.insert(assistantMsg);

            traceDraft.assistantMessageId = assistantMsg.getId();
            traceDraft.assistantReply = assistantText;
            traceDraft.blocksSummary = assistantBlocks == null ? "" : assistantBlocks.stream()
                    .map(AgentBlock::getBlockType)
                    .distinct()
                    .collect(java.util.stream.Collectors.joining(", "));

            return SendMessageResponseVO.builder()
                    .userMessage(planningConvert.toMessageVO(userMsg))
                    .assistantMessage(planningConvert.toMessageVO(assistantMsg))
                    .latestIntent(planningConvert.toIntentVO(newSnap))
                    .activeJobId(activeJobId)
                    .readyPlans(List.of())
                    .build();
        } catch (RuntimeException ex) {
            AiTraceContext.markError(ex.getMessage());
            throw ex;
        } finally {
            aiTraceService.persistSafe(AiTraceContext.finish());
        }
    }

    @Transactional
    public IntentSnapshotVO patchIntent(Long ownerId, Long intentId, PatchIntentRequest request) {
        IntentSnapshot prev = intentMapper.selectById(intentId);
        if (prev == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "意图快照不存在");
        }
        requireOwnedConversation(ownerId, prev.getConversationId());
        TravelIntent intent = jsonCodec.fromJson(prev.getPayloadJson(), TravelIntent.class);

        if (request.getOrigin() != null) intent.setOrigin(request.getOrigin());
        if (request.getMustVisit() != null) intent.setMustVisit(request.getMustVisit());
        if (request.getExcluded() != null) intent.setExcluded(request.getExcluded());
        if (request.getStartDate() != null) intent.setStartDate(request.getStartDate());
        if (request.getEndDate() != null) intent.setEndDate(request.getEndDate());
        if (request.getDays() != null) intent.setDays(request.getDays());
        if (request.getTravelers() != null) {
            intent.setTravelers(request.getTravelers());
            intent.setTravelersAssumed(false);
        }
        if (request.getBudgetMax() != null) intent.setBudgetMax(request.getBudgetMax());
        if (request.getForbiddenModes() != null) intent.setForbiddenModes(request.getForbiddenModes());
        if (request.getPace() != null) intent.setPace(request.getPace());
        if (request.getInterests() != null) intent.setInterests(request.getInterests());

        intentParseService.recalculateMissingAndAssumptions(intent);

        IntentSnapshot next = new IntentSnapshot();
        next.setId(IdGenerator.nextId());
        next.setConversationId(prev.getConversationId());
        next.setVersionNo(prev.getVersionNo() + 1);
        next.setPayloadJson(jsonCodec.toJson(intent));
        next.setSchemaVersion(1);
        next.setCreatedAt(Instant.now());
        intentMapper.insert(next);

        return planningConvert.toIntentVO(next);
    }

    private String resolveUserDisplayContent(SendMessageRequest request) {
        if (request.getContent() != null && !request.getContent().isBlank()) {
            return request.getContent().trim();
        }
        Map<String, Object> wr = request.getWidgetResponse();
        if (wr != null && !wr.isEmpty()) {
            String field = String.valueOf(wr.getOrDefault("field", ""));
            if ("origin".equals(field)) {
                return "我从 " + wr.getOrDefault("value", "") + " 出发";
            }
            if ("mustVisit".equals(field)) {
                Object rawVals = wr.get("values");
                String joined;
                if (rawVals instanceof java.util.Collection<?> col) {
                    joined = col.stream()
                            .filter(java.util.Objects::nonNull)
                            .map(v -> String.valueOf(v).trim())
                            .filter(s -> !s.isEmpty())
                            .collect(java.util.stream.Collectors.joining("、"));
                } else {
                    joined = sanitizeLegacyArrayText(String.valueOf(rawVals == null ? "" : rawVals));
                }
                return "我想去" + (joined.isEmpty() ? "" : " " + joined);
            }
            if ("dateRange".equals(field)) {
                if (wr.get("startDate") != null && wr.get("endDate") != null) {
                    return "出行日期：" + wr.get("startDate") + " 至 " + wr.get("endDate");
                }
                return "计划玩 " + wr.getOrDefault("days", "") + " 天";
            }
        }
        throw new BizException(ErrorCode.BAD_REQUEST, "请输入消息内容或完成卡片选择");
    }

    private String sanitizeLegacyArrayText(String raw) {
        if (raw == null || !raw.contains("[") || !raw.contains("]")) {
            return raw;
        }
        // Clean legacy stored widget messages like "我想去：[厦门, 泉州]" -> "我想去 厦门、泉州"
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[([^\\]]+)\\]").matcher(raw);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String inner = m.group(1);
            String cleaned = java.util.Arrays.stream(inner.split("[,，]"))
                    .map(s -> s.replace("\"", "").replace("'", "").trim())
                    .filter(s -> !s.isEmpty())
                    .collect(java.util.stream.Collectors.joining("、"));
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(cleaned));
        }
        m.appendTail(sb);
        return sb.toString().replace("我想去：", "我想去 ");
    }

    private record RecommendSessionState(String activeRegion, java.util.Set<String> seenSignatures) {}

    private RecommendSessionState loadRecommendSessionState(Long conversationId) {
        List<AiMessage> recentAssistants = messageMapper.selectList(new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getConversationId, conversationId)
                .eq(AiMessage::getRole, "ASSISTANT")
                .orderByDesc(AiMessage::getCreatedAt)
                .last("LIMIT 8"));
        String activeRegion = null;
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        boolean planGeneratedMoreRecently = false;
        for (AiMessage msg : recentAssistants) {
            if (msg.getBlocksJson() == null || msg.getBlocksJson().isBlank()) continue;
            try {
                List<AgentBlock> blocks = jsonCodec.fromJson(
                        msg.getBlocksJson(), new com.fasterxml.jackson.core.type.TypeReference<>() {});
                for (AgentBlock b : blocks) {
                    if ("PLAN_CANDIDATE_LIST".equals(b.getBlockType()) && activeRegion == null) {
                        planGeneratedMoreRecently = true;
                    }
                    if ("REGION_RECOMMEND_LIST".equals(b.getBlockType()) && b.getPayload() != null) {
                        if (activeRegion == null && !planGeneratedMoreRecently) {
                            Object reg = b.getPayload().get("region");
                            if (reg != null && !String.valueOf(reg).isBlank()) {
                                activeRegion = String.valueOf(reg).trim();
                            }
                        }
                        Object combosObj = b.getPayload().get("combos");
                        if (combosObj instanceof List<?> combos) {
                            for (Object cObj : combos) {
                                if (cObj instanceof Map<?, ?> cm && cm.get("cities") instanceof List<?> cl) {
                                    List<String> sigParts = cl.stream()
                                            .filter(java.util.Objects::nonNull)
                                            .map(Object::toString)
                                            .map(String::trim)
                                            .filter(s -> !s.isBlank())
                                            .sorted()
                                            .toList();
                                    if (!sigParts.isEmpty()) {
                                        seen.add(String.join("|", sigParts));
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return new RecommendSessionState(activeRegion, seen);
    }

    private boolean isRecommendRefinementUtterance(String text, Map<String, Object> effectiveWidgetResp, String activeRegion) {
        if (effectiveWidgetResp != null && !effectiveWidgetResp.isEmpty()) {
            return false;
        }
        if (text == null || text.isBlank() || activeRegion == null || activeRegion.isBlank()) {
            return false;
        }
        boolean explicitSelectOrPlan = text.contains("选第") || text.contains("就走") || text.contains("就选")
                || text.contains("规划一下") || text.contains("帮我排") || text.contains("生成方案");
        if (explicitSelectOrPlan) {
            return false;
        }
        return text.contains("换一批") || text.contains("换几个") || text.contains("换几条")
                || text.contains("不太喜欢") || text.contains("不喜欢") || text.contains("都不太")
                || text.contains("其他路线") || text.contains("别的路线") || text.contains("其他方向")
                || text.contains("重新推荐") || text.contains("再推荐") || text.contains("还有其他")
                || text.contains("包含") || text.contains("加上") || text.contains("放进去")
                || text.contains("不太想去") || text.contains("不想去") || text.contains("不要去")
                || text.contains("避开") || text.contains("别去") || text.contains("去掉");
    }

    private Map<String, Object> resolveCoreferenceWidgetResponse(Long conversationId, String text, Map<String, Object> existing) {
        if ((existing != null && !existing.isEmpty()) || text == null || text.isBlank() || text.contains("方案")) {
            return existing;
        }
        AiMessage lastAssistant = messageMapper.selectOne(new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getConversationId, conversationId)
                .eq(AiMessage::getRole, "ASSISTANT")
                .orderByDesc(AiMessage::getCreatedAt)
                .last("LIMIT 1"));
        if (lastAssistant == null || lastAssistant.getBlocksJson() == null) {
            return existing;
        }
        try {
            List<AgentBlock> blocks = jsonCodec.fromJson(lastAssistant.getBlocksJson(), new com.fasterxml.jackson.core.type.TypeReference<>() {});

            // 1. Match against structured REGION_RECOMMEND_LIST (by ordinal "第N条" OR by name/region keyword like "甘南这一条" / "秦岭线")
            java.util.regex.Matcher ordMatcher = java.util.regex.Pattern.compile("(?:选|按|去|看|走)?第\\s*([1-9一二三四])\\s*(?:个|组|条|套)?(?:方向|组合|路线)?").matcher(text);
            int targetIdx = -1;
            if (ordMatcher.find()) {
                targetIdx = switch (ordMatcher.group(1)) {
                    case "一" -> 1;
                    case "二" -> 2;
                    case "三" -> 3;
                    case "四" -> 4;
                    default -> Integer.parseInt(ordMatcher.group(1));
                };
            }
            boolean looksLikeRouteSelection = targetIdx > 0
                    || text.contains("这一条") || text.contains("那一条") || text.contains("这个方向")
                    || text.contains("这条") || text.contains("那条") || text.contains("按")
                    || text.contains("就走") || text.contains("想走") || text.contains("规划一下");

            for (AgentBlock b : blocks) {
                if ("REGION_RECOMMEND_LIST".equals(b.getBlockType()) && b.getPayload() != null) {
                    Object combosObj = b.getPayload().get("combos");
                    if (combosObj instanceof List<?> combos && !combos.isEmpty()) {
                        Map<?, ?> matchedCombo = null;
                        if (targetIdx >= 1 && targetIdx <= combos.size() && combos.get(targetIdx - 1) instanceof Map<?, ?> cm) {
                            matchedCombo = cm;
                        } else if (looksLikeRouteSelection) {
                            int bestScore = 0;
                            for (Object item : combos) {
                                if (!(item instanceof Map<?, ?> cm)) continue;
                                String title = String.valueOf(cm.get("title"));
                                String reason = String.valueOf(cm.get("reason"));
                                String citiesStr = String.valueOf(cm.get("cities"));
                                int score = scoreCoreferenceMatch(text, title, citiesStr, reason);
                                if (score > bestScore) {
                                    bestScore = score;
                                    matchedCombo = cm;
                                }
                            }
                            if (bestScore < 2) {
                                matchedCombo = null;
                            }
                        }
                        if (matchedCombo != null && matchedCombo.get("cities") instanceof List<?> cities && !cities.isEmpty()) {
                            Map<String, Object> synthetic = new java.util.LinkedHashMap<>();
                            synthetic.put("field", "mustVisit");
                            synthetic.put("values", cities);
                            if (matchedCombo.get("days") != null) {
                                synthetic.put("days", matchedCombo.get("days"));
                            }
                            if (Boolean.TRUE.equals(matchedCombo.get("roundTrip"))) {
                                synthetic.put("roundTrip", true);
                            }
                            if (matchedCombo.get("transportMode") != null) {
                                synthetic.put("transportMode", matchedCombo.get("transportMode"));
                            }
                            synthetic.put("replace", true);
                            return synthetic;
                        }
                    }
                }
            }

            // 2. Universal fallback: match named arrow route chains ("A→B→C→D") in the previous ASSISTANT TEXT block
            if (looksLikeRouteSelection && lastAssistant.getContent() != null && lastAssistant.getContent().contains("→")) {
                Map<String, Object> fromArrowChain = matchArrowChainInText(lastAssistant.getContent(), text);
                if (fromArrowChain != null) {
                    return fromArrowChain;
                }
            }
        } catch (Exception ignored) {
        }
        return existing;
    }

    private int scoreCoreferenceMatch(String userText, String title, String citiesStr, String reason) {
        String normUser = userText.replace("甘蓝", "甘南");
        int score = 0;
        // Match 2-char Chinese tokens from title/cities against userText
        String combined = (title == null ? "" : title) + " " + (citiesStr == null ? "" : citiesStr);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[\\u4e00-\\u9fa5]{2,4}").matcher(combined);
        java.util.Set<String> seen = new java.util.HashSet<>();
        while (m.find()) {
            String tok = m.group();
            if (tok.equals("方向") || tok.equals("环线") || tok.equals("自驾") || tok.equals("秘境") || tok.equals("人文")) {
                continue;
            }
            if (seen.add(tok) && normUser.contains(tok)) {
                score += (title != null && title.contains(tok)) ? 3 : 2;
            }
        }
        return score;
    }

    private Map<String, Object> matchArrowChainInText(String assistantText, String userText) {
        String[] lines = assistantText.split("\\r?\\n");
        String bestChain = null;
        int bestScore = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (!line.contains("→")) continue;
            String header = i > 0 ? lines[i - 1].trim() : "";
            int score = scoreCoreferenceMatch(userText, header, line, "");
            if (score > bestScore) {
                bestScore = score;
                bestChain = line;
            }
        }
        if (bestChain == null || bestScore < 2) {
            return null;
        }
        // Extract segment containing A→B→C before any Chinese comma/period
        String chainPart = bestChain.split("[，。,；;]")[0].trim();
        String[] rawStops = chainPart.split("\\s*[→\\->]+\\s*");
        if (rawStops.length < 3) {
            return null;
        }
        String first = rawStops[0].trim();
        String last = rawStops[rawStops.length - 1].trim();
        boolean isLoop = first.equals(last);
        java.util.LinkedHashSet<String> groundedStops = new java.util.LinkedHashSet<>();
        for (int i = 1; i < (isLoop ? rawStops.length - 1 : rawStops.length); i++) {
            String stop = rawStops[i].trim();
            entityGroundingService.groundStop(stop).ifPresent(gs -> groundedStops.add(gs.displayName()));
        }
        if (groundedStops.isEmpty()) {
            return null;
        }
        Map<String, Object> synthetic = new java.util.LinkedHashMap<>();
        synthetic.put("field", "mustVisit");
        synthetic.put("values", new java.util.ArrayList<>(groundedStops));
        if (isLoop) {
            synthetic.put("roundTrip", true);
        }
        synthetic.put("replace", true);
        return synthetic;
    }

    private AiConversation requireOwnedConversation(Long ownerId, Long conversationId) {
        AiConversation conv = conversationMapper.selectById(conversationId);
        if (conv == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "对话不存在");
        }
        if (!conv.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return conv;
    }

    private IntentSnapshot findLatestIntentEntity(Long conversationId) {
        return intentMapper.selectOne(new LambdaQueryWrapper<IntentSnapshot>()
                .eq(IntentSnapshot::getConversationId, conversationId)
                .orderByDesc(IntentSnapshot::getVersionNo)
                .last("LIMIT 1"));
    }

    private String buildRoutePreview(Long conversationId) {
        IntentSnapshot latest = findLatestIntentEntity(conversationId);
        if (latest == null) {
            return "";
        }
        TravelIntent intent = jsonCodec.fromJson(latest.getPayloadJson(), TravelIntent.class);
        if (intent.getOrigin() != null && intent.getMustVisit() != null && !intent.getMustVisit().isEmpty()) {
            return intent.getOrigin() + " → " + String.join(" · ", intent.getMustVisit());
        }
        return "";
    }

    private List<String> loadRecentHistory(Long conversationId) {
        List<AiMessage> recent = messageMapper.selectList(new LambdaQueryWrapper<AiMessage>()
                .eq(AiMessage::getConversationId, conversationId)
                .orderByDesc(AiMessage::getCreatedAt)
                .last("LIMIT 6"));
        java.util.Collections.reverse(recent);
        return recent.stream()
                .map(m -> ("USER".equals(m.getRole()) ? "用户：" : "助手：") + m.getContent())
                .toList();
    }

    private boolean isCasualGreeting(TravelIntent merged, SendMessageRequest request) {
        if (request.getWidgetResponse() != null && !request.getWidgetResponse().isEmpty()) {
            return false;
        }
        String text = request.getContent();
        if (text == null || text.isBlank()) {
            return false;
        }
        boolean noSlotsYet = (merged.getOrigin() == null || merged.getOrigin().isBlank())
                && (merged.getMustVisit() == null || merged.getMustVisit().isEmpty())
                && merged.getDays() == null
                && merged.getStartDate() == null;
        if (!noSlotsYet) {
            return false;
        }
        String normalized = text.trim().toLowerCase().replaceAll("[!！?？.,，。~～\\s]", "");
        return normalized.length() <= 12 && (
                normalized.equals("你好") || normalized.equals("您好") || normalized.equals("嗨")
                        || normalized.equals("哈喽") || normalized.equals("在吗") || normalized.equals("hi")
                        || normalized.equals("hello") || normalized.equals("早上好") || normalized.equals("下午好")
                        || normalized.equals("晚上好") || normalized.equals("你好呀") || normalized.contains("打招呼")
        );
    }

    private boolean isGeneralTravelQuestion(TravelIntent prev, TravelIntent merged, SendMessageRequest request) {
        if (!modelGateway.isLiveConfigured()) {
            return false;
        }
        if (request.getWidgetResponse() != null && !request.getWidgetResponse().isEmpty()) {
            return false;
        }
        String text = request.getContent();
        if (text == null || text.isBlank()) {
            return false;
        }
        boolean looksLikeQuestion = text.contains("?") || text.contains("？")
                || text.contains("吗") || text.contains("怎么") || text.contains("冷不冷")
                || text.contains("天气") || text.contains("穿什么") || text.contains("带什么")
                || text.contains("为什么") || text.contains("注意") || text.contains("攻略");
        if (!looksLikeQuestion) {
            return false;
        }
        // Only treat as pure Q&A if core route slots did not change compared to previous snapshot
        if (prev == null) {
            return merged.getOrigin() == null
                    && (merged.getMustVisit() == null || merged.getMustVisit().isEmpty())
                    && merged.getDays() == null;
        }
        boolean sameOrigin = java.util.Objects.equals(prev.getOrigin(), merged.getOrigin());
        boolean sameMust = java.util.Objects.equals(prev.getMustVisit(), merged.getMustVisit());
        boolean sameDays = java.util.Objects.equals(prev.getDays(), merged.getDays());
        boolean sameStart = java.util.Objects.equals(prev.getStartDate(), merged.getStartDate());
        return sameOrigin && sameMust && sameDays && sameStart;
    }

    private String extractFirstTextBlock(List<AgentBlock> blocks, String fallback) {
        return blocks.stream()
                .filter(b -> "TEXT".equals(b.getBlockType()))
                .map(b -> b.getPayload().get("text"))
                .filter(java.util.Objects::nonNull)
                .map(Object::toString)
                .findFirst()
                .orElse(fallback);
    }
}
