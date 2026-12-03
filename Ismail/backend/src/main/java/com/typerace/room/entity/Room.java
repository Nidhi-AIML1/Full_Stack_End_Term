package com.typerace.room.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "rooms")
public class Room {

    public enum RoomType {
        PUBLIC, PRIVATE
    }

    public enum RoomStatus {
        WAITING, COUNTDOWN, IN_PROGRESS, FINISHED, OFFLINE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 16)
    private String roomCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RoomType roomType;

    @Column(nullable = false)
    private int maxPlayers = 8;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RoomStatus status = RoomStatus.WAITING;

    @Column(nullable = false)
    private Long hostRacerId;

    @Column(nullable = false, updatable = false)
    private java.time.Instant createdAt = java.time.Instant.now();

    public Room() {
    }

    public Room(String roomCode, RoomType roomType, int maxPlayers, Long hostRacerId) {
        this.roomCode = roomCode;
        this.roomType = roomType;
        this.maxPlayers = maxPlayers;
        this.hostRacerId = hostRacerId;
        this.status = RoomStatus.WAITING;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getRoomCode() {
        return roomCode;
    }

    public void setRoomCode(String roomCode) {
        this.roomCode = roomCode;
    }

    public RoomType getRoomType() {
        return roomType;
    }

    public void setRoomType(RoomType roomType) {
        this.roomType = roomType;
    }

    public int getMaxPlayers() {
        return maxPlayers;
    }

    public void setMaxPlayers(int maxPlayers) {
        this.maxPlayers = maxPlayers;
    }

    public RoomStatus getStatus() {
        return status;
    }

    public void setStatus(RoomStatus status) {
        this.status = status;
    }

    public Long getHostRacerId() {
        return hostRacerId;
    }

    public void setHostRacerId(Long hostRacerId) {
        this.hostRacerId = hostRacerId;
    }

    public java.time.Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(java.time.Instant createdAt) {
        this.createdAt = createdAt;
    }
}
