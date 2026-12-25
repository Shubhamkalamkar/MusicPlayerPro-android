package com.shubham.musicplayerpro;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public final class RadioRepository {
    private static final String[] API_HOSTS = {
            "https://de1.api.radio-browser.info",
            "https://fr1.api.radio-browser.info",
            "https://at1.api.radio-browser.info"
    };

    private RadioRepository() {}

    public static ArrayList<AudioModel> fetchStations(String query, String tagOrCategory) throws Exception {
        StringBuilder params = new StringBuilder("?limit=40&hidebroken=true&order=votes&reverse=true");
        if (query != null && !query.trim().isEmpty()) {
            params.append("&name=").append(URLEncoder.encode(query.trim(), "UTF-8"));
        } else if (tagOrCategory != null && !tagOrCategory.trim().isEmpty()) {
            String cat = tagOrCategory.trim().toLowerCase();
            if ("india".equals(cat)) {
                params.append("&countrycode=IN");
            } else {
                params.append("&tag=").append(URLEncoder.encode(cat, "UTF-8"));
            }
        } else {
            params.append("&countrycode=IN");
        }

        String path = "/json/stations/search" + params;
        Exception lastError = null;
        for (String host : API_HOSTS) {
            try {
                String json = httpGet(host + path);
                return parseStationsJson(json);
            } catch (Exception e) {
                lastError = e;
            }
        }
        throw lastError != null ? lastError : new IllegalStateException("Radio service unavailable");
    }

    public static ArrayList<AudioModel> parseStationsJson(String json) throws Exception {
        ArrayList<AudioModel> stations = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return stations;

        JSONArray array = new JSONArray(json);
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.getJSONObject(i);
            String streamUrl = obj.optString("url_resolved", "");
            if (streamUrl.isEmpty()) {
                streamUrl = obj.optString("url", "");
            }
            if (streamUrl.isEmpty()) continue;
            String lower = streamUrl.toLowerCase();
            if (lower.endsWith(".pls") || lower.endsWith(".m3u") || lower.endsWith(".asx")) {
                continue;
            }

            String name = obj.optString("name", "Live Radio").trim();
            if (name.isEmpty()) name = "Live Radio";

            String country = obj.optString("country", "").trim();
            String codec = obj.optString("codec", "").trim();
            int bitrate = obj.optInt("bitrate", 0);
            StringBuilder subtitle = new StringBuilder();
            if (!country.isEmpty()) subtitle.append(country);
            if (!codec.isEmpty()) {
                if (subtitle.length() > 0) subtitle.append(" • ");
                subtitle.append(codec);
            }
            if (bitrate > 0) {
                if (subtitle.length() > 0) subtitle.append(" ");
                subtitle.append(bitrate).append("kbps");
            }
            if (subtitle.length() == 0) subtitle.append("Live Internet Radio");

            String tags = obj.optString("tags", "Live Radio").trim();
            if (tags.length() > 36) tags = tags.substring(0, 36);
            String favicon = obj.optString("favicon", "").trim();

            stations.add(AudioModel.createStream(
                    streamUrl,
                    name,
                    subtitle.toString(),
                    tags.isEmpty() ? "Live Radio" : tags,
                    favicon,
                    0L,
                    true
            ));
        }
        return stations;
    }

    private static String httpGet(String urlStr) throws Exception {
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
