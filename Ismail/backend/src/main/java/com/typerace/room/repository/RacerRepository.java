package com.typerace.room.repository;

import com.typerace.room.entity.Racer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RacerRepository extends JpaRepository<Racer, Long> {
    Optional<Racer> findByUsernameIgnoreCase(String username);
}
