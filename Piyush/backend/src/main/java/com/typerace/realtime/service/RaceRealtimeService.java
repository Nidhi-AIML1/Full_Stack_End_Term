package com.typerace.realtime.service;

import com.typerace.room.dto.PlayerSummary;
import com.typerace.room.dto.RoomPlayerChangedEvent;
import com.typerace.room.entity.Passage;
import com.typerace.room.entity.Race;
import com.typerace.room.entity.Room;
import com.typerace.room.repository.PassageRepository;
import com.typerace.room.repository.RaceRepository;
import com.typerace.room.repository.RoomRepository;
import com.typerace.room.service.RoomService;
import com.typerace.scoring.dto.BatchProcessResult;
import com.typerace.scoring.dto.InputBatchRequest;
import com.typerace.scoring.dto.PlayerProgressDto;
import com.typerace.scoring.service.ScoringService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

@Service
public class RaceRealtimeService {

    private final SimpMessagingTemplate messagingTemplate;
    private final TaskScheduler taskScheduler;
    private final RoomRepository roomRepository;
    private final RaceRepository raceRepository;
    private final PassageRepository passageRepository;
    private final RoomService roomService;
    private final ScoringService scoringService;

    @Value("${typerace.race.countdown-seconds:3}")
    private int countdownSeconds;

    @Value("${typerace.race.duration-seconds:120}")
    private int raceDurationSeconds;

    private final Map<String, SessionInfo> activeSessions = new ConcurrentHashMap<>();
    private final Map<Long, ScheduledFuture<?>> raceTimeouts = new ConcurrentHashMap<>();

    public RaceRealtimeService(SimpMessagingTemplate messagingTemplate,
                               @Qualifier("raceTaskScheduler") TaskScheduler taskScheduler,
                               RoomRepository roomRepository,
                               RaceRepository raceRepository,
                               PassageRepository passageRepository,
                               RoomService roomService,
                               ScoringService scoringService) {
        this.messagingTemplate = messagingTemplate;
        this.taskScheduler = taskScheduler;
        this.roomRepository = roomRepository;
        this.raceRepository = raceRepository;
        this.passageRepository = passageRepository;
        this.roomService = roomService;
        this.scoringService = scoringService;
    }

