package com.reelcue.reelcue.controller;

import com.reelcue.reelcue.entity.AppUser;
import com.reelcue.reelcue.entity.PushSubscription;
import com.reelcue.reelcue.repository.AppUserRepository;
import com.reelcue.reelcue.repository.PushSubscriptionRepository;
import com.reelcue.reelcue.service.SelectorService;
import com.reelcue.reelcue.service.WebPushService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@RestController
public class PushController {

    private final WebPushService webPushService;
    private final SelectorService selectorService;
    private final PushSubscriptionRepository subscriptionRepository;
    private final AppUserRepository userRepository;
    private final String internalApiKey;

    public PushController(
            WebPushService webPushService,
            SelectorService selectorService,
            PushSubscriptionRepository subscriptionRepository,
            AppUserRepository userRepository,
            @Value("${reelcue.internal.api-key}") String internalApiKey) {
        this.webPushService = webPushService;
        this.selectorService = selectorService;
        this.subscriptionRepository = subscriptionRepository;
        this.userRepository = userRepository;
        this.internalApiKey = internalApiKey;
    }

    public record SubscribeRequest(
            @NotBlank String username,
            @NotBlank String endpoint,
            @NotBlank String p256dh,
            @NotBlank String auth
    ) {}

    public record UnsubscribeRequest(@NotBlank String endpoint) {}

    @GetMapping("/api/push/public-key")
    public Map getPublicKey() {
        return Map.of("publicKey", webPushService.getPublicKey());
    }

    @PostMapping("/api/push/subscribe")
    public ResponseEntity subscribe(@Valid @RequestBody SubscribeRequest request) {
        try {
            AppUser user = selectorService.getOrCreateUser(request.username(), null);
            PushSubscription sub = webPushService.subscribe(
                    user,
                    request.endpoint(),
                    request.p256dh(),
                    request.auth()
            );
            return ResponseEntity.ok(Map.of(
                    "status", "subscribed",
                    "id", sub.getId(),
                    "username", user.getLetterboxdUsername()
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/api/push/unsubscribe")
    public ResponseEntity unsubscribe(@Valid @RequestBody UnsubscribeRequest request) {
        boolean removed = webPushService.unsubscribe(request.endpoint());
        return ResponseEntity.ok(Map.of("status", removed ? "unsubscribed" : "not_found"));
    }

    @PostMapping("/api/internal/notify")
    public ResponseEntity notifyScheduled(
            @RequestHeader(value = "X-API-KEY", required = false) String apiKey) {
        if (!isAuthorized(apiKey)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Etibarsız API açarı"));
        }

        var activeUsers = subscriptionRepository.findDistinctActiveUsers();
        int notifiedUsers = 0;
        int totalDelivered = 0;
        var details = new ArrayList();

        for (AppUser user : activeUsers) {
            var resultOpt = selectorService.pickScheduledMovie(user);
            if (resultOpt.isEmpty()) {
                continue;
            }
            var result = resultOpt.get();
            int delivered = webPushService.sendMovieNotification(
                    user,
                    result.movie(),
                    result.history().getReason()
            );
            notifiedUsers++;
            totalDelivered += delivered;

            var item = new LinkedHashMap();
            item.put("username", user.getLetterboxdUsername());
            item.put("movie", result.movie().getTitle());
            item.put("reason", result.history().getReason().name());
            item.put("deliveredCount", delivered);
            details.add(item);
        }

        var response = new LinkedHashMap();
        response.put("checkedUsers", activeUsers.size());
        response.put("notifiedUsers", notifiedUsers);
        response.put("totalDelivered", totalDelivered);
        response.put("details", details);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/api/internal/push-test")
    public ResponseEntity pushTest(
            @RequestHeader(value = "X-API-KEY", required = false) String apiKey,
            @RequestParam(required = false) String username) {
        if (!isAuthorized(apiKey)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Etibarsız API açarı"));
        }

        AppUser target = null;
        if (username != null && !username.isBlank()) {
            target = userRepository.findByLetterboxdUsernameIgnoreCase(username.trim()).orElse(null);
            if (target == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "İstifadəçi tapılmadı: " + username));
            }
        }
        int delivered = webPushService.sendTestNotification(target);
        return ResponseEntity.ok(Map.of("deliveredCount", delivered));
    }

    private boolean isAuthorized(String apiKey) {
        return apiKey != null && MessageDigest.isEqual(
                apiKey.getBytes(StandardCharsets.UTF_8),
                internalApiKey.getBytes(StandardCharsets.UTF_8));
    }
}