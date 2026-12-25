package com.shubham.musicplayerpro;

import java.io.Serializable;
import java.util.Objects;

public class PodcastShowModel implements Serializable {
    private final String id;
    private final String title;
    private final String author;
    private final String feedUrl;
    private final String artworkUrl;
    private final String genre;

    public PodcastShowModel(String id, String title, String author, String feedUrl, String artworkUrl, String genre) {
        this.id = id != null ? id : "";
        this.title = (title != null && !title.trim().isEmpty()) ? title.trim() : "Podcast";
        this.author = (author != null && !author.trim().isEmpty()) ? author.trim() : "Unknown Creator";
        this.feedUrl = feedUrl != null ? feedUrl.trim() : "";
        this.artworkUrl = artworkUrl != null ? artworkUrl.trim() : "";
        this.genre = (genre != null && !genre.trim().isEmpty()) ? genre.trim() : "Podcast";
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getAuthor() {
        return author;
    }

    public String getFeedUrl() {
        return feedUrl;
    }

    public String getArtworkUrl() {
        return artworkUrl;
    }

    public String getGenre() {
        return genre;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PodcastShowModel)) return false;
        PodcastShowModel that = (PodcastShowModel) o;
        return Objects.equals(feedUrl, that.feedUrl);
    }

    @Override
    public int hashCode() {
        return Objects.hash(feedUrl);
    }
}
