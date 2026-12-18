package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.dto.CreateConversationRequest;
import com.qinglv.trip.planning.dto.PatchIntentRequest;
import com.qinglv.trip.planning.dto.SendMessageRequest;
import com.qinglv.trip.planning.service.ActiveChatGenerationRegistry;
import com.qinglv.trip.planning.service.ChatStreamContext;
import com.qinglv.trip.planning.service.ConversationService;
import com.qinglv.trip.planning.service.ErrorLogService;
import com.qinglv.trip.planning.service.PlanningJobService;
import com.qinglv.trip.planning.vo.AgentMessageVO;
import com.qinglv.trip.planning.vo.ConversationVO;
import com.qinglv.trip.planning.vo.IntentSnapshotVO;
import com.qinglv.trip.planning.vo.SendMessageResponseVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

@Slf4j
@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationService conversationService;
    private final ActiveChatGenerationRegistry generationRegistry;
    private final PlanningJobService planningJobService;
    private final ErrorLogService errorLogService;

    @PostMapping("/conversations")
    public R<ConversationVO> createConversation(@RequestBody(required = false) CreateConversationRequest request) {
        return R.ok(conversationService.createConversation(SecurityContextHelper.requireCurrentUserId(), request));
    }

    @GetMapping("/conversations")
    public R<List<ConversationVO>> listConversations() {
        return R.ok(conversationService.listConversations(SecurityContextHelper.requireCurrentUserId()));
    }

    @GetMapping("/conversations/{id}/messages")
    public R<List<AgentMessageVO>> listMessages(@PathVariable("id") Long conversationId) {
        return R.ok(conversationService.listMessages(SecurityContextHelper.requireCurrentUserId(), conversationId));
    }

    @PostMapping("/conversations/{id}/messages")
    public R<SendMessageResponseVO> sendMessage(@PathVariable("id") Long conversationId,
                                                @RequestBody SendMessageRequest request) {
        return R.ok(conversationService.sendMessage(
                SecurityContextHelper.requireCurrentUserId(), conversationId, request));
    }

    /**
     * Typed SSE streaming chat endpoint (`status` -> `text_delta` -> `block` -> `done` / `cancelled`).
     * Runs independently in background via ActiveChatGenerationRegistry so navigating away continues
     * generation to completion while tapping Stop genuinely interrupts the backend LLM/planning job.
     */
    @PostMapping(value = "/conversations/{id}/messages/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamMessage(@PathVariable("id") Long conversationId,
                                    @RequestBody SendMessageRequest request) {
        Long ownerId = SecurityContextHelper.requireCurrentUserId();
        ActiveChatGenerationRegistry.ActiveGeneration gen = generationRegistry.start(conversationId, ownerId);
        SseEmitter emitter = new SseEmitter(180_000L);
        gen.attachSubscriber(emitter);

        CompletableFuture.runAsync(() -> {
            gen.bindWorkerThread(Thread.currentThread());
            ChatStreamContext.Sink sink = new ChatStreamContext.Sink(gen::emitStatus, gen::emitDelta);
            ChatStreamContext.bind(sink);
            try {
                gen.emitStatus("思考中…");
                SendMessageResponseVO response = conversationService.sendMessage(ownerId, conversationId, request);
                if (gen.isCancelled() || Thread.currentThread().isInterrupted()) {
                    if (response.getActiveJobId() != null) {
                        try { planningJobService.cancelJob(ownerId, Long.parseLong(response.getActiveJobId())); } catch (Exception ignored) {}
                    }
                    return;
                }
                AgentMessageVO assistant = response.getAssistantMessage();
                if (assistant != null && assistant.getBlocks() != null) {
                    for (AgentBlock blk : assistant.getBlocks()) {
                        if ("TEXT".equals(blk.getBlockType())) {
                            if (!sink.hasStreamedAnyDelta()) {
                                Object txt = blk.getPayload() != null ? blk.getPayload().get("text") : null;
                                if (txt != null && !String.valueOf(txt).isBlank()) {
                                    gen.emitDelta(String.valueOf(txt));
                                }
                            }
                        } else {
                            gen.emitBlock(blk);
                        }
                    }
                }
                gen.completeWith(response);
            } catch (Exception ex) {
                if (gen.isCancelled() || Thread.currentThread().isInterrupted()) {
                    log.info("SSE chat generation cancelled for conversation {}", conversationId);
                } else {
                    log.warn("SSE chat stream failed for conversation {}: {}", conversationId, ex.getMessage());
                    errorLogService.recordBackendError("SSE_STREAM", "CHAT_STREAM_ERR",
                            ex.getMessage(), ex, "/api/v1/ai/conversations/" + conversationId + "/messages/stream",
                            conversationId, ownerId);
                    gen.failWith(ex.getMessage());
                }
            } finally {
                ChatStreamContext.clear();
                generationRegistry.cleanup(conversationId, gen);
            }
        });
        return emitter;
    }

    /**
     * Checks whether a conversation currently has an in-flight background generation.
     */
    @GetMapping("/conversations/{id}/generation/status")
    public R<Map<String, Object>> generationStatus(@PathVariable("id") Long conversationId) {
        Long ownerId = SecurityContextHelper.requireCurrentUserId();
        Optional<ActiveChatGenerationRegistry.ActiveGeneration> active = generationRegistry.findActive(conversationId, ownerId);
        if (active.isEmpty()) {
            return R.ok(Map.of("active", false));
        }
        ActiveChatGenerationRegistry.ActiveGeneration gen = active.get();
        return R.ok(Map.of(
                "active", true,
                "status", gen.getCurrentStatus(),
                "partialText", gen.getAccumulatedText()
        ));
    }

    /**
     * Re-attaches to an in-flight background generation (immediately replaying partial text + live tail deltas).
     */
    @GetMapping(value = "/conversations/{id}/generation/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter resumeGenerationStream(@PathVariable("id") Long conversationId) {
        Long ownerId = SecurityContextHelper.requireCurrentUserId();
        SseEmitter emitter = new SseEmitter(180_000L);
        Optional<ActiveChatGenerationRegistry.ActiveGeneration> active = generationRegistry.findActive(conversationId, ownerId);
        if (active.isEmpty()) {
            try {
                emitter.send(SseEmitter.event().name("idle").data(Map.of("active", false), MediaType.APPLICATION_JSON));
                emitter.complete();
            } catch (Exception ignored) {}
            return emitter;
        }
        active.get().attachSubscriber(emitter);
        return emitter;
    }

    /**
     * Explicitly interrupts an active AI generation (and optional active planning job) on user Stop tap.
     */
    @PostMapping("/conversations/{id}/generation/cancel")
    public R<Map<String, Object>> cancelGeneration(@PathVariable("id") Long conversationId,
                                                   @RequestBody(required = false) Map<String, Object> body) {
        Long ownerId = SecurityContextHelper.requireCurrentUserId();
        String partial = generationRegistry.cancel(conversationId, ownerId);
        if (body != null && body.get("activeJobId") != null) {
            try {
                planningJobService.cancelJob(ownerId, Long.parseLong(String.valueOf(body.get("activeJobId"))));
            } catch (Exception ignored) {}
        }
        return R.ok(Map.of("cancelled", true, "partialText", partial));
    }

    @GetMapping("/conversations/{id}/intent")
    public R<IntentSnapshotVO> getLatestIntent(@PathVariable("id") Long conversationId) {
        return R.ok(conversationService.getLatestIntent(SecurityContextHelper.requireCurrentUserId(), conversationId));
    }

    @PatchMapping("/intents/{intentId}")
    public R<IntentSnapshotVO> patchIntent(@PathVariable("intentId") Long intentId,
                                           @RequestBody PatchIntentRequest request) {
        return R.ok(conversationService.patchIntent(SecurityContextHelper.requireCurrentUserId(), intentId, request));
    }
}
