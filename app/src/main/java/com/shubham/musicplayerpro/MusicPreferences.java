package com.shubham.musicplayerpro;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class MusicPreferences {
    private static final String PREFS_NAME = "music_player_pro_prefs";
    private static final String KEY_FAVORITES = "favorites_paths";
    private static final String KEY_PLAYLISTS = "playlists_json";
    private static final String KEY_RECENT = "recent_paths_json";
    private static final String KEY_SHUFFLE = "shuffle_enabled";
    private static final String KEY_REPEAT = "repeat_mode";
    private static final String KEY_SORT = "sort_order";
    private static final String KEY_SPEED = "playback_speed";
    private static final String KEY_EQ_ENABLED = "eq_enabled";
    private static final String KEY_EQ_PRESET = "eq_preset";
    private static final String KEY_EQ_BANDS = "eq_bands_json";
    private static final String KEY_BASS_STRENGTH = "bass_strength";
    private static final String KEY_LAST_SONG_PATH = "last_song_path";
    private static final String KEY_LAST_POSITION_MS = "last_position_ms";
    private static final String KEY_LAST_QUEUE_JSON = "last_queue_json";
    private static final String KEY_MIN_DURATION_SEC = "min_duration_sec";
    private static final String KEY_HIDDEN_FOLDERS = "hidden_folders_set";
    private static final String KEY_CROSSFADE_SEC = "crossfade_sec";
    private static final String KEY_DYNAMIC_THEME = "dynamic_theme_enabled";
    private static final String KEY_SHAKE_TO_SKIP = "shake_to_skip_enabled";
    private static final String KEY_TAG_OVERRIDES_JSON = "tag_overrides_json";
    private static final String KEY_CUSTOM_LYRICS_JSON = "custom_lyrics_json";
    private static final String KEY_PLAY_COUNT = "total_play_count";
    private static final String KEY_LAST_REVIEW_MS = "last_review_prompt_ms";
    private static final String KEY_SONG_PLAY_COUNTS_JSON = "song_play_counts_json";
    private static final String KEY_TOTAL_LISTENING_MS = "total_listening_ms";
    private static final String KEY_SAVED_RADIO_JSON = "saved_radio_json";
    private static final String KEY_SAVED_PODCASTS_JSON = "saved_podcasts_json";

    public static final int REPEAT_OFF = 0;
    public static final int REPEAT_ALL = 1;
    public static final int REPEAT_ONE = 2;

    public static final int SORT_TITLE = 0;
    public static final int SORT_ARTIST = 1;
    public static final int SORT_DATE_ADDED = 2;
    public static final int SORT_DURATION = 3;

    private final SharedPreferences prefs;

    public MusicPreferences(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    // Favorites
    public Set<String> getFavoritePaths() {
        Set<String> saved = prefs.getStringSet(KEY_FAVORITES, null);
        return saved != null ? new HashSet<>(saved) : new HashSet<>();
    }

    public boolean isFavorite(String path) {
        if (path == null) return false;
        return getFavoritePaths().contains(path);
    }

    public boolean toggleFavorite(String path) {
        if (path == null) return false;
        Set<String> favs = getFavoritePaths();
        boolean nowFavorite;
        if (favs.contains(path)) {
            favs.remove(path);
            nowFavorite = false;
        } else {
            favs.add(path);
            nowFavorite = true;
        }
        prefs.edit().putStringSet(KEY_FAVORITES, favs).apply();
        return nowFavorite;
    }

    // Playlists
    public ArrayList<PlaylistModel> getPlaylists() {
        ArrayList<PlaylistModel> list = new ArrayList<>();
        String json = prefs.getString(KEY_PLAYLISTS, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                String id = obj.optString("id", UUID.randomUUID().toString());
                String name = obj.optString("name", "Playlist");
                JSONArray pathsJson = obj.optJSONArray("songs");
                ArrayList<String> paths = new ArrayList<>();
                if (pathsJson != null) {
                    for (int j = 0; j < pathsJson.length(); j++) {
                        paths.add(pathsJson.getString(j));
                    }
                }
                list.add(new PlaylistModel(id, name, paths));
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    public void savePlaylists(List<PlaylistModel> playlists) {
        JSONArray array = new JSONArray();
        for (PlaylistModel p : playlists) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("id", p.getId());
                obj.put("name", p.getName());
                JSONArray songs = new JSONArray();
                for (String path : p.getSongPaths()) {
                    songs.put(path);
                }
                obj.put("songs", songs);
                array.put(obj);
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString(KEY_PLAYLISTS, array.toString()).apply();
    }

    public PlaylistModel createPlaylist(String name) {
        ArrayList<PlaylistModel> all = getPlaylists();
        PlaylistModel created = new PlaylistModel(UUID.randomUUID().toString(), name.trim(), new ArrayList<>());
        all.add(created);
        savePlaylists(all);
        return created;
    }

    public void deletePlaylist(String playlistId) {
        ArrayList<PlaylistModel> all = getPlaylists();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getId().equals(playlistId)) {
                all.remove(i);
                break;
            }
        }
        savePlaylists(all);
    }

    public boolean addSongToPlaylist(String playlistId, String songPath) {
        ArrayList<PlaylistModel> all = getPlaylists();
        for (PlaylistModel p : all) {
            if (p.getId().equals(playlistId)) {
                if (!p.getSongPaths().contains(songPath)) {
                    p.getSongPaths().add(songPath);
                    savePlaylists(all);
                    return true;
                }
                return false;
            }
        }
        return false;
    }

    public void removeSongFromPlaylist(String playlistId, String songPath) {
        ArrayList<PlaylistModel> all = getPlaylists();
        for (PlaylistModel p : all) {
            if (p.getId().equals(playlistId)) {
                p.getSongPaths().remove(songPath);
                savePlaylists(all);
                return;
            }
        }
    }

    public boolean renamePlaylist(String playlistId, String newName) {
        if (newName == null || newName.trim().isEmpty()) return false;
        ArrayList<PlaylistModel> all = getPlaylists();
        for (PlaylistModel p : all) {
            if (p.getId().equals(playlistId)) {
                p.setName(newName.trim());
                savePlaylists(all);
                return true;
            }
        }
        return false;
    }

    // Recently Played
    public void recordRecentlyPlayed(String songPath) {
        if (songPath == null || songPath.isEmpty()) return;
        ArrayList<String> recent = getRecentlyPlayedPaths();
        recent.remove(songPath);
        recent.add(0, songPath);
        while (recent.size() > 30) {
            recent.remove(recent.size() - 1);
        }
        JSONArray array = new JSONArray();
        for (String p : recent) {
            array.put(p);
        }
        prefs.edit().putString(KEY_RECENT, array.toString()).apply();
    }

    public ArrayList<String> getRecentlyPlayedPaths() {
        ArrayList<String> recent = new ArrayList<>();
        String json = prefs.getString(KEY_RECENT, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                recent.add(array.getString(i));
            }
        } catch (JSONException ignored) {
        }
        return recent;
    }

    // Shuffle / Repeat / Sort / Speed
    public boolean isShuffleEnabled() {
        return prefs.getBoolean(KEY_SHUFFLE, false);
    }

    public void setShuffleEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SHUFFLE, enabled).apply();
    }

    public int getRepeatMode() {
        return prefs.getInt(KEY_REPEAT, REPEAT_ALL);
    }

    public void setRepeatMode(int mode) {
        prefs.edit().putInt(KEY_REPEAT, mode).apply();
    }

    public int getSortOrder() {
        return prefs.getInt(KEY_SORT, SORT_TITLE);
    }

    public void setSortOrder(int sortOrder) {
        prefs.edit().putInt(KEY_SORT, sortOrder).apply();
    }

    public float getPlaybackSpeed() {
        return prefs.getFloat(KEY_SPEED, 1.0f);
    }

    public void setPlaybackSpeed(float speed) {
        prefs.edit().putFloat(KEY_SPEED, speed).apply();
    }

    // Equalizer settings
    public boolean isEqEnabled() {
        return prefs.getBoolean(KEY_EQ_ENABLED, false);
    }

    public void setEqEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_EQ_ENABLED, enabled).apply();
    }

    public int getEqPreset() {
        return prefs.getInt(KEY_EQ_PRESET, -1);
    }

    public void setEqPreset(int preset) {
        prefs.edit().putInt(KEY_EQ_PRESET, preset).apply();
    }

    public int getBassStrength() {
        return prefs.getInt(KEY_BASS_STRENGTH, 0);
    }

    public void setBassStrength(int strength) {
        prefs.edit().putInt(KEY_BASS_STRENGTH, strength).apply();
    }

    public short[] getEqBandLevels(int numBands) {
        short[] levels = new short[numBands];
        String json = prefs.getString(KEY_EQ_BANDS, null);
        if (json == null) return null;
        try {
            JSONArray array = new JSONArray(json);
            if (array.length() != numBands) return null;
            for (int i = 0; i < numBands; i++) {
                levels[i] = (short) array.getInt(i);
            }
            return levels;
        } catch (JSONException e) {
            return null;
        }
    }

    public void saveEqBandLevels(short[] levels) {
        JSONArray array = new JSONArray();
        for (short level : levels) {
            array.put(level);
        }
        prefs.edit().putString(KEY_EQ_BANDS, array.toString()).apply();
    }

    // Last Playback Session Persistence
    public void savePlaybackState(String songPath, int positionMs, List<String> queuePaths) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putString(KEY_LAST_SONG_PATH, songPath != null ? songPath : "");
        editor.putInt(KEY_LAST_POSITION_MS, Math.max(0, positionMs));
        if (queuePaths != null) {
            JSONArray array = new JSONArray();
            int limit = Math.min(queuePaths.size(), 250);
            for (int i = 0; i < limit; i++) {
                array.put(queuePaths.get(i));
            }
            editor.putString(KEY_LAST_QUEUE_JSON, array.toString());
        }
        editor.apply();
    }

    public String getLastSongPath() {
        return prefs.getString(KEY_LAST_SONG_PATH, "");
    }

    public int getLastPositionMs() {
        return Math.max(0, prefs.getInt(KEY_LAST_POSITION_MS, 0));
    }

    public ArrayList<String> getLastQueuePaths() {
        ArrayList<String> list = new ArrayList<>();
        String json = prefs.getString(KEY_LAST_QUEUE_JSON, "[]");
        try {
            JSONArray array = new JSONArray(json);
            for (int i = 0; i < array.length(); i++) {
                list.add(array.getString(i));
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    // Library Filter & Player Settings
    public int getMinDurationSeconds() {
        return prefs.getInt(KEY_MIN_DURATION_SEC, 30);
    }

    public void setMinDurationSeconds(int seconds) {
        prefs.edit().putInt(KEY_MIN_DURATION_SEC, Math.max(0, seconds)).apply();
    }

    public Set<String> getHiddenFolders() {
        Set<String> saved = prefs.getStringSet(KEY_HIDDEN_FOLDERS, null);
        return saved != null ? new HashSet<>(saved) : new HashSet<>();
    }

    public boolean isFolderHidden(String folderPath) {
        return folderPath != null && getHiddenFolders().contains(folderPath);
    }

    public void setFolderHidden(String folderPath, boolean hidden) {
        if (folderPath == null) return;
        Set<String> set = getHiddenFolders();
        if (hidden) {
            set.add(folderPath);
        } else {
            set.remove(folderPath);
        }
        prefs.edit().putStringSet(KEY_HIDDEN_FOLDERS, set).apply();
    }

    public int getCrossfadeSeconds() {
        return prefs.getInt(KEY_CROSSFADE_SEC, 0);
    }

    public void setCrossfadeSeconds(int seconds) {
        prefs.edit().putInt(KEY_CROSSFADE_SEC, Math.max(0, Math.min(8, seconds))).apply();
    }

    public boolean isDynamicThemeEnabled() {
        return prefs.getBoolean(KEY_DYNAMIC_THEME, true);
    }

    public void setDynamicThemeEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_DYNAMIC_THEME, enabled).apply();
    }

    public boolean isShakeToSkipEnabled() {
        return prefs.getBoolean(KEY_SHAKE_TO_SKIP, false);
    }

    public void setShakeToSkipEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SHAKE_TO_SKIP, enabled).apply();
    }

    // Custom Tag Overrides (Works cleanly across Android Scoped Storage)
    public void saveSongTagOverride(String path, String title, String artist, String album) {
        if (path == null || path.isEmpty()) return;
        try {
            JSONObject root = new JSONObject(prefs.getString(KEY_TAG_OVERRIDES_JSON, "{}"));
            JSONObject entry = new JSONObject();
            entry.put("title", title != null ? title.trim() : "");
            entry.put("artist", artist != null ? artist.trim() : "");
            entry.put("album", album != null ? album.trim() : "");
            root.put(path, entry);
            prefs.edit().putString(KEY_TAG_OVERRIDES_JSON, root.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    public void applyTagOverride(AudioModel song) {
        if (song == null || song.getPath().isEmpty()) return;
        try {
            JSONObject root = new JSONObject(prefs.getString(KEY_TAG_OVERRIDES_JSON, "{}"));
            JSONObject entry = root.optJSONObject(song.getPath());
            if (entry != null) {
                String t = entry.optString("title", "");
                String ar = entry.optString("artist", "");
                String al = entry.optString("album", "");
                if (!t.isEmpty()) song.setTitle(t);
                if (!ar.isEmpty()) song.setArtist(ar);
                if (!al.isEmpty()) song.setAlbum(al);
            }
        } catch (JSONException ignored) {
        }
    }

    // Custom Saved Lyrics
    public void saveCustomLyrics(String path, String lyrics) {
        if (path == null || path.isEmpty()) return;
        try {
            JSONObject root = new JSONObject(prefs.getString(KEY_CUSTOM_LYRICS_JSON, "{}"));
            if (lyrics == null || lyrics.trim().isEmpty()) {
                root.remove(path);
            } else {
                root.put(path, lyrics.trim());
            }
            prefs.edit().putString(KEY_CUSTOM_LYRICS_JSON, root.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    public String getCustomLyrics(String path) {
        if (path == null || path.isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(prefs.getString(KEY_CUSTOM_LYRICS_JSON, "{}"));
            String val = root.optString(path, "");
            return val.isEmpty() ? null : val;
        } catch (JSONException e) {
            return null;
        }
    }

    // In-App Review Tracking
    public int incrementPlayCount() {
        int next = prefs.getInt(KEY_PLAY_COUNT, 0) + 1;
        prefs.edit().putInt(KEY_PLAY_COUNT, next).apply();
        return next;
    }

    public int getPlayCount() {
        return prefs.getInt(KEY_PLAY_COUNT, 0);
    }

    public long getLastReviewPromptMs() {
        return prefs.getLong(KEY_LAST_REVIEW_MS, 0L);
    }

    public void markReviewPrompted() {
        prefs.edit().putLong(KEY_LAST_REVIEW_MS, System.currentTimeMillis()).apply();
    }

    // Listening Stats
    public void recordSongPlayStats(String path) {
        if (path == null || path.isEmpty()) return;
        try {
            JSONObject root = new JSONObject(prefs.getString(KEY_SONG_PLAY_COUNTS_JSON, "{}"));
            int cur = root.optInt(path, 0) + 1;
            root.put(path, cur);
            prefs.edit().putString(KEY_SONG_PLAY_COUNTS_JSON, root.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    public int getSongPlayCount(String path) {
        if (path == null || path.isEmpty()) return 0;
        try {
            JSONObject root = new JSONObject(prefs.getString(KEY_SONG_PLAY_COUNTS_JSON, "{}"));
            return root.optInt(path, 0);
        } catch (JSONException e) {
            return 0;
        }
    }

    public java.util.Map<String, Integer> getAllSongPlayCounts() {
        java.util.Map<String, Integer> map = new java.util.HashMap<>();
        try {
            JSONObject root = new JSONObject(prefs.getString(KEY_SONG_PLAY_COUNTS_JSON, "{}"));
            java.util.Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                map.put(k, root.optInt(k, 0));
            }
        } catch (JSONException ignored) {
        }
        return map;
    }

    public void addListeningDurationMs(long deltaMs) {
        if (deltaMs <= 0) return;
        long total = prefs.getLong(KEY_TOTAL_LISTENING_MS, 0L) + deltaMs;
        prefs.edit().putLong(KEY_TOTAL_LISTENING_MS, total).apply();
    }

    public long getTotalListeningMillis() {
        return Math.max(0L, prefs.getLong(KEY_TOTAL_LISTENING_MS, 0L));
    }

    // Backup / Restore raw JSON accessors
    public String getTagOverridesJson() {
        return prefs.getString(KEY_TAG_OVERRIDES_JSON, "{}");
    }

    public void mergeTagOverridesJson(JSONObject incoming) {
        if (incoming == null) return;
        try {
            JSONObject current = new JSONObject(getTagOverridesJson());
            java.util.Iterator<String> keys = incoming.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                current.put(k, incoming.getJSONObject(k));
            }
            prefs.edit().putString(KEY_TAG_OVERRIDES_JSON, current.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    public String getCustomLyricsJson() {
        return prefs.getString(KEY_CUSTOM_LYRICS_JSON, "{}");
    }

    public void mergeCustomLyricsJson(JSONObject incoming) {
        if (incoming == null) return;
        try {
            JSONObject current = new JSONObject(getCustomLyricsJson());
            java.util.Iterator<String> keys = incoming.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                current.put(k, incoming.getString(k));
            }
            prefs.edit().putString(KEY_CUSTOM_LYRICS_JSON, current.toString()).apply();
        } catch (JSONException ignored) {
        }
    }

    public void addFavoritesBatch(List<String> paths) {
        if (paths == null || paths.isEmpty()) return;
        Set<String> favs = getFavoritePaths();
        favs.addAll(paths);
        prefs.edit().putStringSet(KEY_FAVORITES, favs).apply();
    }

    // Saved Radio Stations
    public ArrayList<AudioModel> getSavedRadioStations() {
        ArrayList<AudioModel> list = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(KEY_SAVED_RADIO_JSON, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                list.add(AudioModel.createStream(
                        obj.optString("url", ""),
                        obj.optString("title", "Live Radio"),
                        obj.optString("artist", "Internet Radio"),
                        obj.optString("album", "Live Radio"),
                        obj.optString("art", ""),
                        0L,
                        true
                ));
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    public boolean isRadioSaved(String url) {
        if (url == null || url.isEmpty()) return false;
        for (AudioModel m : getSavedRadioStations()) {
            if (url.equals(m.getPath())) return true;
        }
        return false;
    }

    public boolean toggleSavedRadio(AudioModel station) {
        if (station == null || station.getPath().isEmpty()) return false;
        ArrayList<AudioModel> current = getSavedRadioStations();
        boolean removed = false;
        for (int i = current.size() - 1; i >= 0; i--) {
            if (station.getPath().equals(current.get(i).getPath())) {
                current.remove(i);
                removed = true;
            }
        }
        if (!removed) {
            current.add(0, station);
        }
        JSONArray array = new JSONArray();
        for (AudioModel m : current) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("url", m.getPath());
                obj.put("title", m.getTitle());
                obj.put("artist", m.getArtist());
                obj.put("album", m.getAlbum());
                obj.put("art", m.getArtworkUrl());
                array.put(obj);
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString(KEY_SAVED_RADIO_JSON, array.toString()).apply();
        return !removed;
    }

    // Subscribed Podcasts
    public ArrayList<PodcastShowModel> getSubscribedPodcasts() {
        ArrayList<PodcastShowModel> list = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(KEY_SAVED_PODCASTS_JSON, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                list.add(new PodcastShowModel(
                        obj.optString("id", ""),
                        obj.optString("title", "Podcast"),
                        obj.optString("author", "Creator"),
                        obj.optString("feedUrl", ""),
                        obj.optString("art", ""),
                        obj.optString("genre", "Podcast")
                ));
            }
        } catch (JSONException ignored) {
        }
        return list;
    }

    public boolean isPodcastSubscribed(String feedUrl) {
        if (feedUrl == null || feedUrl.isEmpty()) return false;
        for (PodcastShowModel p : getSubscribedPodcasts()) {
            if (feedUrl.equals(p.getFeedUrl())) return true;
        }
        return false;
    }

    public boolean togglePodcastSubscription(PodcastShowModel show) {
        if (show == null || show.getFeedUrl().isEmpty()) return false;
        ArrayList<PodcastShowModel> current = getSubscribedPodcasts();
        boolean removed = false;
        for (int i = current.size() - 1; i >= 0; i--) {
            if (show.getFeedUrl().equals(current.get(i).getFeedUrl())) {
                current.remove(i);
                removed = true;
            }
        }
        if (!removed) {
            current.add(0, show);
        }
        JSONArray array = new JSONArray();
        for (PodcastShowModel p : current) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("id", p.getId());
                obj.put("title", p.getTitle());
                obj.put("author", p.getAuthor());
                obj.put("feedUrl", p.getFeedUrl());
                obj.put("art", p.getArtworkUrl());
                obj.put("genre", p.getGenre());
                array.put(obj);
            } catch (JSONException ignored) {
            }
        }
        prefs.edit().putString(KEY_SAVED_PODCASTS_JSON, array.toString()).apply();
        return !removed;
    }
}
