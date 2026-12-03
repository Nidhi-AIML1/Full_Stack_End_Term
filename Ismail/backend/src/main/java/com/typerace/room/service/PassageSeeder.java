package com.typerace.room.service;

import com.typerace.room.entity.Passage;
import com.typerace.room.repository.PassageRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class PassageSeeder implements CommandLineRunner {

    private final PassageRepository passageRepository;

    public PassageSeeder(PassageRepository passageRepository) {
        this.passageRepository = passageRepository;
    }

    @Override
    public void run(String... args) {
        if (passageRepository.count() > 0) {
            return;
        }

        List<Passage> passages = List.of(
                new Passage(
                        "The quick brown fox jumps over the lazy dog while the morning sun rises over the quiet hills.",
                        "EASY", "General"),
                new Passage(
                        "Practice makes progress when you focus on steady rhythm and clean accuracy before chasing raw speed.",
                        "EASY", "General"),
                new Passage(
                        "Java applications built with Spring Boot connect web endpoints, databases, and real-time messaging cleanly.",
                        "MEDIUM", "Programming"),
                new Passage(
                        "Distributed systems rely on synchronized clocks, idempotent messages, and clear server authority to stay consistent.",
                        "MEDIUM", "Technology"),
                new Passage(
                        "Every keystroke in a multiplayer typing arena is validated on the server to ensure fair competition for all players.",
                        "MEDIUM", "Gaming"),
                new Passage(
                        "Clean code reads like well-written prose where every function has a single clear responsibility and minimal nesting.",
                        "MEDIUM", "Programming"),
                new Passage(
                        "Quantum computers manipulate qubits through entanglement and superposition, solving specific optimization problems exponentially faster.",
                        "HARD", "Science"),
                new Passage(
                        "Asynchronous WebSocket frames over STOMP allow low-latency bidirectional broadcasts without repeated HTTP polling overhead.",
                        "HARD", "Programming"),
                new Passage(
                        "Precision under pressure separates seasoned competitors from novices; stay calm, breathe evenly, and trust muscle memory.",
                        "HARD", "Literature")
        );

        passageRepository.saveAll(passages);
    }
}
