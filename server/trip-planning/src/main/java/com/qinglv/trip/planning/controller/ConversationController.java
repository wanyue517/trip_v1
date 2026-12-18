package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.dto.CreateConversationRequest;
import com.qinglv.trip.planning.dto.PatchIntentRequest;
import com.qinglv.trip.planning.dto.SendMessageRequest;
import com.qinglv.trip.planning.service.ChatStreamContext;
import com.qinglv.trip.planning.service.ConversationService;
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
import java.util.concurrent.CompletableFuture;

@Slf4j
@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class ConversationController {

    private final ConversationService conversationService;
    private final JsonCodec jsonCodec;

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
     * Typed SSE streaming chat endpoint (`status` -> `text_delta` -> `block` -> `done`).
     * Streams LLM text tokens live while emitting structured UI cards (route recommendations, widgets, plans)
     * as complete `block` events, ending with the persisted `SendMessageResponseVO` in `done`.
     */
    @PostMapping(value = "/conversations/{id}/messages/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamMessage(@PathVariable("id") Long conversationId,
                                    @RequestBody SendMessageRequest request) {
        Long ownerId = SecurityContextHelper.requireCurrentUserId();
        SseEmitter emitter = new SseEmitter(180_000L);

        CompletableFuture.runAsync(() -> {
            ChatStreamContext.Sink sink = new ChatStreamContext.Sink(
                    statusText -> safeSend(emitter, "status", Map.of("text", statusText)),
                    delta -> safeSend(emitter, "text_delta", Map.of("delta", delta))
            );
            ChatStreamContext.bind(sink);
            try {
                sink.emitStatus("正在思考…");
                SendMessageResponseVO response = conversationService.sendMessage(ownerId, conversationId, request);
                AgentMessageVO assistant = response.getAssistantMessage();
                if (assistant != null && assistant.getBlocks() != null) {
                    for (AgentBlock blk : assistant.getBlocks()) {
                        if ("TEXT".equals(blk.getBlockType())) {
                            if (!sink.hasStreamedAnyDelta()) {
                                Object txt = blk.getPayload() != null ? blk.getPayload().get("text") : null;
                                if (txt != null && !String.valueOf(txt).isBlank()) {
                                    safeSend(emitter, "text_delta", Map.of("delta", String.valueOf(txt)));
                                }
                            }
                        } else {
                            safeSend(emitter, "block", blk);
                        }
                    }
                }
                safeSend(emitter, "done", response);
                emitter.complete();
            } catch (Exception ex) {
                log.warn("SSE chat stream failed for conversation {}: {}", conversationId, ex.getMessage());
                safeSend(emitter, "error", Map.of("message", ex.getMessage() != null ? ex.getMessage() : "服务暂时繁忙，请重试"));
                emitter.complete();
            } finally {
                ChatStreamContext.clear();
            }
        });
        return emitter;
    }

    private void safeSend(SseEmitter emitter, String eventName, Object payload) {
        try {
            String json = jsonCodec.toJson(payload);
            emitter.send(SseEmitter.event().name(eventName).data(json, MediaType.APPLICATION_JSON));
        } catch (Exception ignored) {
            // Client disconnected or emitter already completed
        }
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
