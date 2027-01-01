package com.reelcue.reelcue.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "app_settings")
public class AppSettings {

    @Id
    private Long id = 1L;

    @Column(name = "letterboxd_username")
    private String letterboxdUsername;

    @Column(name = "inactivity_days", nullable = false)
    private int inactivityDays = 7;

    @Column(name = "random_probability", nullable = false)
    private int randomProbability = 25;

    @Column(name = "cooldown_days", nullable = false)
    private int cooldownDays = 30;

    @Column(name = "last_watched_at")
    private Instant lastWatchedAt;

    @Column(name = "last_watched_title")
    private String lastWatchedTitle;

    @Column(name = "last_notified_at")
    private Instant lastNotifiedAt;

    @Column(name = "preferred_language", nullable = false, length = 5)
    private String preferredLanguage = "en";

    public AppSettings() {
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getLetterboxdUsername() { return letterboxdUsername; }
    public void setLetterboxdUsername(String letterboxdUsername) { this.letterboxdUsername = letterboxdUsername; }

    public int getInactivityDays() { return inactivityDays; }
    public void setInactivityDays(int inactivityDays) { this.inactivityDays = inactivityDays; }

    public int getRandomProbability() { return randomProbability; }
    public void setRandomProbability(int randomProbability) { this.randomProbability = randomProbability; }

    public int getCooldownDays() { return cooldownDays; }
    public void setCooldownDays(int cooldownDays) { this.cooldownDays = cooldownDays; }

    public Instant getLastWatchedAt() { return lastWatchedAt; }
    public void setLastWatchedAt(Instant lastWatchedAt) { this.lastWatchedAt = lastWatchedAt; }

    public String getLastWatchedTitle() { return lastWatchedTitle; }
    public void setLastWatchedTitle(String lastWatchedTitle) { this.lastWatchedTitle = lastWatchedTitle; }

    public Instant getLastNotifiedAt() { return lastNotifiedAt; }
    public void setLastNotifiedAt(Instant lastNotifiedAt) { this.lastNotifiedAt = lastNotifiedAt; }

    public String getPreferredLanguage() { return preferredLanguage; }
    public void setPreferredLanguage(String preferredLanguage) { this.preferredLanguage = preferredLanguage; }
}