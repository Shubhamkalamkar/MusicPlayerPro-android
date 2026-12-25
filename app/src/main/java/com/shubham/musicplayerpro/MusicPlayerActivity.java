package com.shubham.musicplayerpro;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.util.ArrayList;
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

    private SeekBar seekBar;
    private ImageButton backBtn;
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
    private LinearLayout actionAddPlaylist;

    private MusicPreferences prefs;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private boolean isUserSeeking = false;
    private int artSizePx;
    private QueueAdapter activeQueueAdapter;

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private long lastShakeElapsedMs = 0L;

    private final Runnable progressRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isUserSeeking) {
                int pos = MyMediaPlayer.getCurrentPositionSafe();
                int dur = MyMediaPlayer.getDurationSafe();
                if (dur > 0 && seekBar.getMax() != dur) {
                    seekBar.setMax(dur);
                    totalTimeTv.setText(TimeUtils.formatDuration(dur));
                }
                seekBar.setProgress(pos);
                currentTimeTv.setText(TimeUtils.formatDuration(pos));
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

        seekBar = findViewById(R.id.seek_bar);
        backBtn = findViewById(R.id.btn_back);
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
        actionAddPlaylist = findViewById(R.id.action_add_playlist);

        titleTv.setSelected(true);
    }

    private void setupListeners() {
        backBtn.setOnClickListener(v -> finish());

        pausePlayBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_TOGGLE_PLAY_PAUSE));

        nextBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_NEXT));

        previousBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_PREVIOUS));

        replay10Btn.setOnClickListener(v -> quickSeekBy(-10_000));
        forward10Btn.setOnClickListener(v -> quickSeekBy(10_000));

        favoriteBtn.setOnClickListener(v -> {
            AudioModel song = MyMediaPlayer.getCurrentSong();
            if (song != null) {
                boolean fav = prefs.toggleFavorite(song.getPath());
                updateFavoriteIcon(song);
                Toast.makeText(this, fav ? "Added to Favorites" : "Removed from Favorites", Toast.LENGTH_SHORT).show();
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
        actionSpeed.setOnClickListener(v -> showSpeedDialog());
        actionLyrics.setOnClickListener(v -> showLyricsBottomSheet());
        actionAddPlaylist.setOnClickListener(v -> showAddCurrentToPlaylistDialog());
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
        artistAlbumTv.setText(song.getArtist() + " • " + song.getAlbum());

        int dur = MyMediaPlayer.getDurationSafe();
        int pos = MyMediaPlayer.getCurrentPositionSafe();
        seekBar.setMax(Math.max(1, dur));
        seekBar.setProgress(pos);
        currentTimeTv.setText(TimeUtils.formatDuration(pos));
        totalTimeTv.setText(TimeUtils.formatDuration(dur));

        AlbumArtLoader.loadAlbumArt(this, song, musicIcon, artSizePx, R.drawable.ic_music_note);
        applyDynamicThemeForSong(song);
        updatePlayPauseButton();
        updateFavoriteIcon(song);
        updateShuffleRepeatUI();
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
        boolean fav = song != null && prefs.isFavorite(song.getPath());
        favoriteBtn.setImageResource(fav ? R.drawable.ic_favorite_filled : R.drawable.ic_favorite_border);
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

        TextView subtitleTv = sheetView.findViewById(R.id.lyrics_song_subtitle);
        TextView bodyTv = sheetView.findViewById(R.id.lyrics_body_text);
        TextView editBtn = sheetView.findViewById(R.id.btn_edit_lyrics);

        subtitleTv.setText(song.getTitle() + " • " + song.getArtist());
        bodyTv.setText("Loading lyrics…");

        bgExecutor.execute(() -> {
            String lyrics = LyricsHelper.loadLyrics(getApplicationContext(), song);
            uiHandler.post(() -> {
                if (lyrics == null || lyrics.trim().isEmpty()) {
                    bodyTv.setText("No lyrics found for this track.\n\nTip: Place a matching .lrc file next to your MP3, or tap EDIT above to paste & save lyrics offline.");
                } else {
                    bodyTv.setText(lyrics);
                }
            });
        });

        editBtn.setOnClickListener(v -> {
            dialog.dismiss();
            showEditLyricsDialog(song);
        });

        dialog.show();
    }

    private void showEditLyricsDialog(AudioModel song) {
        EditText input = new EditText(this);
        input.setHint("Paste or type lyrics here…");
        String existing = LyricsHelper.loadLyrics(this, song);
        if (existing != null) {
            input.setText(existing);
        }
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

    private void showQueueBottomSheet() {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View sheetView = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_queue, null);
        dialog.setContentView(sheetView);
        EdgeToEdgeHelper.applyBottomInsets(sheetView);

        TextView title = sheetView.findViewById(R.id.queue_sheet_title);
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
        });
        rv.setAdapter(activeQueueAdapter);
        if (MyMediaPlayer.currentIndex >= 0 && MyMediaPlayer.currentIndex < queue.size()) {
            rv.scrollToPosition(MyMediaPlayer.currentIndex);
        }

        dialog.setOnDismissListener(d -> activeQueueAdapter = null);
        dialog.show();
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
