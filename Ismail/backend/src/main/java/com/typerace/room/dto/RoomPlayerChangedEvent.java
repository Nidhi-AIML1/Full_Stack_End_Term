package com.typerace.room.dto;

import java.util.List;

public class RoomPlayerChangedEvent {

    private final String eventType;
    private final String roomCode;
    private final Long raceId;
    private final PlayerSummary player;
    private final List<PlayerSummary> players;

    public RoomPlayerChangedEvent(String eventType, String roomCode, Long raceId,
                                  PlayerSummary player, List<PlayerSummary> players) {
        this.eventType = eventType;
        this.roomCode = roomCode;
        this.raceId = raceId;
        this.player = player;
        this.players = players;
    }

    public String getEventType() {
        return eventType;
    }

    public String getRoomCode() {
        return roomCode;
    }

    public Long getRaceId() {
        return raceId;
    }

    public PlayerSummary getPlayer() {
        return player;
    }

    public List<PlayerSummary> getPlayers() {
        return players;
    }
}
