package com.qinglv.trip.planning.service;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Thread-local SSE streaming sink for the active chat turn.
 * Allows any skill / AgentMessageBuilder / UniversalQaQueryEngine to push live status updates
 * and token-by-token text deltas to the client without duplicating orchestration logic.
 */
public final class ChatStreamContext {

    public static final class Sink {
        private final Consumer<String> statusConsumer;
        private final Consumer<String> deltaConsumer;
        private final AtomicBoolean streamedAnyDelta = new AtomicBoolean(false);

        public Sink(Consumer<String> statusConsumer, Consumer<String> deltaConsumer) {
            this.statusConsumer = statusConsumer;
            this.deltaConsumer = deltaConsumer;
        }

        public void emitStatus(String text) {
            if (statusConsumer != null && text != null && !text.isBlank()) {
                statusConsumer.accept(text);
            }
        }

        public void emitDelta(String delta) {
            if (deltaConsumer != null && delta != null && !delta.isEmpty()) {
                streamedAnyDelta.set(true);
                deltaConsumer.accept(delta);
            }
        }

        public boolean hasStreamedAnyDelta() {
            return streamedAnyDelta.get();
        }
    }

    private static final ThreadLocal<Sink> CURRENT = new ThreadLocal<>();

    private ChatStreamContext() {}

    public static void bind(Sink sink) {
        CURRENT.set(sink);
    }

    public static void clear() {
        CURRENT.remove();
    }

    public static Sink current() {
        return CURRENT.get();
    }

    public static void emitStatus(String text) {
        Sink s = CURRENT.get();
        if (s != null) s.emitStatus(text);
    }

    public static boolean isActive() {
        return CURRENT.get() != null;
    }
}
