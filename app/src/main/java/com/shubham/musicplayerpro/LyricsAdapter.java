package com.shubham.musicplayerpro;

import android.content.Context;
import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class LyricsAdapter extends RecyclerView.Adapter<LyricsAdapter.ViewHolder> {

    public interface OnLyricLineClickListener {
        void onLyricLineClicked(LyricsHelper.LyricsLine line);
    }

    private final ArrayList<LyricsHelper.LyricsLine> lines = new ArrayList<>();
    private final Context context;
    private final OnLyricLineClickListener listener;
    private int activeIndex = -1;

    public LyricsAdapter(Context context, List<LyricsHelper.LyricsLine> items, OnLyricLineClickListener listener) {
        this.context = context;
        this.listener = listener;
        if (items != null) {
            lines.addAll(items);
        }
    }

    public boolean setActiveIndex(int newIndex) {
        if (newIndex == activeIndex) return false;
        int prev = activeIndex;
        activeIndex = newIndex;
        if (prev >= 0 && prev < lines.size()) notifyItemChanged(prev);
        if (activeIndex >= 0 && activeIndex < lines.size()) notifyItemChanged(activeIndex);
        return true;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        TextView tv = (TextView) LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_lyric_line, parent, false);
        return new ViewHolder(tv);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        LyricsHelper.LyricsLine line = lines.get(position);
        holder.textView.setText(line.text);
        boolean active = position == activeIndex;
        holder.textView.setTextColor(ContextCompat.getColor(
                context, active ? R.color.accent_primary : R.color.text_secondary));
        holder.textView.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
        holder.textView.setTextSize(active ? 18f : 15f);

        holder.textView.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && listener != null) {
                listener.onLyricLineClicked(lines.get(pos));
            }
        });
    }

    @Override
    public int getItemCount() {
        return lines.size();
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        TextView textView;

        public ViewHolder(@NonNull TextView itemView) {
            super(itemView);
            this.textView = itemView;
        }
    }
}
