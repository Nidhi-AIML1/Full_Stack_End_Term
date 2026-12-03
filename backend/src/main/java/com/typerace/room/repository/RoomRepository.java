package com.typerace.room.repository;

import com.typerace.room.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RoomRepository extends JpaRepository<Room, Long> {
    Optional<Room> findByRoomCodeIgnoreCase(String roomCode);
    List<Room> findByRoomTypeAndStatus(Room.RoomType roomType, Room.RoomStatus status);
    List<Room> findByStatusAndCreatedAtBefore(Room.RoomStatus status, Instant cutoff);
}
