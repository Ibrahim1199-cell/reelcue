package com.reelcue.reelcue.controller;

import com.reelcue.reelcue.entity.AppUser;
import com.reelcue.reelcue.repository.AppUserRepository;
import com.reelcue.reelcue.service.LetterboxdService;
import com.reelcue.reelcue.service.TmdbService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/internal")
public class InternalSyncController {

    private final LetterboxdService letterboxdService;
    private final TmdbService tmdbService;
    private final AppUserRepository userRepository;
    private final String internalApiKey;

    public InternalSyncController(
            LetterboxdService letterboxdService,
            TmdbService tmdbService,
            AppUserRepository userRepository,
            @Value("${reelcue.internal.api-key}") String internalApiKey) {
        this.letterboxdService = letterboxdService;
        this.tmdbService = tmdbService;
        this.userRepository = userRepository;
        this.internalApiKey = internalApiKey;
    }

    @PostMapping("/sync")
    public ResponseEntity<?> syncWatchlist(
            @RequestHeader(value = "X-API-KEY", required = false) String apiKey,
            @RequestParam(required = false) String username) {

        if (!isAuthorized(apiKey)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Etibarsız API açarı"));
        }

        try {
            if (username != null && !username.isBlank()) {
                return ResponseEntity.ok(letterboxdService.sync(username));
            }
            List<LetterboxdService.SyncResult> results = new ArrayList<>();
            for (AppUser u : userRepository.findAll()) {
                results.add(letterboxdService.sync(u.getLetterboxdUsername()));
            }
            return ResponseEntity.ok(results);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/enrich")
    public ResponseEntity<?> enrichMovies(
            @RequestHeader(value = "X-API-KEY", required = false) String apiKey,
            @RequestParam(required = false) String username,
            @RequestParam(defaultValue = "false") boolean force) {

        if (!isAuthorized(apiKey)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Etibarsız API açarı"));
        }

        try {
            if (username != null && !username.isBlank()) {
                AppUser user = userRepository.findByLetterboxdUsernameIgnoreCase(username.trim())
                        .orElseThrow(() -> new IllegalArgumentException("İstifadəçi tapılmadı: " + username));
                return ResponseEntity.ok(tmdbService.enrichWatchlist(user.getId(), force));
            }
            List<TmdbService.EnrichResult> results = new ArrayList<>();
            for (AppUser u : userRepository.findAll()) {
                results.add(tmdbService.enrichWatchlist(u.getId(), force));
            }
            return ResponseEntity.ok(results);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", e.getMessage()));
        }
    }

    private boolean isAuthorized(String apiKey) {
        return apiKey != null && MessageDigest.isEqual(
                apiKey.getBytes(StandardCharsets.UTF_8),
                internalApiKey.getBytes(StandardCharsets.UTF_8));
    }
}