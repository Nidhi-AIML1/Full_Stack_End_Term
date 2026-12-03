package com.typerace.leaderboard.controller;

import com.typerace.leaderboard.service.LeaderboardService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class LeaderboardController {

    private final LeaderboardService leaderboardService;

    public LeaderboardController(LeaderboardService leaderboardService) {
        this.leaderboardService = leaderboardService;
    }

    @GetMapping("/leaderboards")
    public ResponseEntity<List<Map<String, Object>>> getLeaderboards(
            @RequestParam(defaultValue = "daily") String period) {
        return ResponseEntity.ok(leaderboardService.getLeaderboard(period));
    }

    @GetMapping("/leaderboards/room/{roomCode}")
    public ResponseEntity<List<Map<String, Object>>> getRoomLeaderboard(@PathVariable String roomCode) {
        return ResponseEntity.ok(leaderboardService.getRoomLeaderboard(roomCode));
    }

    @GetMapping("/leaderboards/solo")
    public ResponseEntity<List<Map<String, Object>>> getSoloLeaderboard(@RequestParam String username) {
        return ResponseEntity.ok(leaderboardService.getSoloLeaderboard(username));
    }

    @GetMapping("/profiles/{id}")
    public ResponseEntity<Map<String, Object>> getProfile(@PathVariable Long id) {
        return ResponseEntity.ok(leaderboardService.getRacerProfile(id));
    }

    @GetMapping("/profiles/by-username/{username}")
    public ResponseEntity<Map<String, Object>> getProfileByUsername(@PathVariable String username) {
        return ResponseEntity.ok(leaderboardService.getRacerProfileByUsername(username));
    }

    @GetMapping("/admin/flagged-results")
    public ResponseEntity<List<Map<String, Object>>> getFlaggedResults() {
        return ResponseEntity.ok(leaderboardService.getFlaggedResults());
    }
}
