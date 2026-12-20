package com.shubham.musicplayerpro;

import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class TimeUtils {
    private TimeUtils() {}

    public static long parseDurationSafe(String duration) {
        if (duration == null || duration.trim().isEmpty()) {
            return 0L;
        }
        try {
            return Math.max(0L, Long.parseLong(duration.trim()));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    public static String formatDuration(long millis) {
        if (millis <= 0) {
            return "00:00";
        }
        long hours = TimeUnit.MILLISECONDS.toHours(millis);
        long minutes = TimeUnit.MILLISECONDS.toMinutes(millis) % 60;
        long seconds = TimeUnit.MILLISECONDS.toSeconds(millis) % 60;
        if (hours > 0) {
            return String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds);
    }

    public static String formatDuration(String duration) {
        return formatDuration(parseDurationSafe(duration));
    }

    public static String formatFileSize(long bytes) {
        if (bytes <= 0) return "Unknown";
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.getDefault(), "%.1f KB", kb);
        }
        double mb = kb / 1024.0;
        return String.format(Locale.getDefault(), "%.2f MB", mb);
    }
}
