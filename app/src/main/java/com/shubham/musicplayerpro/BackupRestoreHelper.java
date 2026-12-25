package com.shubham.musicplayerpro;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class BackupRestoreHelper {
    private BackupRestoreHelper() {}

    public static boolean exportToUri(Context context, Uri uri) {
        if (context == null || uri == null) return false;
        MusicPreferences prefs = new MusicPreferences(context);
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);

            JSONArray favArr = new JSONArray();
            for (String p : prefs.getFavoritePaths()) {
                favArr.put(p);
            }
            root.put("favorites", favArr);

            JSONArray plArr = new JSONArray();
            for (PlaylistModel pl : prefs.getPlaylists()) {
                JSONObject obj = new JSONObject();
                obj.put("id", pl.getId());
                obj.put("name", pl.getName());
                JSONArray songs = new JSONArray();
                for (String sp : pl.getSongPaths()) {
                    songs.put(sp);
                }
                obj.put("songs", songs);
                plArr.put(obj);
            }
            root.put("playlists", plArr);

            root.put("tagOverrides", new JSONObject(prefs.getTagOverridesJson()));
            root.put("customLyrics", new JSONObject(prefs.getCustomLyricsJson()));

            JSONObject settings = new JSONObject();
            settings.put("minDurationSec", prefs.getMinDurationSeconds());
            settings.put("crossfadeSec", prefs.getCrossfadeSeconds());
            settings.put("dynamicTheme", prefs.isDynamicThemeEnabled());
            settings.put("shakeToSkip", prefs.isShakeToSkipEnabled());
            root.put("settings", settings);

            try (OutputStream os = context.getContentResolver().openOutputStream(uri)) {
                if (os == null) return false;
                os.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static String importFromUri(Context context, Uri uri) {
        if (context == null || uri == null) return null;
        MusicPreferences prefs = new MusicPreferences(context);
        try {
            StringBuilder sb = new StringBuilder();
            try (InputStream is = context.getContentResolver().openInputStream(uri)) {
                if (is == null) return null;
                BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }
            JSONObject root = new JSONObject(sb.toString());

            // Favorites
            JSONArray favArr = root.optJSONArray("favorites");
            ArrayList<String> favs = new ArrayList<>();
            if (favArr != null) {
                for (int i = 0; i < favArr.length(); i++) {
                    favs.add(favArr.getString(i));
                }
                prefs.addFavoritesBatch(favs);
            }

            // Playlists (merge without duplicating by name)
            JSONArray plArr = root.optJSONArray("playlists");
            int restoredPlaylists = 0;
            if (plArr != null) {
                ArrayList<PlaylistModel> existing = prefs.getPlaylists();
                Set<String> existingNames = new HashSet<>();
                for (PlaylistModel p : existing) {
                    existingNames.add(p.getName().toLowerCase());
                }
                for (int i = 0; i < plArr.length(); i++) {
                    JSONObject obj = plArr.getJSONObject(i);
                    String name = obj.optString("name", "Playlist").trim();
                    JSONArray songsJson = obj.optJSONArray("songs");
                    ArrayList<String> paths = new ArrayList<>();
                    if (songsJson != null) {
                        for (int j = 0; j < songsJson.length(); j++) {
                            paths.add(songsJson.getString(j));
                        }
                    }
                    if (!existingNames.contains(name.toLowerCase())) {
                        existing.add(new PlaylistModel(UUID.randomUUID().toString(), name, paths));
                        existingNames.add(name.toLowerCase());
                        restoredPlaylists++;
                    } else {
                        for (PlaylistModel p : existing) {
                            if (p.getName().equalsIgnoreCase(name)) {
                                for (String sp : paths) {
                                    if (!p.getSongPaths().contains(sp)) {
                                        p.getSongPaths().add(sp);
                                    }
                                }
                                break;
                            }
                        }
                    }
                }
                prefs.savePlaylists(existing);
            }

            // Tag overrides & Lyrics
            JSONObject tagsObj = root.optJSONObject("tagOverrides");
            if (tagsObj != null) prefs.mergeTagOverridesJson(tagsObj);

            JSONObject lyricsObj = root.optJSONObject("customLyrics");
            if (lyricsObj != null) prefs.mergeCustomLyricsJson(lyricsObj);

            JSONObject settings = root.optJSONObject("settings");
            if (settings != null) {
                if (settings.has("minDurationSec")) prefs.setMinDurationSeconds(settings.getInt("minDurationSec"));
                if (settings.has("crossfadeSec")) prefs.setCrossfadeSeconds(settings.getInt("crossfadeSec"));
                if (settings.has("dynamicTheme")) prefs.setDynamicThemeEnabled(settings.getBoolean("dynamicTheme"));
                if (settings.has("shakeToSkip")) prefs.setShakeToSkipEnabled(settings.getBoolean("shakeToSkip"));
            }

            return "Restored " + favs.size() + " favorites & " + restoredPlaylists + " new playlists";
        } catch (Exception e) {
            return null;
        }
    }
}
