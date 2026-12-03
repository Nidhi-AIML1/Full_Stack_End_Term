package com.typerace.scoring.controller;

import com.typerace.room.entity.RaceResult;
import com.typerace.scoring.dto.BatchProcessResult;
import com.typerace.scoring.dto.InputBatchRequest;
import com.typerace.scoring.dto.SoloResultRequest;
import com.typerace.scoring.service.ScoringService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ScoringController {

    private final ScoringService scoringService;

    public ScoringController(ScoringService scoringService) {
        this.scoringService = scoringService;
    }

    @PostMapping("/races/{raceId}/input")
    public ResponseEntity<BatchProcessResult> submitInputBatch(@PathVariable Long raceId,
                                                               @RequestBody InputBatchRequest request) {
        return ResponseEntity.ok(scoringService.processInputBatch(raceId, request));
    }

    @PostMapping("/solo/results")
    public ResponseEntity<RaceResult> saveSoloResult(@RequestBody SoloResultRequest request) {
        return ResponseEntity.ok(scoringService.saveSoloResult(request));
    }
}
