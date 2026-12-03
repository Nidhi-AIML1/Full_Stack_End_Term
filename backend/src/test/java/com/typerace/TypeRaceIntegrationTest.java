package com.typerace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.typerace.room.entity.Passage;
import com.typerace.room.entity.Race;
import com.typerace.room.repository.PassageRepository;
import com.typerace.room.repository.RaceRepository;
import com.typerace.room.service.RoomService;
import com.typerace.scoring.dto.BatchProcessResult;
import com.typerace.scoring.dto.InputBatchRequest;
import com.typerace.scoring.service.ScoringService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class TypeRaceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RaceRepository raceRepository;

    @Autowired
    private PassageRepository passageRepository;

    @Autowired
    private RoomService roomService;

    @Autowired
    private ScoringService scoringService;

    @Test
    void fullRoomScoringAndLeaderboardFlow() throws Exception {
        // 0. Guest without email cannot create a room
        mockMvc.perform(post("/api/rooms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"guest_user\",\"roomType\":\"PRIVATE\",\"maxPlayers\":2,\"difficulty\":\"EASY\"}"))
                .andExpect(status().isConflict());

        // 1. Player 1 (logged in with email) creates a private room (maxPlayers = 2)
        MvcResult createRes = mockMvc.perform(post("/api/rooms")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"alice\",\"email\":\"alice@example.com\",\"roomType\":\"PRIVATE\",\"maxPlayers\":2,\"difficulty\":\"EASY\"}"))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode roomJson = objectMapper.readTree(createRes.getResponse().getContentAsString());
        String roomCode = roomJson.get("roomCode").asText();
        long raceId = roomJson.get("currentRaceId").asLong();
        long aliceId = roomJson.get("racerId").asLong();
        assertNotNull(roomCode);

        // 2. Player 2 joins
        MvcResult joinRes = mockMvc.perform(post("/api/rooms/" + roomCode + "/join")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"bob\"}"))
                .andExpect(status().isOk())
                .andReturn();
        long bobId = objectMapper.readTree(joinRes.getResponse().getContentAsString()).get("racerId").asLong();

        // 3. Player 3 is rejected because room is full
        mockMvc.perform(post("/api/rooms/" + roomCode + "/join")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"charlie\"}"))
                .andExpect(status().isConflict());

        // 4. Start race state for scoring test
        Race race = raceRepository.findById(raceId).orElseThrow();
        Passage passage = passageRepository.findById(race.getPassageId()).orElseThrow();
        race.setStatus(Race.RaceStatus.IN_PROGRESS);
        race.setStartTime(Instant.now().minusSeconds(10));
        raceRepository.save(race);

        scoringService.initializeRaceSession(raceId, roomService.getPlayersSnapshot(roomCode));

        // 5. Alice types passage in valid <= 8-char batches
        String text = passage.getPassageText();
        int seq = 1;
        for (int i = 0; i < text.length(); i += 5) {
            String chunk = text.substring(i, Math.min(text.length(), i + 5));
            InputBatchRequest batch = new InputBatchRequest();
            batch.setRacerId(aliceId);
            batch.setSequenceNumber(seq++);
            batch.setText(chunk);
            BatchProcessResult result = scoringService.processInputBatch(raceId, batch);
            assertTrue(result.isAccepted(), "Batch " + (seq - 1) + " should be accepted");
        }

        // 6. Bob sends an oversized burst -> rejected & flagged suspicious
        InputBatchRequest badBatch = new InputBatchRequest();
        badBatch.setRacerId(bobId);
        badBatch.setSequenceNumber(1);
        badBatch.setText("THIS_IS_WAY_TOO_LONG_FOR_A_SINGLE_BATCH_OVER_TWENTY_CHARS");
        BatchProcessResult badResult = scoringService.processInputBatch(raceId, badBatch);
        assertFalse(badResult.isAccepted());
        assertTrue(badResult.isSuspicious());

        // 7. Verify leaderboard, profile, and admin flagged-results endpoints
        MvcResult lbRes = mockMvc.perform(get("/api/leaderboards?period=daily"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode lb = objectMapper.readTree(lbRes.getResponse().getContentAsString());
        assertTrue(lb.isArray() && lb.size() >= 1);
        assertEquals("alice", lb.get(0).get("username").asText());
        assertTrue(lb.get(0).get("wpm").asDouble() > 0);

        mockMvc.perform(get("/api/profiles/" + aliceId))
                .andExpect(status().isOk());

        MvcResult adminRes = mockMvc.perform(get("/api/admin/flagged-results"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode flagged = objectMapper.readTree(adminRes.getResponse().getContentAsString());
        assertTrue(flagged.isArray() && flagged.size() >= 1);
        assertEquals("bob", flagged.get(0).get("username").asText());

        // 8. Solo practice result saves to DB and appears on leaderboard
        mockMvc.perform(post("/api/solo/results")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"solo_pro\",\"wpm\":88.5,\"accuracy\":98.0,\"correctCharacters\":95,\"totalCharacters\":97}"))
                .andExpect(status().isOk());

        MvcResult lbAfterSolo = mockMvc.perform(get("/api/leaderboards?period=daily"))
                .andExpect(status().isOk())
                .andReturn();
        assertTrue(lbAfterSolo.getResponse().getContentAsString().contains("solo_pro"));
    }
}
