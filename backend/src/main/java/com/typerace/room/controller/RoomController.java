package com.typerace.room.controller;

import com.typerace.room.dto.CreateRoomRequest;
import com.typerace.room.dto.JoinRoomRequest;
import com.typerace.room.dto.RoomResponse;
import com.typerace.room.service.RoomService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class RoomController {

    private final RoomService roomService;

    public RoomController(RoomService roomService) {
        this.roomService = roomService;
    }

    @PostMapping("/rooms")
    public ResponseEntity<RoomResponse> createRoom(@Valid @RequestBody CreateRoomRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(roomService.createRoom(request));
    }

    @PostMapping("/rooms/{code}/join")
    public ResponseEntity<RoomResponse> joinRoom(@PathVariable String code,
                                                 @Valid @RequestBody JoinRoomRequest request) {
        return ResponseEntity.ok(roomService.joinRoom(code, request));
    }

    @GetMapping("/rooms/{code}")
    public ResponseEntity<RoomResponse> getRoomDetails(@PathVariable String code) {
        return ResponseEntity.ok(roomService.getRoomDetails(code));
    }

    @PostMapping("/matchmaking/join")
    public ResponseEntity<RoomResponse> joinMatchmaking(@Valid @RequestBody JoinRoomRequest request) {
        return ResponseEntity.ok(roomService.joinMatchmaking(request));
    }

    @PostMapping("/rooms/{code}/reset")
    public ResponseEntity<RoomResponse> resetRoom(@PathVariable String code,
                                                  @RequestParam Long racerId,
                                                  @RequestParam(required = false, defaultValue = "MEDIUM") String difficulty) {
        return ResponseEntity.ok(roomService.startNewRaceInRoom(code, racerId, difficulty));
    }
}
