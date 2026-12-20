package com.shubham.musicplayerpro;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class SplashActivity extends AppCompatActivity {

    private static final long SPLASH_DURATION_MS = 1150L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable launchMainRunnable = this::navigateToMain;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        if (getSupportActionBar() != null) {
            getSupportActionBar().hide();
        }
        EdgeToEdgeHelper.apply(this, findViewById(R.id.splash_root));

        TextView versionText = findViewById(R.id.splash_version);
        try {
            String versionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (versionName != null && !versionName.isEmpty()) {
                versionText.setText("v" + versionName);
            }
        } catch (Exception ignored) {
        }

        animateSplashViews();
        long delay = MyMediaPlayer.isPlaying() ? 200L : SPLASH_DURATION_MS;
        handler.postDelayed(launchMainRunnable, delay);
    }

    private void animateSplashViews() {
        View logoBadge = findViewById(R.id.splash_logo_badge);
        View title = findViewById(R.id.splash_title);
        View subtitle = findViewById(R.id.splash_subtitle);

        logoBadge.setScaleX(0.6f);
        logoBadge.setScaleY(0.6f);
        logoBadge.setAlpha(0f);
        logoBadge.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(550L)
                .setInterpolator(new OvershootInterpolator(1.4f))
                .start();

        title.setAlpha(0f);
        title.setTranslationY(24f);
        title.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(160L)
                .setDuration(420L)
                .start();

        subtitle.setAlpha(0f);
        subtitle.animate()
                .alpha(1f)
                .setStartDelay(280L)
                .setDuration(420L)
                .start();

        animateBar(findViewById(R.id.bar_1), 0L);
        animateBar(findViewById(R.id.bar_2), 110L);
        animateBar(findViewById(R.id.bar_3), 220L);
        animateBar(findViewById(R.id.bar_4), 90L);
    }

    private void animateBar(View bar, long delayMs) {
        bar.setPivotY(bar.getLayoutParams().height);
        ObjectAnimator anim = ObjectAnimator.ofFloat(bar, "scaleY", 0.35f, 1.0f);
        anim.setDuration(360L);
        anim.setStartDelay(delayMs);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.setRepeatMode(ValueAnimator.REVERSE);
        anim.start();
    }

    private void navigateToMain() {
        if (isFinishing()) return;
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(launchMainRunnable);
    }
}
