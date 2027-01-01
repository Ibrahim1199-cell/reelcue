package com.reelcue.reelcue.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "suggestion_history")
public class SuggestionHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "movie_id", nullable = false)
    private Movie movie;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private SuggestionReason reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private SuggestionStatus status;

    @Column(name = "snooze_until")
    private LocalDate snoozeUntil;

    public SuggestionHistory() {
    }

    @PrePersist
    protected void onCreate() {
        if (this.sentAt == null) {
            this.sentAt = Instant.now();
        }
    }

    public Long getId() { return id; }

    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }

    public Movie getMovie() { return movie; }
    public void setMovie(Movie movie) { this.movie = movie; }

    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant sentAt) { this.sentAt = sentAt; }

    public SuggestionReason getReason() { return reason; }
    public void setReason(SuggestionReason reason) { this.reason = reason; }

    public SuggestionStatus getStatus() { return status; }
    public void setStatus(SuggestionStatus status) { this.status = status; }

    public LocalDate getSnoozeUntil() { return snoozeUntil; }
    public void setSnoozeUntil(LocalDate snoozeUntil) { this.snoozeUntil = snoozeUntil; }
}