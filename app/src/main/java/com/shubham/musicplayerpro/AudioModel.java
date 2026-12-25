package com.shubham.musicplayerpro;

import android.content.ContentUris;
import android.net.Uri;
import android.provider.MediaStore;

import java.io.File;
import java.io.Serializable;
import java.util.Objects;

public class AudioModel implements Serializable {
    private long id;
    private String path;
    private String title;
    private String artist;
    private String album;
    private long albumId;
    private long durationMs;
    private long dateAdded;
    private long sizeBytes;
    private String artworkUrl;
    private boolean liveStream;

    public AudioModel(String path, String title, String duration) {
        this(0L, path, title, "Unknown Artist", "Unknown Album", 0L, TimeUtils.parseDurationSafe(duration), 0L, 0L);
    }

    public AudioModel(long id, String path, String title, String artist, String album,
                      long albumId, long durationMs, long dateAdded, long sizeBytes) {
        this(id, path, title, artist, album, albumId, durationMs, dateAdded, sizeBytes, "", false);
    }

    public AudioModel(long id, String path, String title, String artist, String album,
                      long albumId, long durationMs, long dateAdded, long sizeBytes,
                      String artworkUrl, boolean liveStream) {
        this.id = id;
        this.path = path != null ? path : "";
        this.title = (title != null && !title.trim().isEmpty()) ? title.trim() : "Unknown Track";
        this.artist = (artist != null && !artist.trim().isEmpty() && !"<unknown>".equalsIgnoreCase(artist.trim()))
                ? artist.trim() : "Unknown Artist";
        this.album = (album != null && !album.trim().isEmpty() && !"<unknown>".equalsIgnoreCase(album.trim()))
                ? album.trim() : "Unknown Album";
        this.albumId = albumId;
        this.durationMs = Math.max(0L, durationMs);
        this.dateAdded = dateAdded;
        this.sizeBytes = sizeBytes;
        this.artworkUrl = artworkUrl != null ? artworkUrl.trim() : "";
        this.liveStream = liveStream;
    }

    public static AudioModel createStream(String streamUrl, String title, String subtitle,
                                          String albumOrCategory, String artworkUrl,
                                          long durationMs, boolean isLive) {
        return new AudioModel(0L, streamUrl, title, subtitle, albumOrCategory,
                0L, durationMs, 0L, 0L, artworkUrl, isLive);
    }

    public long getId() {
        return id;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getArtist() {
        return artist;
    }

    public void setArtist(String artist) {
        this.artist = (artist != null && !artist.trim().isEmpty()) ? artist.trim() : "Unknown Artist";
    }

    public String getAlbum() {
        return album;
    }

    public void setAlbum(String album) {
        this.album = (album != null && !album.trim().isEmpty()) ? album.trim() : "Unknown Album";
    }

    public long getAlbumId() {
        return albumId;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public String getDuration() {
        return String.valueOf(durationMs);
    }

    public void setDuration(String duration) {
        this.durationMs = TimeUtils.parseDurationSafe(duration);
    }

    public long getDateAdded() {
        return dateAdded;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getArtworkUrl() {
        return artworkUrl;
    }

    public boolean isLiveStream() {
        return liveStream;
    }

    public boolean isRemoteUrl() {
        return path != null && (path.startsWith("http://") || path.startsWith("https://"));
    }

    public String getFolderPath() {
        if (isRemoteUrl() || path == null || path.isEmpty()) return "";
        File parent = new File(path).getParentFile();
        return parent != null ? parent.getAbsolutePath() : "";
    }

    public String getFolderName() {
        if (isRemoteUrl()) return "Online Stream";
        if (path == null || path.isEmpty()) return "Internal Storage";
        File parent = new File(path).getParentFile();
        if (parent == null || parent.getName().isEmpty()) return "Internal Storage";
        return parent.getName();
    }

    public Uri getContentUri() {
        if (id > 0) {
            return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
        }
        return null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AudioModel)) return false;
        AudioModel that = (AudioModel) o;
        return Objects.equals(path, that.path);
    }

    @Override
    public int hashCode() {
        return Objects.hash(path);
    }
}
