package com.qinglv.trip.infrastructure.sse;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
@Component
public class SseEventBroker {
    private final Map<Long, List<SseEmitter>> emittersByJob = new ConcurrentHashMap<>();

    public SseEmitter register(Long jobId) {
        SseEmitter emitter = new SseEmitter(120_000L);
        emittersByJob.computeIfAbsent(jobId, k -> new CopyOnWriteArrayList<>()).add(emitter);
        Runnable cleanup = () -> remove(jobId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());
        return emitter;
    }

    public void publish(Long jobId, long seq, String eventName, String jsonData) {
        List<SseEmitter> list = emittersByJob.get(jobId);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event()
                        .id(String.valueOf(seq))
                        .name(eventName)
                        .data(jsonData));
            } catch (IOException ex) {
                remove(jobId, emitter);
            }
        }
    }

    public void complete(Long jobId) {
        List<SseEmitter> list = emittersByJob.remove(jobId);
        if (list == null) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.complete();
            } catch (Exception ignored) {
            }
        }
    }

    private void remove(Long jobId, SseEmitter emitter) {
        List<SseEmitter> list = emittersByJob.get(jobId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                emittersByJob.remove(jobId);
            }
        }
    }
}
