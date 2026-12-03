package com.typerace.room.service;

import com.typerace.room.dto.*;
import com.typerace.room.entity.*;
import com.typerace.room.repository.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class RoomService {

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final SecureRandom random = new SecureRandom();

    private final RoomRepository roomRepository;
    private final RacerRepository racerRepository;
    private final PassageRepository passageRepository;
    private final RaceRepository raceRepository;
    private final ApplicationEventPublisher eventPublisher;

    private final Map<String, List<PlayerSummary>> roomPlayers = new ConcurrentHashMap<>();

    public RoomService(RoomRepository roomRepository,
                       RacerRepository racerRepository,
                       PassageRepository passageRepository,
                       RaceRepository raceRepository,
                       ApplicationEventPublisher eventPublisher) {
        this.roomRepository = roomRepository;
        this.racerRepository = racerRepository;
        this.passageRepository = passageRepository;
        this.raceRepository = raceRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public RoomResponse createRoom(CreateRoomRequest request) {
        String email = request.getEmail() != null ? request.getEmail().trim() : "";
        if (email.isBlank() || !email.contains("@")) {
            throw new IllegalStateException("Only players logged in with a valid email can create rooms");
        }
        Racer host = findOrCreateRacer(request.getUsername().trim(), email);
        String roomCode = generateUniqueRoomCode();

        int maxPlayers = Math.max(2, Math.min(8, request.getMaxPlayers()));
        Room.RoomType roomType = request.getRoomType() != null ? request.getRoomType() : Room.RoomType.PRIVATE;

        Room room = new Room(roomCode, roomType, maxPlayers, host.getId());
        room = roomRepository.save(room);

        Passage passage = pickRandomPassage(request.getDifficulty());
        Race race = raceRepository.save(new Race(room.getId(), passage.getId()));

        List<PlayerSummary> players = Collections.synchronizedList(new ArrayList<>());
        players.add(new PlayerSummary(host.getId(), host.getUsername(), true, true));
        roomPlayers.put(roomCode, players);

        return buildRoomResponse(room, race, host.getId(), passage.getDifficulty(), players);
    }

    @Transactional
    public RoomResponse joinRoom(String code, JoinRoomRequest request) {
        String normalizedCode = code.trim().toUpperCase();
        Room room = roomRepository.findByRoomCodeIgnoreCase(normalizedCode)
                .orElseThrow(() -> new NoSuchElementException("Room not found: " + normalizedCode));

        Racer racer = findOrCreateRacer(request.getUsername().trim(), request.getEmail());
        List<PlayerSummary> players = roomPlayers.computeIfAbsent(
                normalizedCode, k -> Collections.synchronizedList(new ArrayList<>()));

        Race currentRace = raceRepository.findTopByRoomIdOrderByIdDesc(room.getId())
                .orElseThrow(() -> new NoSuchElementException("No active race for room: " + normalizedCode));

        PlayerSummary joinedOrReconnected = null;
        synchronized (players) {
            Optional<PlayerSummary> existing = players.stream()
                    .filter(p -> p.getRacerId().equals(racer.getId()))
                    .findFirst();

            if (existing.isPresent()) {
                if (room.getStatus() == Room.RoomStatus.OFFLINE) {
                    throw new IllegalStateException("Room is offline (expired after 5 minutes)");
                }
                existing.get().setConnected(true);
                joinedOrReconnected = existing.get();
            } else {
                if (room.getStatus() == Room.RoomStatus.OFFLINE) {
                    throw new IllegalStateException("Room is offline (expired after 5 minutes)");
                }
                if (room.getStatus() != Room.RoomStatus.WAITING) {
                    throw new IllegalStateException("Cannot join room: race has already started");
                }
                if (players.size() >= room.getMaxPlayers()) {
                    throw new IllegalStateException("Cannot join room: room is full");
                }
                boolean isHost = racer.getId().equals(room.getHostRacerId());
                PlayerSummary newPlayer = new PlayerSummary(racer.getId(), racer.getUsername(), isHost, true);
                players.add(newPlayer);
                joinedOrReconnected = newPlayer;
            }
        }

        Passage passage = passageRepository.findById(currentRace.getPassageId()).orElse(null);
        String difficulty = passage != null ? passage.getDifficulty() : "MEDIUM";

        List<PlayerSummary> snapshot = getPlayersSnapshot(normalizedCode);
        eventPublisher.publishEvent(new RoomPlayerChangedEvent(
                "PLAYER_JOINED", normalizedCode, currentRace.getId(), joinedOrReconnected, snapshot));

        return buildRoomResponse(room, currentRace, racer.getId(), difficulty, snapshot);
    }

    @Transactional
    public RoomResponse joinMatchmaking(JoinRoomRequest request) {
        List<Room> openPublicRooms = roomRepository.findByRoomTypeAndStatus(
                Room.RoomType.PUBLIC, Room.RoomStatus.WAITING);

        for (Room room : openPublicRooms) {
            List<PlayerSummary> players = roomPlayers.getOrDefault(room.getRoomCode(), List.of());
            if (players.size() < room.getMaxPlayers()) {
                return joinRoom(room.getRoomCode(), request);
            }
        }

        if (request.getEmail() == null || !request.getEmail().contains("@")) {
            throw new IllegalStateException("No open public rooms available. Sign in with email to create a room, or join with an invite code.");
        }

        CreateRoomRequest createRequest = new CreateRoomRequest();
        createRequest.setUsername(request.getUsername());
        createRequest.setEmail(request.getEmail());
        createRequest.setRoomType(Room.RoomType.PUBLIC);
        createRequest.setMaxPlayers(8);
        createRequest.setDifficulty("MEDIUM");
        return createRoom(createRequest);
    }

    @Scheduled(fixedRate = 30000)
    @Transactional
    public void expireIdleRooms() {
        Instant cutoff = Instant.now().minus(5, ChronoUnit.MINUTES);
        List<Room> idleRooms = roomRepository.findByStatusAndCreatedAtBefore(Room.RoomStatus.WAITING, cutoff);
        for (Room room : idleRooms) {
            room.setStatus(Room.RoomStatus.OFFLINE);
            roomRepository.save(room);
            Long raceId = raceRepository.findTopByRoomIdOrderByIdDesc(room.getId()).map(Race::getId).orElse(null);
            List<PlayerSummary> snapshot = getPlayersSnapshot(room.getRoomCode());
            eventPublisher.publishEvent(new RoomPlayerChangedEvent(
                    "ROOM_OFFLINE", room.getRoomCode(), raceId, null, snapshot));
        }
    }

    @Transactional(readOnly = true)
    public RoomResponse getRoomDetails(String code) {
        String normalizedCode = code.trim().toUpperCase();
        Room room = roomRepository.findByRoomCodeIgnoreCase(normalizedCode)
                .orElseThrow(() -> new NoSuchElementException("Room not found: " + normalizedCode));

        Race currentRace = raceRepository.findTopByRoomIdOrderByIdDesc(room.getId())
                .orElseThrow(() -> new NoSuchElementException("No race found for room: " + normalizedCode));

        Passage passage = passageRepository.findById(currentRace.getPassageId()).orElse(null);
        String difficulty = passage != null ? passage.getDifficulty() : "MEDIUM";

        return buildRoomResponse(room, currentRace, null, difficulty, getPlayersSnapshot(normalizedCode));
    }

    @Transactional
    public RoomResponse startNewRaceInRoom(String code, Long requesterRacerId, String difficulty) {
        String normalizedCode = code.trim().toUpperCase();
        Room room = roomRepository.findByRoomCodeIgnoreCase(normalizedCode)
                .orElseThrow(() -> new NoSuchElementException("Room not found: " + normalizedCode));

        if (!room.getHostRacerId().equals(requesterRacerId)) {
            throw new IllegalStateException("Only the room host can reset the room");
        }

        room.setStatus(Room.RoomStatus.WAITING);
        roomRepository.save(room);

        Passage passage = pickRandomPassage(difficulty);
        Race newRace = raceRepository.save(new Race(room.getId(), passage.getId()));

        List<PlayerSummary> snapshot = getPlayersSnapshot(normalizedCode);
        eventPublisher.publishEvent(new RoomPlayerChangedEvent(
                "ROOM_RESET", normalizedCode, newRace.getId(), null, snapshot));

        return buildRoomResponse(room, newRace, requesterRacerId, passage.getDifficulty(), snapshot);
    }

    public List<PlayerSummary> getPlayersSnapshot(String roomCode) {
        List<PlayerSummary> players = roomPlayers.get(roomCode.toUpperCase());
        if (players == null) {
            return List.of();
        }
        synchronized (players) {
            return new ArrayList<>(players);
        }
    }

    public void updatePlayerConnection(String roomCode, Long racerId, boolean connected) {
        List<PlayerSummary> players = roomPlayers.get(roomCode.toUpperCase());
        if (players == null) {
            return;
        }
        synchronized (players) {
            for (PlayerSummary p : players) {
                if (p.getRacerId().equals(racerId)) {
                    p.setConnected(connected);
                    break;
                }
            }
        }
    }

    public Racer findOrCreateRacer(String username) {
        return findOrCreateRacer(username, null);
    }

    public Racer findOrCreateRacer(String username, String email) {
        return racerRepository.findByUsernameIgnoreCase(username)
                .map(existing -> {
                    if (email != null && !email.isBlank() && (existing.getEmail() == null || existing.getEmail().isBlank())) {
                        existing.setEmail(email.trim());
                        return racerRepository.save(existing);
                    }
                    return existing;
                })
                .orElseGet(() -> {
                    Racer r = new Racer(username);
                    if (email != null && !email.isBlank()) {
                        r.setEmail(email.trim());
                    }
                    return racerRepository.save(r);
                });
    }

    private Passage pickRandomPassage(String difficulty) {
        List<Passage> candidates = (difficulty != null && !difficulty.isBlank())
                ? passageRepository.findByDifficultyIgnoreCase(difficulty.trim())
                : List.of();
        if (candidates.isEmpty()) {
            candidates = passageRepository.findAll();
        }
        if (candidates.isEmpty()) {
            throw new IllegalStateException("No passages available in database");
        }
        return candidates.get(random.nextInt(candidates.size()));
    }

    private String generateUniqueRoomCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder("TR");
            for (int i = 0; i < 4; i++) {
                sb.append(CODE_CHARS.charAt(random.nextInt(CODE_CHARS.length())));
            }
            String code = sb.toString();
            if (roomRepository.findByRoomCodeIgnoreCase(code).isEmpty()) {
                return code;
            }
        }
        return "TR" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }

    private RoomResponse buildRoomResponse(Room room, Race race, Long racerId,
                                           String difficulty, List<PlayerSummary> players) {
        RoomResponse response = new RoomResponse();
        response.setRoomCode(room.getRoomCode());
        response.setRoomType(room.getRoomType());
        response.setMaxPlayers(room.getMaxPlayers());
        response.setStatus(room.getStatus());
        response.setHostRacerId(room.getHostRacerId());
        response.setCurrentRaceId(race.getId());
        response.setRacerId(racerId);
        response.setDifficulty(difficulty);
        response.setPlayers(players);
        return response;
    }
}
