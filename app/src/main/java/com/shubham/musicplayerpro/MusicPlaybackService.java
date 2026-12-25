package com.shubham.musicplayerpro;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Random;

public class MusicPlaybackService extends Service implements
        MediaPlayer.OnCompletionListener,
        MediaPlayer.OnPreparedListener,
        MediaPlayer.OnInfoListener,
        MediaPlayer.OnErrorListener,
        AudioManager.OnAudioFocusChangeListener {

    public static final String ACTION_PLAY_INDEX = "com.shubham.musicplayerpro.ACTION_PLAY_INDEX";
    public static final String ACTION_TOGGLE_PLAY_PAUSE = "com.shubham.musicplayerpro.ACTION_TOGGLE";
    public static final String ACTION_NEXT = "com.shubham.musicplayerpro.ACTION_NEXT";
    public static final String ACTION_PREVIOUS = "com.shubham.musicplayerpro.ACTION_PREVIOUS";
    public static final String ACTION_SEEK = "com.shubham.musicplayerpro.ACTION_SEEK";
    public static final String ACTION_STOP = "com.shubham.musicplayerpro.ACTION_STOP";
    public static final String ACTION_SET_SPEED = "com.shubham.musicplayerpro.ACTION_SET_SPEED";
    public static final String ACTION_SET_SLEEP_TIMER = "com.shubham.musicplayerpro.ACTION_SET_SLEEP_TIMER";
    public static final String ACTION_REFRESH_AB_LOOP = "com.shubham.musicplayerpro.ACTION_REFRESH_AB_LOOP";
    public static final String EXTRA_INDEX = "extra_index";
    public static final String EXTRA_SEEK_POS = "extra_seek_pos";
    public static final String EXTRA_SPEED = "extra_speed";
    public static final String EXTRA_SLEEP_MINUTES = "extra_sleep_minutes";
    public static final String EXTRA_SLEEP_END_TRACK = "extra_sleep_end_track";

    private static final String CHANNEL_ID = "music_playback_channel";
    private static final int NOTIFICATION_ID = 1001;

    private AudioManager audioManager;
    private AudioFocusRequest audioFocusRequest;
    private MediaSession mediaSession;
    private MusicPreferences prefs;
    private final Random random = new Random();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean resumeOnFocusGain = false;
    private boolean noisyReceiverRegistered = false;
    private Bitmap currentArtBitmap;
    private String currentArtPath;
    private long trackStartedElapsedMs = 0L;
    private long listeningSegmentStartMs = 0L;
    private AudioModel preparingSong = null;

    private final Runnable abLoopRunnable = new Runnable() {
        @Override
        public void run() {
            if (!MyMediaPlayer.isPlaying() || !MyMediaPlayer.isAbLoopActive()) {
                return;
            }
            int pos = MyMediaPlayer.getCurrentPositionSafe();
            if (pos >= MyMediaPlayer.getAbLoopEndMs()) {
                seekPlayback(MyMediaPlayer.getAbLoopStartMs());
            }
            handler.postDelayed(this, 150L);
        }
    };

    private final Runnable crossfadeRunnable = new Runnable() {
        @Override
        public void run() {
            if (!MyMediaPlayer.isPlaying()) return;
            int crossfadeSec = prefs.getCrossfadeSeconds();
            if (crossfadeSec <= 0) {
                setPlayerVolumeSafe(1.0f);
                return;
            }
            int crossfadeMs = crossfadeSec * 1000;
            int fadeInMs = Math.min(crossfadeMs, 1800);
            long elapsedSinceStart = SystemClock.elapsedRealtime() - trackStartedElapsedMs;
            int dur = MyMediaPlayer.getDurationSafe();
            int pos = MyMediaPlayer.getCurrentPositionSafe();

            float vol = 1.0f;
            if (elapsedSinceStart < fadeInMs) {
                vol = Math.max(0.08f, elapsedSinceStart / (float) fadeInMs);
            } else if (dur > crossfadeMs * 2 && (dur - pos) <= crossfadeMs) {
                vol = Math.max(0.05f, (dur - pos) / (float) crossfadeMs);
            }
            setPlayerVolumeSafe(vol);
            handler.postDelayed(this, 120L);
        }
    };

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) {
                if (MyMediaPlayer.isPlaying()) {
                    pausePlayback();
                }
            }
        }
    };

    private final Runnable sleepTimerRunnable = new Runnable() {
        @Override
        public void run() {
            long endMs = MyMediaPlayer.getSleepTimerEndElapsedMs();
            if (endMs <= 0L) {
                return;
            }
            long remaining = endMs - SystemClock.elapsedRealtime();
            if (remaining <= 0L) {
                MyMediaPlayer.setSleepTimerEndElapsedMs(0L);
                if (MyMediaPlayer.isPlaying()) {
                    pausePlayback();
                }
                MyMediaPlayer.notifySleepTimerUpdated();
            } else {
                MyMediaPlayer.notifySleepTimerUpdated();
                handler.postDelayed(this, 1000L);
            }
        }
    };

    public static void startAction(Context context, String action) {
        Intent intent = new Intent(context, MusicPlaybackService.class);
        intent.setAction(action);
        dispatchServiceIntent(context, intent);
    }

    public static void playIndex(Context context, int index) {
        Intent intent = new Intent(context, MusicPlaybackService.class);
        intent.setAction(ACTION_PLAY_INDEX);
        intent.putExtra(EXTRA_INDEX, index);
        dispatchServiceIntent(context, intent);
    }

    public static void seekTo(Context context, int positionMs) {
        Intent intent = new Intent(context, MusicPlaybackService.class);
        intent.setAction(ACTION_SEEK);
        intent.putExtra(EXTRA_SEEK_POS, positionMs);
        context.startService(intent);
    }

    public static void setSpeed(Context context, float speed) {
        Intent intent = new Intent(context, MusicPlaybackService.class);
        intent.setAction(ACTION_SET_SPEED);
        intent.putExtra(EXTRA_SPEED, speed);
        context.startService(intent);
    }

    public static void setSleepTimer(Context context, int minutes, boolean endOfTrack) {
        Intent intent = new Intent(context, MusicPlaybackService.class);
        intent.setAction(ACTION_SET_SLEEP_TIMER);
        intent.putExtra(EXTRA_SLEEP_MINUTES, minutes);
        intent.putExtra(EXTRA_SLEEP_END_TRACK, endOfTrack);
        context.startService(intent);
    }

    private static void dispatchServiceIntent(Context context, Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(context, intent);
        } else {
            context.startService(intent);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new MusicPreferences(this);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        createNotificationChannel();
        initMediaSession();
        registerNoisyReceiver();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || intent.getAction() == null) {
            return START_NOT_STICKY;
        }

        String action = intent.getAction();
        switch (action) {
            case ACTION_PLAY_INDEX:
                ensureForegroundStub();
                int idx = intent.getIntExtra(EXTRA_INDEX, MyMediaPlayer.currentIndex);
                playTrackAtIndex(idx);
                break;
            case ACTION_TOGGLE_PLAY_PAUSE:
                ensureForegroundStub();
                togglePlayPause();
                break;
            case ACTION_NEXT:
                ensureForegroundStub();
                playNextTrack(true);
                break;
            case ACTION_PREVIOUS:
                ensureForegroundStub();
                playPreviousTrack();
                break;
            case ACTION_SEEK:
                int pos = intent.getIntExtra(EXTRA_SEEK_POS, 0);
                seekPlayback(pos);
                break;
            case ACTION_SET_SPEED:
                float speed = intent.getFloatExtra(EXTRA_SPEED, 1.0f);
                prefs.setPlaybackSpeed(speed);
                applySpeedIfPlaying();
                updateMediaSessionState();
                break;
            case ACTION_SET_SLEEP_TIMER:
                int mins = intent.getIntExtra(EXTRA_SLEEP_MINUTES, 0);
                boolean endTrack = intent.getBooleanExtra(EXTRA_SLEEP_END_TRACK, false);
                configureSleepTimer(mins, endTrack);
                break;
            case ACTION_REFRESH_AB_LOOP:
                startAbLoopMonitorIfActive();
                break;
            case ACTION_STOP:
                stopPlaybackAndService();
                break;
        }
        return START_NOT_STICKY;
    }

    private void ensureForegroundStub() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void playTrackAtIndex(int index) {
        commitListeningSegment();
        MyMediaPlayer.clearAbLoop();
        handler.removeCallbacks(abLoopRunnable);
        ArrayList<AudioModel> queue = MyMediaPlayer.getQueue();
        if (queue.isEmpty()) {
            stopPlaybackAndService();
            return;
        }
        if (index < 0 || index >= queue.size()) {
            index = 0;
        }
        MyMediaPlayer.currentIndex = index;
        AudioModel song = queue.get(index);

        if (!requestAudioFocus()) {
            MyMediaPlayer.notifyPlaybackError("Unable to acquire audio focus");
            return;
        }

        MediaPlayer mp = MyMediaPlayer.getInstance();
        MyMediaPlayer.setPrepared(false);
        MyMediaPlayer.setBuffering(false);
        preparingSong = song;
        try {
            mp.reset();
            mp.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mp.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build());
            } else {
                mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            }
            mp.setOnCompletionListener(this);
            mp.setOnPreparedListener(this);
            mp.setOnInfoListener(this);
            mp.setOnErrorListener(this);
            mp.setDataSource(song.getPath());

            if (song.isRemoteUrl()) {
                MyMediaPlayer.setBuffering(true);
                loadArtAsyncForNotification(song);
                updateMediaSessionMetadata(song);
                updateNotification();
                MyMediaPlayer.notifyTrackChanged(song, index);
                MyMediaPlayer.notifyPlaybackStateChanged(false);
                mp.prepareAsync();
            } else {
                mp.prepare();
                onPrepared(mp);
            }
        } catch (Exception e) {
            MyMediaPlayer.setPrepared(false);
            MyMediaPlayer.setBuffering(false);
            preparingSong = null;
            MyMediaPlayer.notifyPlaybackError("Cannot play: " + song.getTitle());
            MyMediaPlayer.notifyPlaybackStateChanged(false);
        }
    }

    @Override
    public void onPrepared(MediaPlayer mp) {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        if (song == null || preparingSong == null || !song.getPath().equals(preparingSong.getPath())) {
            return;
        }
        preparingSong = null;
        MyMediaPlayer.setBuffering(false);
        MyMediaPlayer.setPrepared(true);

        if (!song.isRemoteUrl()) {
            int restorePos = MyMediaPlayer.consumePendingRestorePosition(song.getPath());
            if (restorePos > 0 && restorePos < mp.getDuration()) {
                mp.seekTo(restorePos);
            }
        } else {
            MyMediaPlayer.clearPendingRestorePosition();
        }

        MyMediaPlayer.initOrApplyAudioEffects(this);
        trackStartedElapsedMs = SystemClock.elapsedRealtime();
        if (!song.isLiveStream() && prefs.getCrossfadeSeconds() > 0) {
            setPlayerVolumeSafe(0.08f);
        } else {
            setPlayerVolumeSafe(1.0f);
        }
        mp.start();
        listeningSegmentStartMs = SystemClock.elapsedRealtime();
        applySpeedIfPlaying();
        if (!song.isLiveStream()) {
            startCrossfadeMonitorIfEnabled();
            startAbLoopMonitorIfActive();
        }

        prefs.incrementPlayCount();
        if (!song.isRemoteUrl()) {
            prefs.recordSongPlayStats(song.getPath());
            prefs.recordRecentlyPlayed(song.getPath());
        }
        persistCurrentPlaybackState();
        loadArtAsyncForNotification(song);
        updateMediaSessionMetadata(song);
        updateMediaSessionState();
        updateNotification();
        MusicWidgetProvider.updateWidgets(this, currentArtBitmap);

        MyMediaPlayer.notifyTrackChanged(song, MyMediaPlayer.currentIndex);
        MyMediaPlayer.notifyPlaybackStateChanged(true);
    }

    @Override
    public boolean onInfo(MediaPlayer mp, int what, int extra) {
        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) {
            MyMediaPlayer.setBuffering(true);
            MyMediaPlayer.notifyPlaybackStateChanged(MyMediaPlayer.isPlaying());
        } else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) {
            MyMediaPlayer.setBuffering(false);
            MyMediaPlayer.notifyPlaybackStateChanged(MyMediaPlayer.isPlaying());
        }
        return false;
    }

    private void togglePlayPause() {
        if (!MyMediaPlayer.isPrepared()) {
            if (MyMediaPlayer.getCurrentSong() != null) {
                playTrackAtIndex(MyMediaPlayer.currentIndex);
            } else {
                stopPlaybackAndService();
            }
            return;
        }

        if (MyMediaPlayer.isPlaying()) {
            pausePlayback();
        } else {
            resumePlayback();
        }
    }

    private void pausePlayback() {
        commitListeningSegment();
        try {
            MediaPlayer mp = MyMediaPlayer.getInstance();
            if (MyMediaPlayer.isPrepared() && mp.isPlaying()) {
                mp.pause();
            }
        } catch (IllegalStateException ignored) {
        }
        resumeOnFocusGain = false;
        handler.removeCallbacks(crossfadeRunnable);
        handler.removeCallbacks(abLoopRunnable);
        setPlayerVolumeSafe(1.0f);
        persistCurrentPlaybackState();
        updateMediaSessionState();
        updateNotification();
        MusicWidgetProvider.updateWidgets(this, currentArtBitmap);
        MyMediaPlayer.notifyPlaybackStateChanged(false);
    }

    private void resumePlayback() {
        if (!requestAudioFocus()) {
            return;
        }
        try {
            MediaPlayer mp = MyMediaPlayer.getInstance();
            if (MyMediaPlayer.isPrepared()) {
                setPlayerVolumeSafe(1.0f);
                mp.start();
                listeningSegmentStartMs = SystemClock.elapsedRealtime();
                applySpeedIfPlaying();
                startCrossfadeMonitorIfEnabled();
                startAbLoopMonitorIfActive();
                updateMediaSessionState();
                updateNotification();
                MusicWidgetProvider.updateWidgets(this, currentArtBitmap);
                MyMediaPlayer.notifyPlaybackStateChanged(true);
            } else if (MyMediaPlayer.getCurrentSong() != null) {
                playTrackAtIndex(MyMediaPlayer.currentIndex);
            }
        } catch (IllegalStateException ignored) {
        }
    }

    private void playNextTrack(boolean fromUser) {
        ArrayList<AudioModel> queue = MyMediaPlayer.getQueue();
        if (queue.isEmpty()) return;

        int repeatMode = prefs.getRepeatMode();
        if (!fromUser && repeatMode == MusicPreferences.REPEAT_ONE) {
            playTrackAtIndex(MyMediaPlayer.currentIndex);
            return;
        }

        int size = queue.size();
        int nextIndex;
        if (prefs.isShuffleEnabled() && size > 1) {
            MyMediaPlayer.pushShuffleHistory(MyMediaPlayer.currentIndex);
            do {
                nextIndex = random.nextInt(size);
            } while (nextIndex == MyMediaPlayer.currentIndex);
        } else if (MyMediaPlayer.currentIndex < size - 1) {
            nextIndex = MyMediaPlayer.currentIndex + 1;
        } else if (repeatMode == MusicPreferences.REPEAT_ALL || fromUser) {
            if (!fromUser && repeatMode == MusicPreferences.REPEAT_OFF) {
                pausePlayback();
                seekPlayback(0);
                return;
            }
            nextIndex = 0;
        } else {
            pausePlayback();
            seekPlayback(0);
            return;
        }

        playTrackAtIndex(nextIndex);
    }

    private void playPreviousTrack() {
        ArrayList<AudioModel> queue = MyMediaPlayer.getQueue();
        if (queue.isEmpty()) return;

        // If more than 3 seconds played, restart current track
        if (MyMediaPlayer.getCurrentPositionSafe() > 3000) {
            seekPlayback(0);
            if (!MyMediaPlayer.isPlaying()) {
                resumePlayback();
            }
            return;
        }

        int prevIndex;
        if (prefs.isShuffleEnabled()) {
            int fromHistory = MyMediaPlayer.popShuffleHistory();
            if (fromHistory >= 0) {
                prevIndex = fromHistory;
            } else {
                prevIndex = MyMediaPlayer.currentIndex > 0 ? MyMediaPlayer.currentIndex - 1 : queue.size() - 1;
            }
        } else if (MyMediaPlayer.currentIndex > 0) {
            prevIndex = MyMediaPlayer.currentIndex - 1;
        } else {
            prevIndex = queue.size() - 1;
        }

        playTrackAtIndex(prevIndex);
    }

    private void seekPlayback(int positionMs) {
        try {
            MediaPlayer mp = MyMediaPlayer.getInstance();
            if (MyMediaPlayer.isPrepared()) {
                int clamped = Math.max(0, Math.min(positionMs, MyMediaPlayer.getDurationSafe()));
                mp.seekTo(clamped);
                persistCurrentPlaybackState();
                updateMediaSessionState();
            }
        } catch (IllegalStateException ignored) {
        }
    }

    private void applySpeedIfPlaying() {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        if (song != null && song.isLiveStream()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && MyMediaPlayer.isPrepared()) {
            try {
                MediaPlayer mp = MyMediaPlayer.getInstance();
                if (mp.isPlaying()) {
                    float speed = prefs.getPlaybackSpeed();
                    PlaybackParams params = mp.getPlaybackParams();
                    params.setSpeed(speed);
                    mp.setPlaybackParams(params);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void configureSleepTimer(int minutes, boolean endOfTrack) {
        handler.removeCallbacks(sleepTimerRunnable);
        if (endOfTrack) {
            MyMediaPlayer.setStopAfterCurrentTrack(true);
            return;
        }
        MyMediaPlayer.setStopAfterCurrentTrack(false);
        if (minutes <= 0) {
            MyMediaPlayer.setSleepTimerEndElapsedMs(0L);
        } else {
            long endMs = SystemClock.elapsedRealtime() + (minutes * 60_000L);
            MyMediaPlayer.setSleepTimerEndElapsedMs(endMs);
            handler.post(sleepTimerRunnable);
        }
    }

    private void stopPlaybackAndService() {
        commitListeningSegment();
        handler.removeCallbacks(sleepTimerRunnable);
        handler.removeCallbacks(crossfadeRunnable);
        handler.removeCallbacks(abLoopRunnable);
        setPlayerVolumeSafe(1.0f);
        persistCurrentPlaybackState();
        MyMediaPlayer.setSleepTimerEndElapsedMs(0L);
        MyMediaPlayer.setStopAfterCurrentTrack(false);
        try {
            MediaPlayer mp = MyMediaPlayer.getInstance();
            if (MyMediaPlayer.isPrepared() && mp.isPlaying()) {
                mp.pause();
            }
        } catch (IllegalStateException ignored) {
        }
        abandonAudioFocus();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        MusicWidgetProvider.updateWidgets(this, null);
        MyMediaPlayer.notifyPlaybackStateChanged(false);
        stopSelf();
    }

    private void persistCurrentPlaybackState() {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        if (song == null || song.isRemoteUrl()) return;
        ArrayList<String> queuePaths = new ArrayList<>();
        for (AudioModel item : MyMediaPlayer.getQueue()) {
            if (!item.isRemoteUrl()) {
                queuePaths.add(item.getPath());
            }
        }
        prefs.savePlaybackState(song.getPath(), MyMediaPlayer.getCurrentPositionSafe(), queuePaths);
    }

    @Override
    public void onCompletion(MediaPlayer mp) {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        if (song != null && song.isLiveStream()) {
            pausePlayback();
            return;
        }
        if (MyMediaPlayer.isStopAfterCurrentTrack()) {
            MyMediaPlayer.setStopAfterCurrentTrack(false);
            pausePlayback();
            seekPlayback(0);
            return;
        }
        playNextTrack(false);
    }

    @Override
    public boolean onError(MediaPlayer mp, int what, int extra) {
        MyMediaPlayer.setPrepared(false);
        MyMediaPlayer.setBuffering(false);
        preparingSong = null;
        MyMediaPlayer.notifyPlaybackError("Playback error (" + what + ")");
        MyMediaPlayer.notifyPlaybackStateChanged(false);
        return true;
    }

    @Override
    public void onAudioFocusChange(int focusChange) {
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_LOSS:
                resumeOnFocusGain = false;
                if (MyMediaPlayer.isPlaying()) {
                    pausePlayback();
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                if (MyMediaPlayer.isPlaying()) {
                    resumeOnFocusGain = true;
                    pausePlayback();
                }
                break;
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                try {
                    if (MyMediaPlayer.isPrepared()) {
                        MyMediaPlayer.getInstance().setVolume(0.25f, 0.25f);
                    }
                } catch (Exception ignored) {
                }
                break;
            case AudioManager.AUDIOFOCUS_GAIN:
                try {
                    if (MyMediaPlayer.isPrepared()) {
                        MyMediaPlayer.getInstance().setVolume(1.0f, 1.0f);
                    }
                } catch (Exception ignored) {
                }
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false;
                    resumePlayback();
                }
                break;
        }
    }

    private boolean requestAudioFocus() {
        if (audioManager == null) return true;
        int res;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (audioFocusRequest == null) {
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build();
                audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(attrs)
                        .setAcceptsDelayedFocusGain(true)
                        .setOnAudioFocusChangeListener(this)
                        .build();
            }
            res = audioManager.requestAudioFocus(audioFocusRequest);
        } else {
            res = audioManager.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
        return res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonAudioFocus() {
        if (audioManager == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (audioFocusRequest != null) {
                audioManager.abandonAudioFocusRequest(audioFocusRequest);
            }
        } else {
            audioManager.abandonAudioFocus(this);
        }
    }

    private void initMediaSession() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            mediaSession = new MediaSession(this, "MusicPlayerProSession");
            mediaSession.setCallback(new MediaSession.Callback() {
                @Override
                public void onPlay() {
                    resumePlayback();
                }

                @Override
                public void onPause() {
                    pausePlayback();
                }

                @Override
                public void onSkipToNext() {
                    playNextTrack(true);
                }

                @Override
                public void onSkipToPrevious() {
                    playPreviousTrack();
                }

                @Override
                public void onSeekTo(long pos) {
                    seekPlayback((int) pos);
                }

                @Override
                public void onStop() {
                    stopPlaybackAndService();
                }
            });
            mediaSession.setActive(true);
        }
    }

    private void updateMediaSessionMetadata(AudioModel song) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP || mediaSession == null || song == null) {
            return;
        }
        MediaMetadata.Builder builder = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, song.getTitle())
                .putString(MediaMetadata.METADATA_KEY_ARTIST, song.getArtist())
                .putString(MediaMetadata.METADATA_KEY_ALBUM, song.getAlbum())
                .putLong(MediaMetadata.METADATA_KEY_DURATION, MyMediaPlayer.getDurationSafe());

        if (currentArtBitmap != null && song.getPath().equals(currentArtPath)) {
            builder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, currentArtBitmap);
        }
        mediaSession.setMetadata(builder.build());
    }

    private void updateMediaSessionState() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP || mediaSession == null) {
            return;
        }
        boolean playing = MyMediaPlayer.isPlaying();
        int state = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        long actions = PlaybackState.ACTION_PLAY
                | PlaybackState.ACTION_PAUSE
                | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT
                | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO
                | PlaybackState.ACTION_STOP;
        float speed = playing ? prefs.getPlaybackSpeed() : 0f;

        PlaybackState.Builder builder = new PlaybackState.Builder()
                .setActions(actions)
                .setState(state, MyMediaPlayer.getCurrentPositionSafe(), speed);
        mediaSession.setPlaybackState(builder.build());
    }

    private void loadArtAsyncForNotification(AudioModel song) {
        if (song == null) return;
        if (song.getPath().equals(currentArtPath) && currentArtBitmap != null) {
            return;
        }
        currentArtPath = song.getPath();
        currentArtBitmap = null;
        new Thread(() -> {
            Bitmap bmp = AlbumArtLoader.loadSync(getApplicationContext(), song, 256);
            handler.post(() -> {
                AudioModel active = MyMediaPlayer.getCurrentSong();
                if (active != null && active.getPath().equals(song.getPath())) {
                    currentArtBitmap = bmp;
                    updateMediaSessionMetadata(song);
                    updateNotification();
                    MusicWidgetProvider.updateWidgets(MusicPlaybackService.this, currentArtBitmap);
                }
            });
        }).start();
    }

    private void startCrossfadeMonitorIfEnabled() {
        handler.removeCallbacks(crossfadeRunnable);
        if (prefs.getCrossfadeSeconds() > 0 && MyMediaPlayer.isPlaying()) {
            handler.post(crossfadeRunnable);
        }
    }

    private void startAbLoopMonitorIfActive() {
        handler.removeCallbacks(abLoopRunnable);
        if (MyMediaPlayer.isAbLoopActive() && MyMediaPlayer.isPlaying()) {
            handler.post(abLoopRunnable);
        }
    }

    private void commitListeningSegment() {
        if (listeningSegmentStartMs > 0L) {
            long delta = SystemClock.elapsedRealtime() - listeningSegmentStartMs;
            listeningSegmentStartMs = 0L;
            if (delta > 1000L && delta < 6 * 3600_000L) {
                prefs.addListeningDurationMs(delta);
            }
        }
    }

    private void setPlayerVolumeSafe(float volume) {
        try {
            if (MyMediaPlayer.isPrepared()) {
                float v = Math.max(0.0f, Math.min(1.0f, volume));
                MyMediaPlayer.getInstance().setVolume(v, v);
            }
        } catch (Exception ignored) {
        }
    }

    private void updateNotification() {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification());
        }
    }

    private Notification buildNotification() {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        String title = song != null ? song.getTitle() : getString(R.string.app_name);
        String artist = song != null ? song.getArtist() : "";
        boolean playing = MyMediaPlayer.isPlaying();

        int immutableFlag = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0;

        Intent openIntent = new Intent(this, song != null ? MusicPlayerActivity.class : MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | immutableFlag);

        PendingIntent prevPending = createServicePendingIntent(ACTION_PREVIOUS, 1, immutableFlag);
        PendingIntent playPausePending = createServicePendingIntent(ACTION_TOGGLE_PLAY_PAUSE, 2, immutableFlag);
        PendingIntent nextPending = createServicePendingIntent(ACTION_NEXT, 3, immutableFlag);
        PendingIntent stopPending = createServicePendingIntent(ACTION_STOP, 4, immutableFlag);

        int playPauseIcon = playing ? R.drawable.ic_pause : R.drawable.ic_play_arrow;
        String playPauseLabel = playing ? "Pause" : "Play";

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(this, CHANNEL_ID)
                    : new Notification.Builder(this);

            builder.setSmallIcon(R.drawable.ic_music_note)
                    .setContentTitle(title)
                    .setContentText(artist)
                    .setContentIntent(contentIntent)
                    .setOngoing(playing)
                    .setOnlyAlertOnce(true)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .addAction(R.drawable.ic_baseline_skip_previous_24, "Previous", prevPending)
                    .addAction(playPauseIcon, playPauseLabel, playPausePending)
                    .addAction(R.drawable.ic_baseline_skip_next_24, "Next", nextPending)
                    .addAction(R.drawable.ic_close, "Close", stopPending);

            if (currentArtBitmap != null) {
                builder.setLargeIcon(currentArtBitmap);
            }
            if (mediaSession != null) {
                Notification.MediaStyle style = new Notification.MediaStyle()
                        .setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2);
                builder.setStyle(style);
            }
            return builder.build();
        }

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_music_note)
                .setContentTitle(title)
                .setContentText(artist)
                .setContentIntent(contentIntent)
                .setOngoing(playing)
                .setOnlyAlertOnce(true)
                .addAction(R.drawable.ic_baseline_skip_previous_24, "Previous", prevPending)
                .addAction(playPauseIcon, playPauseLabel, playPausePending)
                .addAction(R.drawable.ic_baseline_skip_next_24, "Next", nextPending)
                .build();
    }

    private PendingIntent createServicePendingIntent(String action, int requestCode, int immutableFlag) {
        Intent intent = new Intent(this, MusicPlaybackService.class);
        intent.setAction(action);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return PendingIntent.getForegroundService(this, requestCode, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | immutableFlag);
        }
        return PendingIntent.getService(this, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | immutableFlag);
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Music Playback",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Controls for active music playback");
            channel.setShowBadge(false);
            NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager != null) {
                manager.createNotificationChannel(channel);
            }
        }
    }

    private void registerNoisyReceiver() {
        if (!noisyReceiverRegistered) {
            IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(noisyReceiver, filter);
            }
            noisyReceiverRegistered = true;
        }
    }

    @Override
    public void onDestroy() {
        commitListeningSegment();
        handler.removeCallbacks(sleepTimerRunnable);
        handler.removeCallbacks(crossfadeRunnable);
        handler.removeCallbacks(abLoopRunnable);
        if (noisyReceiverRegistered) {
            try {
                unregisterReceiver(noisyReceiver);
            } catch (Exception ignored) {
            }
            noisyReceiverRegistered = false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
            mediaSession = null;
        }
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
