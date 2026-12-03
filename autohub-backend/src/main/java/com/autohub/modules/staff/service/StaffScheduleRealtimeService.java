package com.autohub.modules.staff.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
@Service
public class StaffScheduleRealtimeService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.add(emitter);

        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(ex -> emitters.remove(emitter));

        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data(Map.of(
                            "status", "CONNECTED",
                            "serverNow", LocalDateTime.now(VN_ZONE).toString()
                    )));
        } catch (IOException ex) {
            emitters.remove(emitter);
        }

        return emitter;
    }

    public void broadcast(String action, Long showroomId, Long scheduleId) {
        if (emitters.isEmpty()) return;

        Map<String, Object> payload = Map.of(
                "action", action,
                "showroomId", showroomId != null ? showroomId : 0L,
                "scheduleId", scheduleId != null ? scheduleId : 0L,
                "serverNow", LocalDateTime.now(VN_ZONE).toString()
        );

        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name("schedule-updated")
                        .data(payload));
            } catch (Exception ex) {
                emitters.remove(emitter);
            }
        }
    }

    @Scheduled(fixedRate = 25000)
    public void sendHeartbeat() {
        if (emitters.isEmpty()) return;
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().comment("keepalive"));
            } catch (Exception ex) {
                emitters.remove(emitter);
            }
        }
    }
}
