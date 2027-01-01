package com.reelcue.reelcue.service;

import com.reelcue.reelcue.entity.*;
import com.reelcue.reelcue.repository.AppUserRepository;
import com.reelcue.reelcue.repository.MovieRepository;
import com.reelcue.reelcue.repository.SuggestionHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class SelectorService {

    private static final List<String> SOLO_GENRES = List.of("Drama", "Thriller", "Mystery", "Science Fiction");
    private static final List<String> FRIENDS_GENRES = List.of("Action", "Adventure", "Comedy", "Horror", "Crime", "Animation");

    private final MovieRepository movieRepository;
    private final SuggestionHistoryRepository historyRepository;
    private final AppUserRepository userRepository;
    private final LetterboxdService letterboxdService;
    private final TmdbService tmdbService;
    private final TransactionTemplate transactionTemplate;

    public SelectorService(
            MovieRepository movieRepository,
            SuggestionHistoryRepository historyRepository,
            AppUserRepository userRepository,
            LetterboxdService letterboxdService,
            TmdbService tmdbService,
            TransactionTemplate transactionTemplate) {
        this.movieRepository = movieRepository;
        this.historyRepository = historyRepository;
        this.userRepository = userRepository;
        this.letterboxdService = letterboxdService;
        this.tmdbService = tmdbService;
        this.transactionTemplate = transactionTemplate;
    }

    public record SelectionResult(
            Movie movie,
            SuggestionHistory history,
            boolean exactMoodMatch
    ) {}

    public record MovieCardDto(
            Long id,
            Long tmdbId,
            String title,
            Integer year,
            String letterboxdUrl,
            String posterUrl,
            String overview,
            String overviewEn,
            String overviewTr,
            Integer runtimeMinutes,
            String genres,
            String director,
            Double rating,
            String trailerUrl,
            boolean inWatchlist,
            String source
    ) {}

    public record PickResponse(
            MovieCardDto movie,
            String source,
            String mood,
            String duration,
            String era,
            String style,
            boolean exactMatch
    ) {}

    @Transactional
    public AppUser getOrCreateUser(String rawUsername, String preferredLanguage) {
        String username = letterboxdService.normalizeAndValidateUsername(rawUsername);
        AppUser user = userRepository.findByLetterboxdUsernameIgnoreCase(username)
                .orElseGet(() -> {
                    AppUser u = new AppUser();
                    u.setLetterboxdUsername(username);
                    if ("tr".equalsIgnoreCase(preferredLanguage) || "en".equalsIgnoreCase(preferredLanguage)) {
                        u.setPreferredLanguage(preferredLanguage.toLowerCase(Locale.ROOT));
                    }
                    return userRepository.save(u);
                });
        return user;
    }

    public PickResponse pickMovie(
            AppUser user,
            SelectionSource source,
            Mood mood,
            DurationFilter duration,
            EraFilter era,
            WatchStyle style,
            Integer maxRuntime) {
        SelectionSource effectiveSource = (source == null) ? SelectionSource.WATCHLIST : source;
        Mood effectiveMood = (mood == null) ? Mood.ANY : mood;
        DurationFilter effectiveDuration = (duration == null) ? DurationFilter.ANY : duration;
        EraFilter effectiveEra = (era == null) ? EraFilter.ANY : era;
        WatchStyle effectiveStyle = (style == null) ? WatchStyle.ANY : style;

        if (effectiveMood == Mood.SHORT && effectiveDuration == DurationFilter.ANY) {
            effectiveDuration = DurationFilter.SHORT;
        }

        if (effectiveSource == SelectionSource.DISCOVER) {
            Set<Long> excluded = new HashSet<>();
            for (Movie m : movieRepository.findByUserId(user.getId())) {
                if (m.getTmdbId() != null) {
                    excluded.add(m.getTmdbId());
                }
            }
            TmdbService.DiscoverResult discover = tmdbService.discoverMovie(
                    effectiveMood, effectiveDuration, effectiveEra, effectiveStyle, excluded
            );
            TmdbService.DiscoverMovieDto d = discover.movie();
            Optional<Movie> existing = movieRepository.findByUserIdAndTmdbId(user.getId(), d.tmdbId());

            String selectedOverview = pickOverview(user.getPreferredLanguage(), d.overviewEn(), d.overviewTr());
            MovieCardDto card = new MovieCardDto(
                    existing.map(Movie::getId).orElse(null),
                    d.tmdbId(),
                    d.title(),
                    d.year(),
                    d.letterboxdUrl(),
                    d.posterUrl(),
                    selectedOverview,
                    d.overviewEn(),
                    d.overviewTr(),
                    d.runtimeMinutes(),
                    d.genres(),
                    d.director(),
                    d.rating(),
                    d.trailerUrl(),
                    existing.map(Movie::isInWatchlist).orElse(false),
                    SelectionSource.DISCOVER.name()
            );
            return new PickResponse(
                    card,
                    SelectionSource.DISCOVER.name(),
                    effectiveMood.name(),
                    effectiveDuration.name(),
                    effectiveEra.name(),
                    effectiveStyle.name(),
                    discover.exactMatch()
            );
        }

        Integer effectiveMaxRuntime = (effectiveMood == Mood.SHORT && maxRuntime == null)
                ? Integer.valueOf(95)
                : maxRuntime;

        SelectionResult result = selectAndRecordWatchlist(
                user, SuggestionReason.MANUAL, effectiveMood, effectiveDuration, effectiveEra, effectiveStyle, effectiveMaxRuntime
        );
        return new PickResponse(
                toCardDto(result.movie(), user.getPreferredLanguage(), SelectionSource.WATCHLIST.name()),
                SelectionSource.WATCHLIST.name(),
                effectiveMood.name(),
                effectiveDuration.name(),
                effectiveEra.name(),
                effectiveStyle.name(),
                result.exactMoodMatch()
        );
    }

    @Transactional
    public Optional<SelectionResult> pickScheduledMovie(AppUser user) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        if (user.getLastNotifiedAt() != null) {
            LocalDate lastNotifiedDate = LocalDate.ofInstant(user.getLastNotifiedAt(), ZoneOffset.UTC);
            if (lastNotifiedDate.equals(today)) {
                return Optional.empty();
            }
        }

        List<SuggestionHistory> snoozed = historyRepository
                .findByUserIdAndStatusAndSnoozeUntilLessThanEqualOrderBySentAtAsc(
                        user.getId(), SuggestionStatus.SNOOZED, today
                );
        if (!snoozed.isEmpty()) {
            SuggestionHistory h = snoozed.get(0);
            h.setStatus(SuggestionStatus.SENT);
            h.setSnoozeUntil(null);
            h.setSentAt(Instant.now());
            historyRepository.save(h);

            user.setLastNotifiedAt(Instant.now());
            userRepository.save(user);
            return Optional.of(new SelectionResult(h.getMovie(), h, true));
        }

        if (movieRepository.countByUserIdAndInWatchlistTrue(user.getId()) == 0) {
            return Optional.empty();
        }

        boolean inactivityTriggered = false;
        if (user.getLastWatchedAt() != null) {
            long daysSince = ChronoUnit.DAYS.between(user.getLastWatchedAt(), Instant.now());
            inactivityTriggered = daysSince >= user.getInactivityDays();
        }

        SuggestionReason reason;
        if (inactivityTriggered) {
            reason = SuggestionReason.INACTIVITY;
        } else {
            int roll = ThreadLocalRandom.current().nextInt(100);
            if (roll >= user.getRandomProbability()) {
                return Optional.empty();
            }
            reason = SuggestionReason.RANDOM;
        }

        SelectionResult result = selectAndRecordWatchlist(
                user, reason, Mood.ANY, DurationFilter.ANY, EraFilter.ANY, WatchStyle.ANY, null
        );
        user.setLastNotifiedAt(Instant.now());
        userRepository.save(user);
        return Optional.of(result);
    }

    private SelectionResult selectAndRecordWatchlist(
            AppUser user,
            SuggestionReason reason,
            Mood mood,
            DurationFilter duration,
            EraFilter era,
            WatchStyle style,
            Integer maxRuntime) {
        return transactionTemplate.execute(tx -> {
            List<Movie> watchlist = movieRepository.findByUserIdAndInWatchlistTrue(user.getId());
            if (watchlist.isEmpty()) {
                throw new IllegalStateException("Watchlist boşdur. Əvvəlcə watchlist-i yenilə və ya 'Bütün hovuz' seç.");
            }

            Instant cooldownCutoff = Instant.now().minus(user.getCooldownDays(), ChronoUnit.DAYS);
            List<Movie> notOnCooldown = watchlist.stream()
                    .filter(m -> !historyRepository.existsByUserIdAndMovieIdAndSentAtAfter(user.getId(), m.getId(), cooldownCutoff))
                    .toList();

            List<Movie> pool = notOnCooldown.isEmpty() ? watchlist : notOnCooldown;

            List<Movie> strict = filterPool(pool, mood, duration, era, style, maxRuntime);
            boolean exactMatch = !strict.isEmpty();

            List<Movie> finalCandidates = strict;
            if (finalCandidates.isEmpty()) {
                finalCandidates = filterPool(pool, mood, duration, era, WatchStyle.ANY, maxRuntime);
            }
            if (finalCandidates.isEmpty()) {
                finalCandidates = filterPool(pool, mood, duration, EraFilter.ANY, WatchStyle.ANY, maxRuntime);
            }
            if (finalCandidates.isEmpty()) {
                finalCandidates = filterPool(pool, mood, DurationFilter.ANY, EraFilter.ANY, WatchStyle.ANY, maxRuntime);
            }
            if (finalCandidates.isEmpty()) {
                finalCandidates = pool;
            }

            Movie chosen = finalCandidates.get(ThreadLocalRandom.current().nextInt(finalCandidates.size()));

            SuggestionHistory history = new SuggestionHistory();
            history.setUser(user);
            history.setMovie(chosen);
            history.setReason(reason);
            history.setStatus(SuggestionStatus.SENT);
            history.setSentAt(Instant.now());
            historyRepository.save(history);

            return new SelectionResult(chosen, history, exactMatch);
        });
    }

    private List<Movie> filterPool(
            List<Movie> pool,
            Mood mood,
            DurationFilter duration,
            EraFilter era,
            WatchStyle style,
            Integer maxRuntime) {
        return pool.stream().filter(m -> {
            if (maxRuntime != null) {
                if (m.getRuntimeMinutes() == null || m.getRuntimeMinutes() > maxRuntime) {
                    return false;
                }
            }
            if (duration != null && duration != DurationFilter.ANY) {
                Integer rt = m.getRuntimeMinutes();
                if (rt == null) return false;
                if (duration == DurationFilter.SHORT && rt > 95) return false;
                if (duration == DurationFilter.MEDIUM && (rt < 95 || rt > 130)) return false;
                if (duration == DurationFilter.LONG && rt < 130) return false;
            }
            if (era != null && era != EraFilter.ANY) {
                Integer y = m.getYear();
                if (y == null) return false;
                if (era == EraFilter.CLASSIC && y > 1999) return false;
                if (era == EraFilter.MODERN && (y < 2000 || y > 2015)) return false;
                if (era == EraFilter.RECENT && y < 2016) return false;
            }
            if (mood != null && mood != Mood.ANY && mood != Mood.SHORT) {
                if (!matchesAnyGenre(m.getGenres(), mood.getGenres())) {
                    return false;
                }
            }
            if (style != null && style != WatchStyle.ANY) {
                if (mood == null || mood == Mood.ANY || mood == Mood.SHORT) {
                    List<String> targets = (style == WatchStyle.SOLO) ? SOLO_GENRES : FRIENDS_GENRES;
                    if (!matchesAnyGenre(m.getGenres(), targets)) {
                        return false;
                    }
                } else if (style == WatchStyle.SOLO && m.getRating() != null && m.getRating() < 6.8) {
                    return false;
                }
            }
            return true;
        }).toList();
    }

    private boolean matchesAnyGenre(String movieGenresRaw, List<String> targets) {
        if (movieGenresRaw == null || movieGenresRaw.isBlank()) {
            return false;
        }
        String lower = movieGenresRaw.toLowerCase(Locale.ROOT);
        for (String target : targets) {
            if (lower.contains(target.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    @Transactional
    public void recordAction(AppUser user, Long movieId, SuggestionStatus action) {
        Movie movie = movieRepository.findByIdAndUserId(movieId, user.getId())
                .orElseThrow(() -> new NoSuchElementException("Film tapılmadı: " + movieId));

        SuggestionHistory history = historyRepository.findTop20ByUserIdOrderBySentAtDesc(user.getId()).stream()
                .filter(h -> Objects.equals(h.getMovie().getId(), movieId))
                .findFirst()
                .orElseGet(() -> {
                    SuggestionHistory h = new SuggestionHistory();
                    h.setUser(user);
                    h.setMovie(movie);
                    h.setReason(SuggestionReason.MANUAL);
                    h.setSentAt(Instant.now());
                    return h;
                });

        history.setStatus(action);
        if (action == SuggestionStatus.SNOOZED) {
            history.setSnoozeUntil(LocalDate.now(ZoneOffset.UTC).plusDays(1));
        } else {
            history.setSnoozeUntil(null);
        }
        historyRepository.save(history);

        if (action == SuggestionStatus.WATCHED) {
            user.setLastWatchedAt(Instant.now());
            user.setLastWatchedTitle(movie.getTitle());
            userRepository.save(user);

            movie.setInWatchlist(false);
            movieRepository.save(movie);
        }
    }

    public MovieCardDto saveDiscoverMovie(AppUser user, Long tmdbId, boolean markWatched) {
        Optional<Movie> existingOpt = movieRepository.findByUserIdAndTmdbId(user.getId(), tmdbId);
        if (existingOpt.isPresent()) {
            Movie existing = existingOpt.get();
            if (markWatched) {
                recordAction(user, existing.getId(), SuggestionStatus.WATCHED);
                existing.setInWatchlist(false);
            } else {
                existing.setInWatchlist(true);
                movieRepository.save(existing);
            }
            return toCardDto(existing, user.getPreferredLanguage(), SelectionSource.WATCHLIST.name());
        }

        // Şəbəkə sorğusunu DB tranzaksiyasından kənarda icra et
        TmdbService.DiscoverMovieDto d = tmdbService.fetchMovieDetailsByTmdbId(tmdbId);

        Movie saved = transactionTemplate.execute(tx -> {
            Movie m = new Movie();
            m.setUser(user);
            m.setLetterboxdSlug("tmdb-" + d.tmdbId());
            m.setTmdbId(d.tmdbId());
            m.setTitle(d.title());
            m.setYear(d.year());
            m.setLetterboxdUrl(d.letterboxdUrl());
            m.setPosterUrl(d.posterUrl());
            m.setOverview(d.overviewEn());
            m.setOverviewTr(d.overviewTr());
            m.setRuntimeMinutes(d.runtimeMinutes());
            m.setGenres(d.genres());
            m.setDirector(d.director());
            m.setRating(d.rating());
            m.setTrailerUrl(d.trailerUrl());
            m.setInWatchlist(!markWatched);
            m.setLastSyncedAt(Instant.now());
            m.setTmdbFetchedAt(Instant.now());
            return movieRepository.save(m);
        });

        if (markWatched && saved != null) {
            recordAction(user, saved.getId(), SuggestionStatus.WATCHED);
        }
        return toCardDto(saved, user.getPreferredLanguage(), SelectionSource.WATCHLIST.name());
    }

    public MovieCardDto toCardDto(Movie m, String preferredLanguage, String source) {
        String selectedOverview = pickOverview(preferredLanguage, m.getOverview(), m.getOverviewTr());
        return new MovieCardDto(
                m.getId(),
                m.getTmdbId(),
                m.getTitle(),
                m.getYear(),
                m.getLetterboxdUrl(),
                m.getPosterUrl(),
                selectedOverview,
                m.getOverview(),
                m.getOverviewTr(),
                m.getRuntimeMinutes(),
                m.getGenres(),
                m.getDirector(),
                m.getRating(),
                m.getTrailerUrl(),
                m.isInWatchlist(),
                source
        );
    }

    private String pickOverview(String preferredLanguage, String overviewEn, String overviewTr) {
        if ("tr".equalsIgnoreCase(preferredLanguage) && overviewTr != null && !overviewTr.isBlank()) {
            return overviewTr;
        }
        return (overviewEn != null && !overviewEn.isBlank()) ? overviewEn : overviewTr;
    }
}