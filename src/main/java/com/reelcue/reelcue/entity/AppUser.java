package com.reelcue.reelcue.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.Locale;

@Entity
@Table(name = "app_users")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "letterboxd_username", nullable = false, unique = true, length = 64)
    private String letterboxdUsername;

    @Column(name = "preferred_language", nullable = false, length = 5)
    private String preferredLanguage = "en";

    @Column(name = "cooldown_days", nullable = false)
    private int cooldownDays = 14;

    @Column(name = "inactivity_days", nullable = false)
    private int inactivityDays = 5;

    @Column(name = "random_probability", nullable = false)
    private int randomProbability = 35;

    @Column(name = "last_watched_at")
    private Instant lastWatchedAt;

    @Column(name = "last_watched_title", columnDefinition = "TEXT")
    private String lastWatchedTitle;

    @Column(name = "last_notified_at")
    private Instant lastNotifiedAt;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "sync_status", nullable = false, length = 20)
    private String syncStatus = "IDLE";

    @Column(name = "last_sync_error", columnDefinition = "TEXT")
    private String lastSyncError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public AppUser() {
    }

    @PrePersist
    protected void onCreate() {
        normalizeUsername();
        if (this.preferredLanguage == null || this.preferredLanguage.isBlank()) {
            this.preferredLanguage = "en";
        }
        if (this.syncStatus == null || this.syncStatus.isBlank()) {
            this.syncStatus = "IDLE";
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    @PreUpdate
    protected void onUpdate() {
        normalizeUsername();
    }

    private void normalizeUsername() {
        if (this.letterboxdUsername != null) {
            this.letterboxdUsername = this.letterboxdUsername.trim().toLowerCase(Locale.ROOT);
        }
    }

    public Long getId() { return id; }

    public String getLetterboxdUsername() { return letterboxdUsername; }
    public void setLetterboxdUsername(String letterboxdUsername) { this.letterboxdUsername = letterboxdUsername; }

    public String getPreferredLanguage() { return preferredLanguage; }
    public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = preferredLanguage; }

    public int getCooldownDays() { return cooldownDays; }
    public void setCooldownDays(int cooldownDays) { this.cooldownDays = cooldownDays; }

    public int getInactivityDays() { return inactivityDays; }
    public void setInactivityDays(int inactivityDays) { this.inactivityDays = inactivityDays; }

    public int getRandomProbability() { return randomProbability; }
    public void setRandomProbability(int randomProbability) { this.randomProbability = randomProbability; }

    public Instant getLastWatchedAt() { return lastWatchedAt; }
    public void setLastWatchedAt(Instant lastWatchedAt) { this.lastWatchedAt = lastWatchedAt; }

    public String getLastWatchedTitle() { return lastWatchedTitle; }
    public void setLastWatchedTitle(String lastWatchedTitle) { this.lastWatchedTitle = lastWatchedTitle; }

    public Instant getLastNotifiedAt() { return lastNotifiedAt; }
    public void setLastNotifiedAt(Instant lastNotifiedAt) { this.lastNotifiedAt = lastNotifiedAt; }

    public Instant getLastSyncedAt() { return lastSyncedAt; }
    public void setLastSyncedAt(Instant lastSyncedAt) { this.lastSyncedAt = lastSyncedAt; }

    public String getSyncStatus() { return syncStatus; }
    public void setSyncStatus(String syncStatus) { this.syncStatus = syncStatus; }

    public String getLastSyncError() { return lastSyncError; }
    public void setLastSyncError(String lastSyncError) { this.lastSyncError = lastSyncError; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}