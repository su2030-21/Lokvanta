package com.lokvanta.complaints;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class SseHub {
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));
        return emitter;
    }

    public void publish(String referenceId, String status) {
        Map<String, String> payload = Map.of("referenceId", referenceId, "status", status);
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name("complaint-updated").data(payload));
            } catch (IOException ex) {
                emitters.remove(emitter);
            }
        }
    }
}
