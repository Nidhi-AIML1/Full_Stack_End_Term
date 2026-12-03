package com.typerace.leaderboard.service;

import com.typerace.room.entity.Race;
import com.typerace.room.entity.RaceResult;
import com.typerace.room.entity.Racer;
import com.typerace.room.entity.Room;
import com.typerace.room.repository.RaceRepository;
import com.typerace.room.repository.RacerRepository;
import com.typerace.room.repository.RoomRepository;
import com.typerace.scoring.repository.RaceResultRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class LeaderboardService {

    private final RaceResultRepository raceResultRepository;
    private final RacerRepository racerRepository;
    private final RaceRepository raceRepository;
    private final RoomRepository roomRepository;

    public LeaderboardService(RaceResultRepository raceResultRepository,
                              RacerRepository racerRepository,
                              RaceRepository raceRepository,
                              RoomRepository roomRepository) {
        this.raceResultRepository = raceResultRepository;
        this.racerRepository = racerRepository;
        this.raceRepository = raceRepository;
        this.roomRepository = roomRepository;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getLeaderboard(String period) {
        Instant cutoff = switch (period == null ? "daily" : period.toLowerCase()) {
            case "weekly" -> Instant.now().minus(7, ChronoUnit.DAYS);
            case "monthly" -> Instant.now().minus(30, ChronoUnit.DAYS);
            default -> Instant.now().minus(1, ChronoUnit.DAYS);
        };

        List<RaceResult> results = raceResultRepository
                .findByCompletionStatusAndCreatedAtAfterOrderByWpmDescAccuracyDesc(
                        RaceResult.CompletionStatus.FINISHED, cutoff);

        return formatLeaderboardRows(results, 50);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getRoomLeaderboard(String roomCode) {
        Room room = roomRepository.findByRoomCodeIgnoreCase(roomCode.trim())
                .orElseThrow(() -> new NoSuchElementException("Room not found: " + roomCode));
        List<Race> races = raceRepository.findByRoomIdOrderByIdDesc(room.getId());
        List<RaceResult> allRoomResults = new ArrayList<>();
        for (Race race : races) {
            allRoomResults.addAll(raceResultRepository.findByRaceIdOrderByWpmDescAccuracyDesc(race.getId()));
        }
        return formatLeaderboardRows(allRoomResults, 50);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getSoloLeaderboard(String username) {
        Racer racer = racerRepository.findByUsernameIgnoreCase(username.trim())
                .orElseThrow(() -> new NoSuchElementException("Racer not found: " + username));
        List<RaceResult> results = raceResultRepository.findByRacerIdOrderByCreatedAtDesc(racer.getId());
        List<RaceResult> soloOnly = new ArrayList<>();
        for (RaceResult r : results) {
            Race race = raceRepository.findById(r.getRaceId()).orElse(null);
            if (race != null && Long.valueOf(0L).equals(race.getRoomId())) {
                soloOnly.add(r);
            }
        }
        return formatLeaderboardRows(soloOnly, 30);
    }

    private List<Map<String, Object>> formatLeaderboardRows(List<RaceResult> results, int limit) {
        Map<Long, Racer> racerCache = new HashMap<>();
        Map<Long, String> roomCodeCache = new HashMap<>();
        List<Map<String, Object>> entries = new ArrayList<>();
        int rank = 1;

        for (RaceResult r : results) {
            if (r.isSuspicious()) {
                continue;
            }
            Racer racer = racerCache.computeIfAbsent(r.getRacerId(),
                    id -> racerRepository.findById(id).orElse(null));
            String username = racer != null ? racer.getUsername() : "Unknown";
            String accountType = (racer != null && !racer.isGuest()) ? "Email" : "Guest";

            String roomCode = roomCodeCache.computeIfAbsent(r.getRaceId(), raceId -> {
                Race race = raceRepository.findById(raceId).orElse(null);
                if (race == null || Long.valueOf(0L).equals(race.getRoomId())) {
                    return "SOLO";
                }
                return roomRepository.findById(race.getRoomId())
                        .map(Room::getRoomCode)
                        .orElse("ROOM-" + race.getRoomId());
            });

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("rank", rank++);
            row.put("racerId", r.getRacerId());
            row.put("username", username);
            row.put("accountType", accountType);
            row.put("roomCode", roomCode);
            row.put("raceId", r.getRaceId());
            row.put("wpm", r.getWpm());
            row.put("accuracy", r.getAccuracy());
            row.put("correctCharacters", r.getCorrectCharacters());
            row.put("totalCharacters", r.getTotalCharacters());
            row.put("completionStatus", r.getCompletionStatus().name());
            row.put("createdAt", r.getCreatedAt().toString());
            entries.add(row);
            if (entries.size() >= limit) {
                break;
            }
        }
        return entries;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getRacerProfile(Long racerId) {
        Racer racer = racerRepository.findById(racerId)
                .orElseThrow(() -> new NoSuchElementException("Racer not found: " + racerId));
        return buildProfile(racer);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getRacerProfileByUsername(String username) {
        Racer racer = racerRepository.findByUsernameIgnoreCase(username.trim())
                .orElseThrow(() -> new NoSuchElementException("Racer not found: " + username));
        return buildProfile(racer);
    }

    private Map<String, Object> buildProfile(Racer racer) {
        List<RaceResult> allResults = raceResultRepository.findByRacerIdOrderByCreatedAtDesc(racer.getId());

        int totalRaces = allResults.size();
        double avgWpm = allResults.stream().mapToDouble(RaceResult::getWpm).average().orElse(0.0);
        double avgAccuracy = allResults.stream().mapToDouble(RaceResult::getAccuracy).average().orElse(0.0);
        double bestWpm = allResults.stream().mapToDouble(RaceResult::getWpm).max().orElse(0.0);

        List<Map<String, Object>> recentResults = new ArrayList<>();
        for (int i = 0; i < Math.min(15, allResults.size()); i++) {
            RaceResult r = allResults.get(i);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("raceId", r.getRaceId());
            item.put("wpm", r.getWpm());
            item.put("accuracy", r.getAccuracy());
            item.put("completionStatus", r.getCompletionStatus().name());
            item.put("suspicious", r.isSuspicious());
            item.put("createdAt", r.getCreatedAt().toString());
            recentResults.add(item);
        }

        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("racerId", racer.getId());
        profile.put("username", racer.getUsername());
        profile.put("accountType", racer.isGuest() ? "Guest" : "Email");
        profile.put("createdAt", racer.getCreatedAt().toString());
        profile.put("totalRaces", totalRaces);
        profile.put("averageWpm", Math.round(avgWpm * 100.0) / 100.0);
        profile.put("averageAccuracy", Math.round(avgAccuracy * 100.0) / 100.0);
        profile.put("bestWpm", Math.round(bestWpm * 100.0) / 100.0);
        profile.put("recentResults", recentResults);
        return profile;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> getFlaggedResults() {
        List<RaceResult> flagged = raceResultRepository.findBySuspiciousTrueOrderByCreatedAtDesc();
        Map<Long, String> usernameCache = new HashMap<>();
        List<Map<String, Object>> list = new ArrayList<>();

        for (RaceResult r : flagged) {
            String username = usernameCache.computeIfAbsent(r.getRacerId(),
                    id -> racerRepository.findById(id).map(Racer::getUsername).orElse("Unknown"));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", r.getId());
            row.put("raceId", r.getRaceId());
            row.put("racerId", r.getRacerId());
            row.put("username", username);
            row.put("wpm", r.getWpm());
            row.put("accuracy", r.getAccuracy());
            row.put("completionStatus", r.getCompletionStatus().name());
            row.put("suspiciousReason", r.getSuspiciousReason());
            row.put("createdAt", r.getCreatedAt().toString());
            list.add(row);
        }
        return list;
    }
}
