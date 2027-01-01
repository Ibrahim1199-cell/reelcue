package com.reelcue.reelcue.repository;

import com.reelcue.reelcue.entity.Movie;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MovieRepository extends JpaRepository<Movie, Long> {
    Optional<Movie> findByIdAndUserId(Long id, Long userId);
    Optional<Movie> findByUserIdAndLetterboxdSlug(Long userId, String letterboxdSlug);
    Optional<Movie> findByUserIdAndTmdbId(Long userId, Long tmdbId);
    List<Movie> findByUserId(Long userId);
    List<Movie> findByUserIdAndInWatchlistTrue(Long userId);
    List<Movie> findByUserIdAndInWatchlistTrueAndTmdbFetchedAtIsNull(Long userId);
    long countByUserIdAndInWatchlistTrue(Long userId);
}