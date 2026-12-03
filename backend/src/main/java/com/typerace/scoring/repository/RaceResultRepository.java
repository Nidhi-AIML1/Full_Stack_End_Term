package com.typerace.scoring.repository;

import com.typerace.room.entity.RaceResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RaceResultRepository extends JpaRepository<RaceResult, Long> {

    Optional<RaceResult> findByRaceIdAndRacerId(Long raceId, Long racerId);

    List<RaceResult> findByRaceIdOrderByWpmDescAccuracyDesc(Long raceId);

    List<RaceResult> findByRacerIdOrderByCreatedAtDesc(Long racerId);

    List<RaceResult> findByCompletionStatusAndCreatedAtAfterOrderByWpmDescAccuracyDesc(
            RaceResult.CompletionStatus status, Instant after);

    List<RaceResult> findBySuspiciousTrueOrderByCreatedAtDesc();
}
