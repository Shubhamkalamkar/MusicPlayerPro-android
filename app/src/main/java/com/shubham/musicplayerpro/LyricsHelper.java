package com.shubham.musicplayerpro;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LyricsHelper {
    private static final Pattern LRC_TIMESTAMP_PATTERN = Pattern.compile("\\[\\d{1,3}:\\d{2}(?:\\.\\d{1,3})?]");
    private static final Pattern LRC_META_PATTERN = Pattern.compile("^\\[(?:ti|ar|al|au|by|offset|re|ve):.*]$", Pattern.CASE_INSENSITIVE);

    private LyricsHelper() {}

    public static String loadLyrics(Context context, AudioModel song) {
        if (song == null) return null;

        // 1. User-saved custom lyrics
        if (context != null) {
            MusicPreferences prefs = new MusicPreferences(context);
            String custom = prefs.getCustomLyrics(song.getPath());
            if (custom != null && !custom.isEmpty()) {
                return custom;
            }
        }

        // 2. Sibling .lrc file in same folder
        String lrc = loadSiblingLrc(song.getPath());
        if (lrc != null && !lrc.isEmpty()) {
            return lrc;
        }

        // 3. Embedded ID3v2 USLT frame (best-effort)
        return extractEmbeddedId3Lyrics(song.getPath());
    }

    public static String parseLrcText(String rawLrc) {
        if (rawLrc == null || rawLrc.trim().isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        String[] lines = rawLrc.split("\\r?\\n");
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || LRC_META_PATTERN.matcher(trimmed).matches()) {
                continue;
            }
            Matcher m = LRC_TIMESTAMP_PATTERN.matcher(trimmed);
            String clean = m.replaceAll("").trim();
            if (!clean.isEmpty()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(clean);
            }
        }
        return sb.toString().trim();
    }

    private static String loadSiblingLrc(String audioPath) {
        if (audioPath == null || audioPath.isEmpty()) return null;
        int dot = audioPath.lastIndexOf('.');
        String lrcPath = (dot > 0 ? audioPath.substring(0, dot) : audioPath) + ".lrc";
        File lrcFile = new File(lrcPath);
        if (!lrcFile.exists() || !lrcFile.isFile() || lrcFile.length() > 512 * 1024) {
            return null;
        }
        StringBuilder raw = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(lrcFile), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                raw.append(line).append('\n');
            }
            String parsed = parseLrcText(raw.toString());
            return parsed.isEmpty() ? null : parsed;
        } catch (Exception e) {
            return null;
        }
    }

    private static String extractEmbeddedId3Lyrics(String audioPath) {
        if (audioPath == null || !audioPath.toLowerCase().endsWith(".mp3")) return null;
        File file = new File(audioPath);
        if (!file.exists() || file.length() < 64) return null;

        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] header = new byte[10];
            if (fis.read(header) != 10) return null;
            if (header[0] != 'I' || header[1] != 'D' || header[2] != '3') return null;

            int version = header[3] & 0xFF;
            int tagSize = ((header[6] & 0x7F) << 21)
                    | ((header[7] & 0x7F) << 14)
                    | ((header[8] & 0x7F) << 7)
                    | (header[9] & 0x7F);
            int readLen = Math.min(tagSize, 256 * 1024);
            byte[] data = new byte[readLen];
            int actuallyRead = fis.read(data);
            if (actuallyRead <= 10) return null;

            int pos = 0;
            while (pos + 10 <= actuallyRead) {
                if (data[pos] == 0) break;
                String frameId = new String(data, pos, 4, StandardCharsets.ISO_8859_1);
                int frameSize;
                if (version >= 4) {
                    frameSize = ((data[pos + 4] & 0x7F) << 21)
                            | ((data[pos + 5] & 0x7F) << 14)
                            | ((data[pos + 6] & 0x7F) << 7)
                            | (data[pos + 7] & 0x7F);
                } else {
                    frameSize = ((data[pos + 4] & 0xFF) << 24)
                            | ((data[pos + 5] & 0xFF) << 16)
                            | ((data[pos + 6] & 0xFF) << 8)
                            | (data[pos + 7] & 0xFF);
                }
                if (frameSize <= 0 || pos + 10 + frameSize > actuallyRead) break;

                if ("USLT".equals(frameId) && frameSize > 5) {
                    int encoding = data[pos + 10] & 0xFF;
                    int idx = pos + 14; // skip encoding (1) + language (3)
                    int end = pos + 10 + frameSize;
                    if (encoding == 1 || encoding == 2) {
                        while (idx + 1 < end && !(data[idx] == 0 && data[idx + 1] == 0)) {
                            idx += 2;
                        }
                        idx += 2;
                        if (idx < end) {
                            String text = new String(data, idx, end - idx,
                                    encoding == 1 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_16BE).trim();
                            if (!text.isEmpty()) return text;
                        }
                    } else {
                        while (idx < end && data[idx] != 0) idx++;
                        idx++;
                        if (idx < end) {
                            String text = new String(data, idx, end - idx,
                                    encoding == 3 ? StandardCharsets.UTF_8 : StandardCharsets.ISO_8859_1).trim();
                            if (!text.isEmpty()) return text;
                        }
                    }
                }
                pos += 10 + frameSize;
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
