package com.shubham.musicplayerpro;

import android.content.Context;
import android.media.MediaPlayer;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class MyMediaPlayer {

    public interface PlaybackListener {
        void onTrackChanged(AudioModel song, int index);
        void onPlaybackStateChanged(boolean isPlaying);
        void onQueueChanged();
        void onSleepTimerUpdated(long remainingMillis, boolean stopAfterCurrentTrack);
        void onPlaybackError(String message);
    }

    private static MediaPlayer instance;
    private static Equalizer equalizer;
    private static BassBoost bassBoost;
    private static int audioFxSessionId = -1;

    public static int currentIndex = -1;
    private static int pendingRestorePositionMs = 0;
    private static String pendingRestorePath = "";
    private static boolean prepared = false;
    private static boolean buffering = false;
    private static boolean stopAfterCurrentTrack = false;
    private static long sleepTimerEndElapsedMs = 0L;
    private static int abLoopStartMs = -1;
    private static int abLoopEndMs = -1;

    private static final ArrayList<AudioModel> librarySongs = new ArrayList<>();
    private static final ArrayList<AudioModel> playbackQueue = new ArrayList<>();
    private static final ArrayList<Integer> shuffleHistory = new ArrayList<>();
    private static final CopyOnWriteArrayList<PlaybackListener> listeners = new CopyOnWriteArrayList<>();
    private static Handler mainHandler;

    public static synchronized MediaPlayer getInstance() {
        if (instance == null) {
            instance = new MediaPlayer();
        }
        return instance;
    }

    public static synchronized void resetPlayerInstance() {
        releaseAudioEffects();
        if (instance != null) {
            try {
                instance.reset();
            } catch (Exception ignored) {
            }
        }
        prepared = false;
    }

    public static boolean isPrepared() {
        return prepared;
    }

    public static void setPrepared(boolean value) {
        prepared = value;
    }

    public static boolean isBuffering() {
        return buffering;
    }

    public static void setBuffering(boolean value) {
        buffering = value;
    }

    public static boolean isPlaying() {
        try {
            return instance != null && prepared && instance.isPlaying();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    public static int getCurrentPositionSafe() {
        try {
            if (instance != null && prepared) {
                return Math.max(0, instance.getCurrentPosition());
            }
        } catch (IllegalStateException ignored) {
        }
        AudioModel current = getCurrentSong();
        if (current != null && current.getPath().equals(pendingRestorePath) && pendingRestorePositionMs > 0) {
            return pendingRestorePositionMs;
        }
        return 0;
    }

    public static synchronized int consumePendingRestorePosition(String songPath) {
        if (songPath != null && songPath.equals(pendingRestorePath) && pendingRestorePositionMs > 0) {
            int pos = pendingRestorePositionMs;
            pendingRestorePositionMs = 0;
            pendingRestorePath = "";
            return pos;
        }
        pendingRestorePositionMs = 0;
        pendingRestorePath = "";
        return 0;
    }

    public static synchronized void clearPendingRestorePosition() {
        pendingRestorePositionMs = 0;
        pendingRestorePath = "";
    }

    public static synchronized void restoreSavedSessionIfIdle(Context context, List<AudioModel> library) {
        if (context == null || library == null || library.isEmpty()) return;
        if (!playbackQueue.isEmpty() || currentIndex >= 0) return;

        MusicPreferences prefs = new MusicPreferences(context);
        String lastPath = prefs.getLastSongPath();
        if (lastPath == null || lastPath.isEmpty()) return;

        java.util.Map<String, AudioModel> byPath = new java.util.HashMap<>();
        for (AudioModel s : library) {
            byPath.put(s.getPath(), s);
        }
        if (!byPath.containsKey(lastPath)) return;

        ArrayList<AudioModel> restoredQueue = new ArrayList<>();
        for (String p : prefs.getLastQueuePaths()) {
            AudioModel m = byPath.get(p);
            if (m != null) {
                restoredQueue.add(m);
            }
        }
        if (restoredQueue.isEmpty()) {
            restoredQueue.addAll(library);
        }

        int foundIdx = -1;
        for (int i = 0; i < restoredQueue.size(); i++) {
            if (restoredQueue.get(i).getPath().equals(lastPath)) {
                foundIdx = i;
                break;
            }
        }
        if (foundIdx < 0) {
            AudioModel target = byPath.get(lastPath);
            if (target != null) {
                restoredQueue.add(0, target);
                foundIdx = 0;
            } else {
                return;
            }
        }

        playbackQueue.clear();
        playbackQueue.addAll(restoredQueue);
        currentIndex = foundIdx;
        pendingRestorePath = lastPath;
        pendingRestorePositionMs = prefs.getLastPositionMs();
        notifyQueueChanged();
        notifyTrackChanged(getCurrentSong(), currentIndex);
    }

    public static int getDurationSafe() {
        AudioModel song = getCurrentSong();
        if (song != null && song.isLiveStream()) {
            return 0;
        }
        try {
            if (instance != null && prepared) {
                int dur = instance.getDuration();
                if (dur > 0) return dur;
            }
        } catch (IllegalStateException ignored) {
        }
        return song != null ? (int) song.getDurationMs() : 0;
    }

    public static synchronized void setLibrarySongs(List<AudioModel> songs) {
        librarySongs.clear();
        if (songs != null) {
            librarySongs.addAll(songs);
        }
    }

    public static synchronized ArrayList<AudioModel> getLibrarySongs() {
        return new ArrayList<>(librarySongs);
    }

    public static synchronized void setQueue(List<AudioModel> songs, int startIndex) {
        clearPendingRestorePosition();
        playbackQueue.clear();
        shuffleHistory.clear();
        if (songs != null) {
            playbackQueue.addAll(songs);
        }
        if (playbackQueue.isEmpty()) {
            currentIndex = -1;
        } else {
            currentIndex = Math.max(0, Math.min(startIndex, playbackQueue.size() - 1));
        }
        notifyQueueChanged();
    }

    public static synchronized ArrayList<AudioModel> getQueue() {
        return new ArrayList<>(playbackQueue);
    }

    public static synchronized AudioModel getCurrentSong() {
        if (currentIndex >= 0 && currentIndex < playbackQueue.size()) {
            return playbackQueue.get(currentIndex);
        }
        return null;
    }

    public static synchronized void addToQueue(AudioModel song) {
        if (song == null) return;
        playbackQueue.add(song);
        if (currentIndex < 0) {
            currentIndex = 0;
        }
        notifyQueueChanged();
    }

    public static synchronized void playNextInQueue(AudioModel song) {
        if (song == null) return;
        if (playbackQueue.isEmpty() || currentIndex < 0) {
            playbackQueue.add(song);
            currentIndex = 0;
        } else {
            int insertPos = Math.min(currentIndex + 1, playbackQueue.size());
            playbackQueue.add(insertPos, song);
        }
        notifyQueueChanged();
    }

    public static synchronized boolean removeFromQueue(int index) {
        if (index < 0 || index >= playbackQueue.size()) return false;
        if (index == currentIndex) return false;
        playbackQueue.remove(index);
        if (index < currentIndex) {
            currentIndex--;
        }
        notifyQueueChanged();
        return true;
    }

    public static synchronized boolean moveQueueItem(int fromIndex, int toIndex) {
        if (fromIndex < 0 || fromIndex >= playbackQueue.size()
                || toIndex < 0 || toIndex >= playbackQueue.size()
                || fromIndex == toIndex) {
            return false;
        }
        AudioModel moved = playbackQueue.remove(fromIndex);
        playbackQueue.add(toIndex, moved);
        if (currentIndex == fromIndex) {
            currentIndex = toIndex;
        } else if (fromIndex < currentIndex && toIndex >= currentIndex) {
            currentIndex--;
        } else if (fromIndex > currentIndex && toIndex <= currentIndex) {
            currentIndex++;
        }
        notifyQueueChanged();
        return true;
    }

    public static synchronized boolean removeSongByPath(String path) {
        if (path == null) return false;
        boolean removed = false;
        for (int i = playbackQueue.size() - 1; i >= 0; i--) {
            if (path.equals(playbackQueue.get(i).getPath())) {
                playbackQueue.remove(i);
                if (i < currentIndex) {
                    currentIndex--;
                } else if (i == currentIndex) {
                    if (currentIndex >= playbackQueue.size()) {
                        currentIndex = playbackQueue.size() - 1;
                    }
                }
                removed = true;
            }
        }
        if (playbackQueue.isEmpty()) {
            currentIndex = -1;
        }
        if (removed) {
            notifyQueueChanged();
        }
        return removed;
    }

    public static int getAbLoopStartMs() {
        return abLoopStartMs;
    }

    public static int getAbLoopEndMs() {
        return abLoopEndMs;
    }

    public static boolean isAbLoopActive() {
        return abLoopStartMs >= 0 && abLoopEndMs > abLoopStartMs;
    }

    public static void setAbLoopStartMs(int startMs) {
        abLoopStartMs = Math.max(0, startMs);
        abLoopEndMs = -1;
    }

    public static void setAbLoopEndMs(int endMs) {
        if (abLoopStartMs >= 0 && endMs > abLoopStartMs + 500) {
            abLoopEndMs = endMs;
        }
    }

    public static void clearAbLoop() {
        abLoopStartMs = -1;
        abLoopEndMs = -1;
    }

    public static synchronized void pushShuffleHistory(int index) {
        if (index >= 0 && index < playbackQueue.size()) {
            shuffleHistory.add(index);
            while (shuffleHistory.size() > 50) {
                shuffleHistory.remove(0);
            }
        }
    }

    public static synchronized int popShuffleHistory() {
        while (!shuffleHistory.isEmpty()) {
            int prev = shuffleHistory.remove(shuffleHistory.size() - 1);
            if (prev >= 0 && prev < playbackQueue.size() && prev != currentIndex) {
                return prev;
            }
        }
        return -1;
    }

    public static boolean isStopAfterCurrentTrack() {
        return stopAfterCurrentTrack;
    }

    public static void setStopAfterCurrentTrack(boolean value) {
        stopAfterCurrentTrack = value;
        if (value) {
            sleepTimerEndElapsedMs = 0L;
        }
        notifySleepTimerUpdated();
    }

    public static long getSleepTimerEndElapsedMs() {
        return sleepTimerEndElapsedMs;
    }

    public static void setSleepTimerEndElapsedMs(long elapsedMs) {
        sleepTimerEndElapsedMs = elapsedMs;
        if (elapsedMs > 0L) {
            stopAfterCurrentTrack = false;
        }
        notifySleepTimerUpdated();
    }

    public static long getRemainingSleepMillis() {
        if (sleepTimerEndElapsedMs <= 0L) return 0L;
        long remaining = sleepTimerEndElapsedMs - android.os.SystemClock.elapsedRealtime();
        return Math.max(0L, remaining);
    }

    // Audio Effects (Equalizer & BassBoost)
    public static synchronized void initOrApplyAudioEffects(Context context) {
        MediaPlayer mp = getInstance();
        int sessionId;
        try {
            sessionId = mp.getAudioSessionId();
        } catch (Exception e) {
            return;
        }
        if (sessionId == 0) return;

        if (audioFxSessionId != sessionId) {
            releaseAudioEffects();
            try {
                equalizer = new Equalizer(0, sessionId);
                bassBoost = new BassBoost(0, sessionId);
                audioFxSessionId = sessionId;
            } catch (Exception e) {
                releaseAudioEffects();
                return;
            }
        }

        MusicPreferences prefs = new MusicPreferences(context);
        boolean enabled = prefs.isEqEnabled();
        try {
            if (equalizer != null) {
                equalizer.setEnabled(enabled);
                short numBands = equalizer.getNumberOfBands();
                int preset = prefs.getEqPreset();
                if (preset >= 0 && preset < equalizer.getNumberOfPresets()) {
                    equalizer.usePreset((short) preset);
                } else {
                    short[] saved = prefs.getEqBandLevels(numBands);
                    if (saved != null) {
                        for (short i = 0; i < numBands; i++) {
                            equalizer.setBandLevel(i, saved[i]);
                        }
                    }
                }
            }
            if (bassBoost != null && bassBoost.getStrengthSupported()) {
                bassBoost.setEnabled(enabled);
                int strength = Math.max(0, Math.min(1000, prefs.getBassStrength()));
                bassBoost.setStrength((short) strength);
            }
        } catch (Exception ignored) {
        }
    }

    public static synchronized Equalizer getEqualizer() {
        return equalizer;
    }

    public static synchronized BassBoost getBassBoost() {
        return bassBoost;
    }

    public static synchronized void releaseAudioEffects() {
        try {
            if (equalizer != null) {
                equalizer.release();
            }
        } catch (Exception ignored) {
        }
        try {
            if (bassBoost != null) {
                bassBoost.release();
            }
        } catch (Exception ignored) {
        }
        equalizer = null;
        bassBoost = null;
        audioFxSessionId = -1;
    }

    // Listener management
    public static void addListener(PlaybackListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public static void removeListener(PlaybackListener listener) {
        listeners.remove(listener);
    }

    private static void postToMain(Runnable runnable) {
        try {
            Looper mainLooper = Looper.getMainLooper();
            if (mainLooper == null) return;
            if (mainHandler == null) {
                mainHandler = new Handler(mainLooper);
            }
            mainHandler.post(runnable);
        } catch (RuntimeException ignored) {
        }
    }

    public static void notifyTrackChanged(AudioModel song, int index) {
        postToMain(() -> {
            for (PlaybackListener l : listeners) {
                l.onTrackChanged(song, index);
            }
        });
    }

    public static void notifyPlaybackStateChanged(boolean playing) {
        postToMain(() -> {
            for (PlaybackListener l : listeners) {
                l.onPlaybackStateChanged(playing);
            }
        });
    }

    public static void notifyQueueChanged() {
        postToMain(() -> {
            for (PlaybackListener l : listeners) {
                l.onQueueChanged();
            }
        });
    }

    public static void notifySleepTimerUpdated() {
        long rem = getRemainingSleepMillis();
        boolean endTrack = stopAfterCurrentTrack;
        postToMain(() -> {
            for (PlaybackListener l : listeners) {
                l.onSleepTimerUpdated(rem, endTrack);
            }
        });
    }

    public static void notifyPlaybackError(String message) {
        postToMain(() -> {
            for (PlaybackListener l : listeners) {
                l.onPlaybackError(message);
            }
        });
    }
}
