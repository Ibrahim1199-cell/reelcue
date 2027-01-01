package com.reelcue.reelcue.service;

import com.reelcue.reelcue.repository.AppUserRepository;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Service
public class UserSyncService {

    private static final Logger log = LoggerFactory.getLogger(UserSyncService.class);

    private final AppUserRepository userRepository;
    private final LetterboxdService letterboxdService;
    private final TmdbService tmdbService;
    private final TransactionTemplate transactionTemplate;

    private final ExecutorService executor = Executors.newFixedThreadPool(2);
    private final Set<Long> runningUserIds = ConcurrentHashMap.newKeySet();

    public UserSyncService(
            AppUserRepository userRepository,
            LetterboxdService letterboxdService,
            TmdbService tmdbService,
            TransactionTemplate transactionTemplate) {
        this.userRepository = userRepository;
        this.letterboxdService = letterboxdService;
        this.tmdbService = tmdbService;
        this.transactionTemplate = transactionTemplate;
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public boolean triggerSyncAsync(Long userId, String username, boolean forceEnrich) {
        if (!runningUserIds.add(userId)) {
            return false;
        }

        updateStatus(userId, "SYNCING", null, false);

        try {
            executor.submit(() -> {
                try {
                    log.info("Sync başladı: {}", username);
                    letterboxdService.sync(username);

                    updateStatus(userId, "ENRICHING", null, false);
                    tmdbService.enrichWatchlist(userId, forceEnrich);

                    updateStatus(userId, "READY", null, true);
                    log.info("Sync tamamlandı: {}", username);
                } catch (Exception e) {
                    log.error("Sync xətası ({}): {}", username, e.getMessage());
                    String err = e.getMessage() == null ? "Bilinməyən xəta" : e.getMessage();
                    if (err.length() > 500) {
                        err = err.substring(0, 500);
                    }
                    updateStatus(userId, "ERROR", err, false);
                } finally {
                    runningUserIds.remove(userId);
                }
            });
            return true;
        } catch (Exception e) {
            runningUserIds.remove(userId);
            updateStatus(userId, "ERROR", "Arxa plan işi başladıla bilmədi.", false);
            return false;
        }
    }

    private void updateStatus(Long userId, String status, String error, boolean markSyncedNow) {
        transactionTemplate.executeWithoutResult(tx -> userRepository.findById(userId).ifPresent(user -> {
            user.setSyncStatus(status);
            user.setLastSyncError(error);
            if (markSyncedNow) {
                user.setLastSyncedAt(Instant.now());
            }
            userRepository.save(user);
        }));
    }
}