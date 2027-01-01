package com.reelcue.reelcue.controller;

import com.reelcue.reelcue.entity.*;
import com.reelcue.reelcue.repository.AppUserRepository;
import com.reelcue.reelcue.repository.MovieRepository;
import com.reelcue.reelcue.repository.SuggestionHistoryRepository;
import com.reelcue.reelcue.service.SelectorService;
import com.reelcue.reelcue.service.UserSyncService;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@RestController
@RequestMapping("/api")
public class AppController {

    private final AppUserRepository userRepository;
    private final MovieRepository movieRepository;
    private final SuggestionHistoryRepository historyRepository;
    private final SelectorService selectorService;
    private final UserSyncService userSyncService;

    public AppController(
            AppUserRepository userRepository,
            MovieRepository movieRepository,
            SuggestionHistoryRepository historyRepository,
            SelectorService selectorService,
            UserSyncService userSyncService) {
        this.userRepository = userRepository;
        this.movieRepository = movieRepository;
        this.historyRepository = historyRepository;
        this.selectorService = selectorService;
        this.userSyncService = userSyncService;
    }

    public record EnterUserRequest(String username, String preferredLanguage) {}
    public record ActionRequest(SuggestionStatus status) {}
    public record SaveDiscoverRequest(Long tmdbId, boolean markWatched) {}

    public record SettingsUpdateRequest(
            Integer inactivityDays,
            Integer randomProbability,
            Integer cooldownDays,
            String preferredLanguage
    ) {}

