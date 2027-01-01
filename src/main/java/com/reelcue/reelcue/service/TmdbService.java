package com.reelcue.reelcue.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.reelcue.reelcue.entity.*;
import com.reelcue.reelcue.repository.MovieRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
public class TmdbService {

    private static final Logger log = LoggerFactory.getLogger(TmdbService.class);
    private static final String TMDB_BASE_URL = "https://api.themoviedb.org/3";
    private static final String IMAGE_BASE_URL = "https://image.tmdb.org/t/p/w500";

    private final MovieRepository movieRepository;
    private final RestClient restClient;
    private final String apiKey;
    private final boolean isBearerToken;
    private final String language;

    public TmdbService(
            MovieRepository movieRepository,
            @Value("${reelcue.tmdb.api-key:}") String rawApiKey,
            @Value("${reelcue.tmdb.language:en-US}") String language) {
        this.movieRepository = movieRepository;
        this.language = (language == null || language.isBlank()) ? "en-US" : language.trim();

        String cleaned = rawApiKey == null ? "" : rawApiKey.trim();
        if (cleaned.regionMatches(true, 0, "Bearer ", 0, 7)) {
            cleaned = cleaned.substring(7).trim();
        }
        this.apiKey = cleaned;
        this.isBearerToken = this.apiKey.startsWith("eyJ") || this.apiKey.length() > 40;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(15));

