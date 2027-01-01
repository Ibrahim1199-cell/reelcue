package com.reelcue.reelcue.repository;

import com.reelcue.reelcue.entity.SuggestionHistory;
import com.reelcue.reelcue.entity.SuggestionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface SuggestionHistoryRepository extends JpaRepository<SuggestionHistory, Long> {
    List<SuggestionHistory> findTop20ByUserIdOrderBySentAtDesc(Long userId);
    List<SuggestionHistory> findByUserIdAndStatusAndSnoozeUntilLessThanEqualOrderBySentAtAsc(
            Long userId, SuggestionStatus status, LocalDate date);
    boolean existsByUserIdAndMovieIdAndSentAtAfter(Long userId, Long movieId, Instant after);
}