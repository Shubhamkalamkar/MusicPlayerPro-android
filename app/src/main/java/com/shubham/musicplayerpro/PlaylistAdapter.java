package com.shubham.musicplayerpro;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class PlaylistAdapter extends RecyclerView.Adapter<PlaylistAdapter.ViewHolder> {

    public interface PlaylistListener {
        void onPlaylistClicked(PlaylistModel playlist);
        void onPlaylistDeleteClicked(PlaylistModel playlist);
    }

    private final ArrayList<PlaylistModel> playlists = new ArrayList<>();
    private final PlaylistListener listener;

    public PlaylistAdapter(List<PlaylistModel> items, PlaylistListener listener) {
        if (items != null) {
            this.playlists.addAll(items);
        }
        this.listener = listener;
    }

    public void updatePlaylists(List<PlaylistModel> items) {
        playlists.clear();
        if (items != null) {
            playlists.addAll(items);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_playlist, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        PlaylistModel playlist = playlists.get(position);
        holder.nameText.setText(playlist.getName());
        int count = playlist.getSongPaths().size();
        holder.countText.setText(count == 1 ? "1 song" : count + " songs");

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onPlaylistClicked(playlists.get(pos));
            }
        });

        holder.deleteBtn.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onPlaylistDeleteClicked(playlists.get(pos));
            }
        });
    }

    @Override
    public int getItemCount() {
        return playlists.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView nameText;
        TextView countText;
        ImageButton deleteBtn;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            nameText = itemView.findViewById(R.id.playlist_name_text);
            countText = itemView.findViewById(R.id.playlist_count_text);
            deleteBtn = itemView.findViewById(R.id.btn_delete_playlist);
        }
    }
}
