package com.typerace.room.dto;

import com.typerace.room.entity.Room;
import java.util.List;

public class RoomResponse {

    private String roomCode;
    private Room.RoomType roomType;
    private int maxPlayers;
    private Room.RoomStatus status;
    private Long hostRacerId;
    private Long currentRaceId;
    private Long racerId;
    private String difficulty;
    private List<PlayerSummary> players;

    public String getRoomCode() {
        return roomCode;
    }

    public void setRoomCode(String roomCode) {
        this.roomCode = roomCode;
    }

    public Room.RoomType getRoomType() {
        return roomType;
    }

    public void setRoomType(Room.RoomType roomType) {
        this.roomType = roomType;
    }

    public int getMaxPlayers() {
        return maxPlayers;
    }

    public void setMaxPlayers(int maxPlayers) {
        this.maxPlayers = maxPlayers;
    }

    public Room.RoomStatus getStatus() {
        return status;
    }

    public void setStatus(Room.RoomStatus status) {
        this.status = status;
    }

    public Long getHostRacerId() {
        return hostRacerId;
    }

    public void setHostRacerId(Long hostRacerId) {
        this.hostRacerId = hostRacerId;
    }

    public Long getCurrentRaceId() {
        return currentRaceId;
    }

    public void setCurrentRaceId(Long currentRaceId) {
        this.currentRaceId = currentRaceId;
    }

    public Long getRacerId() {
        return racerId;
    }

    public void setRacerId(Long racerId) {
        this.racerId = racerId;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(String difficulty) {
        this.difficulty = difficulty;
    }

    public List<PlayerSummary> getPlayers() {
        return players;
    }

    public void setPlayers(List<PlayerSummary> players) {
        this.players = players;
    }
}
