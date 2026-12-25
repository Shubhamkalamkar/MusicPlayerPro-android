package com.shubham.musicplayerpro;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class QueueAdapter extends RecyclerView.Adapter<QueueAdapter.ViewHolder> {

    public interface QueueListener {
        void onQueueItemClicked(int position);
        void onQueueItemRemoved(int position);
        void onQueueItemMoved(int fromPosition, int toPosition);
    }

    private final ArrayList<AudioModel> queue = new ArrayList<>();
    private final Context context;
    private final QueueListener listener;

    public QueueAdapter(Context context, List<AudioModel> items, QueueListener listener) {
        this.context = context;
        this.listener = listener;
        if (items != null) {
            queue.addAll(items);
        }
    }

    public void updateQueue(List<AudioModel> items) {
        queue.clear();
        if (items != null) {
            queue.addAll(items);
        }
        notifyDataSetChanged();
    }

    public void onItemMove(int fromPosition, int toPosition) {
        if (fromPosition < 0 || toPosition < 0 || fromPosition >= queue.size() || toPosition >= queue.size()) {
            return;
        }
        Collections.swap(queue, fromPosition, toPosition);
        notifyItemMoved(fromPosition, toPosition);
        if (listener != null) {
            listener.onQueueItemMoved(fromPosition, toPosition);
        }
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_queue, parent, false);
        return new ViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        AudioModel song = queue.get(position);
        boolean isCurrent = position == MyMediaPlayer.currentIndex;

        holder.indexText.setText(String.valueOf(position + 1));
        holder.titleText.setText(song.getTitle());
        holder.artistText.setText(song.getArtist() + " • " + TimeUtils.formatDuration(song.getDurationMs()));

        int titleColor = ContextCompat.getColor(context, isCurrent ? R.color.accent_primary : R.color.text_primary);
        holder.titleText.setTextColor(titleColor);
        holder.indexText.setTextColor(ContextCompat.getColor(context, isCurrent ? R.color.accent_primary : R.color.text_muted));
        holder.removeBtn.setVisibility(isCurrent ? View.INVISIBLE : View.VISIBLE);

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onQueueItemClicked(pos);
            }
        });

        holder.removeBtn.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onQueueItemRemoved(pos);
            }
        });
    }

    @Override
    public int getItemCount() {
        return queue.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView indexText;
        TextView titleText;
        TextView artistText;
        ImageButton removeBtn;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            indexText = itemView.findViewById(R.id.queue_index_text);
            titleText = itemView.findViewById(R.id.queue_song_title);
            artistText = itemView.findViewById(R.id.queue_song_artist);
            removeBtn = itemView.findViewById(R.id.queue_remove_btn);
        }
    }
}
