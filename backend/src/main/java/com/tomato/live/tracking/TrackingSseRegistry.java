package com.tomato.live.tracking;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class TrackingSseRegistry {

    private final Map<String, CopyOnWriteArrayList<SseEmitter>> subscribers = new ConcurrentHashMap<>();

    @PreDestroy
    public void closeAll() {
        for (CopyOnWriteArrayList<SseEmitter> list : subscribers.values()) {
            for (SseEmitter emitter : list) {
                try {
                    emitter.complete();
                } catch (Exception ignored) {}
            }
        }
        subscribers.clear();
    }

    public SseEmitter add(String orderId, TrackingPayload initialSnapshot) {
        SseEmitter emitter = new SseEmitter(0L);
        subscribers.computeIfAbsent(orderId, k -> new CopyOnWriteArrayList<>()).add(emitter);
        emitter.onCompletion(() -> remove(orderId, emitter));
        emitter.onTimeout(() -> remove(orderId, emitter));
        emitter.onError(ex -> remove(orderId, emitter));

        try {
            emitter.send(SseEmitter.event().name("tracking").data(initialSnapshot));
        } catch (Exception ex) {
            remove(orderId, emitter);
        }
        return emitter;
    }

    public void dispatch(TrackingPayload payload) {
        CopyOnWriteArrayList<SseEmitter> list = subscribers.get(payload.orderId());
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("tracking").data(payload));
            } catch (Exception ex) {
                remove(payload.orderId(), emitter);
            }
        }
    }

    public int subscriberCount(String orderId) {
        CopyOnWriteArrayList<SseEmitter> list = subscribers.get(orderId);
        return list == null ? 0 : list.size();
    }

    private void remove(String orderId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = subscribers.get(orderId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                subscribers.remove(orderId, list);
            }
        }
    }
}
