package com.shubham.musicplayerpro;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class MusicListAdapter extends RecyclerView.Adapter<MusicListAdapter.ViewHolder> {

    public interface SongActionListener {
        void onSongClicked(AudioModel song, int position);
        void onFavoriteToggled(AudioModel song, int position);
        void onMoreClicked(AudioModel song, int position, View anchor);
    }

    private final ArrayList<AudioModel> songsList = new ArrayList<>();
    private final Context context;
    private final MusicPreferences prefs;
    private final SongActionListener listener;
    private final int thumbSizePx;

    public MusicListAdapter(List<AudioModel> songs, Context context, SongActionListener listener) {
        this.context = context;
        this.prefs = new MusicPreferences(context);
        this.listener = listener;
        this.thumbSizePx = (int) (48 * context.getResources().getDisplayMetrics().density);
        if (songs != null) {
            this.songsList.addAll(songs);
        }
    }

    public void updateSongs(List<AudioModel> newSongs) {
        songsList.clear();
        if (newSongs != null) {
            songsList.addAll(newSongs);
        }
        notifyDataSetChanged();
    }

    public ArrayList<AudioModel> getSongs() {
        return new ArrayList<>(songsList);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.recycler_item, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AudioModel song = songsList.get(position);
        holder.titleTextView.setText(song.getTitle());
        String durationPart = song.isLiveStream()
                ? "LIVE"
                : (song.getDurationMs() > 0 ? TimeUtils.formatDuration(song.getDurationMs()) : "Stream");
        holder.subtitleTextView.setText(song.getArtist() + " • " + durationPart);

        AudioModel activeSong = MyMediaPlayer.getCurrentSong();
        boolean isCurrent = activeSong != null && activeSong.getPath().equals(song.getPath());
        int titleColor = ContextCompat.getColor(context, isCurrent ? R.color.accent_primary : R.color.text_primary);
        holder.titleTextView.setTextColor(titleColor);

        boolean fav = song.isLiveStream()
                ? prefs.isRadioSaved(song.getPath())
                : prefs.isFavorite(song.getPath());
        holder.favoriteBtn.setImageResource(fav ? R.drawable.ic_favorite_filled : R.drawable.ic_favorite_border);

        AlbumArtLoader.loadAlbumArt(context, song, holder.iconImageView, thumbSizePx, R.drawable.ic_music_note);

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onSongClicked(songsList.get(pos), pos);
            }
        });

        holder.favoriteBtn.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onFavoriteToggled(songsList.get(pos), pos);
            }
        });

        holder.moreBtn.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onMoreClicked(songsList.get(pos), pos, v);
            }
        });
    }

    @Override
    public int getItemCount() {
        return songsList.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView titleTextView;
        TextView subtitleTextView;
        ImageView iconImageView;
        ImageButton favoriteBtn;
        ImageButton moreBtn;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            titleTextView = itemView.findViewById(R.id.music_title_text);
            subtitleTextView = itemView.findViewById(R.id.music_subtitle_text);
            iconImageView = itemView.findViewById(R.id.icon_view);
            favoriteBtn = itemView.findViewById(R.id.btn_favorite_item);
            moreBtn = itemView.findViewById(R.id.btn_more_item);
        }
    }
}
