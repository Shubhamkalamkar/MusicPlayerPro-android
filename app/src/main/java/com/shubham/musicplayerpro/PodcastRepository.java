package com.shubham.musicplayerpro;

import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public final class PodcastRepository {
    private PodcastRepository() {}

    public static ArrayList<PodcastShowModel> searchPodcasts(String query) throws Exception {
        String term = (query == null || query.trim().isEmpty()) ? "hindi" : query.trim();
        String urlStr = "https://itunes.apple.com/search?media=podcast&limit=25&term="
                + URLEncoder.encode(term, "UTF-8");

        String json = httpGetString(urlStr);
        ArrayList<PodcastShowModel> shows = new ArrayList<>();
        JSONObject root = new JSONObject(json);
        JSONArray results = root.optJSONArray("results");
        if (results == null) return shows;

        for (int i = 0; i < results.length(); i++) {
            JSONObject obj = results.getJSONObject(i);
            String feedUrl = obj.optString("feedUrl", "").trim();
            if (feedUrl.isEmpty()) continue;

            String id = String.valueOf(obj.optLong("collectionId", i));
            String title = obj.optString("collectionName", "Podcast");
            String author = obj.optString("artistName", "Creator");
            String art = obj.optString("artworkUrl600", obj.optString("artworkUrl100", ""));
            String genre = obj.optString("primaryGenreName", "Podcast");
            shows.add(new PodcastShowModel(id, title, author, feedUrl, art, genre));
        }
        return shows;
    }

    public static ArrayList<AudioModel> fetchEpisodes(PodcastShowModel show) throws Exception {
        if (show == null || show.getFeedUrl().isEmpty()) return new ArrayList<>();
        HttpURLConnection conn = null;
        try {
            URL url = new URL(show.getFeedUrl());
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "MusicPlayerPro/2.3 (Android)");
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(10000);
            conn.setInstanceFollowRedirects(true);
            int code = conn.getResponseCode();
            if (code != 200) {
                throw new IllegalStateException("Feed HTTP " + code);
            }
            try (InputStream is = conn.getInputStream()) {
                return parseRssEpisodes(is, show);
            }
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static ArrayList<AudioModel> parseRssEpisodes(InputStream is, PodcastShowModel show) throws Exception {
        ArrayList<AudioModel> episodes = new ArrayList<>();
        XmlPullParser parser = Xml.newPullParser();
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        parser.setInput(is, null);

        boolean insideItem = false;
        String epTitle = "";
        String epAudioUrl = "";
        String epDuration = "";
        String epArtwork = show.getArtworkUrl();

        int eventType = parser.getEventType();
        while (eventType != XmlPullParser.END_DOCUMENT) {
            String tag = parser.getName();
            if (eventType == XmlPullParser.START_TAG) {
                if ("item".equalsIgnoreCase(tag)) {
                    insideItem = true;
                    epTitle = "";
                    epAudioUrl = "";
                    epDuration = "";
                    epArtwork = show.getArtworkUrl();
                } else if (insideItem) {
                    if ("title".equalsIgnoreCase(tag)) {
                        epTitle = safeNextText(parser);
                    } else if ("enclosure".equalsIgnoreCase(tag)) {
                        String urlAttr = parser.getAttributeValue(null, "url");
                        if (urlAttr != null && !urlAttr.trim().isEmpty()) {
                            epAudioUrl = urlAttr.trim();
                        }
                    } else if ("itunes:duration".equalsIgnoreCase(tag) || "duration".equalsIgnoreCase(tag)) {
                        epDuration = safeNextText(parser);
                    } else if ("itunes:image".equalsIgnoreCase(tag)) {
                        String href = parser.getAttributeValue(null, "href");
                        if (href != null && !href.trim().isEmpty()) {
                            epArtwork = href.trim();
                        }
                    }
                }
            } else if (eventType == XmlPullParser.END_TAG && "item".equalsIgnoreCase(tag)) {
                insideItem = false;
                if (!epAudioUrl.isEmpty()) {
                    long durMs = parseDurationToMs(epDuration);
                    episodes.add(AudioModel.createStream(
                            epAudioUrl,
                            epTitle.isEmpty() ? "Episode" : epTitle,
                            show.getTitle(),
                            show.getAuthor(),
                            epArtwork,
                            durMs,
                            false
                    ));
                    if (episodes.size() >= 40) {
                        break;
                    }
                }
            }
            eventType = parser.next();
        }
        return episodes;
    }

    public static long parseDurationToMs(String raw) {
        if (raw == null || raw.trim().isEmpty()) return 0L;
        String trimmed = raw.trim();
        try {
            if (!trimmed.contains(":")) {
                return Math.max(0L, Long.parseLong(trimmed) * 1000L);
            }
            String[] parts = trimmed.split(":");
            long seconds = 0L;
            if (parts.length == 2) {
                seconds = Long.parseLong(parts[0].trim()) * 60L + Long.parseLong(parts[1].trim());
            } else if (parts.length == 3) {
                seconds = Long.parseLong(parts[0].trim()) * 3600L
                        + Long.parseLong(parts[1].trim()) * 60L
                        + Long.parseLong(parts[2].trim());
            }
            return Math.max(0L, seconds * 1000L);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static String safeNextText(XmlPullParser parser) {
        try {
            String result = parser.nextText();
            return result != null ? result.trim() : "";
        } catch (Exception e) {
            return "";
        }
    }

    private static String httpGetString(String urlStr) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "MusicPlayerPro/2.3 (Android)");
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            int code = conn.getResponseCode();
            if (code != 200) {
                throw new IllegalStateException("HTTP " + code);
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
            }
            return sb.toString();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
