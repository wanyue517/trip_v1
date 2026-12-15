package com.qinglv.trip.common.trace;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Thread-local lightweight AI execution trace collector shared across trip-infrastructure and trip-planning.
 * Never throws; safely records LLM calls, intent classification, guardrails, and tool/skill invocations.
 */
public final class AiTraceContext {

    private static final int MAX_PAYLOAD_CHARS = 4000;
    private static final ThreadLocal<TurnDraft> CURRENT = new ThreadLocal<>();

    private AiTraceContext() {
    }

    public record SpanDraft(
            int seq,
            String spanType,   // LLM_CALL, INTENT_CLASSIFY, GUARDRAIL, TOOL_CALL
            String spanName,
            String inputJson,
            String outputJson,
            String status,     // OK, WARN, ERROR
            int latencyMs,
            Instant createdAt
    ) {
    }

    public static final class TurnDraft {
        public final Long conversationId;
        public final Long ownerId;
        public final String userInput;
        public final String currentCity;
        public final long startedNanos;
        public final Instant createdAt;
        public String modelName;
        public String intentMode;
        public String strategyName;
        public String parsedIntentJson;
        public Long userMessageId;
        public Long assistantMessageId;
        public String assistantReply;
        public String blocksSummary;
        public String status = "SUCCESS";
        public String errorMessage;
        public final List<SpanDraft> spans = new ArrayList<>();

        TurnDraft(Long conversationId, Long ownerId, String userInput, String currentCity) {
            this.conversationId = conversationId;
            this.ownerId = ownerId;
            this.userInput = truncate(userInput);
            this.currentCity = currentCity;
            this.startedNanos = System.nanoTime();
            this.createdAt = Instant.now();
        }
    }

    public static TurnDraft begin(Long conversationId, Long ownerId, String userInput, String currentCity) {
        TurnDraft draft = new TurnDraft(conversationId, ownerId, userInput, currentCity);
        CURRENT.set(draft);
        return draft;
    }

    public static TurnDraft current() {
        return CURRENT.get();
    }

    public static void setModelName(String modelName) {
        TurnDraft d = CURRENT.get();
        if (d != null && modelName != null && !modelName.isBlank()) {
            d.modelName = modelName;
        }
    }

    public static void setIntentDecision(String intentMode, String strategyName) {
        TurnDraft d = CURRENT.get();
        if (d != null) {
            if (intentMode != null) d.intentMode = intentMode;
            if (strategyName != null) d.strategyName = strategyName;
        }
    }

    public static void markFallback(String reason) {
        TurnDraft d = CURRENT.get();
        if (d != null && !"ERROR".equals(d.status)) {
            d.status = "FALLBACK";
            if (reason != null && !reason.isBlank()) {
                d.errorMessage = truncate500(reason);
            }
        }
    }

    public static void markError(String error) {
        TurnDraft d = CURRENT.get();
        if (d != null) {
            d.status = "ERROR";
            d.errorMessage = truncate500(error);
        }
    }

    public static void recordSpan(String spanType, String spanName, String inputJson,
                                  String outputJson, String status, long latencyMs) {
        TurnDraft d = CURRENT.get();
        if (d == null) return;
        int seq = d.spans.size() + 1;
        d.spans.add(new SpanDraft(
                seq,
                spanType != null ? spanType : "TOOL_CALL",
                spanName != null ? spanName : "unknown",
                truncate(inputJson),
                truncate(outputJson),
                status != null ? status : "OK",
                (int) Math.max(0, Math.min(Integer.MAX_VALUE, latencyMs)),
                Instant.now()
        ));
    }

    public static TurnDraft finish() {
        TurnDraft d = CURRENT.get();
        CURRENT.remove();
        return d;
    }

    private static String truncate(String s) {
        if (s == null) return null;
        return s.length() <= MAX_PAYLOAD_CHARS ? s : s.substring(0, MAX_PAYLOAD_CHARS) + "...(truncated)";
    }

    private static String truncate500(String s) {
        if (s == null) return null;
        return s.length() <= 500 ? s : s.substring(0, 500);
    }
}
