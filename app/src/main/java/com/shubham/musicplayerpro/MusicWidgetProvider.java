package com.shubham.musicplayerpro;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.widget.RemoteViews;

public class MusicWidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        AudioModel song = MyMediaPlayer.getCurrentSong();
        Bitmap art = song != null ? AlbumArtLoader.loadSync(context, song, 128) : null;
        for (int widgetId : appWidgetIds) {
            RemoteViews views = buildRemoteViews(context, song, art);
            appWidgetManager.updateAppWidget(widgetId, views);
        }
    }

    public static void updateWidgets(Context context, Bitmap artBitmap) {
        if (context == null) return;
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            ComponentName component = new ComponentName(context, MusicWidgetProvider.class);
            int[] ids = manager.getAppWidgetIds(component);
            if (ids == null || ids.length == 0) return;

            AudioModel song = MyMediaPlayer.getCurrentSong();
            RemoteViews views = buildRemoteViews(context, song, artBitmap);
            for (int id : ids) {
                manager.updateAppWidget(id, views);
            }
        } catch (Exception ignored) {
        }
    }

    private static RemoteViews buildRemoteViews(Context context, AudioModel song, Bitmap artBitmap) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_music_player);

        if (song != null) {
            views.setTextViewText(R.id.widget_song_title, song.getTitle());
            views.setTextViewText(R.id.widget_song_artist, song.getArtist());
        } else {
            views.setTextViewText(R.id.widget_song_title, context.getString(R.string.app_name));
            views.setTextViewText(R.id.widget_song_artist, "Tap to open library");
        }

        boolean playing = MyMediaPlayer.isPlaying();
        views.setImageViewResource(R.id.widget_btn_play_pause,
                playing ? R.drawable.ic_pause : R.drawable.ic_play_arrow);

        if (artBitmap != null && !artBitmap.isRecycled()) {
            views.setImageViewBitmap(R.id.widget_album_art, artBitmap);
        } else {
            views.setImageViewResource(R.id.widget_album_art, R.drawable.ic_music_note);
        }

        int immutableFlag = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0;

        Intent openIntent = new Intent(context, song != null ? MusicPlayerActivity.class : MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPending = PendingIntent.getActivity(context, 10, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | immutableFlag);
        views.setOnClickPendingIntent(R.id.widget_root, openPending);

        views.setOnClickPendingIntent(R.id.widget_btn_prev,
                createActionPending(context, MusicPlaybackService.ACTION_PREVIOUS, 11, immutableFlag));
        views.setOnClickPendingIntent(R.id.widget_btn_play_pause,
                createActionPending(context, MusicPlaybackService.ACTION_TOGGLE_PLAY_PAUSE, 12, immutableFlag));
        views.setOnClickPendingIntent(R.id.widget_btn_next,
                createActionPending(context, MusicPlaybackService.ACTION_NEXT, 13, immutableFlag));

        return views;
    }

    private static PendingIntent createActionPending(Context context, String action, int requestCode, int immutableFlag) {
        Intent intent = new Intent(context, MusicPlaybackService.class);
        intent.setAction(action);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return PendingIntent.getForegroundService(context, requestCode, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | immutableFlag);
        }
        return PendingIntent.getService(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | immutableFlag);
    }
}
