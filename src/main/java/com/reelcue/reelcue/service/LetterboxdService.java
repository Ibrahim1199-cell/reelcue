package com.reelcue.reelcue.service;

import com.reelcue.reelcue.entity.AppUser;
import com.reelcue.reelcue.entity.Movie;
import com.reelcue.reelcue.repository.AppUserRepository;
import com.reelcue.reelcue.repository.MovieRepository;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.parser.Parser;
import org.jsoup.select.Elements;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class LetterboxdService {

    private static final Logger log = LoggerFactory.getLogger(LetterboxdService.class);
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final int TIMEOUT_MS = 15_000;
    private static final int MAX_PAGES = 50;
    public static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,50}$");
    private static final Pattern FILM_LINK_PATTERN = Pattern.compile("/film/([^/]+)/?");
    private static final Pattern YEAR_SUFFIX_PATTERN = Pattern.compile("^(.*?)\\s*\\((\\d{4})\\)\\s*$");

    private final MovieRepository movieRepository;
    private final AppUserRepository userRepository;
    private final TransactionTemplate transactionTemplate;

    public LetterboxdService(
            MovieRepository movieRepository,
            AppUserRepository userRepository,
            TransactionTemplate transactionTemplate) {
        this.movieRepository = movieRepository;
        this.userRepository = userRepository;
        this.transactionTemplate = transactionTemplate;
    }

    public record WatchlistItem(String slug, String title, Integer year, String url) {}
    public record LastWatchedInfo(Instant watchedAt, String title) {}
    public record SyncResult(
            String username,
            int totalFetched,
            int newlyAdded,
            int removedFromWatchlist,
            Instant lastWatchedAt,
            String lastWatchedTitle
    ) {}

    public String normalizeAndValidateUsername(String rawUsername) {
        if (rawUsername == null || rawUsername.isBlank()) {
            throw new IllegalArgumentException("Letterboxd istifadəçi adı boş ola bilməz.");
        }
        String cleaned = rawUsername.trim().toLowerCase(Locale.ROOT);
        if (!USERNAME_PATTERN.matcher(cleaned).matches()) {
            throw new IllegalArgumentException("Etibarlı Letterboxd istifadəçi adı daxil et (yalnız hərf, rəqəm, _ və -).");
        }
        return cleaned;
    }

    public SyncResult sync(String rawUsername) {
        String finalUsername = normalizeAndValidateUsername(rawUsername);

        // 1. Şəbəkə sorğularını DB tranzaksiyasından kənarda icra et
        Map<String, WatchlistItem> scrapedWatchlist = fetchWatchlist(finalUsername);
        LastWatchedInfo lastWatched = fetchLastWatched(finalUsername);

        // 2. Nəticəni qısa tranzaksiya ilə bazaya yaz
        return transactionTemplate.execute(status -> {
            AppUser managedUser = userRepository.findByLetterboxdUsernameIgnoreCase(finalUsername)
                    .orElseGet(() -> {
                        AppUser u = new AppUser();
                        u.setLetterboxdUsername(finalUsername);
                        return userRepository.save(u);
                    });

            if (lastWatched != null) {
                managedUser.setLastWatchedAt(lastWatched.watchedAt());
                managedUser.setLastWatchedTitle(lastWatched.title());
            }
            userRepository.save(managedUser);

            Instant now = Instant.now();
            int added = 0;
            int removed = 0;

            List<Movie> userMovies = movieRepository.findByUserId(managedUser.getId());
            Map<String, Movie> existingBySlug = new HashMap<>();
            for (Movie m : userMovies) {
                existingBySlug.put(m.getLetterboxdSlug(), m);
            }

            List<Movie> toSave = new ArrayList<>();

            for (WatchlistItem item : scrapedWatchlist.values()) {
                Movie movie = existingBySlug.get(item.slug());
                if (movie == null) {
                    movie = new Movie();
                    movie.setUser(managedUser);
                    movie.setLetterboxdSlug(item.slug());
                    movie.setTitle(item.title());
                    movie.setYear(item.year());
                    movie.setLetterboxdUrl(item.url());
                    added++;
                } else {
                    if (movie.getYear() == null && item.year() != null) {
                        movie.setYear(item.year());
                    }
                    movie.setLetterboxdUrl(item.url());
                }
                movie.setInWatchlist(true);
                movie.setLastSyncedAt(now);
                toSave.add(movie);
            }

            if (!scrapedWatchlist.isEmpty()) {
                for (Movie existing : userMovies) {
                    if (existing.isInWatchlist()
                            && !existing.getLetterboxdSlug().startsWith("tmdb-")
                            && !scrapedWatchlist.containsKey(existing.getLetterboxdSlug())) {
                        existing.setInWatchlist(false);
                        existing.setLastSyncedAt(now);
                        toSave.add(existing);
                        removed++;
                    }
                }
            }

            movieRepository.saveAll(toSave);

            return new SyncResult(
                    finalUsername,
                    scrapedWatchlist.size(),
                    added,
                    removed,
                    managedUser.getLastWatchedAt(),
                    managedUser.getLastWatchedTitle()
            );
        });
    }

    public LastWatchedInfo fetchLastWatched(String username) {
        String rssUrl = "https://letterboxd.com/" + username + "/rss/";
        try {
            Document doc = Jsoup.connect(rssUrl)
                    .userAgent(USER_AGENT)
                    .timeout(TIMEOUT_MS)
                    .ignoreContentType(true)
                    .parser(Parser.xmlParser())
                    .get();

            Instant latestDate = null;
            String latestTitle = null;

            for (Element item : doc.select("item")) {
                Element watchedDateEl = item.getElementsByTag("letterboxd:watchedDate").first();
                Element guidEl = item.selectFirst("guid");
                boolean isWatchEntry = watchedDateEl != null
                        || (guidEl != null && guidEl.text().startsWith("letterboxd-watch-"));

                if (!isWatchEntry) {
                    continue;
                }

                Instant entryDate = null;
                if (watchedDateEl != null && !watchedDateEl.text().isBlank()) {
                    entryDate = LocalDate.parse(watchedDateEl.text().trim())
                            .atStartOfDay(ZoneOffset.UTC)
                            .toInstant();
                } else {
                    Element pubDateEl = item.selectFirst("pubDate");
                    if (pubDateEl != null && !pubDateEl.text().isBlank()) {
                        entryDate = ZonedDateTime.parse(
                                pubDateEl.text().trim(),
                                DateTimeFormatter.RFC_1123_DATE_TIME
                        ).toInstant();
                    }
                }

                if (entryDate != null && (latestDate == null || entryDate.isAfter(latestDate))) {
                    latestDate = entryDate;
                    Element filmTitleEl = item.getElementsByTag("letterboxd:filmTitle").first();
                    Element titleEl = item.selectFirst("title");
                    latestTitle = filmTitleEl != null && !filmTitleEl.text().isBlank()
                            ? filmTitleEl.text().trim()
                            : (titleEl != null ? titleEl.text().trim() : "Naməlum film");
                }
            }

            return latestDate != null ? new LastWatchedInfo(latestDate, latestTitle) : null;
        } catch (Exception e) {
            log.warn("Letterboxd RSS oxuna bilmədi ({}): {}", rssUrl, e.getMessage());
            return null;
        }
    }

    public Map<String, WatchlistItem> fetchWatchlist(String username) {
        Map<String, WatchlistItem> items = new LinkedHashMap<>();

        for (int page = 1; page <= MAX_PAGES; page++) {
            String url = "https://letterboxd.com/" + username + "/watchlist/page/" + page + "/";
            Document doc;
            try {
                doc = Jsoup.connect(url)
                        .userAgent(USER_AGENT)
                        .timeout(TIMEOUT_MS)
                        .get();
            } catch (HttpStatusException e) {
                if (e.getStatusCode() == 404 && page > 1) {
                    break;
                }
                if (e.getStatusCode() == 404) {
                    throw new IllegalStateException("Letterboxd profili tapılmadı: " + username, e);
                }
                if (e.getStatusCode() == 403) {
                    throw new IllegalStateException(
                            "'" + username + "' watchlist-i gizlidir (private) və ya Letterboxd girişi blokladı. Profil parametrlərindən watchlist-i açıq et.", e);
                }
                throw new IllegalStateException(
                        "Letterboxd watchlist oxuna bilmədi (HTTP " + e.getStatusCode() + ").", e);
            } catch (IOException e) {
                throw new IllegalStateException("Letterboxd bağlantısı alınmadı: " + e.getMessage(), e);
            }

            Elements posters = doc.select(
                    "div[data-film-slug], div[data-item-slug], div[data-target-link^=/film/], div[data-item-link^=/film/]"
            );

            if (posters.isEmpty()) {
                break;
            }

            int addedThisPage = 0;
            for (Element poster : posters) {
                WatchlistItem item = parsePosterElement(poster);
                if (item != null && !items.containsKey(item.slug())) {
                    items.put(item.slug(), item);
                    addedThisPage++;
                }
            }

            if (addedThisPage == 0) {
                break;
            }

            try {
                Thread.sleep(700);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        return items;
    }

    private WatchlistItem parsePosterElement(Element el) {
        String slug = firstNonBlank(el.attr("data-film-slug"), el.attr("data-item-slug"));

        if (slug.isBlank()) {
            String link = firstNonBlank(el.attr("data-target-link"), el.attr("data-item-link"));
            Matcher m = FILM_LINK_PATTERN.matcher(link);
            if (m.find()) {
                slug = m.group(1);
            }
        }

        if (slug.isBlank()) {
            return null;
        }

        String rawName = firstNonBlank(
                el.attr("data-film-name"),
                el.attr("data-item-name"),
                el.attr("data-item-full-display-name")
        );

        if (rawName.isBlank()) {
            Element img = el.selectFirst("img[alt]");
            if (img != null) {
                rawName = img.attr("alt").trim();
            }
        }

        String title = rawName;
        Integer year = parseInteger(firstNonBlank(el.attr("data-film-year"), el.attr("data-item-year")));

        Matcher yearMatcher = YEAR_SUFFIX_PATTERN.matcher(rawName);
        if (yearMatcher.matches()) {
            title = yearMatcher.group(1).trim();
            if (year == null) {
                year = parseInteger(yearMatcher.group(2));
            }
        }

        if (title.isBlank()) {
            title = slug.replace('-', ' ');
        }

        String url = "https://letterboxd.com/film/" + slug + "/";
        return new WatchlistItem(slug, title, year, url);
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v.trim();
            }
        }
        return "";
    }

    private Integer parseInteger(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}