package com.repoanalyser.backend.controller;

import com.repoanalyser.backend.model.AnalyseRequest;
import com.repoanalyser.backend.model.ChatRequest;
import com.repoanalyser.backend.service.RepoAnalysisService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class AnalyserController {

    private final RepoAnalysisService repoAnalysisService;

    public AnalyserController(RepoAnalysisService repoAnalysisService) {
        this.repoAnalysisService = repoAnalysisService;
    }

    // GET /api/health
    @GetMapping("/health")
    public ResponseEntity<?> health() {
        return ResponseEntity.ok(Map.of("status", "ok", "service", "GitHub Repo Analyser"));
    }

    // POST /api/analyse
    @PostMapping("/analyse")
    public ResponseEntity<?> analyse(@RequestBody AnalyseRequest request) {
        if (request.getRepoUrl() == null || request.getRepoUrl().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "repoUrl is required"));
        }
        try {
            String result = repoAnalysisService.analyseRepo(request.getRepoUrl());
            // result is already a valid JSON string — return it raw
            return ResponseEntity.ok()
                    .header("Content-Type", "application/json")
                    .body(result);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Analysis failed: " + e.getMessage()));
        }
    }

    // POST /api/chat
    @PostMapping("/chat")
    public ResponseEntity<?> chat(@RequestBody ChatRequest request) {
        if (request.getMessages() == null || request.getRepoContext() == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "messages and repoContext are required"));
        }
        try {
            String reply = repoAnalysisService.chat(
                    request.getMessages(),
                    request.getRepoContext()
            );
            return ResponseEntity.ok(Map.of("reply", reply));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Chat failed: " + e.getMessage()));
        }
    }
}