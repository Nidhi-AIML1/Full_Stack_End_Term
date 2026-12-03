package com.typerace.room.dto;

public class PlayerSummary {

    private Long racerId;
    private String username;
    private boolean host;
    private boolean connected;

    public PlayerSummary() {
    }

    public PlayerSummary(Long racerId, String username, boolean host, boolean connected) {
        this.racerId = racerId;
        this.username = username;
        this.host = host;
        this.connected = connected;
    }

    public Long getRacerId() {
        return racerId;
    }

    public void setRacerId(Long racerId) {
        this.racerId = racerId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public boolean isHost() {
        return host;
    }

    public void setHost(boolean host) {
        this.host = host;
    }

    public boolean isConnected() {
        return connected;
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
    }
}
