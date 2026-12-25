package com.shubham.musicplayerpro;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class PodcastShowAdapter extends RecyclerView.Adapter<PodcastShowAdapter.ViewHolder> {

    public interface PodcastListener {
        void onPodcastClicked(PodcastShowModel show);
        void onPodcastSubscribeToggled(PodcastShowModel show, int position);
    }

    private final ArrayList<PodcastShowModel> shows = new ArrayList<>();
    private final Context context;
    private final MusicPreferences prefs;
    private final PodcastListener listener;
    private final int artSizePx;

    public PodcastShowAdapter(Context context, List<PodcastShowModel> items, PodcastListener listener) {
        this.context = context;
        this.prefs = new MusicPreferences(context);
        this.listener = listener;
        this.artSizePx = (int) (54 * context.getResources().getDisplayMetrics().density);
        if (items != null) {
            this.shows.addAll(items);
        }
    }

    public void updateShows(List<PodcastShowModel> items) {
        shows.clear();
        if (items != null) {
            shows.addAll(items);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_podcast_show, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        PodcastShowModel show = shows.get(position);
        holder.titleText.setText(show.getTitle());
        holder.subtitleText.setText(show.getAuthor() + " • " + show.getGenre());

        boolean subscribed = prefs.isPodcastSubscribed(show.getFeedUrl());
        holder.subscribeBtn.setImageResource(subscribed ? R.drawable.ic_favorite_filled : R.drawable.ic_favorite_border);

        AudioModel fakeArtModel = AudioModel.createStream(
                show.getFeedUrl(), show.getTitle(), show.getAuthor(), show.getGenre(),
                show.getArtworkUrl(), 0L, false);
        AlbumArtLoader.loadAlbumArt(context, fakeArtModel, holder.artView, artSizePx, R.drawable.ic_music_note);

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onPodcastClicked(shows.get(pos));
            }
        });

        holder.subscribeBtn.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onPodcastSubscribeToggled(shows.get(pos), pos);
            }
        });
    }

    @Override
    public int getItemCount() {
        return shows.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView artView;
        TextView titleText;
        TextView subtitleText;
        ImageButton subscribeBtn;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            artView = itemView.findViewById(R.id.podcast_art_view);
            titleText = itemView.findViewById(R.id.podcast_title_text);
            subtitleText = itemView.findViewById(R.id.podcast_subtitle_text);
            subscribeBtn = itemView.findViewById(R.id.btn_subscribe_podcast);
        }
    }
}
