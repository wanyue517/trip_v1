package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.trace.AiTraceContext;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.planning.domain.entity.AiConversation;
import com.qinglv.trip.planning.domain.entity.AiTraceSpan;
import com.qinglv.trip.planning.domain.entity.AiTurnTrace;
import com.qinglv.trip.planning.mapper.AiConversationMapper;
import com.qinglv.trip.planning.mapper.AiTraceSpanMapper;
import com.qinglv.trip.planning.mapper.AiTurnTraceMapper;
import com.qinglv.trip.planning.vo.AiTurnTraceVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiTraceService {

    private final AiTurnTraceMapper traceMapper;
    private final AiTraceSpanMapper spanMapper;
    private final AiConversationMapper conversationMapper;

    public void persistSafe(AiTraceContext.TurnDraft draft) {
        if (draft == null) return;
        try {
            long totalMs = Math.max(0L, (System.nanoTime() - draft.startedNanos) / 1_000_000L);
            AiTurnTrace trace = new AiTurnTrace();
            trace.setId(IdGenerator.nextId());
            trace.setConversationId(draft.conversationId != null ? draft.conversationId : 0L);
            trace.setOwnerId(draft.ownerId != null ? draft.ownerId : 0L);
            trace.setUserMessageId(draft.userMessageId);
            trace.setAssistantMessageId(draft.assistantMessageId);
            trace.setUserInput(draft.userInput);
            trace.setCurrentCity(draft.currentCity);
            trace.setModelName(draft.modelName);
            trace.setIntentMode(draft.intentMode);
            trace.setStrategyName(draft.strategyName);
            trace.setParsedIntentJson(draft.parsedIntentJson);
            trace.setAssistantReply(draft.assistantReply);
            trace.setBlocksSummary(draft.blocksSummary);
            trace.setStatus(draft.status != null ? draft.status : "SUCCESS");
            trace.setErrorMessage(draft.errorMessage);
            trace.setSpanCount(draft.spans.size());
            trace.setTotalLatencyMs((int) Math.min(Integer.MAX_VALUE, totalMs));
            trace.setCreatedAt(draft.createdAt);
            traceMapper.insert(trace);

            for (AiTraceContext.SpanDraft s : draft.spans) {
                AiTraceSpan span = new AiTraceSpan();
                span.setId(IdGenerator.nextId());
                span.setTraceId(trace.getId());
                span.setSeq(s.seq());
                span.setSpanType(s.spanType());
                span.setSpanName(s.spanName());
                span.setInputJson(s.inputJson());
                span.setOutputJson(s.outputJson());
                span.setStatus(s.status());
                span.setLatencyMs(s.latencyMs());
                span.setCreatedAt(s.createdAt());
                spanMapper.insert(span);
            }
        } catch (Exception ex) {
            log.warn("Failed to persist AI turn trace (non-fatal): {}", ex.getMessage());
        }
    }

    public List<AiTurnTraceVO> listTraces(Long conversationId, String intentMode, String status, String keyword, int limit) {
        LambdaQueryWrapper<AiTurnTrace> qw = new LambdaQueryWrapper<>();
        if (conversationId != null) {
            qw.eq(AiTurnTrace::getConversationId, conversationId);
        }
        if (intentMode != null && !intentMode.isBlank()) {
            qw.eq(AiTurnTrace::getIntentMode, intentMode.trim().toUpperCase());
        }
        if (status != null && !status.isBlank()) {
            qw.eq(AiTurnTrace::getStatus, status.trim().toUpperCase());
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            qw.and(w -> w.like(AiTurnTrace::getUserInput, kw)
                    .or().like(AiTurnTrace::getAssistantReply, kw)
                    .or().like(AiTurnTrace::getModelName, kw));
        }
        int safeLimit = Math.max(1, Math.min(100, limit));
        qw.orderByDesc(AiTurnTrace::getCreatedAt).last("LIMIT " + safeLimit);
        List<AiTurnTrace> traces = traceMapper.selectList(qw);
        if (traces.isEmpty()) return List.of();

        Set<Long> convIds = traces.stream().map(AiTurnTrace::getConversationId).collect(Collectors.toSet());
        Map<Long, String> convTitles = conversationMapper.selectBatchIds(convIds).stream()
                .collect(Collectors.toMap(AiConversation::getId, c -> c.getTitle() != null ? c.getTitle() : "未命名会话", (a, b) -> a));

        return traces.stream()
                .map(t -> toVO(t, convTitles.getOrDefault(t.getConversationId(), "会话 #" + t.getConversationId()), List.of()))
                .toList();
    }

    public AiTurnTraceVO getTraceDetail(Long traceId) {
        AiTurnTrace trace = traceMapper.selectById(traceId);
        if (trace == null) {
            return null;
        }
        AiConversation conv = conversationMapper.selectById(trace.getConversationId());
        String title = conv != null && conv.getTitle() != null ? conv.getTitle() : "会话 #" + trace.getConversationId();
        List<AiTraceSpan> spans = spanMapper.selectList(new LambdaQueryWrapper<AiTraceSpan>()
                .eq(AiTraceSpan::getTraceId, traceId)
                .orderByAsc(AiTraceSpan::getSeq));
        return toVO(trace, title, spans);
    }

    private AiTurnTraceVO toVO(AiTurnTrace t, String convTitle, List<AiTraceSpan> spans) {
        return AiTurnTraceVO.builder()
                .id(String.valueOf(t.getId()))
                .conversationId(String.valueOf(t.getConversationId()))
                .conversationTitle(convTitle)
                .ownerId(String.valueOf(t.getOwnerId()))
                .userInput(t.getUserInput())
                .currentCity(t.getCurrentCity())
                .modelName(t.getModelName())
                .intentMode(t.getIntentMode())
                .strategyName(t.getStrategyName())
                .parsedIntentJson(t.getParsedIntentJson())
                .assistantReply(t.getAssistantReply())
                .blocksSummary(t.getBlocksSummary())
                .status(t.getStatus())
                .errorMessage(t.getErrorMessage())
                .spanCount(t.getSpanCount() != null ? t.getSpanCount() : 0)
                .totalLatencyMs(t.getTotalLatencyMs() != null ? t.getTotalLatencyMs() : 0)
                .createdAt(t.getCreatedAt() != null ? t.getCreatedAt().toString() : null)
                .spans(spans.stream().map(s -> AiTurnTraceVO.SpanVO.builder()
                        .id(String.valueOf(s.getId()))
                        .seq(s.getSeq() != null ? s.getSeq() : 0)
                        .spanType(s.getSpanType())
                        .spanName(s.getSpanName())
                        .inputJson(s.getInputJson())
                        .outputJson(s.getOutputJson())
                        .status(s.getStatus())
                        .latencyMs(s.getLatencyMs() != null ? s.getLatencyMs() : 0)
                        .createdAt(s.getCreatedAt() != null ? s.getCreatedAt().toString() : null)
                        .build()).toList())
                .build();
    }
}
