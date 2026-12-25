package com.shubham.musicplayerpro;

import android.os.Bundle;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

public class DrivingModeActivity extends AppCompatActivity implements MyMediaPlayer.PlaybackListener {

    private TextView titleText;
    private TextView artistText;
    private ImageButton prevBtn;
    private ImageButton playPauseBtn;
    private ImageButton nextBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_driving_mode);
        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }
        EdgeToEdgeHelper.apply(this, findViewById(R.id.driving_root));

        titleText = findViewById(R.id.driving_song_title);
        artistText = findViewById(R.id.driving_song_artist);
        prevBtn = findViewById(R.id.driving_btn_prev);
        playPauseBtn = findViewById(R.id.driving_btn_play_pause);
        nextBtn = findViewById(R.id.driving_btn_next);
        MaterialButton exitBtn = findViewById(R.id.btn_exit_driving);

        prevBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_PREVIOUS));
        playPauseBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_TOGGLE_PLAY_PAUSE));
        nextBtn.setOnClickListener(v ->
                MusicPlaybackService.startAction(this, MusicPlaybackService.ACTION_NEXT));
        exitBtn.setOnClickListener(v -> finish());

        refreshUI();
    }

    private void refreshUI() {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        if (song == null) {
            titleText.setText(R.string.app_name);
            artistText.setText("No active track");
        } else {
            titleText.setText(song.getTitle());
            artistText.setText(song.getArtist());
        }
        playPauseBtn.setImageResource(
                MyMediaPlayer.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play_arrow);
    }

    @Override
    public void onTrackChanged(AudioModel song, int index) {
        refreshUI();
    }

    @Override
    public void onPlaybackStateChanged(boolean isPlaying) {
        refreshUI();
    }

    @Override
    public void onQueueChanged() {}

    @Override
    public void onSleepTimerUpdated(long remainingMillis, boolean stopAfterCurrentTrack) {}

    @Override
    public void onPlaybackError(String message) {}

    @Override
    protected void onResume() {
        super.onResume();
        MyMediaPlayer.addListener(this);
        refreshUI();
    }

    @Override
    protected void onPause() {
        super.onPause();
        MyMediaPlayer.removeListener(this);
    }
}
