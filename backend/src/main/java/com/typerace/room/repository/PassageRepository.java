package com.typerace.room.repository;

import com.typerace.room.entity.Passage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PassageRepository extends JpaRepository<Passage, Long> {
    List<Passage> findByDifficultyIgnoreCase(String difficulty);
}
