package com.reelcue.reelcue.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(
        name = "movies",
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_movies_user_slug", columnNames = {"user_id", "letterboxd_slug"}),
                @UniqueConstraint(name = "uq_movies_user_tmdb", columnNames = {"user_id", "tmdb_id"})
        }
)
public class Movie {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(name = "letterboxd_slug", nullable = false)
    private String letterboxdSlug;

    @Column(nullable = false)
    private String title;

    @Column(name = "release_year")
    private Integer year;

    @Column(name = "letterboxd_url", nullable = false, length = 500)
    private String letterboxdUrl;

    @Column(name = "tmdb_id")
    private Long tmdbId;

    @Column(name = "poster_url", length = 500)
    private String posterUrl;

    @Column(columnDefinition = "TEXT")
    private String overview;

    @Column(name = "overview_tr", columnDefinition = "TEXT")
    private String overviewTr;

    @Column(name = "runtime_minutes")
    private Integer runtimeMinutes;

    @Column(length = 500)
    private String genres;

    private String director;

    private Double rating;

    @Column(name = "trailer_url", length = 500)
    private String trailerUrl;

    @Column(name = "in_watchlist", nullable = false)
    private boolean inWatchlist = true;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "tmdb_fetched_at")
    private Instant tmdbFetchedAt;

    public Movie() {
    }

    public Long getId() { return id; }

    public AppUser getUser() { return user; }
    public void setUser(AppUser user) { this.user = user; }

    public String getLetterboxdSlug() { return letterboxdSlug; }
    public void setLetterboxdSlug(String letterboxdSlug) { this.letterboxdSlug = letterboxdSlug; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }

    public String getLetterboxdUrl() { return letterboxdUrl; }
    public void setLetterboxdUrl(String letterboxdUrl) { this.letterboxdUrl = letterboxdUrl; }

    public Long getTmdbId() { return tmdbId; }
    public void setTmdbId(Long tmdbId) { this.tmdbId = tmdbId; }

    public String getPosterUrl() { return posterUrl; }
    public void setPosterUrl(String posterUrl) { this.posterUrl = posterUrl; }

    public String getOverview() { return overview; }
    public void setOverview(String overview) { this.overview = overview; }

    public String getOverviewTr() { return overviewTr; }
    public void setOverviewTr(String overviewTr) { this.overviewTr = overviewTr; }

    public Integer getRuntimeMinutes() { return runtimeMinutes; }
    public void setRuntimeMinutes(Integer runtimeMinutes) { this.runtimeMinutes = runtimeMinutes; }

    public String getGenres() { return genres; }
    public void setGenres(String genres) { this.genres = genres; }

    public String getDirector() { return director; }
    public void setDirector(String director) { this.director = director; }

    public Double getRating() { return rating; }
    public void setRating(Double rating) { this.rating = rating; }

    public String getTrailerUrl() { return trailerUrl; }
    public void setTrailerUrl(String trailerUrl) { this.trailerUrl = trailerUrl; }

    public boolean isInWatchlist() { return inWatchlist; }
    public void setInWatchlist(boolean inWatchlist) { this.inWatchlist = inWatchlist; }

    public Instant getLastSyncedAt() { return lastSyncedAt; }
    public void setLastSyncedAt(Instant lastSyncedAt) { this.lastSyncedAt = lastSyncedAt; }

    public Instant getTmdbFetchedAt() { return tmdbFetchedAt; }
    public void setTmdbFetchedAt(Instant tmdbFetchedAt) { this.tmdbFetchedAt = tmdbFetchedAt; }
}