    @PostMapping("/users/enter")
    public ResponseEntity<?> enterUser(@RequestBody EnterUserRequest req) {
        try {
            AppUser user = selectorService.getOrCreateUser(
                    req == null ? null : req.username(),
                    req == null ? null : req.preferredLanguage()
            );

            boolean syncStarted = false;
            if (user.getLastSyncedAt() == null || "ERROR".equals(user.getSyncStatus())) {
                syncStarted = userSyncService.triggerSyncAsync(user.getId(), user.getLetterboxdUsername(), false);
                if (syncStarted) {
                    user = userRepository.findById(user.getId()).orElse(user);
                }
            }

            Map<String, Object> body = buildStatusMap(user);
            body.put("syncStarted", syncStarted);
            return ResponseEntity.ok(body);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/users/{username}/sync")
    public ResponseEntity<?> triggerSync(
            @PathVariable String username,
            @RequestParam(defaultValue = "false") boolean force) {
        try {
            AppUser user = selectorService.getOrCreateUser(username, null);
            boolean started = userSyncService.triggerSyncAsync(user.getId(), user.getLetterboxdUsername(), force);
            return ResponseEntity.accepted().body(Map.of(
                    "started", started,
                    "syncStatus", started ? "SYNCING" : user.getSyncStatus()
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/status")
    public ResponseEntity<?> getStatus(@RequestParam String username) {
        try {
            AppUser user = selectorService.getOrCreateUser(username, null);
            return ResponseEntity.ok(buildStatusMap(user));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/movies/{id}")
    public ResponseEntity<?> getMovie(@PathVariable Long id, @RequestParam String username) {
        try {
            AppUser user = selectorService.getOrCreateUser(username, null);
            return movieRepository.findByIdAndUserId(id, user.getId())
                    .map(m -> ResponseEntity.ok(
                            selectorService.toCardDto(m, user.getPreferredLanguage(), SelectionSource.WATCHLIST.name())
                    ))
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/movies/random")
    public ResponseEntity<?> getRandomMovie(
            @RequestParam String username,
            @RequestParam(defaultValue = "WATCHLIST") SelectionSource source,
            @RequestParam(defaultValue = "ANY") Mood mood,
            @RequestParam(defaultValue = "ANY") DurationFilter duration,
            @RequestParam(defaultValue = "ANY") EraFilter era,
            @RequestParam(defaultValue = "ANY") WatchStyle style,
            @RequestParam(required = false) Integer maxRuntime) {
        try {
            AppUser user = selectorService.getOrCreateUser(username, null);
            SelectorService.PickResponse result = selectorService.pickMovie(
                    user, source, mood, duration, era, style, maxRuntime
            );
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/movies/save")
    public ResponseEntity<?> saveDiscoverMovie(
            @RequestParam String username,
            @RequestBody SaveDiscoverRequest req) {
        if (req == null || req.tmdbId() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "tmdbId tələb olunur"));
        }
        try {
            AppUser user = selectorService.getOrCreateUser(username, null);
            SelectorService.MovieCardDto saved = selectorService.saveDiscoverMovie(
                    user, req.tmdbId(), req.markWatched()
            );
            return ResponseEntity.ok(saved);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/movies/{id}/action")
    public ResponseEntity<?> movieAction(
            @PathVariable Long id,
            @RequestParam String username,
            @RequestBody ActionRequest request) {
        if (request == null || request.status() == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "status sahəsi tələb olunur"));
        }
        try {
            AppUser user = selectorService.getOrCreateUser(username, null);
            selectorService.recordAction(user, id, request.status());
            return ResponseEntity.ok(Map.of("status", "ok", "action", request.status().name()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (NoSuchElementException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/history")
    @Transactional(readOnly = true)
    public ResponseEntity<?> getHistory(@RequestParam String username) {
        try {
            AppUser user = selectorService.getOrCreateUser(username, null);
            List list = historyRepository.findTop20ByUserIdOrderBySentAtDesc(user.getId())
                    .stream()
                    .map(h -> {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("id", h.getId());
                        item.put("movieId", h.getMovie().getId());
                        item.put("title", h.getMovie().getTitle());
                        item.put("year", h.getMovie().getYear());
                        item.put("posterUrl", h.getMovie().getPosterUrl());
                        item.put("reason", h.getReason().name());
                        item.put("status", h.getStatus().name());
                        item.put("sentAt", h.getSentAt());
                        return item;
                    }).toList();
            return ResponseEntity.ok(list);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/settings")
    public ResponseEntity<?> getSettings(@RequestParam String username) {
        try {
            AppUser user = selectorService.getOrCreateUser(username, null);
            return ResponseEntity.ok(buildStatusMap(user));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/settings")
    public ResponseEntity<?> updateSettings(
            @RequestParam String username,
            @RequestBody SettingsUpdateRequest req) {
        try {
            AppUser user = selectorService.getOrCreateUser(username, null);
            if (req.inactivityDays() != null && req.inactivityDays() >= 1) {
                user.setInactivityDays(req.inactivityDays());
            }
            if (req.randomProbability() != null && req.randomProbability() >= 0 && req.randomProbability() <= 100) {
                user.setRandomProbability(req.randomProbability());
            }
            if (req.cooldownDays() != null && req.cooldownDays() >= 0) {
                user.setCooldownDays(req.cooldownDays());
            }
            if ("tr".equalsIgnoreCase(req.preferredLanguage()) || "en".equalsIgnoreCase(req.preferredLanguage())) {
                user.setPreferredLanguage(req.preferredLanguage().toLowerCase(Locale.ROOT));
            }
            user = userRepository.save(user);
            return ResponseEntity.ok(buildStatusMap(user));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    private Map<String, Object> buildStatusMap(AppUser user) {
        Long daysSinceWatched = null;
        if (user.getLastWatchedAt() != null) {
            daysSinceWatched = ChronoUnit.DAYS.between(user.getLastWatchedAt(), Instant.now());
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("username", user.getLetterboxdUsername());
        response.put("watchlistCount", movieRepository.countByUserIdAndInWatchlistTrue(user.getId()));
        response.put("lastWatchedAt", user.getLastWatchedAt());
        response.put("lastWatchedTitle", user.getLastWatchedTitle());
        response.put("daysSinceWatched", daysSinceWatched);
        response.put("preferredLanguage", user.getPreferredLanguage());
        response.put("inactivityDays", user.getInactivityDays());
        response.put("randomProbability", user.getRandomProbability());
        response.put("cooldownDays", user.getCooldownDays());
        response.put("syncStatus", user.getSyncStatus());
        response.put("lastSyncedAt", user.getLastSyncedAt());
        response.put("lastSyncError", user.getLastSyncError());
        return response;
    }
}