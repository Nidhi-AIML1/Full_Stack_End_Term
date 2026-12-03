package com.typerace.room.repository;

import com.typerace.room.entity.Race;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RaceRepository extends JpaRepository<Race, Long> {
    Optional<Race> findTopByRoomIdOrderByIdDesc(Long roomId);
    List<Race> findByRoomIdOrderByIdDesc(Long roomId);
}
