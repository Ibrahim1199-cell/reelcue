package com.reelcue.reelcue.entity;

import java.util.List;

public enum Mood {
    ANY(List.of(), ""),
    TENSE(List.of("Thriller", "Crime", "Mystery"), "53|80|9648"),
    CHILL(List.of("Comedy", "Romance", "Drama", "Animation"), "35|10749|18|16"),
    THOUGHTFUL(List.of("Drama", "Science Fiction", "Mystery", "History", "Documentary"), "18|878|9648|36|99"),
    FUN(List.of("Action", "Adventure", "Comedy", "Animation", "Fantasy"), "28|12|35|16|14"),
    SCARY(List.of("Horror", "Thriller", "Mystery"), "27|53|9648"),
    SHORT(List.of(), "");

    private final List<String> genres;
    private final String tmdbGenreIds;

    Mood(List<String> genres, String tmdbGenreIds) {
        this.genres = genres;
        this.tmdbGenreIds = tmdbGenreIds;
    }

    public List<String> getGenres() {
        return genres;
    }

    public String getTmdbGenreIds() {
        return tmdbGenreIds;
    }
}