package com.typerace.realtime.controller;

import com.typerace.realtime.service.RaceRealtimeService;
import com.typerace.scoring.dto.InputBatchRequest;
import org.springframework.context.event.EventListener;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.util.Map;

@Controller
public class RaceWebSocketController {

    private final RaceRealtimeService raceRealtimeService;

    public RaceWebSocketController(RaceRealtimeService raceRealtimeService) {
        this.raceRealtimeService = raceRealtimeService;
    }

    @MessageMapping("/races/{raceId}/input")
    public void handleInput(@DestinationVariable Long raceId, @Payload InputBatchRequest request) {
        raceRealtimeService.handleTypingInput(raceId, request);
    }

    @MessageMapping("/rooms/{roomCode}/start")
    public void startRaceWs(@DestinationVariable String roomCode, @Payload Map<String, Object> payload) {
        Object rawId = payload.get("racerId");
        if (rawId != null) {
            Long racerId = Long.valueOf(rawId.toString());
            raceRealtimeService.startRaceCountdown(roomCode, racerId);
        }
    }

    @MessageMapping("/rooms/{roomCode}/register")
    public void registerSession(@DestinationVariable String roomCode,
                                @Payload Map<String, Object> payload,
                                SimpMessageHeaderAccessor headerAccessor) {
        String sessionId = headerAccessor.getSessionId();
        Long racerId = payload.get("racerId") != null ? Long.valueOf(payload.get("racerId").toString()) : null;
        Long raceId = payload.get("raceId") != null ? Long.valueOf(payload.get("raceId").toString()) : null;
        raceRealtimeService.registerSession(sessionId, roomCode, raceId, racerId);
    }

    @EventListener
    public void onSessionDisconnect(SessionDisconnectEvent event) {
        raceRealtimeService.handleDisconnect(event.getSessionId());
    }

    @PostMapping("/api/rooms/{code}/start")
    @ResponseBody
    public ResponseEntity<Map<String, String>> startRaceRest(@PathVariable String code,
                                                             @RequestParam Long racerId) {
        raceRealtimeService.startRaceCountdown(code, racerId);
        return ResponseEntity.ok(Map.of("status", "COUNTDOWN_STARTED", "roomCode", code.toUpperCase()));
    }
}
