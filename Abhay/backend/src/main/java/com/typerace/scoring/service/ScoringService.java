package com.typerace.scoring.service;

import com.typerace.room.dto.PlayerSummary;
import com.typerace.room.entity.*;
import com.typerace.room.repository.*;
import com.typerace.room.service.RoomService;
import com.typerace.scoring.dto.BatchProcessResult;
import com.typerace.scoring.dto.InputBatchRequest;
import com.typerace.scoring.dto.PlayerProgressDto;
import com.typerace.scoring.dto.SoloResultRequest;
import com.typerace.scoring.repository.RaceResultRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ScoringService {

    private final RaceRepository raceRepository;
    private final RoomRepository roomRepository;
    private final PassageRepository passageRepository;
    private final RacerRepository racerRepository;
    private final RaceResultRepository raceResultRepository;
    private final RoomService roomService;

    @Value("${typerace.scoring.max-batch-chars:20}")
    private int maxBatchChars;

    @Value("${typerace.scoring.max-cps-threshold:25.0}")
    private double maxCpsThreshold;

    private final Map<Long, Map<Long, PlayerTypingState>> raceStates = new ConcurrentHashMap<>();

    public ScoringService(RaceRepository raceRepository,
                          RoomRepository roomRepository,
                          PassageRepository passageRepository,
                          RacerRepository racerRepository,
                          RaceResultRepository raceResultRepository,
                          RoomService roomService) {
        this.raceRepository = raceRepository;
        this.roomRepository = roomRepository;
        this.passageRepository = passageRepository;
        this.racerRepository = racerRepository;
        this.raceResultRepository = raceResultRepository;
        this.roomService = roomService;
    }

    @Transactional
    public RaceResult saveSoloResult(SoloResultRequest request) {
        String username = (request.getUsername() != null && !request.getUsername().isBlank())
                ? request.getUsername().trim()
                : "Guest";
        Racer racer = roomService.findOrCreateRacer(username, request.getEmail());

        Race soloRace = new Race(0L, 1L);
        soloRace.setStartTime(Instant.now());
        soloRace.setEndTime(Instant.now());
        soloRace.setStatus(Race.RaceStatus.FINISHED);
        soloRace = raceRepository.save(soloRace);

        RaceResult result = new RaceResult();
        result.setRaceId(soloRace.getId());
        result.setRacerId(racer.getId());
        result.setWpm(round2(Math.max(0.0, request.getWpm())));
        result.setAccuracy(round2(Math.min(100.0, Math.max(0.0, request.getAccuracy()))));
        result.setCorrectCharacters(Math.max(0, request.getCorrectCharacters()));
        result.setTotalCharacters(Math.max(0, request.getTotalCharacters()));
        result.setCompletionStatus(RaceResult.CompletionStatus.FINISHED);
        result.setSuspicious(false);
        return raceResultRepository.save(result);
    }

    public void initializeRaceSession(Long raceId, List<PlayerSummary> players) {
        Map<Long, PlayerTypingState> states = new ConcurrentHashMap<>();
        for (PlayerSummary player : players) {
            states.put(player.getRacerId(), new PlayerTypingState(player.getRacerId(), player.getUsername()));
        }
        raceStates.put(raceId, states);
    }

    @Transactional
    public BatchProcessResult processInputBatch(Long raceId, InputBatchRequest request) {
        BatchProcessResult result = new BatchProcessResult();
        result.setRacerId(request.getRacerId());

        if (request.getRacerId() == null) {
            result.setAccepted(false);
            result.setReason("Missing racerId");
            return result;
        }

        Race race = raceRepository.findById(raceId).orElse(null);
        if (race == null) {
            result.setAccepted(false);
            result.setReason("Race not found");
            return result;
        }

        Passage passage = passageRepository.findById(race.getPassageId()).orElse(null);
        if (passage == null) {
            result.setAccepted(false);
            result.setReason("Passage not found");
            return result;
        }

        Map<Long, PlayerTypingState> playersMap = raceStates.computeIfAbsent(raceId, id -> new ConcurrentHashMap<>());
        PlayerTypingState state = playersMap.computeIfAbsent(request.getRacerId(), id -> {
            String username = racerRepository.findById(id).map(Racer::getUsername).orElse("Player-" + id);
            return new PlayerTypingState(id, username);
        });
        result.setUsername(state.username);

        String text = request.getText() != null ? request.getText() : "";
        int backspaces = Math.max(0, request.getBackspaceCount());

        synchronized (state) {
            if (race.getStatus() != Race.RaceStatus.IN_PROGRESS || race.getStartTime() == null) {
                String reason = "Input submitted before race started";
                flagSuspicious(raceId, state, reason);
                result.setAccepted(false);
                result.setSuspicious(true);
                result.setReason(reason);
                return result;
            }

            if (state.status == RaceResult.CompletionStatus.FINISHED) {
                result.setAccepted(false);
                result.setReason("Player has already finished");
                return result;
            }

            if (text.length() + backspaces > maxBatchChars) {
                String reason = "Oversized input batch: " + (text.length() + backspaces)
                        + " chars (max " + maxBatchChars + ")";
                flagSuspicious(raceId, state, reason);
                result.setAccepted(false);
                result.setSuspicious(true);
                result.setReason(reason);
                return result;
            }

            if (request.getSequenceNumber() <= state.lastSequenceNumber) {
                String reason = "Duplicate or stale sequence number: " + request.getSequenceNumber();
                flagSuspicious(raceId, state, reason);
                result.setAccepted(false);
                result.setSuspicious(true);
                result.setReason(reason);
                return result;
            }

            if (request.getSequenceNumber() > state.lastSequenceNumber + 1) {
                String reason = "Out-of-order sequence number: expected "
                        + (state.lastSequenceNumber + 1) + ", got " + request.getSequenceNumber();
                flagSuspicious(raceId, state, reason);
                result.setAccepted(false);
                result.setSuspicious(true);
                result.setReason(reason);
                return result;
            }

            Instant now = Instant.now();
            Instant referenceTime = state.lastBatchTime != null ? state.lastBatchTime : race.getStartTime();
            long deltaMs = Math.max(1, Duration.between(referenceTime, now).toMillis());
            double instantCps = (text.length() * 1000.0) / deltaMs;
            if (text.length() >= 10 && instantCps > maxCpsThreshold) {
                String reason = String.format("Abnormal typing burst: %.1f chars/sec", instantCps);
                flagSuspicious(raceId, state, reason);
                result.setSuspicious(true);
                result.setReason(reason);
            }

            // Reconstruct typed text
            int toDelete = Math.min(backspaces, state.reconstructedText.length());
            if (toDelete > 0) {
                state.reconstructedText.delete(state.reconstructedText.length() - toDelete,
                        state.reconstructedText.length());
            }

            String target = passage.getPassageText();
            int remainingCap = Math.max(0, target.length() - state.reconstructedText.length());
            String appended = text.length() > remainingCap ? text.substring(0, remainingCap) : text;
            state.reconstructedText.append(appended);

            state.lastSequenceNumber = request.getSequenceNumber();
            state.lastBatchTime = now;
            int nonSpaceAdded = appended.replace(" ", "").length();
            state.totalTypedCharacters += nonSpaceAdded;
            state.correctCharacters = countCorrectWordAligned(state.reconstructedText.toString(), target);

            double elapsedMinutes = Math.max(0.5, Duration.between(race.getStartTime(), now).toMillis() / 1000.0) / 60.0;
            state.wpm = round2((state.correctCharacters / 5.0) / elapsedMinutes);
            state.accuracy = state.totalTypedCharacters > 0
                    ? round2(Math.min(100.0, (state.correctCharacters * 100.0) / state.totalTypedCharacters))
                    : 100.0;

            String typedTrimmed = state.reconstructedText.toString().trim();
            String[] targetWords = target.split(" ");
            String[] typedWords = typedTrimmed.isEmpty() ? new String[0] : typedTrimmed.split(" ");
            boolean completedByFullStop = typedWords.length >= targetWords.length && typedTrimmed.endsWith(".");

            if (completedByFullStop || state.reconstructedText.toString().equals(target)) {
                state.status = RaceResult.CompletionStatus.FINISHED;
                state.finishedAt = now;
                result.setPlayerFinished(true);
                saveOrUpdateResult(raceId, state);
            } else if (state.suspicious) {
                saveOrUpdateResult(raceId, state);
            }

            result.setAccepted(true);
            return result;
        }
    }

    @Transactional
    public void finalizeUnfinishedPlayers(Long raceId) {
        Map<Long, PlayerTypingState> states = raceStates.get(raceId);
        if (states == null) {
            return;
        }
        for (PlayerTypingState state : states.values()) {
            synchronized (state) {
                if (state.status != RaceResult.CompletionStatus.FINISHED) {
                    state.status = RaceResult.CompletionStatus.DNF;
                }
                saveOrUpdateResult(raceId, state);
            }
        }
    }

    @Transactional
    public void markPlayerDisconnected(Long raceId, Long racerId) {
        Map<Long, PlayerTypingState> states = raceStates.get(raceId);
        if (states == null) {
            return;
        }
        PlayerTypingState state = states.get(racerId);
        if (state != null) {
            synchronized (state) {
                if (state.status == RaceResult.CompletionStatus.IN_PROGRESS) {
                    saveOrUpdateResult(raceId, state);
                }
            }
        }
    }

    public boolean areAllConnectedPlayersFinished(Long raceId, String roomCode) {
        Map<Long, PlayerTypingState> states = raceStates.get(raceId);
        if (states == null || states.isEmpty()) {
            return false;
        }
        List<PlayerSummary> players = roomService.getPlayersSnapshot(roomCode);
        boolean anyConnected = false;
        for (PlayerSummary player : players) {
            if (player.isConnected()) {
                anyConnected = true;
                PlayerTypingState state = states.get(player.getRacerId());
                if (state == null || state.status != RaceResult.CompletionStatus.FINISHED) {
                    return false;
                }
            }
        }
        return anyConnected;
    }

    public List<PlayerProgressDto> getLiveStandings(Long raceId, String roomCode, int passageLength) {
        Map<Long, PlayerTypingState> states = raceStates.getOrDefault(raceId, Map.of());
        List<PlayerSummary> roomPlayers = roomService.getPlayersSnapshot(roomCode);

        List<PlayerProgressDto> list = new ArrayList<>();
        for (PlayerSummary p : roomPlayers) {
            PlayerTypingState state = states.get(p.getRacerId());
            PlayerProgressDto dto = new PlayerProgressDto();
            dto.setRacerId(p.getRacerId());
            dto.setUsername(p.getUsername());
            dto.setConnected(p.isConnected());

            if (state != null) {
                synchronized (state) {
                    double pct = passageLength > 0
                            ? round2(Math.min(100.0, (state.correctCharacters * 100.0) / passageLength))
                            : 0.0;
                    dto.setProgressPercent(pct);
                    dto.setWpm(state.wpm);
                    dto.setAccuracy(state.accuracy);
                    dto.setCorrectCharacters(state.correctCharacters);
                    dto.setTotalCharacters(state.totalTypedCharacters);
                    dto.setCompletionStatus(state.status);
                    dto.setSuspicious(state.suspicious);
                    dto.setSuspiciousReason(state.suspiciousReasons.isEmpty()
                            ? null : String.join("; ", state.suspiciousReasons));
                }
            } else {
                dto.setProgressPercent(0.0);
                dto.setWpm(0.0);
                dto.setAccuracy(100.0);
                dto.setCompletionStatus(RaceResult.CompletionStatus.IN_PROGRESS);
            }
            list.add(dto);
        }

        list.sort(Comparator
                .comparing((PlayerProgressDto d) -> d.getCompletionStatus() == RaceResult.CompletionStatus.FINISHED ? 0 : 1)
                .thenComparing(Comparator.comparingDouble(PlayerProgressDto::getProgressPercent).reversed())
                .thenComparing(Comparator.comparingDouble(PlayerProgressDto::getWpm).reversed()));

        for (int i = 0; i < list.size(); i++) {
            list.get(i).setRank(i + 1);
        }
        return list;
    }

    private void flagSuspicious(Long raceId, PlayerTypingState state, String reason) {
        state.suspicious = true;
        if (!state.suspiciousReasons.contains(reason)) {
            state.suspiciousReasons.add(reason);
        }
        saveOrUpdateResult(raceId, state);
    }

    private void saveOrUpdateResult(Long raceId, PlayerTypingState state) {
        RaceResult entity = raceResultRepository.findByRaceIdAndRacerId(raceId, state.racerId)
                .orElseGet(() -> {
                    RaceResult r = new RaceResult();
                    r.setRaceId(raceId);
                    r.setRacerId(state.racerId);
                    return r;
                });
        entity.setWpm(state.wpm);
        entity.setAccuracy(state.accuracy);
        entity.setCorrectCharacters(state.correctCharacters);
        entity.setTotalCharacters(state.totalTypedCharacters);
        entity.setCompletionStatus(state.status);
        entity.setSuspicious(state.suspicious);
        entity.setSuspiciousReason(state.suspiciousReasons.isEmpty()
                ? null : String.join("; ", state.suspiciousReasons));
        raceResultRepository.save(entity);
    }

    private int countCorrectWordAligned(String typed, String target) {
        String[] targetWords = target.split(" ");
        String[] typedWords = typed.split(" ", -1);
        int wordsToCheck = Math.min(typedWords.length, targetWords.length);
        int correct = 0;
        for (int w = 0; w < wordsToCheck; w++) {
            int len = Math.min(typedWords[w].length(), targetWords[w].length());
            for (int i = 0; i < len; i++) {
                if (typedWords[w].charAt(i) == targetWords[w].charAt(i)) {
                    correct++;
                }
            }
        }
        return correct;
    }

    private double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static class PlayerTypingState {
        final Long racerId;
        final String username;
        final StringBuilder reconstructedText = new StringBuilder();
        int lastSequenceNumber = 0;
        int totalTypedCharacters = 0;
        int correctCharacters = 0;
        double wpm = 0.0;
        double accuracy = 100.0;
        Instant lastBatchTime;
        Instant finishedAt;
        RaceResult.CompletionStatus status = RaceResult.CompletionStatus.IN_PROGRESS;
        boolean suspicious = false;
        final List<String> suspiciousReasons = new ArrayList<>();

        PlayerTypingState(Long racerId, String username) {
            this.racerId = racerId;
            this.username = username;
        }
    }
}
