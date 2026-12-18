package com.qinglv.trip.planning.service;

import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.vo.SendMessageResponseVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * In-memory registry of active AI chat generations per conversation.
 *
 * Supports two critical mobile UX guarantees:
 *  1. Background continuation + live resume: when user navigates away from chat, the old SSE emitter
 *     disconnects harmlessly while the backend generation finishes and persists to DB. If user returns
 *     before completion, re-subscribing immediately replays `currentStatus` + `accumulatedText` +
 *     `accumulatedBlocks` and streams remaining deltas live.
 *  2. True backend interruption: when user taps Stop, `cancel(conversationId)` flips `cancelled=true`,
 *     interrupts the worker thread (aborting LLM HTTP stream immediately), and notifies subscribers.
 */
@Slf4j
@Service
public class ActiveChatGenerationRegistry {

    public static final class ActiveGeneration {
        private final Long conversationId;
        private final Long ownerId;
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private final AtomicBoolean finished = new AtomicBoolean(false);
        private final StringBuilder accumulatedText = new StringBuilder();
        private final List<AgentBlock> accumulatedBlocks = new ArrayList<>();
        private final CopyOnWriteArrayList<SseEmitter> subscribers = new CopyOnWriteArrayList<>();
        private volatile String currentStatus = "思考中…";
        private volatile Thread workerThread;
        private volatile SendMessageResponseVO finalResponse;

        public ActiveGeneration(Long conversationId, Long ownerId) {
            this.conversationId = conversationId;
            this.ownerId = ownerId;
        }

        public Long getConversationId() { return conversationId; }
        public Long getOwnerId() { return ownerId; }
        public boolean isCancelled() { return cancelled.get(); }
        public boolean isFinished() { return finished.get(); }
        public String getCurrentStatus() { return currentStatus; }
        public void bindWorkerThread(Thread t) { this.workerThread = t; }

        public synchronized void attachSubscriber(SseEmitter emitter) {
            emitter.onCompletion(() -> subscribers.remove(emitter));
            emitter.onTimeout(() -> subscribers.remove(emitter));
            emitter.onError(ex -> subscribers.remove(emitter));

            // Immediately replay accumulated state so returning users see partial text live!
            sendOne(emitter, "status", Map.of("text", currentStatus));
            if (!accumulatedText.isEmpty()) {
                sendOne(emitter, "text_delta", Map.of("delta", accumulatedText.toString()));
            }
            for (AgentBlock b : accumulatedBlocks) {
                sendOne(emitter, "block", b);
            }
            if (finished.get()) {
                if (cancelled.get()) {
                    sendOne(emitter, "cancelled", Map.of("partialText", accumulatedText.toString()));
                } else if (finalResponse != null) {
                    sendOne(emitter, "done", finalResponse);
                }
                try { emitter.complete(); } catch (Exception ignored) {}
                return;
            }
            subscribers.add(emitter);
        }

        public synchronized void emitStatus(String text) {
            if (cancelled.get() || finished.get() || text == null || text.isBlank()) return;
            this.currentStatus = text;
            broadcast("status", Map.of("text", text));
        }

        public synchronized void emitDelta(String delta) {
            if (cancelled.get() || finished.get() || delta == null || delta.isEmpty()) return;
            accumulatedText.append(delta);
            broadcast("text_delta", Map.of("delta", delta));
        }

        public synchronized void emitBlock(AgentBlock block) {
            if (cancelled.get() || finished.get() || block == null) return;
            accumulatedBlocks.add(block);
            broadcast("block", block);
        }

        public synchronized void completeWith(SendMessageResponseVO response) {
            if (finished.compareAndSet(false, true)) {
                this.finalResponse = response;
                broadcast("done", response);
                completeAllSubscribers();
            }
        }

        public synchronized void failWith(String message) {
            if (finished.compareAndSet(false, true)) {
                broadcast("error", Map.of("message", message != null ? message : "服务暂时繁忙，请重试"));
                completeAllSubscribers();
            }
        }

        public synchronized String cancelNow() {
            cancelled.set(true);
            String partial = accumulatedText.toString();
            if (finished.compareAndSet(false, true)) {
                Thread t = this.workerThread;
                if (t != null) {
                    t.interrupt();
                }
                broadcast("cancelled", Map.of("partialText", partial));
                completeAllSubscribers();
            }
            return partial;
        }

        public synchronized String getAccumulatedText() {
            return accumulatedText.toString();
        }

        private void broadcast(String eventName, Object payload) {
            for (SseEmitter emitter : subscribers) {
                if (!sendOne(emitter, eventName, payload)) {
                    subscribers.remove(emitter);
                }
            }
        }

        private boolean sendOne(SseEmitter emitter, String eventName, Object payload) {
            try {
                // Pass payload Object directly with APPLICATION_JSON so Spring serializes ONCE (no double-escaping!)
                emitter.send(SseEmitter.event().name(eventName).data(payload, MediaType.APPLICATION_JSON));
                return true;
            } catch (Exception ex) {
                return false;
            }
        }

        private void completeAllSubscribers() {
            for (SseEmitter emitter : subscribers) {
                try { emitter.complete(); } catch (Exception ignored) {}
            }
            subscribers.clear();
        }
    }

    private final ConcurrentHashMap<Long, ActiveGeneration> activeByConv = new ConcurrentHashMap<>();

    public ActiveGeneration start(Long conversationId, Long ownerId) {
        ActiveGeneration prev = activeByConv.get(conversationId);
        if (prev != null && !prev.isFinished()) {
            prev.cancelNow();
        }
        ActiveGeneration gen = new ActiveGeneration(conversationId, ownerId);
        activeByConv.put(conversationId, gen);
        return gen;
    }

    public Optional<ActiveGeneration> findActive(Long conversationId, Long ownerId) {
        ActiveGeneration gen = activeByConv.get(conversationId);
        if (gen == null || gen.isFinished() || !gen.getOwnerId().equals(ownerId)) {
            return Optional.empty();
        }
        return Optional.of(gen);
    }

    public String cancel(Long conversationId, Long ownerId) {
        ActiveGeneration gen = activeByConv.get(conversationId);
        if (gen != null && gen.getOwnerId().equals(ownerId)) {
            String partial = gen.cancelNow();
            activeByConv.remove(conversationId, gen);
            return partial;
        }
        return "";
    }

    public void cleanup(Long conversationId, ActiveGeneration gen) {
        activeByConv.remove(conversationId, gen);
    }
}