        this.restClient = RestClient.builder()
                .baseUrl(TMDB_BASE_URL)
                .requestFactory(factory)
                .build();
    }

    public record EnrichResult(
            int totalCandidates,
            int enriched,
            int skippedAlreadyFetched,
            int notFound,
            List<String> failedTitles
    ) {}

    public record DiscoverMovieDto(
            Long tmdbId,
            String title,
            Integer year,
            String letterboxdUrl,
            String posterUrl,
            String overviewEn,
            String overviewTr,
            Integer runtimeMinutes,
            String genres,
            String director,
            Double rating,
            String trailerUrl
    ) {}

    public record DiscoverResult(DiscoverMovieDto movie, boolean exactMatch) {}

    public EnrichResult enrichWatchlist(Long userId, boolean force) {
        ensureApiKeyConfigured();

        List<Movie> allWatchlist = movieRepository.findByUserIdAndInWatchlistTrue(userId);
        List<Movie> candidates = force
                ? allWatchlist
                : movieRepository.findByUserIdAndInWatchlistTrueAndTmdbFetchedAtIsNull(userId);

        int skipped = Math.max(0, allWatchlist.size() - candidates.size());
        int enriched = 0;
        int notFound = 0;
        List<String> failedTitles = new ArrayList<>();

        for (Movie movie : candidates) {
            try {
                boolean updated = enrichSingleMovie(movie, userId);
                if (updated) {
                    enriched++;
                } else {
                    notFound++;
                    failedTitles.add(formatMovieLabel(movie));
                }
            } catch (RestClientResponseException e) {
                if (e.getStatusCode().value() == 401) {
                    throw new IllegalStateException(
                            "TMDB API açarı etibarsızdır (HTTP 401). Environment Variable dəyərini yoxla.", e);
                }
                log.warn("TMDB HTTP xətası ({} -> {}): {}", movie.getTitle(), e.getStatusCode(), e.getMessage());
                failedTitles.add(formatMovieLabel(movie) + " [HTTP " + e.getStatusCode().value() + "]");
            } catch (Exception e) {
                log.warn("TMDB zənginləşdirmə xətası ({}): {}", movie.getTitle(), e.getMessage());
                failedTitles.add(formatMovieLabel(movie));
            }

            pauseQuietly(150);
        }

        return new EnrichResult(candidates.size(), enriched, skipped, notFound, failedTitles);
    }

    public boolean enrichSingleMovie(Movie movie, Long userId) {
        ensureApiKeyConfigured();

        TmdbSearchItem match = searchMovie(movie.getTitle(), movie.getYear());
        if (match == null || match.id() == null) {
            log.info("TMDB-də tapılmadı: {} ({})", movie.getTitle(), movie.getYear());
            return false;
        }

        Optional<Movie> conflict = movieRepository.findByUserIdAndTmdbId(userId, match.id());
        if (conflict.isPresent() && !Objects.equals(conflict.get().getId(), movie.getId())) {
            log.warn("TMDB ID ({}) bu istifadəçidə artıq başqa filmə bağlanıb: {} <-> {}",
                    match.id(), conflict.get().getLetterboxdSlug(), movie.getLetterboxdSlug());
            return false;
        }

        TmdbMovieDetails details = fetchFullDetails(match.id());
        if (details == null || details.id() == null) {
            return false;
        }

        movie.setTmdbId(details.id());

        if (details.posterPath() != null && !details.posterPath().isBlank()) {
            movie.setPosterUrl(truncate(IMAGE_BASE_URL + details.posterPath().trim(), 490));
        }
        if (details.overview() != null && !details.overview().isBlank()) {
            movie.setOverview(details.overview().trim());
        }

        String overviewTr = fetchTurkishOverview(details.id());
        if (overviewTr != null && !overviewTr.isBlank()) {
            movie.setOverviewTr(overviewTr);
        }

        if (details.runtime() != null && details.runtime() > 0) {
            movie.setRuntimeMinutes(details.runtime());
        }

        String genres = extractGenres(details.genres());
        if (genres != null) {
            movie.setGenres(genres);
        }

        String director = extractDirector(details.credits());
        if (director != null) {
            movie.setDirector(director);
        }

        if (details.voteAverage() != null && details.voteCount() != null && details.voteCount() > 0) {
            movie.setRating(Math.round(details.voteAverage() * 10.0) / 10.0);
        }

        String trailerUrl = extractTrailerUrl(details.videos());
        if (trailerUrl != null) {
            movie.setTrailerUrl(truncate(trailerUrl, 490));
        }

        movie.setTmdbFetchedAt(Instant.now());
        movieRepository.save(movie);
        return true;
    }

    public DiscoverResult discoverMovie(
            Mood mood,
            DurationFilter duration,
            EraFilter era,
            WatchStyle style,
            Set<Long> excludeTmdbIds) {
        ensureApiKeyConfigured();

        Mood effectiveMood = (mood == null) ? Mood.ANY : mood;
        DurationFilter effectiveDuration = (duration == null) ? DurationFilter.ANY : duration;
        EraFilter effectiveEra = (era == null) ? EraFilter.ANY : era;
        WatchStyle effectiveStyle = (style == null) ? WatchStyle.ANY : style;

        if (effectiveMood == Mood.SHORT && effectiveDuration == DurationFilter.ANY) {
            effectiveDuration = DurationFilter.SHORT;
        }

        boolean exactMatch = true;
        TmdbDiscoverResponse firstPage = executeDiscover(effectiveMood, effectiveDuration, effectiveEra, effectiveStyle, 1);

        if (isEmpty(firstPage)) {
            exactMatch = false;
            firstPage = executeDiscover(effectiveMood, effectiveDuration, EraFilter.ANY, WatchStyle.ANY, 1);
        }
        if (isEmpty(firstPage)) {
            firstPage = executeDiscover(effectiveMood, DurationFilter.ANY, EraFilter.ANY, WatchStyle.ANY, 1);
        }
        if (isEmpty(firstPage)) {
            firstPage = executeDiscover(Mood.ANY, DurationFilter.ANY, EraFilter.ANY, WatchStyle.ANY, 1);
        }
        if (isEmpty(firstPage)) {
            throw new IllegalStateException("TMDB-dən uyğun film tapılmadı.");
        }

        int totalPages = firstPage.totalPages() == null ? 1 : Math.min(Math.max(firstPage.totalPages(), 1), 10);
        int chosenPage = (totalPages == 1) ? 1 : ThreadLocalRandom.current().nextInt(1, totalPages + 1);

        TmdbDiscoverResponse pageResponse = (chosenPage == 1)
                ? firstPage
                : executeDiscover(
                exactMatch ? effectiveMood : Mood.ANY,
                exactMatch ? effectiveDuration : DurationFilter.ANY,
                exactMatch ? effectiveEra : EraFilter.ANY,
                exactMatch ? effectiveStyle : WatchStyle.ANY,
                chosenPage
        );

        List<TmdbSearchItem> pool = !isEmpty(pageResponse) ? pageResponse.results() : firstPage.results();

        Set<Long> excluded = (excludeTmdbIds == null) ? Set.of() : excludeTmdbIds;
        List<TmdbSearchItem> freshPool = pool.stream()
                .filter(item -> item.id() != null && !excluded.contains(item.id()))
                .toList();

        List<TmdbSearchItem> finalPool = freshPool.isEmpty() ? pool : freshPool;
        TmdbSearchItem picked = finalPool.get(ThreadLocalRandom.current().nextInt(finalPool.size()));

        DiscoverMovieDto dto = fetchMovieDetailsByTmdbId(picked.id());
        return new DiscoverResult(dto, exactMatch);
    }

    public DiscoverMovieDto fetchMovieDetailsByTmdbId(Long tmdbId) {
        ensureApiKeyConfigured();
        TmdbMovieDetails details = fetchFullDetails(tmdbId);
        if (details == null || details.id() == null) {
            throw new IllegalStateException("TMDB film detalları alına bilmədi: " + tmdbId);
        }

        String overviewTr = fetchTurkishOverview(details.id());
        String posterUrl = (details.posterPath() != null && !details.posterPath().isBlank())
                ? truncate(IMAGE_BASE_URL + details.posterPath().trim(), 490)
                : null;
        Double rating = (details.voteAverage() != null && details.voteCount() != null && details.voteCount() > 0)
                ? Math.round(details.voteAverage() * 10.0) / 10.0
                : null;
        String trailer = extractTrailerUrl(details.videos());
        if (trailer != null) {
            trailer = truncate(trailer, 490);
        }

        return new DiscoverMovieDto(
                details.id(),
                details.title() != null ? details.title().trim() : "Untitled",
                extractYear(details.releaseDate()),
                "https://letterboxd.com/tmdb/" + details.id() + "/",
                posterUrl,
                details.overview() != null && !details.overview().isBlank() ? details.overview().trim() : null,
                overviewTr,
                (details.runtime() != null && details.runtime() > 0) ? details.runtime() : null,
                extractGenres(details.genres()),
                extractDirector(details.credits()),
                rating,
                trailer
        );
    }

    private TmdbDiscoverResponse executeDiscover(
            Mood mood,
            DurationFilter duration,
            EraFilter era,
            WatchStyle style,
            int page) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("include_adult", "false");
        params.put("include_video", "false");
        params.put("language", language);
        params.put("page", String.valueOf(page));

        if (style == WatchStyle.SOLO) {
            params.put("vote_average.gte", "6.8");
            params.put("vote_count.gte", "200");
            params.put("sort_by", "vote_average.desc");
        } else if (style == WatchStyle.FRIENDS) {
            params.put("vote_average.gte", "6.2");
            params.put("vote_count.gte", "300");
            params.put("sort_by", "popularity.desc");
        } else {
            params.put("vote_average.gte", "6.3");
            params.put("vote_count.gte", "150");
            params.put("sort_by", ThreadLocalRandom.current().nextBoolean() ? "popularity.desc" : "vote_average.desc");
        }

        String genreIds = mood.getTmdbGenreIds();
        if (genreIds.isBlank()) {
            if (style == WatchStyle.SOLO) {
                genreIds = "18|53|9648|878";
            } else if (style == WatchStyle.FRIENDS) {
                genreIds = "28|35|12|27|80|16";
            }
        }
        if (!genreIds.isBlank()) {
            params.put("with_genres", genreIds);
        }
        if (mood == Mood.CHILL) {
            params.put("without_genres", "27");
        }

        switch (duration) {
            case SHORT -> params.put("with_runtime.lte", "95");
            case MEDIUM -> {
                params.put("with_runtime.gte", "95");
                params.put("with_runtime.lte", "130");
            }
            case LONG -> params.put("with_runtime.gte", "130");
            case ANY -> {}
        }

        switch (era) {
            case CLASSIC -> params.put("primary_release_date.lte", "1999-12-31");
            case MODERN -> {
                params.put("primary_release_date.gte", "2000-01-01");
                params.put("primary_release_date.lte", "2015-12-31");
            }
            case RECENT -> params.put("primary_release_date.gte", "2016-01-01");
            case ANY -> {}
        }

        return getFromTmdb("/discover/movie", params, TmdbDiscoverResponse.class);
    }

    private boolean isEmpty(TmdbDiscoverResponse response) {
        return response == null || response.results() == null || response.results().isEmpty();
    }

    private TmdbMovieDetails fetchFullDetails(Long tmdbId) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("append_to_response", "credits,videos");
        params.put("language", language);
        return getFromTmdb("/movie/" + tmdbId, params, TmdbMovieDetails.class);
    }

    private TmdbSearchItem searchMovie(String title, Integer year) {
        TmdbSearchItem withYear = executeSearch(title, year);
        if (withYear != null) {
            return withYear;
        }
        return (year != null) ? executeSearch(title, null) : null;
    }

    private TmdbSearchItem executeSearch(String title, Integer year) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("query", title);
        params.put("include_adult", "false");
        params.put("language", language);
        if (year != null) {
            params.put("year", String.valueOf(year));
        }

        TmdbSearchResponse response = getFromTmdb("/search/movie", params, TmdbSearchResponse.class);
        if (response == null || response.results() == null || response.results().isEmpty()) {
            return null;
        }
        return pickBestCandidate(response.results(), title, year);
    }

    private TmdbSearchItem pickBestCandidate(List<TmdbSearchItem> results, String targetTitle, Integer targetYear) {
        String normalizedTarget = targetTitle.trim().toLowerCase(Locale.ROOT);
        TmdbSearchItem best = results.get(0);
        int bestScore = Integer.MIN_VALUE;

        for (TmdbSearchItem item : results) {
            int score = 0;
            String itemTitle = item.title() == null ? "" : item.title().trim().toLowerCase(Locale.ROOT);
            String origTitle = item.originalTitle() == null ? "" : item.originalTitle().trim().toLowerCase(Locale.ROOT);

            if (normalizedTarget.equals(itemTitle) || normalizedTarget.equals(origTitle)) {
                score += 4;
            }

            Integer itemYear = extractYear(item.releaseDate());
            if (targetYear != null && itemYear != null) {
                int diff = Math.abs(itemYear - targetYear);
                if (diff == 0) {
                    score += 5;
                } else if (diff == 1) {
                    score += 2;
                } else if (diff > 2) {
                    score -= 2;
                }
            }

            if (score > bestScore) {
                bestScore = score;
                best = item;
            }
        }
        return best;
    }

    private <T> T getFromTmdb(String path, Map<String, String> queryParams, Class<T> responseType) {
        return restClient.get()
                .uri(uriBuilder -> {
                    UriBuilder builder = uriBuilder.path(path);
                    queryParams.forEach((k, v) -> {
                        if (v != null && !v.isBlank()) {
                            builder.queryParam(k, v);
                        }
                    });
                    if (!isBearerToken) {
                        builder.queryParam("api_key", apiKey);
                    }
                    return builder.build();
                })
                .headers(headers -> {
                    if (isBearerToken) {
                        headers.setBearerAuth(apiKey);
                    }
                })
                .retrieve()
                .body(responseType);
    }

    private String extractGenres(List<TmdbGenre> genres) {
        if (genres == null || genres.isEmpty()) {
            return null;
        }
        String joined = genres.stream()
                .map(TmdbGenre::name)
                .filter(name -> name != null && !name.isBlank())
                .map(String::trim)
                .collect(Collectors.joining(", "));
        return joined.isBlank() ? null : truncate(joined, 490);
    }

    private String extractDirector(TmdbCredits credits) {
        if (credits == null || credits.crew() == null || credits.crew().isEmpty()) {
            return null;
        }
        String joined = credits.crew().stream()
                .filter(c -> "Director".equalsIgnoreCase(c.job()))
                .map(TmdbCrewMember::name)
                .filter(name -> name != null && !name.isBlank())
                .map(String::trim)
                .distinct()
                .collect(Collectors.joining(", "));
        return joined.isBlank() ? null : truncate(joined, 250);
    }

    private String extractTrailerUrl(TmdbVideos videos) {
        if (videos == null || videos.results() == null || videos.results().isEmpty()) {
            return null;
        }

        TmdbVideo selected = null;
        int bestPriority = Integer.MIN_VALUE;

        for (TmdbVideo video : videos.results()) {
            if (!"YouTube".equalsIgnoreCase(video.site()) || video.key() == null || video.key().isBlank()) {
                continue;
            }
            int priority = -1;
            if ("Trailer".equalsIgnoreCase(video.type())) {
                priority = Boolean.TRUE.equals(video.official()) ? 3 : 2;
            } else if ("Teaser".equalsIgnoreCase(video.type())) {
                priority = 1;
            }
            if (priority > bestPriority) {
                bestPriority = priority;
                selected = video;
            }
        }

        return (selected != null) ? "https://www.youtube.com/watch?v=" + selected.key().trim() : null;
    }

    private Integer extractYear(String releaseDate) {
        if (releaseDate == null || releaseDate.length() < 4) {
            return null;
        }
        try {
            return Integer.parseInt(releaseDate.substring(0, 4));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void ensureApiKeyConfigured() {
        if (apiKey.isBlank()) {
            throw new IllegalStateException("TMDB_API_KEY mühit dəyişəni təyin edilməyib.");
        }
    }

    private String formatMovieLabel(Movie movie) {
        return movie.getYear() != null ? movie.getTitle() + " (" + movie.getYear() + ")" : movie.getTitle();
    }

    private String truncate(String value, int maxLen) {
        return (value.length() <= maxLen) ? value : value.substring(0, maxLen);
    }

    private void pauseQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private String fetchTurkishOverview(Long tmdbId) {
        try {
            Map<String, String> trParams = Map.of("language", "tr-TR");
            TmdbMovieDetails trDetails = getFromTmdb("/movie/" + tmdbId, trParams, TmdbMovieDetails.class);
            if (trDetails != null && trDetails.overview() != null && !trDetails.overview().isBlank()) {
                return trDetails.overview().trim();
            }
        } catch (Exception e) {
            log.debug("TR xülasə alına bilmədi (tmdbId={}): {}", tmdbId, e.getMessage());
        }
        return null;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TmdbSearchResponse(List<TmdbSearchItem> results) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TmdbDiscoverResponse(
            Integer page,
            @JsonProperty("total_pages") Integer totalPages,
            List<TmdbSearchItem> results
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TmdbSearchItem(
            Long id,
            String title,
            @JsonProperty("original_title") String originalTitle,
            @JsonProperty("release_date") String releaseDate
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TmdbMovieDetails(
            Long id,
            String title,
            @JsonProperty("release_date") String releaseDate,
            @JsonProperty("poster_path") String posterPath,
            String overview,
            Integer runtime,
            List<TmdbGenre> genres,
            @JsonProperty("vote_average") Double voteAverage,
            @JsonProperty("vote_count") Integer voteCount,
            TmdbCredits credits,
            TmdbVideos videos
    ) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TmdbGenre(String name) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TmdbCredits(List<TmdbCrewMember> crew) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TmdbCrewMember(String name, String job) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TmdbVideos(List<TmdbVideo> results) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record TmdbVideo(String key, String site, String type, Boolean official) {}
}