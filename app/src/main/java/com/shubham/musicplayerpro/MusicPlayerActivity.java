package com.shubham.musicplayerpro;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.RangeSlider;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MusicPlayerActivity extends AppCompatActivity implements
        MyMediaPlayer.PlaybackListener,
        SensorEventListener {

    private View playerRoot;
    private View albumArtCard;
    private TextView titleTv;
    private TextView artistAlbumTv;
    private TextView currentTimeTv;
    private TextView totalTimeTv;
    private TextView sleepTimerBadge;
    private TextView labelSleepTimer;
    private TextView labelSpeed;
    private TextView abLoopBtn;

    private SeekBar seekBar;
    private ImageButton backBtn;
    private ImageButton drivingModeBtn;
    private ImageButton favoriteBtn;
    private ImageButton queueBtn;
    private ImageButton shuffleBtn;
    private ImageButton previousBtn;
    private ImageButton pausePlayBtn;
    private ImageButton nextBtn;
    private ImageButton repeatBtn;
    private ImageButton replay10Btn;
    private ImageButton forward10Btn;
    private ImageView musicIcon;
    private ImageView iconSleepTimer;

    private LinearLayout actionEqualizer;
    private LinearLayout actionSleepTimer;
    private LinearLayout actionSpeed;
    private LinearLayout actionLyrics;
    private LinearLayout actionCutter;
    private LinearLayout actionAddPlaylist;

    private MusicPreferences prefs;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private boolean isUserSeeking = false;
    private int artSizePx;

    private QueueAdapter activeQueueAdapter;
    private LyricsAdapter activeLyricsAdapter;
    private RecyclerView activeLyricsRecycler;
    private ArrayList<LyricsHelper.LyricsLine> activeSyncedLines;

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private long lastShakeElapsedMs = 0L;

    private final Runnable progressRunnable = new Runnable() {
        @Override
        public void run() {
            AudioModel active = MyMediaPlayer.getCurrentSong();
            if (active != null && active.isLiveStream()) {
                if (MyMediaPlayer.isPlaying()) {
                    uiHandler.postDelayed(this, 500L);
                }
                return;
            }
            int pos = MyMediaPlayer.getCurrentPositionSafe();
            int dur = MyMediaPlayer.getDurationSafe();
            if (!isUserSeeking) {
                if (dur > 0 && seekBar.getMax() != dur) {
                    seekBar.setMax(dur);
                    totalTimeTv.setText(TimeUtils.formatDuration(dur));
                }
                seekBar.setProgress(pos);
                currentTimeTv.setText(TimeUtils.formatDuration(pos));
            }
            if (activeLyricsAdapter != null && activeSyncedLines != null && !activeSyncedLines.isEmpty()) {
                int lineIdx = LyricsHelper.findActiveLineIndex(activeSyncedLines, pos);
                if (activeLyricsAdapter.setActiveIndex(lineIdx) && lineIdx >= 0 && activeLyricsRecycler != null) {
                    activeLyricsRecycler.smoothScrollToPosition(lineIdx);
                }
            }
            if (MyMediaPlayer.isPlaying()) {
                uiHandler.postDelayed(this, 250L);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_music_player);
        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }
        playerRoot = findViewById(R.id.player_root);
        EdgeToEdgeHelper.apply(this, playerRoot);

        prefs = new MusicPreferences(this);
        artSizePx = (int) (250 * getResources().getDisplayMetrics().density);
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }

        bindViews();
        setupListeners();
        setupSwipeGesture();
        refreshAllUI();
    }

    private void bindViews() {
        albumArtCard = findViewById(R.id.album_art_card);
        titleTv = findViewById(R.id.song_title);
        artistAlbumTv = findViewById(R.id.song_artist_album);
        currentTimeTv = findViewById(R.id.current_time);
        totalTimeTv = findViewById(R.id.total_time);
        sleepTimerBadge = findViewById(R.id.sleep_timer_badge);
        labelSleepTimer = findViewById(R.id.label_sleep_timer);
        labelSpeed = findViewById(R.id.label_speed);
        abLoopBtn = findViewById(R.id.btn_ab_loop);

        seekBar = findViewById(R.id.seek_bar);
        backBtn = findViewById(R.id.btn_back);
        drivingModeBtn = findViewById(R.id.btn_driving_mode);
        favoriteBtn = findViewById(R.id.btn_favorite_player);
        queueBtn = findViewById(R.id.btn_queue);
        shuffleBtn = findViewById(R.id.btn_shuffle);
        previousBtn = findViewById(R.id.previous);
        pausePlayBtn = findViewById(R.id.pause_play);
        nextBtn = findViewById(R.id.next);
        repeatBtn = findViewById(R.id.btn_repeat);
        replay10Btn = findViewById(R.id.btn_replay_10);
        forward10Btn = findViewById(R.id.btn_forward_10);
        musicIcon = findViewById(R.id.music_icon_big);
        iconSleepTimer = findViewById(R.id.icon_sleep_timer);

        actionEqualizer = findViewById(R.id.action_equalizer);
        actionSleepTimer = findViewById(R.id.action_sleep_timer);
        actionSpeed = findViewById(R.id.action_speed);
        actionLyrics = findViewById(R.id.action_lyrics);
        actionCutter = findViewById(R.id.action_cutter);
        actionAddPlaylist = findViewById(R.id.action_add_playlist);

        titleTv.setSelected(true);
    }

    private void setupListeners() {
        backBtn.setOnClickListener(v -> finish());
        drivingModeBtn.setOnClickListener(v -> startActivity(new Intent(this, DrivingModeActivity.class)));

        pausePlayBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_TOGGLE_PLAY_PAUSE));

        nextBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_NEXT));

        previousBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_PREVIOUS));

        replay10Btn.setOnClickListener(v -> quickSeekBy(-10_000));
        forward10Btn.setOnClickListener(v -> quickSeekBy(10_000));
        abLoopBtn.setOnClickListener(v -> handleAbLoopClick());

        favoriteBtn.setOnClickListener(v -> {
            AudioModel song = MyMediaPlayer.getCurrentSong();
            if (song != null) {
                if (song.isLiveStream()) {
                    boolean saved = prefs.toggleSavedRadio(song);
                    updateFavoriteIcon(song);
                    Toast.makeText(this, saved ? "Station saved" : "Station removed", Toast.LENGTH_SHORT).show();
                } else if (!song.isRemoteUrl()) {
                    boolean fav = prefs.toggleFavorite(song.getPath());
                    updateFavoriteIcon(song);
                    Toast.makeText(this, fav ? "Added to Favorites" : "Removed from Favorites", Toast.LENGTH_SHORT).show();
                }
            }
        });

        shuffleBtn.setOnClickListener(v -> {
            boolean newState = !prefs.isShuffleEnabled();
            prefs.setShuffleEnabled(newState);
            updateShuffleRepeatUI();
            Toast.makeText(this, newState ? "Shuffle On" : "Shuffle Off", Toast.LENGTH_SHORT).show();
        });

        repeatBtn.setOnClickListener(v -> {
            int current = prefs.getRepeatMode();
            int next = (current + 1) % 3;
            prefs.setRepeatMode(next);
            updateShuffleRepeatUI();
            String msg = next == MusicPreferences.REPEAT_ONE
                    ? "Repeat Current Track"
                    : (next == MusicPreferences.REPEAT_ALL ? "Repeat All" : "Repeat Off");
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    currentTimeTv.setText(TimeUtils.formatDuration(progress));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                isUserSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                isUserSeeking = false;
                MusicPlaybackService.seekTo(MusicPlayerActivity.this, bar.getProgress());
            }
        });

        queueBtn.setOnClickListener(v -> showQueueBottomSheet());
        actionEqualizer.setOnClickListener(v -> showEqualizerBottomSheet());
        actionSleepTimer.setOnClickListener(v -> showSleepTimerDialog());
        actionSpeed.setOnClickListener(v -> {
            AudioModel active = MyMediaPlayer.getCurrentSong();
            if (active != null && active.isLiveStream()) {
                Toast.makeText(this, "Speed control is not available on live radio", Toast.LENGTH_SHORT).show();
                return;
            }
            showSpeedDialog();
        });
        actionLyrics.setOnClickListener(v -> showLyricsBottomSheet());
        actionCutter.setOnClickListener(v -> {
            AudioModel active = MyMediaPlayer.getCurrentSong();
            if (active != null && active.isRemoteUrl()) {
                Toast.makeText(this, "Ringtone cutter works with local audio files", Toast.LENGTH_SHORT).show();
                return;
            }
            showRingtoneCutterBottomSheet(active);
        });
        actionAddPlaylist.setOnClickListener(v -> {
            AudioModel active = MyMediaPlayer.getCurrentSong();
            if (active != null && active.isRemoteUrl()) {
                Toast.makeText(this, "Local playlists support offline tracks", Toast.LENGTH_SHORT).show();
                return;
            }
            showAddCurrentToPlaylistDialog();
        });
    }

    private void handleAbLoopClick() {
        AudioModel active = MyMediaPlayer.getCurrentSong();
        if (active != null && active.isLiveStream()) {
            Toast.makeText(this, "A-B Loop is not available on live radio", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!MyMediaPlayer.isPrepared()) return;
        int pos = MyMediaPlayer.getCurrentPositionSafe();
        if (MyMediaPlayer.isAbLoopActive()) {
            MyMediaPlayer.clearAbLoop();
            MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_REFRESH_AB_LOOP);
            Toast.makeText(this, "A-B Loop cleared", Toast.LENGTH_SHORT).show();
        } else if (MyMediaPlayer.getAbLoopStartMs() < 0) {
            MyMediaPlayer.setAbLoopStartMs(pos);
            Toast.makeText(this, "Point A set at " + TimeUtils.formatDuration(pos), Toast.LENGTH_SHORT).show();
        } else {
            if (pos <= MyMediaPlayer.getAbLoopStartMs() + 1000) {
                Toast.makeText(this, "Point B must be after Point A", Toast.LENGTH_SHORT).show();
                return;
            }
            MyMediaPlayer.setAbLoopEndMs(pos);
            MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_REFRESH_AB_LOOP);
            Toast.makeText(this, "Looping A-B", Toast.LENGTH_SHORT).show();
        }
        updateAbLoopUI();
    }

    private void updateAbLoopUI() {
        int activeColor = ContextCompat.getColor(this, R.color.accent_primary);
        int inactiveColor = ContextCompat.getColor(this, R.color.text_secondary);
        if (MyMediaPlayer.isAbLoopActive()) {
            abLoopBtn.setText("A-B ON");
            abLoopBtn.setTextColor(activeColor);
        } else if (MyMediaPlayer.getAbLoopStartMs() >= 0) {
            abLoopBtn.setText("A→B?");
            abLoopBtn.setTextColor(activeColor);
        } else {
            abLoopBtn.setText("A-B");
            abLoopBtn.setTextColor(inactiveColor);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupSwipeGesture() {
        GestureDetector detector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            private static final int SWIPE_THRESHOLD = 90;
            private static final int SWIPE_VELOCITY = 100;

            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;
                float diffX = e2.getX() - e1.getX();
                float diffY = e2.getY() - e1.getY();
                if (Math.abs(diffX) > Math.abs(diffY)
                        && Math.abs(diffX) > SWIPE_THRESHOLD
                        && Math.abs(velocityX) > SWIPE_VELOCITY) {
                    if (diffX < 0) {
                        MusicPlaybackService.startAction(MusicPlayerActivity.this, MusicPlaybackService.ACTION_NEXT);
                    } else {
                        MusicPlaybackService.startAction(MusicPlayerActivity.this, MusicPlaybackService.ACTION_PREVIOUS);
                    }
                    return true;
                }
                return false;
            }
        });
        albumArtCard.setOnTouchListener((v, event) -> detector.onTouchEvent(event));
    }

    private void quickSeekBy(int deltaMs) {
        int dur = MyMediaPlayer.getDurationSafe();
        if (dur <= 0 || !MyMediaPlayer.isPrepared()) {
            return;
        }
        int target = Math.max(0, Math.min(dur, MyMediaPlayer.getCurrentPositionSafe() + deltaMs));
        MusicPlaybackService.seekTo(this, target);
        seekBar.setProgress(target);
        currentTimeTv.setText(TimeUtils.formatDuration(target));
    }

    private void refreshAllUI() {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        if (song == null) {
            finish();
            return;
        }
        titleTv.setText(song.getTitle());
        if (MyMediaPlayer.isBuffering()) {
            artistAlbumTv.setText("Buffering stream… • " + song.getArtist());
        } else {
            artistAlbumTv.setText(song.getArtist() + " • " + song.getAlbum());
        }

        if (song.isLiveStream()) {
            seekBar.setEnabled(false);
            seekBar.setMax(100);
            seekBar.setProgress(100);
            currentTimeTv.setText(MyMediaPlayer.isBuffering() ? "BUFFERING" : "LIVE");
            totalTimeTv.setText("RADIO");
        } else {
            seekBar.setEnabled(true);
            int dur = MyMediaPlayer.getDurationSafe();
            int pos = MyMediaPlayer.getCurrentPositionSafe();
            seekBar.setMax(Math.max(1, dur));
            seekBar.setProgress(pos);
            currentTimeTv.setText(TimeUtils.formatDuration(pos));
            totalTimeTv.setText(TimeUtils.formatDuration(dur));
        }

        AlbumArtLoader.loadAlbumArt(this, song, musicIcon, artSizePx, R.drawable.ic_music_note);
        applyDynamicThemeForSong(song);
        updatePlayPauseButton();
        updateFavoriteIcon(song);
        updateShuffleRepeatUI();
        updateAbLoopUI();
        updateSpeedLabel();
        updateSleepTimerUI(MyMediaPlayer.getRemainingSleepMillis(), MyMediaPlayer.isStopAfterCurrentTrack());
    }

    private void applyDynamicThemeForSong(AudioModel song) {
        if (!prefs.isDynamicThemeEnabled() || song == null) {
            playerRoot.setBackground(ColorPaletteUtils.createDefaultPlayerGradient());
            return;
        }
        final String targetPath = song.getPath();
        bgExecutor.execute(() -> {
            Bitmap art = AlbumArtLoader.loadSync(getApplicationContext(), song, 128);
            int topColor = ColorPaletteUtils.extractDarkAccentColor(art);
            uiHandler.post(() -> {
                AudioModel active = MyMediaPlayer.getCurrentSong();
                if (!isFinishing() && active != null && active.getPath().equals(targetPath)) {
                    playerRoot.setBackground(art != null
                            ? ColorPaletteUtils.createPlayerGradient(topColor)
                            : ColorPaletteUtils.createDefaultPlayerGradient());
                }
            });
        });
    }

    private void updatePlayPauseButton() {
        boolean playing = MyMediaPlayer.isPlaying();
        pausePlayBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play_arrow);
        musicIcon.animate()
                .scaleX(playing ? 1.0f : 0.94f)
                .scaleY(playing ? 1.0f : 0.94f)
                .setDuration(220)
                .start();
    }

    private void updateFavoriteIcon(AudioModel song) {
        boolean fav = false;
        if (song != null) {
            fav = song.isLiveStream() ? prefs.isRadioSaved(song.getPath()) : prefs.isFavorite(song.getPath());
        }
        favoriteBtn.setImageResource(fav ? R.drawable.ic_favorite_filled : R.drawable.ic_favorite_border);
        favoriteBtn.setVisibility(song != null && song.isRemoteUrl() && !song.isLiveStream() ? View.INVISIBLE : View.VISIBLE);
    }

    private void updateShuffleRepeatUI() {
        boolean shuffle = prefs.isShuffleEnabled();
        int activeColor = ContextCompat.getColor(this, R.color.accent_primary);
        int inactiveColor = ContextCompat.getColor(this, R.color.text_secondary);

        DrawableCompat.setTint(shuffleBtn.getDrawable().mutate(), shuffle ? activeColor : inactiveColor);

        int repeat = prefs.getRepeatMode();
        repeatBtn.setImageResource(repeat == MusicPreferences.REPEAT_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        DrawableCompat.setTint(repeatBtn.getDrawable().mutate(),
                repeat == MusicPreferences.REPEAT_OFF ? inactiveColor : activeColor);
    }

    private void updateSpeedLabel() {
        float speed = prefs.getPlaybackSpeed();
        if (speed == (int) speed) {
            labelSpeed.setText(String.format(Locale.getDefault(), "%.1fx", speed));
        } else {
            labelSpeed.setText(String.format(Locale.getDefault(), "%sx", speed));
        }
    }

    private void updateSleepTimerUI(long remainingMs, boolean endOfTrack) {
        int activeColor = ContextCompat.getColor(this, R.color.accent_primary);
        int normalColor = ContextCompat.getColor(this, R.color.text_primary);
        int normalLabel = ContextCompat.getColor(this, R.color.text_secondary);

        if (endOfTrack) {
            sleepTimerBadge.setVisibility(View.VISIBLE);
            sleepTimerBadge.setText("Stops after track");
            labelSleepTimer.setText("End track");
            labelSleepTimer.setTextColor(activeColor);
            DrawableCompat.setTint(iconSleepTimer.getDrawable().mutate(), activeColor);
        } else if (remainingMs > 0) {
            String formatted = TimeUtils.formatDuration(remainingMs);
            sleepTimerBadge.setVisibility(View.VISIBLE);
            sleepTimerBadge.setText("Sleep in " + formatted);
            labelSleepTimer.setText(formatted);
            labelSleepTimer.setTextColor(activeColor);
            DrawableCompat.setTint(iconSleepTimer.getDrawable().mutate(), activeColor);
        } else {
            sleepTimerBadge.setVisibility(View.GONE);
            labelSleepTimer.setText("Timer");
            labelSleepTimer.setTextColor(normalLabel);
            DrawableCompat.setTint(iconSleepTimer.getDrawable().mutate(), normalColor);
        }
    }

    private void showLyricsBottomSheet() {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        if (song == null) return;

        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_lyrics, null);
        dialog.setContentView(sheetView);
        EdgeToEdgeHelper.applyBottomInsets(sheetView);

        TextView headerTitle = sheetView.findViewById(R.id.lyrics_header_title);
        TextView subtitleTv = sheetView.findViewById(R.id.lyrics_song_subtitle);
        RecyclerView syncedRv = sheetView.findViewById(R.id.lyrics_synced_recycler);
        View plainScroll = sheetView.findViewById(R.id.lyrics_plain_scroll);
        TextView bodyTv = sheetView.findViewById(R.id.lyrics_body_text);
        TextView editBtn = sheetView.findViewById(R.id.btn_edit_lyrics);

        subtitleTv.setText(song.getTitle() + " • " + song.getArtist());
        bodyTv.setText("Loading lyrics…");

        bgExecutor.execute(() -> {
            ArrayList<LyricsHelper.LyricsLine> synced = LyricsHelper.loadSyncedLyrics(getApplicationContext(), song);
            String plain = synced.isEmpty() ? LyricsHelper.loadLyrics(getApplicationContext(), song) : null;
            uiHandler.post(() -> {
                if (!dialog.isShowing()) return;
                if (!synced.isEmpty()) {
                    headerTitle.setText("Synced Lyrics (Tap line to seek)");
                    plainScroll.setVisibility(View.GONE);
                    syncedRv.setVisibility(View.VISIBLE);
                    syncedRv.setLayoutManager(new LinearLayoutManager(this));
                    activeSyncedLines = synced;
                    activeLyricsRecycler = syncedRv;
                    activeLyricsAdapter = new LyricsAdapter(this, synced, line -> {
                        MusicPlaybackService.seekTo(this, (int) line.timestampMs);
                        Toast.makeText(this, "Seeked to " + TimeUtils.formatDuration(line.timestampMs), Toast.LENGTH_SHORT).show();
                    });
                    syncedRv.setAdapter(activeLyricsAdapter);
                    int idx = LyricsHelper.findActiveLineIndex(synced, MyMediaPlayer.getCurrentPositionSafe());
                    activeLyricsAdapter.setActiveIndex(idx);
                    if (idx >= 0) syncedRv.scrollToPosition(idx);
                } else if (plain != null && !plain.trim().isEmpty()) {
                    headerTitle.setText(R.string.lyrics_title);
                    syncedRv.setVisibility(View.GONE);
                    plainScroll.setVisibility(View.VISIBLE);
                    bodyTv.setText(plain);
                } else {
                    headerTitle.setText(R.string.lyrics_title);
                    syncedRv.setVisibility(View.GONE);
                    plainScroll.setVisibility(View.VISIBLE);
                    bodyTv.setText("No lyrics found for this track.\n\nTip: Place a matching .lrc file next to your MP3 (supports synced timestamps!), or tap EDIT above to paste & save lyrics offline.");
                }
            });
        });

        editBtn.setOnClickListener(v -> {
            dialog.dismiss();
            showEditLyricsDialog(song);
        });

        dialog.setOnDismissListener(d -> {
            activeLyricsAdapter = null;
            activeLyricsRecycler = null;
            activeSyncedLines = null;
        });

        dialog.show();
    }

    private void showEditLyricsDialog(AudioModel song) {
        EditText input = new EditText(this);
        input.setHint("Paste plain or .lrc timestamped lyrics…");
        String existing = prefs.getCustomLyrics(song.getPath());
        if (existing == null) existing = LyricsHelper.loadLyrics(this, song);
        if (existing != null) input.setText(existing);
        input.setMinLines(5);
        input.setMaxLines(12);
        input.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));

        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Edit Lyrics")
                .setView(container)
                .setPositiveButton("Save", (d, w) -> {
                    prefs.saveCustomLyrics(song.getPath(), input.getText().toString());
                    Toast.makeText(this, "Lyrics saved", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showRingtoneCutterBottomSheet(AudioModel song) {
        if (song == null) return;
        long totalMs = song.getDurationMs() > 0 ? song.getDurationMs() : MyMediaPlayer.getDurationSafe();
        float totalSec = Math.max(5f, totalMs / 1000f);
        if (totalSec < 3f) {
            Toast.makeText(this, "Track is too short to trim", Toast.LENGTH_SHORT).show();
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_ringtone_cutter, null);
        dialog.setContentView(view);
        EdgeToEdgeHelper.applyBottomInsets(view);

        TextView songTv = view.findViewById(R.id.cutter_song_title);
        TextView startLabel = view.findViewById(R.id.cutter_start_label);
        TextView durLabel = view.findViewById(R.id.cutter_duration_label);
        TextView endLabel = view.findViewById(R.id.cutter_end_label);
        RangeSlider rangeSlider = view.findViewById(R.id.cutter_range_slider);
        MaterialButton previewBtn = view.findViewById(R.id.btn_preview_cut);
        MaterialButton saveBtn = view.findViewById(R.id.btn_save_ringtone);

        songTv.setText(song.getTitle());
        float initialEnd = Math.min(totalSec, 30f);
        rangeSlider.setValueFrom(0f);
        rangeSlider.setValueTo(totalSec);
        rangeSlider.setValues(0f, initialEnd);
        rangeSlider.setMinSeparationValue(2f);

        Runnable updateRangeLabels = () -> {
            List<Float> vals = rangeSlider.getValues();
            long sMs = (long) (vals.get(0) * 1000f);
            long eMs = (long) (vals.get(1) * 1000f);
            startLabel.setText("Start: " + TimeUtils.formatDuration(sMs));
            endLabel.setText("End: " + TimeUtils.formatDuration(eMs));
            durLabel.setText("Clip: " + Math.max(1, (eMs - sMs) / 1000L) + "s");
        };
        updateRangeLabels.run();
        rangeSlider.addOnChangeListener((slider, value, fromUser) -> updateRangeLabels.run());

        final MediaPlayer[] previewPlayer = new MediaPlayer[1];
        final Runnable[] stopPreviewTask = new Runnable[1];

        Runnable releasePreview = () -> {
            if (stopPreviewTask[0] != null) uiHandler.removeCallbacks(stopPreviewTask[0]);
            if (previewPlayer[0] != null) {
                try {
                    previewPlayer[0].stop();
                } catch (Exception ignored) {
                }
                try {
                    previewPlayer[0].release();
                } catch (Exception ignored) {
                }
                previewPlayer[0] = null;
            }
            previewBtn.setText("Preview Clip");
        };

        previewBtn.setOnClickListener(v -> {
            if (previewPlayer[0] != null) {
                releasePreview.run();
                return;
            }
            if (MyMediaPlayer.isPlaying()) {
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_TOGGLE_PLAY_PAUSE);
            }
            List<Float> vals = rangeSlider.getValues();
            int startMs = (int) (vals.get(0) * 1000f);
            int endMs = (int) (vals.get(1) * 1000f);
            try {
                MediaPlayer mp = new MediaPlayer();
                mp.setDataSource(song.getPath());
                mp.prepare();
                mp.seekTo(startMs);
                mp.start();
                previewPlayer[0] = mp;
                previewBtn.setText("Stop Preview");
                stopPreviewTask[0] = releasePreview;
                uiHandler.postDelayed(stopPreviewTask[0], Math.max(1000L, endMs - startMs));
            } catch (Exception e) {
                Toast.makeText(this, "Cannot preview clip", Toast.LENGTH_SHORT).show();
            }
        });

        saveBtn.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.System.canWrite(this)) {
                new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                        .setTitle("Allow Modify System Settings")
                        .setMessage("To set the trimmed clip as your ringtone, please allow Modify System Settings for Music Player Pro.")
                        .setPositiveButton("Open Settings", (d, w) -> {
                            Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
                            intent.setData(Uri.parse("package:" + getPackageName()));
                            startActivity(intent);
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
                return;
            }
            releasePreview.run();
            List<Float> vals = rangeSlider.getValues();
            long startMs = (long) (vals.get(0) * 1000f);
            long endMs = (long) (vals.get(1) * 1000f);
            saveBtn.setEnabled(false);
            saveBtn.setText("Cutting…");
            bgExecutor.execute(() -> {
                try {
                    Uri ringtoneUri = AudioTrimmerHelper.trimToRingtone(getApplicationContext(), song, startMs, endMs);
                    RingtoneManager.setActualDefaultRingtoneUri(getApplicationContext(), RingtoneManager.TYPE_RINGTONE, ringtoneUri);
                    uiHandler.post(() -> {
                        dialog.dismiss();
                        Toast.makeText(this, "Ringtone trimmed & set!", Toast.LENGTH_LONG).show();
                    });
                } catch (Exception e) {
                    uiHandler.post(() -> {
                        saveBtn.setEnabled(true);
                        saveBtn.setText("Cut & Set Ringtone");
                        Toast.makeText(this, "Trim failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    });
                }
            });
        });

        dialog.setOnDismissListener(d -> releasePreview.run());
        dialog.show();
    }

    private void showQueueBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_queue, null);
        dialog.setContentView(sheetView);
        EdgeToEdgeHelper.applyBottomInsets(sheetView);

        TextView title = sheetView.findViewById(R.id.queue_sheet_title);
        TextView saveAsPlaylistBtn = sheetView.findViewById(R.id.btn_save_queue_playlist);
        RecyclerView rv = sheetView.findViewById(R.id.queue_recycler_view);
        ArrayList<AudioModel> queue = MyMediaPlayer.getQueue();
        title.setText(getString(R.string.up_next) + " (" + queue.size() + ")");

        rv.setLayoutManager(new LinearLayoutManager(this));
        activeQueueAdapter = new QueueAdapter(this, queue, new QueueAdapter.QueueListener() {
            @Override
            public void onQueueItemClicked(int position) {
                MusicPlaybackService.playIndex(MusicPlayerActivity.this, position);
            }

            @Override
            public void onQueueItemRemoved(int position) {
                if (MyMediaPlayer.removeFromQueue(position)) {
                    ArrayList<AudioModel> updated = MyMediaPlayer.getQueue();
                    activeQueueAdapter.updateQueue(updated);
                    title.setText(getString(R.string.up_next) + " (" + updated.size() + ")");
                }
            }

            @Override
            public void onQueueItemMoved(int fromPosition, int toPosition) {
                MyMediaPlayer.moveQueueItem(fromPosition, toPosition);
            }
        });
        rv.setAdapter(activeQueueAdapter);

        ItemTouchHelper touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                int from = viewHolder.getAdapterPosition();
                int to = target.getAdapterPosition();
                if (from != RecyclerView.NO_POSITION && to != RecyclerView.NO_POSITION) {
                    activeQueueAdapter.onItemMove(from, to);
                    return true;
                }
                return false;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {}
        });
        touchHelper.attachToRecyclerView(rv);

        if (MyMediaPlayer.currentIndex >= 0 && MyMediaPlayer.currentIndex < queue.size()) {
            rv.scrollToPosition(MyMediaPlayer.currentIndex);
        }

        saveAsPlaylistBtn.setOnClickListener(v -> showSaveQueueAsPlaylistDialog());

        dialog.setOnDismissListener(d -> activeQueueAdapter = null);
        dialog.show();
    }

    private void showSaveQueueAsPlaylistDialog() {
        ArrayList<AudioModel> queue = MyMediaPlayer.getQueue();
        if (queue.isEmpty()) return;

        EditText input = new EditText(this);
        input.setHint("Playlist name");
        input.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        input.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Save Queue as Playlist")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, "Enter a playlist name", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    PlaylistModel created = prefs.createPlaylist(name);
                    for (AudioModel s : queue) {
                        prefs.addSongToPlaylist(created.getId(), s.getPath());
                    }
                    Toast.makeText(this, "Saved " + queue.size() + " tracks to " + created.getName(), Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showEqualizerBottomSheet() {
        MyMediaPlayer.initOrApplyAudioEffects(this);
        Equalizer equalizer = MyMediaPlayer.getEqualizer();
        BassBoost bassBoost = MyMediaPlayer.getBassBoost();
        if (equalizer == null) {
            Toast.makeText(this, "Equalizer is not available on this device/session yet", Toast.LENGTH_SHORT).show();
            return;
        }

        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_equalizer, null);
        dialog.setContentView(view);
        EdgeToEdgeHelper.applyBottomInsets(view);

        SwitchMaterial eqSwitch = view.findViewById(R.id.eq_switch);
        Spinner presetSpinner = view.findViewById(R.id.eq_preset_spinner);
        LinearLayout bandsContainer = view.findViewById(R.id.eq_bands_container);
        TextView bassLabel = view.findViewById(R.id.bass_boost_label);
        SeekBar bassSeekBar = view.findViewById(R.id.bass_boost_seekbar);

        eqSwitch.setChecked(prefs.isEqEnabled());

        short numPresets = equalizer.getNumberOfPresets();
        ArrayList<String> presetNames = new ArrayList<>();
        presetNames.add("Custom");
        for (short i = 0; i < numPresets; i++) {
            presetNames.add(equalizer.getPresetName(i));
        }

        ArrayAdapter<String> spinnerAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_dropdown_item, presetNames);
        presetSpinner.setAdapter(spinnerAdapter);
        int savedPreset = prefs.getEqPreset();
        if (savedPreset >= 0 && savedPreset < numPresets) {
            presetSpinner.setSelection(savedPreset + 1, false);
        } else {
            presetSpinner.setSelection(0, false);
        }

        short numBands = equalizer.getNumberOfBands();
        short[] range = equalizer.getBandLevelRange();
        final short minLevel = range[0];
        final short maxLevel = range[1];
        final SeekBar[] bandBars = new SeekBar[numBands];
        final TextView[] bandValueLabels = new TextView[numBands];

        for (short b = 0; b < numBands; b++) {
            final short bandIndex = b;
            int freqHz = equalizer.getCenterFreq(b) / 1000;
            String freqLabel = freqHz >= 1000 ? (freqHz / 1000) + " kHz" : freqHz + " Hz";

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, 6, 0, 6);

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);

            TextView freqTv = new TextView(this);
            freqTv.setText(freqLabel);
            freqTv.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            freqTv.setTextSize(13);
            freqTv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView valTv = new TextView(this);
            short currentLvl = equalizer.getBandLevel(b);
            valTv.setText((currentLvl / 100) + " dB");
            valTv.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            valTv.setTextSize(12);

            topRow.addView(freqTv);
            topRow.addView(valTv);

            SeekBar bar = new SeekBar(this);
            bar.setMax(maxLevel - minLevel);
            bar.setProgress(currentLvl - minLevel);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    short level = (short) (minLevel + progress);
                    valTv.setText((level / 100) + " dB");
                    if (fromUser) {
                        try {
                            equalizer.setBandLevel(bandIndex, level);
                            prefs.setEqPreset(-1);
                            presetSpinner.setSelection(0, false);
                            short[] allLevels = new short[numBands];
                            for (short k = 0; k < numBands; k++) {
                                allLevels[k] = equalizer.getBandLevel(k);
                            }
                            prefs.saveEqBandLevels(allLevels);
                        } catch (Exception ignored) {
                        }
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {}

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {}
            });

            row.addView(topRow);
            row.addView(bar);
            bandsContainer.addView(row);
            bandBars[b] = bar;
            bandValueLabels[b] = valTv;
        }

        presetSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int pos, long id) {
                if (pos == 0) {
                    prefs.setEqPreset(-1);
                    return;
                }
                short presetIdx = (short) (pos - 1);
                try {
                    equalizer.usePreset(presetIdx);
                    prefs.setEqPreset(presetIdx);
                    for (short b = 0; b < numBands; b++) {
                        short lvl = equalizer.getBandLevel(b);
                        bandBars[b].setProgress(lvl - minLevel);
                        bandValueLabels[b].setText((lvl / 100) + " dB");
                    }
                } catch (Exception ignored) {
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        int bassStrength = prefs.getBassStrength();
        bassSeekBar.setProgress(bassStrength);
        bassLabel.setText("Bass Boost: " + (bassStrength / 10) + "%");
        bassSeekBar.setEnabled(bassBoost != null && bassBoost.getStrengthSupported());
        bassSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                bassLabel.setText("Bass Boost: " + (progress / 10) + "%");
                if (fromUser && bassBoost != null) {
                    try {
                        bassBoost.setStrength((short) progress);
                        prefs.setBassStrength(progress);
                    } catch (Exception ignored) {
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        eqSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.setEqEnabled(isChecked);
            try {
                equalizer.setEnabled(isChecked);
                if (bassBoost != null && bassBoost.getStrengthSupported()) {
                    bassBoost.setEnabled(isChecked);
                }
            } catch (Exception ignored) {
            }
        });

        dialog.show();
    }

    private void showSleepTimerDialog() {
        String[] options = {
                "Turn Off Timer",
                "10 minutes",
                "15 minutes",
                "30 minutes",
                "45 minutes",
                "60 minutes",
                "End of current track"
        };
        int[] minutesValues = {0, 10, 15, 30, 45, 60, -1};

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle(R.string.sleep_timer)
                .setItems(options, (dialog, which) -> {
                    int mins = minutesValues[which];
                    if (mins == -1) {
                        MusicPlaybackService.setSleepTimer(this, 0, true);
                        Toast.makeText(this, "Playback will stop after this track", Toast.LENGTH_SHORT).show();
                    } else if (mins == 0) {
                        MusicPlaybackService.setSleepTimer(this, 0, false);
                        Toast.makeText(this, "Sleep timer cancelled", Toast.LENGTH_SHORT).show();
                    } else {
                        MusicPlaybackService.setSleepTimer(this, mins, false);
                        Toast.makeText(this, "Sleep timer set for " + mins + " min", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void showSpeedDialog() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            Toast.makeText(this, "Playback speed requires Android 6.0+", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] labels = {"0.5x", "0.75x", "1.0x (Normal)", "1.25x", "1.5x", "2.0x"};
        float[] values = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        float current = prefs.getPlaybackSpeed();
        int checked = 2;
        for (int i = 0; i < values.length; i++) {
            if (Math.abs(values[i] - current) < 0.05f) {
                checked = i;
                break;
            }
        }
        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Playback Speed")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    MusicPlaybackService.setSpeed(this, values[which]);
                    prefs.setPlaybackSpeed(values[which]);
                    updateSpeedLabel();
                    dialog.dismiss();
                })
                .show();
    }

    private void showAddCurrentToPlaylistDialog() {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        if (song == null) return;
        ArrayList<PlaylistModel> playlists = prefs.getPlaylists();
        String[] names = new String[playlists.size() + 1];
        for (int i = 0; i < playlists.size(); i++) {
            names[i] = playlists.get(i).getName();
        }
        names[playlists.size()] = "+ Create New Playlist";

        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                .setTitle("Add to Playlist")
                .setItems(names, (dialog, which) -> {
                    if (which == playlists.size()) {
                        EditText input = new EditText(this);
                        input.setHint("Playlist name");
                        input.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
                        input.setHintTextColor(ContextCompat.getColor(this, R.color.text_muted));
                        int pad = (int) (20 * getResources().getDisplayMetrics().density);
                        LinearLayout box = new LinearLayout(this);
                        box.setPadding(pad, pad / 2, pad, 0);
                        box.addView(input, new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                        new MaterialAlertDialogBuilder(this, R.style.DarkDialogTheme)
                                .setTitle(R.string.create_playlist)
                                .setView(box)
                                .setPositiveButton("Create", (d, w) -> {
                                    String name = input.getText().toString().trim();
                                    if (!name.isEmpty()) {
                                        PlaylistModel created = prefs.createPlaylist(name);
                                        prefs.addSongToPlaylist(created.getId(), song.getPath());
                                        Toast.makeText(this, "Added to " + created.getName(), Toast.LENGTH_SHORT).show();
                                    }
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    } else {
                        PlaylistModel target = playlists.get(which);
                        boolean added = prefs.addSongToPlaylist(target.getId(), song.getPath());
                        Toast.makeText(this,
                                added ? "Added to " + target.getName() : "Already in " + target.getName(),
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    // SensorEventListener (Shake-to-skip)
    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!prefs.isShakeToSkipEnabled()) return;
        float x = event.values[0] / SensorManager.GRAVITY_EARTH;
        float y = event.values[1] / SensorManager.GRAVITY_EARTH;
        float z = event.values[2] / SensorManager.GRAVITY_EARTH;
        double gForce = Math.sqrt(x * x + y * y + z * z);
        if (gForce > 2.7) {
            long now = SystemClock.elapsedRealtime();
            if (now - lastShakeElapsedMs > 1600L) {
                lastShakeElapsedMs = now;
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_NEXT);
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    // PlaybackListener callbacks
    @Override
    public void onTrackChanged(AudioModel song, int index) {
        refreshAllUI();
        if (activeQueueAdapter != null) {
            activeQueueAdapter.updateQueue(MyMediaPlayer.getQueue());
        }
    }

    @Override
    public void onPlaybackStateChanged(boolean isPlaying) {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        if (song != null) {
            if (MyMediaPlayer.isBuffering()) {
                artistAlbumTv.setText("Buffering stream… • " + song.getArtist());
                if (song.isLiveStream()) currentTimeTv.setText("BUFFERING");
            } else {
                artistAlbumTv.setText(song.getArtist() + " • " + song.getAlbum());
                if (song.isLiveStream()) currentTimeTv.setText("LIVE");
            }
        }
        updatePlayPauseButton();
        uiHandler.removeCallbacks(progressRunnable);
        if (isPlaying) {
            uiHandler.post(progressRunnable);
        }
    }

    @Override
    public void onQueueChanged() {
        if (activeQueueAdapter != null) {
            activeQueueAdapter.updateQueue(MyMediaPlayer.getQueue());
        }
    }

    @Override
    public void onSleepTimerUpdated(long remainingMillis, boolean stopAfterCurrentTrack) {
        updateSleepTimerUI(remainingMillis, stopAfterCurrentTrack);
    }

    @Override
    public void onPlaybackError(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        MyMediaPlayer.addListener(this);
        if (sensorManager != null && accelerometer != null && prefs.isShakeToSkipEnabled()) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        }
        refreshAllUI();
        uiHandler.removeCallbacks(progressRunnable);
        if (MyMediaPlayer.isPlaying()) {
            uiHandler.post(progressRunnable);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        MyMediaPlayer.removeListener(this);
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        uiHandler.removeCallbacks(progressRunnable);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacksAndMessages(null);
        bgExecutor.shutdownNow();
    }

    public static String convertToMMSS(String duration) {
        return TimeUtils.formatDuration(duration);
    }
}