    @EventListener
    public void onRoomPlayerChanged(RoomPlayerChangedEvent event) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("eventType", event.getEventType());
        payload.put("roomCode", event.getRoomCode());
        payload.put("raceId", event.getRaceId());
        payload.put("player", event.getPlayer());
        payload.put("players", event.getPlayers());
        messagingTemplate.convertAndSend("/topic/rooms/" + event.getRoomCode(), payload);
    }

    public void registerSession(String sessionId, String roomCode, Long raceId, Long racerId) {
        if (sessionId == null || roomCode == null || racerId == null) {
            return;
        }
        String normalizedCode = roomCode.trim().toUpperCase();
        activeSessions.put(sessionId, new SessionInfo(normalizedCode, raceId, racerId));
        roomService.updatePlayerConnection(normalizedCode, racerId, true);
    }

    public void handleDisconnect(String sessionId) {
        if (sessionId == null) {
            return;
        }
        SessionInfo info = activeSessions.remove(sessionId);
        if (info == null) {
            return;
        }

        roomService.updatePlayerConnection(info.roomCode, info.racerId, false);
        if (info.raceId != null) {
            scoringService.markPlayerDisconnected(info.raceId, info.racerId);
        }

        List<PlayerSummary> players = roomService.getPlayersSnapshot(info.roomCode);
        Map<String, Object> roomPayload = Map.of(
                "eventType", "PLAYER_DISCONNECTED",
                "roomCode", info.roomCode,
                "racerId", info.racerId,
                "players", players
        );
        messagingTemplate.convertAndSend("/topic/rooms/" + info.roomCode, roomPayload);

        if (info.raceId != null) {
            raceRepository.findById(info.raceId).ifPresent(race -> {
                Passage passage = passageRepository.findById(race.getPassageId()).orElse(null);
                int len = passage != null ? passage.getPassageText().length() : 0;
                List<PlayerProgressDto> standings = scoringService.getLiveStandings(info.raceId, info.roomCode, len);
                messagingTemplate.convertAndSend("/topic/races/" + info.raceId, Map.of(
                        "eventType", "PLAYER_DISCONNECTED",
                        "raceId", info.raceId,
                        "racerId", info.racerId,
                        "standings", standings
                ));
            });
        }
    }

    @Transactional
    public void startRaceCountdown(String roomCode, Long requesterRacerId) {
        String normalizedCode = roomCode.trim().toUpperCase();
        Room room = roomRepository.findByRoomCodeIgnoreCase(normalizedCode)
                .orElseThrow(() -> new NoSuchElementException("Room not found: " + normalizedCode));

        if (!room.getHostRacerId().equals(requesterRacerId)) {
            throw new IllegalStateException("Only the room host can start the race");
        }
        if (room.getStatus() != Room.RoomStatus.WAITING) {
            throw new IllegalStateException("Race is already in progress or finished");
        }

        List<PlayerSummary> players = roomService.getPlayersSnapshot(normalizedCode);
        if (players.size() < 2) {
            throw new IllegalStateException("At least 2 players are required to start a race");
        }

        Race race = raceRepository.findTopByRoomIdOrderByIdDesc(room.getId())
                .orElseThrow(() -> new NoSuchElementException("No race found for room: " + normalizedCode));

        room.setStatus(Room.RoomStatus.COUNTDOWN);
        roomRepository.save(room);

        race.setStatus(Race.RaceStatus.COUNTDOWN);
        raceRepository.save(race);

        scoringService.initializeRaceSession(race.getId(), players);

        Long raceId = race.getId();
        Long passageId = race.getPassageId();

        for (int i = 0; i < countdownSeconds; i++) {
            int remaining = countdownSeconds - i;
            taskScheduler.schedule(() -> broadcastCountdown(normalizedCode, raceId, remaining),
                    Instant.now().plusSeconds(i));
        }

        taskScheduler.schedule(() -> startRaceNow(normalizedCode, raceId, passageId),
                Instant.now().plusSeconds(countdownSeconds));
    }

    private void broadcastCountdown(String roomCode, Long raceId, int secondsRemaining) {
        Map<String, Object> payload = Map.of(
                "eventType", "COUNTDOWN",
                "roomCode", roomCode,
                "raceId", raceId,
                "countdown", secondsRemaining
        );
        messagingTemplate.convertAndSend("/topic/rooms/" + roomCode, payload);
        messagingTemplate.convertAndSend("/topic/races/" + raceId, payload);
    }

    protected void startRaceNow(String roomCode, Long raceId, Long passageId) {
        Room room = roomRepository.findByRoomCodeIgnoreCase(roomCode).orElse(null);
        Race race = raceRepository.findById(raceId).orElse(null);
        Passage passage = passageRepository.findById(passageId).orElse(null);
        if (room == null || race == null || passage == null) {
            return;
        }

        Instant startTime = Instant.now();
        room.setStatus(Room.RoomStatus.IN_PROGRESS);
        roomRepository.save(room);

        race.setStatus(Race.RaceStatus.IN_PROGRESS);
        race.setStartTime(startTime);
        raceRepository.save(race);

        List<PlayerProgressDto> standings = scoringService.getLiveStandings(
                raceId, roomCode, passage.getPassageText().length());

        Map<String, Object> payload = new HashMap<>();
        payload.put("eventType", "RACE_STARTED");
        payload.put("roomCode", roomCode);
        payload.put("raceId", raceId);
        payload.put("passageText", passage.getPassageText());
        payload.put("difficulty", passage.getDifficulty());
        payload.put("category", passage.getCategory());
        payload.put("startTime", startTime.toString());
        payload.put("durationSeconds", raceDurationSeconds);
        payload.put("standings", standings);

        messagingTemplate.convertAndSend("/topic/rooms/" + roomCode, payload);
        messagingTemplate.convertAndSend("/topic/races/" + raceId, payload);

        ScheduledFuture<?> timeout = taskScheduler.schedule(
                () -> finishRace(raceId),
                startTime.plusSeconds(raceDurationSeconds));
        raceTimeouts.put(raceId, timeout);
    }

    public void handleTypingInput(Long raceId, InputBatchRequest request) {
        Race race = raceRepository.findById(raceId).orElse(null);
        if (race == null) {
            return;
        }
        Room room = roomRepository.findById(race.getRoomId()).orElse(null);
        Passage passage = passageRepository.findById(race.getPassageId()).orElse(null);
        if (room == null || passage == null) {
            return;
        }

        BatchProcessResult result = scoringService.processInputBatch(raceId, request);

        if (result.isSuspicious()) {
            Map<String, Object> suspiciousPayload = new HashMap<>();
            suspiciousPayload.put("eventType", "SUSPICIOUS_INPUT");
            suspiciousPayload.put("raceId", raceId);
            suspiciousPayload.put("racerId", result.getRacerId());
            suspiciousPayload.put("username", result.getUsername());
            suspiciousPayload.put("reason", result.getReason());
            suspiciousPayload.put("accepted", result.isAccepted());
            messagingTemplate.convertAndSend("/topic/races/" + raceId, suspiciousPayload);
        }

        List<PlayerProgressDto> standings = scoringService.getLiveStandings(
                raceId, room.getRoomCode(), passage.getPassageText().length());

        messagingTemplate.convertAndSend("/topic/races/" + raceId, Map.of(
                "eventType", "PROGRESS_UPDATED",
                "raceId", raceId,
                "standings", standings
        ));

        if (result.isPlayerFinished() && scoringService.areAllConnectedPlayersFinished(raceId, room.getRoomCode())) {
            finishRace(raceId);
        }
    }

    public void finishRace(Long raceId) {
        Race race = raceRepository.findById(raceId).orElse(null);
        if (race == null || race.getStatus() == Race.RaceStatus.FINISHED) {
            return;
        }
        Room room = roomRepository.findById(race.getRoomId()).orElse(null);
        Passage passage = passageRepository.findById(race.getPassageId()).orElse(null);
        if (room == null) {
            return;
        }

        ScheduledFuture<?> timeout = raceTimeouts.remove(raceId);
        if (timeout != null) {
            timeout.cancel(false);
        }

        race.setStatus(Race.RaceStatus.FINISHED);
        race.setEndTime(Instant.now());
        raceRepository.save(race);

        room.setStatus(Room.RoomStatus.FINISHED);
        roomRepository.save(room);

        scoringService.finalizeUnfinishedPlayers(raceId);

        int len = passage != null ? passage.getPassageText().length() : 0;
        List<PlayerProgressDto> standings = scoringService.getLiveStandings(raceId, room.getRoomCode(), len);

        Map<String, Object> payload = Map.of(
                "eventType", "RACE_FINISHED",
                "roomCode", room.getRoomCode(),
                "raceId", raceId,
                "standings", standings
        );
        messagingTemplate.convertAndSend("/topic/races/" + raceId, payload);
        messagingTemplate.convertAndSend("/topic/rooms/" + room.getRoomCode(), payload);
    }

    private record SessionInfo(String roomCode, Long raceId, Long racerId) {
    }
}
